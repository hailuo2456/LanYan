package com.lanyan.chat.data.archive

import com.lanyan.chat.data.local.ConversationEntity
import com.lanyan.chat.data.local.LanYanDatabase
import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.model.MessageRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * 从 DeepSeek 分享链接导入对话。
 *
 * 用纯 HttpURLConnection 而不是 OkHttp：这里只需要一次 GET，
 * 而且必须严格控制按 UTF-8 解码响应体 —— 分享内容是中文，
 * 用错编码会整篇乱码（实测 Invoke-WebRequest 默认解码就是坏的）。
 */
class DeepseekShareClient(
    private val database: LanYanDatabase,
) {
    companion object {
        private const val ENDPOINT = "https://chat.deepseek.com/api/v0/share/content"
        private const val TIMEOUT_MS = 20_000
        /** 分享正文可能很长，限制读取量避免异常大的响应。 */
        private const val MAX_BYTES = 4 * 1024 * 1024
    }

    data class ImportResult(
        val conversationId: String,
        val title: String,
        val messageCount: Int,
    )

    /** 只拉取并解析，不落库。便于单独展示预览或做测试。 */
    suspend fun fetch(shareId: String): DeepseekSharedChat = withContext(Dispatchers.IO) {
        val url = URL("$ENDPOINT?share_id=${java.net.URLEncoder.encode(shareId, "UTF-8")}")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            // 伪装成浏览器，避免被当成爬虫直接拒绝
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0",
            )
            setRequestProperty("Referer", "https://chat.deepseek.com/")
        }
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.use { readCapped(it) } ?: ByteArray(0)
            if (status !in 200..299) {
                throw IOException("DeepSeek 返回 HTTP $status")
            }
            // 关键：显式按 UTF-8 解码，中文才不会是乱码
            DeepseekShareParser.parse(String(bytes, Charsets.UTF_8))
        } catch (error: java.net.SocketTimeoutException) {
            throw IOException("连接超时，请检查网络后重试")
        } catch (error: java.net.UnknownHostException) {
            throw IOException("无法连接 DeepSeek，请检查网络")
        } finally {
            connection.disconnect()
        }
    }

    private fun readCapped(stream: java.io.InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            total += read
            require(total <= MAX_BYTES) { "分享内容过大，已中止" }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    /** 拉取并写入数据库，作为新会话插入。 */
    suspend fun import(shareInput: String): ImportResult = withContext(Dispatchers.IO) {
        val shareId = DeepseekShareParser.extractShareId(shareInput)
            ?: throw IllegalArgumentException("链接格式不对，应形如 https://chat.deepseek.com/share/xxxx")
        val chat = fetch(shareId)

        val conversationId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()

        // 时间戳必须按「数组顺序」重新生成，不能直接用 inserted_at。
        //
        // 实测线上数据里 inserted_at 记录的是消息**开始生成**的时刻：
        // 助手消息比触发它的用户消息还早 8~12 毫秒。
        // 若原样保存，澜言按 createdAt 排序渲染会得到
        // ASSISTANT → USER → ASSISTANT → USER 的交错乱序。
        //
        // 因此以数组下标为基础生成单调递增的时间戳，
        // 同时尽量保留整体时间跨度（用首条的真实时间作为起点）。
        val baseTs = chat.messages.firstOrNull()?.createdAtMillis?.takeIf { it > 0 } ?: now
        val messages = chat.messages.mapIndexed { index, message ->
            MessageEntity(
                id = "$conversationId-m$index",
                conversationId = conversationId,
                role = message.role,
                content = message.text,
                createdAt = baseTs + index,
                status = com.lanyan.chat.data.model.DeliveryStatus.COMPLETE,
            )
        }
        val firstTs = messages.firstOrNull()?.createdAt ?: now
        val lastTs = messages.lastOrNull()?.createdAt ?: now

        val title = chat.title
            ?: messages.firstOrNull { it.role == MessageRole.USER }?.content
                ?.lineSequence()?.firstOrNull()?.take(24)
                ?.takeIf { it.isNotBlank() }
            ?: "DeepSeek 分享"

        val conversation = ConversationEntity(
            id = conversationId,
            title = title,
            createdAt = firstTs,
            updatedAt = lastTs,
            // 标记为已自动命名，避免导入后又被 AI 改名
            autoTitled = true,
        )
        database.conversationDao().upsert(conversation)
        messages.forEach { database.messageDao().upsert(it) }

        ImportResult(conversationId, title, messages.size)
    }
}
