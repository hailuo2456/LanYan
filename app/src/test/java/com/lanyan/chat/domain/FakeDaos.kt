package com.lanyan.chat.domain

import com.lanyan.chat.data.local.ConversationDao
import com.lanyan.chat.data.local.ConversationEntity
import com.lanyan.chat.data.local.MemoryDao
import com.lanyan.chat.data.local.MemoryEntity
import com.lanyan.chat.data.local.MessageDao
import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.local.OutlineTranscriptStore
import com.lanyan.chat.data.model.ApiSettings
import com.lanyan.chat.data.model.DeliveryStatus
import com.lanyan.chat.data.model.MessageRole
import com.lanyan.chat.data.model.PromptMessage
import com.lanyan.chat.data.remote.ModelGateway
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 测试用的内存版 DAO / 网关。
 *
 * 仓库层（ChatRepository / MemoryRepository）虽然是具体类，但只依赖 DAO 接口，
 * 因此直接注入这些假实现就能覆盖真实逻辑，不需要给生产代码加接口。
 */

class FakeConversationDao : ConversationDao {
    val rows = mutableListOf<ConversationEntity>()

    override fun observeAll(): Flow<List<ConversationEntity>> =
        MutableStateFlow(rows.sortedByDescending { it.updatedAt })

    override suspend fun get(id: String): ConversationEntity? = rows.firstOrNull { it.id == id }

    override suspend fun upsert(conversation: ConversationEntity) {
        rows.removeAll { it.id == conversation.id }
        rows += conversation
    }

    override suspend fun update(conversation: ConversationEntity) = upsert(conversation)

    override suspend fun delete(conversation: ConversationEntity) {
        rows.removeAll { it.id == conversation.id }
    }

    override suspend fun rename(id: String, title: String) = edit(id) { it.copy(title = title, autoTitled = true) }

    override suspend fun clearSummary(id: String) =
        edit(id) { it.copy(summary = "", summarizedMessageCount = 0, transcript = "", outlinePrompt = "") }

    override suspend fun idsWithOutlinedContent(): List<String> = rows
        .filter { it.summary.isNotBlank() || it.transcript.isNotBlank() }
        .map { it.id }

    override suspend fun clearStoredTranscript(id: String) = edit(id) { it.copy(transcript = "") }

    override suspend fun setAiAvatar(id: String, path: String?) = edit(id) { it.copy(aiAvatarPath = path) }

    override suspend fun setUserAvatar(id: String, path: String?) = edit(id) { it.copy(userAvatarPath = path) }

    override suspend fun setPrompt(id: String, prompt: String?) = edit(id) { it.copy(systemPrompt = prompt) }

    override suspend fun setModelProfile(id: String, profileId: String?) =
        edit(id) { it.copy(modelProfileId = profileId) }

    override suspend fun setReasoningEffort(id: String, effort: String?) =
        edit(id) { it.copy(reasoningEffort = effort) }

    override suspend fun bindUnboundModel(profileId: String) {
        rows.indices.forEach { index ->
            if (rows[index].modelProfileId == null) {
                rows[index] = rows[index].copy(modelProfileId = profileId)
            }
        }
    }

    private fun edit(id: String, transform: (ConversationEntity) -> ConversationEntity) {
        val index = rows.indexOfFirst { it.id == id }
        if (index >= 0) rows[index] = transform(rows[index])
    }
}

class FakeMessageDao : MessageDao {
    val rows = mutableListOf<MessageEntity>()
    val overflowRows = mutableMapOf<String, String>()

    override suspend fun getForConversation(conversationId: String): List<MessageEntity> =
        ordered(conversationId)

    override fun observeRecentForConversation(conversationId: String, limit: Int): Flow<List<MessageEntity>> =
        MutableStateFlow(ordered(conversationId).takeLast(limit).asReversed())

    override suspend fun getRecentForConversation(conversationId: String, limit: Int): List<MessageEntity> =
        ordered(conversationId).takeLast(limit).asReversed()

    override suspend fun getBefore(
        conversationId: String,
        createdAt: Long,
        id: String,
        limit: Int,
    ): List<MessageEntity> = ordered(conversationId)
        .filter { it.createdAt < createdAt || (it.createdAt == createdAt && it.id < id) }
        .takeLast(limit)
        .asReversed()

    override suspend fun countForConversation(conversationId: String): Int =
        rows.count { it.conversationId == conversationId }

