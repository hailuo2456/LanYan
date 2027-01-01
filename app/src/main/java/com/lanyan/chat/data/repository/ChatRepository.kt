package com.lanyan.chat.data.repository

import com.lanyan.chat.data.local.ConversationDao
import com.lanyan.chat.data.local.ConversationEntity
import com.lanyan.chat.data.local.AttachmentStorage
import com.lanyan.chat.data.local.LongMessageText
import com.lanyan.chat.data.local.MessageDao
import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.local.MessageTextPacker
import com.lanyan.chat.data.model.DeliveryStatus
import com.lanyan.chat.data.model.MessageRole
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ChatRepository(
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    /**
     * 用于把超长的助手回复/用户消息转成附件文件。
     * 测试里可以不传：此时退化为截断，仍保证单行不超过 CursorWindow 上限。
     */
    private val attachmentStorage: AttachmentStorage? = null,
) {
    val conversations: Flow<List<ConversationEntity>> = conversationDao.observeAll()

    /**
     * 界面消息窗口：只订阅最近 [limit] 条，避免长会话一次性把几千行读进内存。
     * DAO 按时间倒序返回，这里反转成时间正序再交给界面。
     */
    fun messages(conversationId: String, limit: Int = DEFAULT_WINDOW): Flow<List<MessageEntity>> =
        messageDao.observeRecentForConversation(conversationId, limit.coerceAtLeast(1))
            .map { it.asReversed() }

    fun messageCount(conversationId: String): Flow<Int> = messageDao.observeCountForConversation(conversationId)

    suspend fun countMessages(conversationId: String): Int = messageDao.countForConversation(conversationId)

    /** 最近 [limit] 条（时间正序），用于组装上下文与首屏。 */
    suspend fun recentMessages(conversationId: String, limit: Int): List<MessageEntity> =
        messageDao.getRecentForConversation(conversationId, limit.coerceAtLeast(1)).asReversed()

    /**
     * 组装给模型的原文窗口：起点固定在摘要边界，之后只增不减。
     *
     * ### 为什么不能用滑动窗口
     *
     * DeepSeek 的硬盘缓存按「前缀完全一致」命中：请求的前缀必须和上一次逐字相同。
     * 滑动窗口（每轮丢掉最前面几条历史）会让请求前缀整体错位，
     * 缓存几乎全部落空 —— 命中价约为未命中价的 1/50，差得不是一点。
     * DeepSeek 官方文档也把「客户端裁剪上下文时删掉最前面的历史」列为缓存未命中的首要原因。
     *
     * ### 窗口是怎么锚定的
     *
     * [coveredCount] 是摘要/大纲已覆盖的消息条数（会话级字段，与本查询同一口径）。
     * 带上「摘要边界之后的全部原文」再往前留 [buffer] 条缓冲，窗口起点就固定在
     * `coveredCount - buffer`：摘要不刷新，起点就不动，请求前缀因此稳定。
     *
     * @param buffer 摘要之外额外保留的原文条数（同时也是没有摘要时的窗口下限）
     */
    suspend fun contextWindow(
        conversationId: String,
        coveredCount: Int,
        buffer: Int,
    ): List<MessageEntity> {
        val total = messageDao.countContextualForConversation(conversationId)
        val covered = coveredCount.coerceIn(0, total)
        val limit = (total - covered + buffer.coerceAtLeast(0)).coerceIn(1, MAX_CONTEXT_WINDOW)
        return messageDao.getRecentContextualForConversation(conversationId, limit).asReversed()
    }

    /** 关键集分页：取 (createdAt, id) 之前的 [limit] 条（时间正序）。 */
    suspend fun messagesBefore(
        conversationId: String,
        createdAt: Long,
        messageId: String,
        limit: Int,
    ): List<MessageEntity> =
        messageDao.getBefore(conversationId, createdAt, messageId, limit.coerceAtLeast(1)).asReversed()

    /**
     * 全量读取（后台任务用）。
     *
     * 不再用一条 `SELECT *` 读整段对话：那会让结果集超出 CursorWindow，
     * Android 分多次填充窗口时若数据库被并发修改就会崩溃。这里按页读取，
     * 每页都是一次小查询并立刻物化成列表，窗口不会跨页存活。
     */
    suspend fun currentMessages(conversationId: String): List<MessageEntity> =
        loadAllMessages(conversationId)

    private suspend fun loadAllMessages(conversationId: String): List<MessageEntity> {
        val all = ArrayList<MessageEntity>()
        var cursor: MessageEntity? = null
        while (true) {
            val page = if (cursor == null) {
                messageDao.getRecentForConversation(conversationId, PAGE_SIZE)
            } else {
                messageDao.getBefore(conversationId, cursor.createdAt, cursor.id, PAGE_SIZE)
            }
            if (page.isEmpty()) break
            all.addAll(page)
            cursor = page.last()
            if (page.size < PAGE_SIZE) break
        }
        all.reverse()
        return all
    }

    suspend fun getConversation(id: String): ConversationEntity? = conversationDao.get(id)

    suspend fun createConversation(
        firstMessage: String,
        modelProfileId: String? = null,
        reasoningEffort: String? = null,
    ): ConversationEntity {
        val conversation = ConversationEntity(
            title = firstMessage.lineSequence().first().take(32),
            modelProfileId = modelProfileId,
            reasoningEffort = reasoningEffort,
        )
        conversationDao.upsert(conversation)
        return conversation
    }

    suspend fun createGroupConversation(
        members: List<ConversationEntity>,
        modelProfileId: String?,
    ): ConversationEntity {
        val conversation = ConversationEntity(
            title = "群组 · ${members.size} 位成员",
            isGroup = true,
            memberIds = members.joinToString(",") { it.id },
            modelProfileId = modelProfileId,
        )
        conversationDao.upsert(conversation)
        return conversation
    }

    suspend fun setConversationModel(id: String, profileId: String?) =
        conversationDao.setModelProfile(id, profileId)

    /** 改这条对话的思考强度；null 表示沿用模型配置的默认。 */
    suspend fun setConversationReasoningEffort(id: String, effort: String?) =
        conversationDao.setReasoningEffort(id, effort)


    /** 给还没绑定模型的旧会话补绑定；只补 null 的，已有绑定的会话不动。 */
    suspend fun bindUnboundConversations(profileId: String) =
        conversationDao.bindUnboundModel(profileId)

    suspend fun saveMessage(message: MessageEntity) = messageDao.upsert(message.clamped())

    suspend fun updateMessage(message: MessageEntity) = messageDao.update(message.clamped())

    /**
     * 所有消息写入的统一防线上限。
     *
     * 不只是用户消息：模型一次长回复同样可能几十万字符，之前只截了思考过程、
     * 正文原样入库，CursorWindow 崩溃会原样回归。这里对正文也做上限：
     * 有附件存储时转成附件文件（内容不丢），没有时退化为截断 + 提示。
     */
    private suspend fun MessageEntity.clamped(): MessageEntity {
        var result = this
        if (result.content.length > LongMessageText.MAX_INLINE_CHARS) {
            val storage = attachmentStorage
            result = if (storage != null) {
                val (content, paths) = MessageTextPacker.pack(
                    rawText = result.content,
                    existingAttachmentPaths = result.attachmentPaths,
                    attachmentStorage = storage,
                    replaceAutoAttachments = false,
                )
                result.copy(content = content, attachmentPaths = paths)
            } else {
                result.copy(
                    content = result.content.take(LongMessageText.MAX_INLINE_CHARS) + LongMessageText.NOTE_SAVED,
                )
            }
        }
        if (result.reasoning.length > LongMessageText.MAX_REASONING_CHARS) {
            result = result.copy(reasoning = LongMessageText.clampReasoning(result.reasoning))
        }
        return result
    }

    suspend fun deleteMessage(message: MessageEntity) = messageDao.delete(message)

    suspend fun deleteMessagesAfter(conversationId: String, createdAt: Long, id: String) =
        messageDao.deleteAfter(conversationId, createdAt, id)

    suspend fun deleteMessageOverflow(messageId: String) = messageDao.deleteOverflow(messageId)

    suspend fun deleteMessageOverflowAfter(conversationId: String, createdAt: Long, id: String) =
        messageDao.deleteOverflowAfter(conversationId, createdAt, id)

    suspend fun deleteMessageOverflowForConversation(conversationId: String) =
        messageDao.deleteOverflowForConversation(conversationId)

    suspend fun touchConversation(id: String) {
        conversationDao.get(id)?.let { conversationDao.update(it.copy(updatedAt = System.currentTimeMillis())) }
    }

    suspend fun renameConversation(id: String, title: String) =
        conversationDao.rename(id, title.trim().take(LongMessageText.MAX_TITLE_CHARS))

    suspend fun setConversationAiAvatar(id: String, path: String?) = conversationDao.setAiAvatar(id, path)

    suspend fun setConversationUserAvatar(id: String, path: String?) = conversationDao.setUserAvatar(id, path)

    suspend fun setConversationPrompt(id: String, prompt: String?) =
        conversationDao.setPrompt(
            id,
            prompt?.take(LongMessageText.MAX_SYSTEM_PROMPT_CHARS)?.takeIf { it.isNotBlank() },
        )

    suspend fun countMessages(): Int = messageDao.countAll()

    suspend fun recentChatDigest(limit: Int = 8, maxChars: Int = 60): String {
        val seen = LinkedHashMap<String, String>()
        messageDao.getRecentUserMessages(limit).forEach { message ->
            if (message.content.isBlank()) return@forEach
            seen.putIfAbsent(message.conversationId, message.content.trim().lineSequence().first().take(maxChars))
        }
        return seen.values.reversed().joinToString("\n")
    }

    suspend fun firstMessages(conversationId: String, limit: Int = 8): List<MessageEntity> =
        messageDao.getFirstForConversation(conversationId, limit)

    suspend fun deleteConversation(conversation: ConversationEntity) = conversationDao.delete(conversation)

    suspend fun updateSummary(id: String, summary: String, messageCount: Int) {
        conversationDao.get(id)?.let {
            conversationDao.update(
                it.copy(
                    summary = LongMessageText.clampSummary(summary),
                    summarizedMessageCount = messageCount,
                ),
            )
        }
    }

    /** 写入会话大纲、原文转录与注入系统提示词的上下文提示词。 */
    suspend fun updateOutline(
        id: String,
        outline: String,
        transcript: String,
        outlinePrompt: String,
        messageCount: Int,
    ) {
        conversationDao.get(id)?.let {
            conversationDao.update(
                it.copy(
                    summary = LongMessageText.clampSummary(outline),
                    transcript = transcript.take(LongMessageText.MAX_TRANSCRIPT_DB_CHARS),
                    outlinePrompt = outlinePrompt.take(LongMessageText.MAX_OUTLINE_PROMPT_CHARS),
                    // 自动重新生成会覆盖用户手改的历史提示词，标记一并清掉。
                    outlinePromptCustom = false,
                    summarizedMessageCount = messageCount,
                ),
            )
        }
    }

    suspend fun clearSummary(id: String) = conversationDao.clearSummary(id)

    /** 只更新注入提示词，不改大纲、转录与计数。写入的是自动生成的内容，会清掉「用户改过」的标记。 */
    suspend fun setOutlinePrompt(id: String, prompt: String) {
        conversationDao.get(id)?.let {
            conversationDao.update(
                it.copy(
                    outlinePrompt = prompt.take(LongMessageText.MAX_OUTLINE_PROMPT_CHARS),
                    outlinePromptCustom = false,
                ),
            )
        }
    }

    /**
     * 用户手动修改注入的历史提示词。
     *
     * 留空表示放弃手改、恢复自动生成（注入文本重新由 summary 拼出来）。
     */
    suspend fun setCustomOutlinePrompt(id: String, prompt: String) {
        conversationDao.get(id)?.let {
            val trimmed = prompt.trim()
            conversationDao.update(
                it.copy(
                    outlinePrompt = trimmed.take(LongMessageText.MAX_OUTLINE_PROMPT_CHARS),
                    outlinePromptCustom = trimmed.isNotEmpty(),
                ),
            )
        }
    }

    /**
     * 标记摘要/大纲需要重建：保留内容，只把已折叠条数归零，
     * 让 MemoryEngine 仍然带上最近消息，避免旧计数把新消息跳过。
     */
    suspend fun markSummaryStale(id: String) {
        conversationDao.get(id)?.let {
            conversationDao.update(it.copy(summarizedMessageCount = 0))
        }
    }

    suspend fun conversationIdsWithOutline(): List<String> = conversationDao.idsWithOutlinedContent()

    suspend fun clearStoredTranscript(id: String) = conversationDao.clearStoredTranscript(id)

    companion object {
        /** 界面首屏窗口大小；更早的消息由用户点击「加载更早」按页追加。 */
        const val DEFAULT_WINDOW = 60

        /**
         * 送给模型的原文窗口上限。
         *
         * 正常情况下窗口只有十几条（摘要之后的原文 + 缓冲）；
         * 只有摘要还没生成、对话又特别长时才会顶到这个上限。
         */
        const val MAX_CONTEXT_WINDOW = 64

        /** 后台全量读取的分页大小。 */
        const val PAGE_SIZE = 80

        fun userMessage(
            conversationId: String,
            content: String,
            imagePaths: List<String> = emptyList(),
            attachmentPaths: List<String> = emptyList(),
        ) = MessageEntity(
            conversationId = conversationId,
            role = MessageRole.USER,
            content = content,
            imagePaths = imagePaths.joinToString("\n"),
            attachmentPaths = attachmentPaths.joinToString("\n"),
        )

        fun pendingAssistant(conversationId: String) = MessageEntity(
            conversationId = conversationId,
            role = MessageRole.ASSISTANT,
            content = "",
            status = DeliveryStatus.STREAMING,
        )
    }
}
