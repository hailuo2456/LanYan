package com.lanyan.chat.data.archive

import com.lanyan.chat.data.local.AttachmentStorage
import com.lanyan.chat.data.local.ConversationEntity
import com.lanyan.chat.data.local.LanYanDatabase
import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.local.MessageTextPacker
import com.lanyan.chat.data.model.MessageRole
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.random.Random

/**
 * 从 DeepSeek 分享链接导入对话。
 *
 * 用纯 HttpURLConnection 而不是 OkHttp：这里只需要一次 GET，
 * 而且必须严格控制按 UTF-8 解码响应体 —— 分享内容是中文，
 * 用错编码会整篇乱码（实测 Invoke-WebRequest 默认解码就是坏的）。
 */
class DeepseekShareClient(
    private val context: android.content.Context,
    private val database: LanYanDatabase,
) {
    companion object {
        private const val ENDPOINT = "https://chat.deepseek.com/api/v0/share/content"
        /** 文件服务的基地址，需要配合 `/api` 前缀使用。 */
        private const val FILE_BASE = "https://files.deepseeksvc.com"
        private const val TIMEOUT_MS = 20_000
        /** 分享正文可能很长，限制读取量避免异常大的响应。 */
        private const val MAX_BYTES = 4 * 1024 * 1024
        /** 单张图片上限，与附件导入保持一致（8 MB）。 */
        private const val MAX_FILE_BYTES = 8 * 1024 * 1024
        private const val BROWSER_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0"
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

    /**
     * 下载分享里的图片/文件。
     *
     * 实测出的地址规则（缺一不可）：
     * - 基地址 `https://files.deepseeksvc.com`
     * - 路径前缀 `/api`
     * - `signed_path` 原样跟在后面（已含 file_id 与 state）
     * - **必须补 `ty` 参数**，合法值 `p` / `t` / `r`，其中 `p` 是原文件
     *
     * 只给 file_id + state 会返回 400，错误为
     * "Failed to deserialize query string: missing field `ty`"。
     */
    private fun downloadAsset(file: DeepseekSharedFile): ByteArray? {
        val url = "$FILE_BASE/api${file.signedPath}&ty=p"
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("User-Agent", BROWSER_UA)
            setRequestProperty("Referer", "https://chat.deepseek.com/")
            setRequestProperty("Accept", "image/*,*/*")
        }
        return try {
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(buffer)
                    if (read < 0) break
                    total += read
                    // 单文件上限与导入附件的限制保持一致
                    if (total > MAX_FILE_BYTES) return null
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        } catch (error: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    /** 把下载的图片落到应用私有目录，返回绝对路径。 */
    private fun persistImage(bytes: ByteArray, fileName: String): String? {
        if (bytes.size < 16) return null
        val directory = File(context.filesDir, "chat_images").apply { mkdirs() }
        val extension = when {
            bytes.isWebp() -> "webp"
            bytes.isPng() -> "png"
            bytes.isJpeg() -> "jpg"
            fileName.endsWith(".png", true) -> "png"
            fileName.endsWith(".jpg", true) -> "jpg"
            else -> "webp"
        }
        val target = File(directory, "ds_${System.currentTimeMillis()}_${Random.nextInt(1000)}.$extension")
        return runCatching {
            target.writeBytes(bytes)
            target.absolutePath
        }.getOrNull()
    }

    private fun ByteArray.isWebp() =
        size > 12 && this[0] == 0x52.toByte() && this[1] == 0x49.toByte() &&
            this[2] == 0x46.toByte() && this[3] == 0x46.toByte()

    private fun ByteArray.isPng() =
        size > 8 && this[0] == 0x89.toByte() && this[1] == 0x50.toByte() && this[2] == 0x4E.toByte()

    private fun ByteArray.isJpeg() =
        size > 3 && this[0] == 0xFF.toByte() && this[1] == 0xD8.toByte()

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
            // 下载并保存该消息附带的图片。失败时降级为文字占位，不阻塞整条导入。
            val imagePaths = message.files
                .filter { it.isImage }
                .mapNotNull { file -> downloadAsset(file)?.let { persistImage(it, file.fileName) } }

            val content = when {
                message.text.isNotBlank() -> message.text
                imagePaths.isNotEmpty() -> "（分享中的图片）"
                message.files.isNotEmpty() -> "（分享中的文件）"
                else -> ""
            }
            MessageEntity(
                id = "$conversationId-m$index",
                conversationId = conversationId,
                role = message.role,
                content = content,
                createdAt = baseTs + index,
                status = com.lanyan.chat.data.model.DeliveryStatus.COMPLETE,
                imagePaths = imagePaths.joinToString("\n"),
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
        val attachmentStorage = AttachmentStorage(context)
        val storedMessages = messages.map { message ->
            MessageTextPacker.packMessage(
                message = message,
                attachmentStorage = attachmentStorage,
                replaceAutoAttachments = false,
            )
        }
        // 事务写入：中途失败不会留下半截会话。
        database.withTransaction {
            database.conversationDao().upsert(conversation)
            storedMessages.forEach { database.messageDao().upsert(it) }
        }

        ImportResult(conversationId, title, storedMessages.size)
    }
}
