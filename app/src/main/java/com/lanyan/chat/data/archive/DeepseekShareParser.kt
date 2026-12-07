package com.lanyan.chat.data.archive

import com.lanyan.chat.data.model.MessageRole
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * DeepSeek 分享链接解析。
 *
 * 接口：`GET https://chat.deepseek.com/api/v0/share/content?share_id=<id>`
 * 无需登录（接口路径来自前端 main.js 的 fetchShareContent）。
 * 返回结构：
 *
 * ```json
 * { "code": 0,
 *   "data": { "biz_code": 0,
 *             "biz_data": { "title": "...", "model_type": "default",
 *                           "messages": [ { "message_id": 1, "parent_id": "",
 *                                           "role": "USER",
 *                                           "fragments": [ { "type": "REQUEST", "content": "..." } ] } ] } } }
 * }
 * ```
 *
 * 纯函数，便于单测；网络请求在 [DeepseekShareClient]。
 */
object DeepseekShareParser {

    private val json = Json { ignoreUnknownKeys = true }

    /** 分享 ID 允许的字符集。用于校验输入，避免把整段 URL 当 id 发出去。 */
    private val SHARE_ID = Regex("^[A-Za-z0-9_-]{4,64}$")

    /**
     * 从用户输入里取出 share_id。
     *
     * 支持粘贴完整链接，也支持只填 id：
     * - `https://chat.deepseek.com/share/9dxt69z4x4rxtdwari`
     * - `9dxt69z4x4rxtdwari`
     *
     * 返回 null 表示认不出。
     */
    fun extractShareId(input: String): String? {
        val raw = input.trim()
        if (raw.isEmpty()) return null
        if (SHARE_ID.matches(raw)) return raw

        // 去掉协议与域名后按路径分段
        val withoutScheme = raw.substringAfter("://", raw)
        val path = withoutScheme.substringAfter('/', "")
        val segments = path.split('/', '?', '#').filter { it.isNotBlank() }
        if (segments.isEmpty()) return null
        val shareIndex = segments.indexOfFirst { it.equals("share", ignoreCase = true) }
        val candidate = if (shareIndex >= 0 && shareIndex + 1 < segments.size) {
            segments[shareIndex + 1]
        } else {
            segments.last()
        }
        return candidate.takeIf { SHARE_ID.matches(it) }
    }

    /** 解析接口返回的原始 JSON 文本，失败时抛出带中文说明的异常。 */
    fun parse(jsonText: String): DeepseekSharedChat {
        val root = runCatching { json.parseToJsonElement(jsonText) }.getOrNull()
            ?: throw IllegalArgumentException("返回内容不是有效的 JSON")
        val obj = root as? JsonObject
            ?: throw IllegalArgumentException("返回内容格式异常")

        val code = obj.string("code")?.toIntOrNull()
        if (code != null && code != 0) {
            val msg = obj.string("msg").orEmpty()
            throw IllegalArgumentException(msg.ifBlank { "请求失败（code=$code）" })
        }

        val data = obj["data"] as? JsonObject
            ?: throw IllegalArgumentException("返回内容缺少 data 字段")
        val bizCode = data.string("biz_code")?.toIntOrNull() ?: 0
        if (bizCode != 0) {
            val bizMsg = data.string("biz_msg").orEmpty()
            throw IllegalArgumentException(
                when {
                    bizMsg.contains("does not exist", ignoreCase = true) -> "分享链接不存在或已失效"
                    bizMsg.isNotBlank() -> bizMsg
                    else -> "无法读取该分享（biz_code=$bizCode）"
                },
            )
        }

        val bizData = data["biz_data"] as? JsonObject
            ?: throw IllegalArgumentException("分享内容为空，可能已被删除")

        val rawTitle = bizData.string("title").orEmpty().trim()
        val title = rawTitle.takeIf {
            it.isNotBlank() && !it.equals("Shared Conversation", ignoreCase = true)
        }
        val messages = parseMessages(bizData["messages"])
        if (messages.isEmpty()) throw IllegalArgumentException("这个分享里没有可导入的消息")

        return DeepseekSharedChat(title = title, messages = messages)
    }