    override suspend fun countContextualForConversation(conversationId: String): Int =
        contextual(conversationId).size

    override suspend fun getRecentContextualForConversation(
        conversationId: String,
        limit: Int,
    ): List<MessageEntity> = contextual(conversationId).takeLast(limit).asReversed()

    /** 与 SQL 口径保持一致：排除失败的消息与空消息。 */
    private fun contextual(conversationId: String): List<MessageEntity> =
        ordered(conversationId).filter {
            it.status != DeliveryStatus.ERROR &&
                (it.content.isNotBlank() || it.imagePaths.isNotBlank() || it.attachmentPaths.isNotBlank())
        }

    override fun observeCountForConversation(conversationId: String): Flow<Int> =
        MutableStateFlow(rows.count { it.conversationId == conversationId })

    override suspend fun get(id: String): MessageEntity? = rows.firstOrNull { it.id == id }

    override suspend fun upsert(message: MessageEntity) {
        rows.removeAll { it.id == message.id }
        rows += message
    }

    override suspend fun update(message: MessageEntity) = upsert(message)

    override suspend fun delete(message: MessageEntity) {
        rows.removeAll { it.id == message.id }
    }

    override suspend fun deleteAfter(conversationId: String, createdAt: Long, id: String) {
        rows.removeAll {
            it.conversationId == conversationId &&
                (it.createdAt > createdAt || (it.createdAt == createdAt && it.id > id))
        }
    }

    override suspend fun overflowMessageIds(): List<String> = overflowRows.keys.toList()

    override suspend fun overflowLength(id: String): Int? = overflowRows[id]?.length

    override suspend fun overflowSlice(id: String, start: Int, count: Int): String? {
        val text = overflowRows[id] ?: return null
        val from = (start - 1).coerceAtLeast(0).coerceAtMost(text.length)
        val to = (from + count).coerceAtMost(text.length)
        return text.substring(from, to)
    }

    override suspend fun contentOf(id: String): String? = rows.firstOrNull { it.id == id }?.content

    override suspend fun attachmentPathsOf(id: String): String? =
        rows.firstOrNull { it.id == id }?.attachmentPaths

    override suspend fun replaceMessageTextIfUnchanged(
        id: String,
        expectedContent: String,
        content: String,
        attachmentPaths: String,
    ): Int {
        val index = rows.indexOfFirst { it.id == id && it.content == expectedContent }
        if (index < 0) return 0
        rows[index] = rows[index].copy(content = content, attachmentPaths = attachmentPaths)
        return 1
    }

    override suspend fun deleteOverflow(id: String) {
        overflowRows.remove(id)
    }

    override suspend fun deleteOverflowForConversation(conversationId: String) {
        val ids = rows.filter { it.conversationId == conversationId }.map { it.id }.toSet()
        overflowRows.keys.removeAll { it in ids }
    }

    override suspend fun deleteOverflowAfter(conversationId: String, createdAt: Long, id: String) {
        val ids = rows
            .filter {
                it.conversationId == conversationId &&
                    (it.createdAt > createdAt || (it.createdAt == createdAt && it.id > id))
            }
            .map { it.id }
            .toSet()
        overflowRows.keys.removeAll { it in ids }
    }

    override suspend fun deleteForConversation(conversationId: String) {
        rows.removeAll { it.conversationId == conversationId }
    }

    override suspend fun countAll(): Int = rows.size

    override suspend fun getRecentUserMessages(limit: Int): List<MessageEntity> = rows
        .filter { it.role == MessageRole.USER }
        .sortedWith(compareByDescending<MessageEntity> { it.createdAt }.thenByDescending { it.id })
        .take(limit)

    override suspend fun getFirstForConversation(conversationId: String, limit: Int): List<MessageEntity> =
        ordered(conversationId).take(limit)

    private fun ordered(conversationId: String): List<MessageEntity> = rows
        .filter { it.conversationId == conversationId }
        .sortedWith(compareBy<MessageEntity> { it.createdAt }.thenBy { it.id })
}

class FakeMemoryDao : MemoryDao {
    val rows = mutableListOf<MemoryEntity>()

    override fun observeAll(): Flow<List<MemoryEntity>> =
        MutableStateFlow(rows.sortedByDescending { it.updatedAt })

    override suspend fun getEnabled(): List<MemoryEntity> =
        rows.filter { it.enabled }.sortedByDescending { it.updatedAt }

    override suspend fun getAll(): List<MemoryEntity> = rows.sortedByDescending { it.updatedAt }

