package com.lanyan.chat.domain

import com.lanyan.chat.data.local.MemoryEntity
import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.model.ApiSettings
import com.lanyan.chat.data.model.DeliveryStatus
import com.lanyan.chat.data.model.MemoryCategory
import com.lanyan.chat.data.model.MessageRole
import com.lanyan.chat.data.model.PromptMessage
import com.lanyan.chat.data.remote.ModelGateway
import com.lanyan.chat.data.repository.ChatRepository
import com.lanyan.chat.data.repository.MemoryRepository

class MemoryConsolidator(
    private val memoryRepository: MemoryRepository,
    private val chatRepository: ChatRepository,
    private val modelGateway: ModelGateway,
) {
    suspend fun learnFromTurn(userText: String, conversationId: String): Int {
        val candidates = extract(userText, conversationId)
        if (candidates.isEmpty()) return 0
        // 只取一次全表：候选记忆逐条去重时不必反复查询（原来是 N+1 次全表扫描）。
        val existing = memoryRepository.allMemories().toMutableList()
        var changes = 0
        candidates.forEach { candidate ->
            val duplicate = existing.firstOrNull { memory ->
                memory.category == candidate.category &&
                    (memory.content.equals(candidate.content, ignoreCase = true) ||
                        MemoryRetriever.similarity(memory.content, candidate.content) >= 0.72)
            }
            if (duplicate == null) {
                memoryRepository.save(candidate)
                existing += candidate
                changes++
            } else if (duplicate.content != candidate.content) {
                val merged = duplicate.copy(
                    content = candidate.content,
                    importance = maxOf(duplicate.importance, candidate.importance),
                    updatedAt = System.currentTimeMillis(),
                    sourceConversationId = conversationId,
                    enabled = true,
                )
                memoryRepository.save(merged)
                // 同步内存副本，避免同一次调用里重复合并
                existing[existing.indexOf(duplicate)] = merged
                changes++
            }
        }
        return changes
    }

    suspend fun summarizeIfNeeded(conversationId: String, settings: ApiSettings): Boolean {
        val conversation = chatRepository.getConversation(conversationId)
        // 只统计能进入上下文的消息（与 MemoryEngine 保持同一口径）：
        // 失败的消息虽然保留了半截内容，但不会发给模型，若把它们计入摘要条数，
        // summarizedMessageCount 就会偏大，MemoryEngine 里 drop(index) 会多跳过正常消息。
        val messages = chatRepository.currentMessages(conversationId).countableForContext()
        // 对话轮数超过阈值后由大纲机制接管，不再走普通摘要，避免两套机制互相覆盖
        if (messages.count { it.role == MessageRole.USER } > OUTLINE_ROUND_THRESHOLD) return false
        val existing = messages
            .take(conversation?.summarizedMessageCount ?: 0)
            .count { it.content.isNotBlank() || it.imagePaths.isNotBlank() }
        if (messages.size - existing < SUMMARY_INTERVAL || messages.size <= KEEP_RECENT) return false

        // 带附件/图片的消息不能进摘要：它们的价值在完整正文，压成 350 字摘要等于丢弃，
        // 而摘要完成后这些消息会从上下文消失，模型就再也读不到文件内容。
        // 因此只在「不越过最后一轮附件消息」的范围内折叠。
        val lastPinnedIndex = messages.indexOfLast { it.isPinnedByContent() }
        var end = messages.size - KEEP_RECENT
        if (lastPinnedIndex >= 0 && lastPinnedIndex >= existing) {
            // 留出该消息，避免把它卷进摘要
            end = minOf(end, lastPinnedIndex)
        }
        if (end <= existing) return false

        val toSummarize = messages.take(end).drop(existing)
        if (toSummarize.isEmpty()) return false
        val oldSummary = conversation?.summary.orEmpty()
        val transcript = toSummarize.joinToString("\n") { message ->
            val speaker = if (message.role == MessageRole.USER) "用户" else "助手"
            val text = message.content.ifBlank { "（图片）" }
            "$speaker：$text"
        }.take(MAX_TRANSCRIPT_CHARS)
        val summary = modelGateway.complete(
            settings = settings,
            messages = listOf(
                PromptMessage(
                    MessageRole.SYSTEM,
                    "你负责维护会话摘要。保留用户目标、约束、决定、待办和关键事实，省略客套话。用中文输出不超过 350 字的第三人称摘要，不要使用 Markdown。",
                ),
                PromptMessage(
                    MessageRole.USER,
                    "已有摘要：\n${oldSummary.ifBlank { "无" }}\n\n新增对话：\n$transcript\n\n请生成合并后的最新摘要。",
                ),
            ),
            maxTokens = 500,
        )
        chatRepository.updateSummary(conversationId, summary, end)
        return true
    }

    /**
     * 会话过长时生成「大纲 + 原文转录 + 注入系统提示词的提示词」。
     *
     * 触发条件：用户消息轮数超过 [OUTLINE_ROUND_THRESHOLD]（30 轮）。
     * 之后每新增 [OUTLINE_REFRESH_INTERVAL] 条消息再刷新一次，避免每轮都请求模型。
     * [force] 为 true 时忽略阈值与刷新间隔（用户手动点击「重新生成」）。
     *
     * 生成后：
     * - summary 存大纲
     * - transcript 存完整原文转录
     * - outlinePrompt 存注入系统提示词的上下文（大纲 + 转录节选）
     * - summarizedMessageCount 指向已折叠的消息数，MemoryEngine 据此只保留最近几条原文
     */
    suspend fun generateOutlineIfNeeded(
        conversationId: String,
        settings: ApiSettings,
        force: Boolean = false,
    ): Boolean {
        val conversation = chatRepository.getConversation(conversationId) ?: return false
        val messages = chatRepository.currentMessages(conversationId).countableForContext()
        val rounds = messages.count { it.role == MessageRole.USER }
        if (!force && rounds <= OUTLINE_ROUND_THRESHOLD) return false
        if (!force && conversation.transcript.isNotBlank() &&
            messages.size - conversation.summarizedMessageCount < OUTLINE_REFRESH_INTERVAL
        ) {
            return false
        }

        val transcript = buildTranscript(messages)
        val outline = modelGateway.complete(
            settings = settings,
            messages = listOf(
                PromptMessage(
                    MessageRole.SYSTEM,
                    "你负责把一段很长的对话整理成结构化大纲。要求：\n" +
                        "1. 用中文输出，使用 Markdown 标题和列表；\n" +
                        "2. 按主题分组，保留用户目标、关键约束、已确定的结论、待办事项和重要事实；\n" +
                        "3. 不要编造对话中没有的内容，省略寒暄；\n" +
                        "4. 每条要点尽量简短，方便快速浏览。",
                ),
                PromptMessage(
                    MessageRole.USER,
                    "请为以下对话整理大纲：\n\n${transcript.take(MAX_MODEL_TRANSCRIPT_CHARS)}",
                ),
            ),
            maxTokens = 1200,
        )
        val outlinePrompt = buildOutlinePrompt(outline, transcript)
        chatRepository.updateOutline(
            id = conversationId,
            outline = outline,
            transcript = transcript,
            outlinePrompt = outlinePrompt,
            messageCount = (messages.size - KEEP_RECENT).coerceAtLeast(0),
        )
        return true
    }

    /** 把消息列表拼成可读的原文转录。 */
    internal fun buildTranscript(messages: List<MessageEntity>): String =
        messages.joinToString("\n") { message ->
            val speaker = if (message.role == MessageRole.USER) "用户" else "助手"
            val text = message.content.ifBlank {
                when {
                    message.imagePaths.isNotBlank() -> "（图片）"
                    message.attachmentPaths.isNotBlank() -> "（附件）"
                    else -> ""
                }
            }
            "$speaker：$text"
        }.trim()

    /** 拼装注入系统提示词的上下文：大纲 + 原文转录节选。 */
    internal fun buildOutlinePrompt(outline: String, transcript: String): String = buildString {
        append("【本会话上下文大纲】\n")
        append(outline.trim())
        append("\n\n【原文转录（节选）】\n")
        append(transcript.take(MAX_PROMPT_TRANSCRIPT_CHARS))
        append("\n\n请在回答时参考以上内容：优先依据大纲把握整体，需要细节时参考原文转录。")
    }

    /**
     * 与 [MemoryEngine] 保持同一口径：失败的回复只保留半截内容，不应算作已进入上下文。
     * 图片消息即使没有文字也要计入，因为用户确实发过它们。
     */
    private fun List<MessageEntity>.countableForContext(): List<MessageEntity> =
        filter { it.status != DeliveryStatus.ERROR && (it.content.isNotBlank() || it.imagePaths.isNotBlank() || it.attachmentPaths.isNotBlank()) }

    /** 正文无法被摘要无损压缩的消息：带附件或图片。 */
    private fun MessageEntity.isPinnedByContent(): Boolean =
        attachmentPaths.isNotBlank() || imagePaths.isNotBlank()

    private fun extract(text: String, conversationId: String): List<MemoryEntity> {
        val now = System.currentTimeMillis()
        val results = mutableListOf<MemoryEntity>()
        fun add(category: MemoryCategory, content: String, importance: Int = 3) {
            val cleaned = content.trim().trim('。', '；', ';', '\n').take(180)
            if (cleaned.length >= 2 && results.none { it.content == cleaned }) {
                results += MemoryEntity(
                    category = category,
                    content = cleaned,
                    importance = importance,
                    createdAt = now,
                    updatedAt = now,
                    sourceConversationId = conversationId,
                )
            }
        }

        Regex("(?:^|[。！？!?\n])\\s*请记住[：:，,]?\\s*([^。！？!?\n]{2,180})")
            .findAll(text).forEach { add(MemoryCategory.FACT, it.groupValues[1], 5) }
        Regex("(?:我叫|我的名字是)\\s*([\\p{L}\\p{N}_·-]{2,24})")
            .find(text)?.let { add(MemoryCategory.PROFILE, "用户的名字是${it.groupValues[1]}", 4) }
        Regex("(?:我住在|我来自)\\s*([^。！？!?\n，,]{2,40})")
            .find(text)?.let { match ->
                val prefix = if (match.value.startsWith("我住在")) "用户居住在" else "用户来自"
                add(MemoryCategory.PROFILE, prefix + match.groupValues[1], 3)
            }
        Regex("我的职业是\\s*([^。！？!?\n，,]{2,40})")
            .find(text)?.let { add(MemoryCategory.PROFILE, "用户的职业是${it.groupValues[1]}", 4) }
        Regex("我(?:喜欢|偏好)\\s*([^。！？!?\n]{2,100})")
            .findAll(text).forEach { add(MemoryCategory.PREFERENCE, "用户喜欢或偏好${it.groupValues[1]}") }
        Regex("我(?:不喜欢|讨厌)\\s*([^。！？!?\n]{2,100})")
            .findAll(text).forEach { add(MemoryCategory.PREFERENCE, "用户不喜欢${it.groupValues[1]}") }
        Regex("(?:以后请|请始终|请一直)\\s*([^。！？!?\n]{2,120})")
            .findAll(text).forEach { add(MemoryCategory.PREFERENCE, "用户希望助手始终${it.groupValues[1]}", 4) }
        Regex("我(?:正在开发|在做|正在做)\\s*([^。！？!?\n]{2,120})")
            .findAll(text).forEach { add(MemoryCategory.PROJECT, "用户正在进行${it.groupValues[1]}", 3) }
        return results
    }

    private companion object {
        const val SUMMARY_INTERVAL = 12
        const val KEEP_RECENT = 4
        const val MAX_TRANSCRIPT_CHARS = 12_000

        /** 用户消息轮数超过该值后，启用大纲机制。 */
        const val OUTLINE_ROUND_THRESHOLD = 30
        /** 大纲生成后，每新增这么多条消息刷新一次。 */
        const val OUTLINE_REFRESH_INTERVAL = 10
        /** 传给模型做大纲的原文长度上限。 */
        const val MAX_MODEL_TRANSCRIPT_CHARS = 16_000
        /** 注入系统提示词的原文转录长度上限。 */
        const val MAX_PROMPT_TRANSCRIPT_CHARS = 20_000
    }
}