    /** 分享里的消息是树形（parent_id 串联，可能有重新生成的分支）。 */
    private fun parseMessages(element: JsonElement?): List<DeepseekSharedMessage> {
        val array = element as? JsonArray ?: return emptyList()
        val nodes = array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val role = obj.string("role").orEmpty().uppercase()
            val text = joinFragments(obj["fragments"])
            val files = parseFiles(obj["fragments"])
            // 纯 FILE 消息（只发图片没写字）也要保留，否则图片会整条丢失
            if (text.isBlank() && files.isEmpty()) return@mapNotNull null
            SharedNode(
                messageId = obj.string("message_id").orEmpty(),
                parentId = obj.string("parent_id").orEmpty(),
                role = role,
                text = text,
                insertedAt = obj.string("inserted_at")?.toDoubleOrNull(),
                files = files,
            )
        }
        if (nodes.isEmpty()) return emptyList()
        return pickMainChain(nodes).mapNotNull { node ->
            when (node.role) {
                "USER" -> DeepseekSharedMessage(MessageRole.USER, node.text, node.insertedAt, node.files)
                "ASSISTANT" -> DeepseekSharedMessage(MessageRole.ASSISTANT, node.text, node.insertedAt, node.files)
                // SYSTEM / TOOL 不导入：分享者的系统提示词不该带进别人的应用
                else -> null
            }
        }
    }

    /**
     * 挑选主链。
     *
     * 线上数据的 messages 数组本身已按时间顺序排列（message_id 递增），
     * parent_id 指向父消息，构成一条链。只有在用户点过「重新生成」时，
     * 同一 parent 才会有多个子节点，此时需要挑一条。
     *
     * 策略：
     * 1. 数组顺序没有分支（每个 parent 至多一个子节点）→ 直接按数组顺序，最稳
     * 2. 存在分支 → 从最后一条沿 parent_id 回溯，得到实际生效的链路
     * 3. 回溯失败（父节点缺失）→ 退回数组顺序
     */
    private fun pickMainChain(nodes: List<SharedNode>): List<SharedNode> {
        if (nodes.size <= 1) return nodes

        // 统计每个 parent 下的子节点数量
        val childrenOf = nodes.filter { it.parentId.isNotBlank() }.groupBy { it.parentId }
        val hasBranch = childrenOf.values.any { it.size > 1 }
        if (!hasBranch) return nodes

        // 有分支：从最后一条回溯到根
        val byId = nodes.associateBy { it.messageId }
        var cursor: SharedNode? = nodes.lastOrNull()
        val chain = mutableListOf<SharedNode>()
        val guard = mutableSetOf<String>()
        while (cursor != null && guard.add(cursor.messageId)) {
            chain += cursor
            val parentId = cursor.parentId
            cursor = if (parentId.isBlank()) null else byId[parentId]
        }
        // 回溯没有走到根（父节点缺失）说明数据不完整，按数组顺序更安全
        if (chain.last().parentId.isNotBlank()) return nodes
        return chain.reversed()
    }

    /** 拼接 fragments 里的文本。THINKING / REASONING 片段（推理过程）不导入。 */
    private fun joinFragments(element: JsonElement?): String {
        val array = element as? JsonArray ?: return ""
        val parts = array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val type = obj.string("type").orEmpty().uppercase()
            if (type == "THINKING" || type == "REASONING") return@mapNotNull null
            when (val content = obj["content"]) {
                is JsonPrimitive -> content.contentOrNull
                is JsonArray -> content.mapNotNull { piece ->
                    (piece as? JsonObject)?.let { it["text"] ?: it["content"] }?.asString()
                }.joinToString("")
                else -> null
            }
        }
        return parts.joinToString("\n").trim()
    }

    /**
     * 提取 FILE 片段里的文件（图片 / 附件）。
     *
     * 结构：`{ "type": "FILE", "files": [ { file_name, signed_path, is_image, ... } ] }`
     *
     * `signed_path` 形如 `/file?file_id=xxx&state=xxx`，下载时还需要：
     * - 基地址 `https://files.deepseeksvc.com` + `/api` 前缀
     * - 追加 `ty` 参数，合法值为 `p` / `t` / `r`（`p` 是原文件）
     * 缺 `ty` 会返回 400（"missing field ty"），这是实测踩出来的。
     */
    private fun parseFiles(element: JsonElement?): List<DeepseekSharedFile> {
        val array = element as? JsonArray ?: return emptyList()
        return array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            if (obj.string("type").orEmpty().uppercase() != "FILE") return@mapNotNull null
            val files = obj["files"] as? JsonArray ?: return@mapNotNull null
            files.mapNotNull { entry ->
                val file = entry as? JsonObject ?: return@mapNotNull null
                val signedPath = file.string("signed_path").orEmpty()
                if (signedPath.isBlank()) return@mapNotNull null
                DeepseekSharedFile(
                    fileName = file.string("file_name").orEmpty().ifBlank { "file" },
                    signedPath = signedPath,
                    isImage = file.string("is_image")?.toBooleanStrictOrNull() == true,
                    sizeBytes = file.string("file_size")?.toLongOrNull() ?: 0L,
                )
            }
        }.flatten()
    }

    private fun JsonElement.asString(): String? = (this as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private data class SharedNode(
        val messageId: String,
        val parentId: String,
        val role: String,
        val text: String,
        val insertedAt: Double?,
        val files: List<DeepseekSharedFile> = emptyList(),
    )
}

data class DeepseekSharedChat(
    val title: String?,
    val messages: List<DeepseekSharedMessage>,
)

data class DeepseekSharedMessage(
    val role: MessageRole,
    val text: String,
    /** 分享数据里的秒级时间戳（带小数），可能为 null。 */
    val insertedAt: Double?,
    /** 这条消息附带的图片/文件。纯图片消息的 text 可能为空。 */
    val files: List<DeepseekSharedFile> = emptyList(),
) {
    /** 换算成本地毫秒；缺失时返回 0，由调用方兜底排序。 */
    val createdAtMillis: Long
        get() = insertedAt?.let { (it * 1000).toLong() } ?: 0L
}

/** 分享里的一个文件（多为图片）。 */
data class DeepseekSharedFile(
    val fileName: String,
    /** 形如 `/file?file_id=xxx&state=xxx`，需拼基地址并补 `ty` 参数。 */
    val signedPath: String,
    val isImage: Boolean,
    val sizeBytes: Long,
)