    override suspend fun get(id: String): MemoryEntity? = rows.firstOrNull { it.id == id }

    override suspend fun upsert(memory: MemoryEntity) {
        rows.removeAll { it.id == memory.id }
        rows += memory
    }

    override suspend fun update(memory: MemoryEntity) = upsert(memory)

    override suspend fun delete(memory: MemoryEntity) {
        rows.removeAll { it.id == memory.id }
    }

    override suspend fun clear() = rows.clear()

    override suspend fun deleteByIds(ids: List<String>) {
        rows.removeAll { it.id in ids }
    }
}

/** 记录调用次数与入参，方便断言「不该被调用」这类契约。 */
class FakeModelGateway(private var reply: String = "模拟摘要") : ModelGateway {
    val calls = mutableListOf<List<PromptMessage>>()

    /** 设置后 streamChat 会先回调这段思考内容。 */
    var reasoning: String? = null

    /** 设置后 streamChat 会回调「被截断」通知。 */
    var truncated: Boolean = false

    /** 前 N 次 streamChat 抛出连接中断，用于测试后台任务的自动重试。 */
    var streamFailuresRemaining: Int = 0

    /** 只要请求内容包含该字符串就持续抛连接中断，用于模拟某一个分块失败。 */
    var failWhenMessageContains: String? = null

    /** 指定编号的分块（"第 x/y 段对话"）持续失败，其余分块正常。 */
    var failChunkNumbers: Set<Int> = emptySet()

    /** 前 N 次 streamChat 返回空正文（模拟思考内容把输出额度用完）。 */
    var blankResponsesRemaining: Int = 0

    /** 模拟模型一直不返回（连接挂着不吐字），用于测试超时降级。 */
    var hangForever: Boolean = false

    /** 记录每次 streamChat 请求的 maxTokens，用于验证空正文时自动加倍。 */
    val requestMaxTokens = mutableListOf<Int>()

    var nextReply: String
        get() = reply
        set(value) {
            reply = value
        }

    override suspend fun streamChat(
        settings: ApiSettings,
        messages: List<PromptMessage>,
        onDelta: (String) -> Unit,
        onReasoning: (String) -> Unit,
        onTruncatedNotice: () -> Unit,
        onUsage: (com.lanyan.chat.data.model.TokenUsage) -> Unit,
    ): String {
        calls += messages
        requestMaxTokens += settings.maxTokens
        val failMarker = failWhenMessageContains
        if (failMarker != null && messages.any { it.content.contains(failMarker) }) {
            throw java.io.IOException("Software caused connection abort")
        }
        if (failChunkNumbers.isNotEmpty()) {
            val chunkPrompt = messages.firstOrNull { it.role == MessageRole.USER }?.content.orEmpty()
            val chunkNumber = Regex("第 (\\d+)/\\d+ 段对话").find(chunkPrompt)?.groupValues?.get(1)?.toIntOrNull()
            if (chunkNumber != null && chunkNumber in failChunkNumbers) {
                throw java.io.IOException("Software caused connection abort")
            }
        }
        if (streamFailuresRemaining > 0) {
            streamFailuresRemaining--
            throw java.io.IOException("Software caused connection abort")
        }
        if (blankResponsesRemaining > 0) {
            blankResponsesRemaining--
            return ""
        }
        if (hangForever) {
            // 服务端一直不吐字：真实场景下这类请求会一直挂着，必须靠超时兜底。
            kotlinx.coroutines.delay(Long.MAX_VALUE)
        }
        reasoning?.let { onReasoning(it) }
        if (truncated) onTruncatedNotice()
        onDelta(reply)
        return reply
    }

    override suspend fun complete(
        settings: ApiSettings,
        messages: List<PromptMessage>,
        maxTokens: Int,
    ): String {
        calls += messages
        return reply
    }
}

/** 内存版转录存储，替代文件 IO。 */
class FakeOutlineTranscriptStore : OutlineTranscriptStore {
    private val files = mutableMapOf<String, String>()

    var failWrites: Boolean = false

    override fun write(conversationId: String, text: String) {
        if (failWrites) throw java.io.IOException("模拟磁盘写入失败")
        files[conversationId] = text
    }

    override fun read(conversationId: String): String? = files[conversationId]

    override fun delete(conversationId: String) {
        files.remove(conversationId)
    }

    override fun exists(conversationId: String): Boolean = files.containsKey(conversationId)
}
