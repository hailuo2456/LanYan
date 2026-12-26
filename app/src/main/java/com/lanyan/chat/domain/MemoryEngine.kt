package com.lanyan.chat.domain

import com.lanyan.chat.data.local.ConversationEntity
import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.model.ApiSettings
import com.lanyan.chat.data.model.DeliveryStatus
import com.lanyan.chat.data.model.MessageRole
import com.lanyan.chat.data.model.PreparedPrompt
import com.lanyan.chat.data.model.PromptMessage
import com.lanyan.chat.data.repository.MemoryRepository

class MemoryEngine(
    private val memoryRepository: MemoryRepository,
    private val attachmentReader: AttachmentReader = AttachmentReader.NONE,
) {
    /**
     * 组装一轮请求的消息列表。
     *
     * [messages] 是调用方加载的最近消息窗口（时间正序）。长会话只传窗口即可，
     * 更早的内容由系统提示词里的摘要/大纲承担。
     *
     * ### 为什么长期记忆不放在系统提示词里
     * 记忆是按「本轮提问」检索的，每轮都可能不同。系统提示词位于请求最前面，
     * 它一变，后面所有历史消息的缓存前缀全部失效 —— 这就是长对话缓存命中率低、
     * 又慢又贵的直接原因。现在把记忆块附加到最后一条用户消息末尾，
     * 系统提示词（基础人设 + 摘要/大纲）保持逐字不变，历史部分就能持续命中前缀缓存。
     */
    suspend fun prepare(
        conversation: ConversationEntity,
        messages: List<MessageEntity>,
        settings: ApiSettings,
    ): PreparedPrompt {
        val rawQuery = messages.lastOrNull { it.role == MessageRole.USER }?.content.orEmpty()
        // 长文本可能有数十万字符；记忆检索会做分词，不能把整段原样丢进去，
        // 否则会产生海量中间字符串，卡顿甚至 OOM。首尾各取一部分即可覆盖主题。
        val userQuery = if (rawQuery.length <= MAX_MEMORY_QUERY_CHARS) {
            rawQuery
        } else {
            rawQuery.take(MAX_MEMORY_QUERY_CHARS / 2) +
                "\n" +
                rawQuery.takeLast(MAX_MEMORY_QUERY_CHARS / 2)
        }
        val relevantMemories = if (settings.memoryEnabled) {
            MemoryRetriever.retrieve(userQuery, memoryRepository.enabledMemories())
        } else {
            emptyList()
        }
        if (relevantMemories.isNotEmpty()) memoryRepository.markUsed(relevantMemories.map { it.id })

        // 系统提示词只放「整段对话期间不变」的内容：基础人设 + 摘要/大纲。
        // 任何随轮次变化的东西（长期记忆、附件展开）都不能放这里，否则前缀缓存全废。
        val systemContent = buildString {
            val basePrompt = conversation.systemPrompt?.takeIf { it.isNotBlank() }
                ?: settings.systemPrompt
            append(basePrompt.ifBlank { "你是一位乐于助人的 AI 助手。" })
            if (conversation.outlinePrompt.isNotBlank()) {
                if (conversation.summary.isNotBlank()) {
                    append("\n\n").append(buildOutlineContextPrompt(conversation.summary))
                }
            } else if (conversation.summary.isNotBlank()) {
                append("\n\n当前会话较早内容的摘要：\n").append(conversation.summary)
            }
        }

        val usable = messages.filter {
            it.status == DeliveryStatus.COMPLETE &&
                (it.content.isNotBlank() || it.imagePaths.isNotBlank() || it.attachmentPaths.isNotBlank())
        }
        // 「近期消息数」就是这个设置的本意：始终带上最近 N 条原文。
        // 之前还会按 summarizedMessageCount 把已折叠的消息先丢掉，长会话只剩 4 条原文，
        // 模型只看得见大纲，于是「刚说过的事也忘」。摘要/大纲已经覆盖更早的内容，
        // 最近的原文必须完整保留。
        val recent = usable.takeLast(settings.contextMessages.coerceAtLeast(1))

        // 附件与图片不比正文更该被裁掉：只要消息还在上下文窗口里，就展开它的内容。
        // 早先只给「最新一条用户消息」展开，导致用户换个话题后，之前上传的文件
        // 就彻底读不到了 —— 而摘要又会把这条消息折叠掉，文件内容再也找不回来。
        // 现在改为：窗口内的附件消息都展开，但用一个总预算约束，避免历史文件反复吃满上下文。
        var remainingAttachmentBudget = ATTACHMENT_CHAR_BUDGET

        val history = recent.map { message ->
            val hasImages = message.imagePaths.isNotBlank()
            val attachmentText = if (message.attachmentPaths.isNotBlank() && remainingAttachmentBudget > 0) {
                attachmentReader.expand(message.attachmentPaths, remainingAttachmentBudget)
                    .also { remainingAttachmentBudget -= it.length }
            } else {
                ""
            }
            val baseContent = message.content.ifBlank {
                when {
                    hasImages -> "（用户发送了图片）"
                    message.attachmentPaths.isNotBlank() -> "（用户发送了附件）"
                    else -> ""
                }
            }
            PromptMessage(
                role = message.role,
                content = when {
                    attachmentText.isBlank() -> baseContent
                    else -> baseContent + "\n\n" + attachmentText
                },
                images = message.imagePaths.split('\n').filter { it.isNotBlank() },
                attachmentNames = message.attachmentPaths.split('\n')
                    .filter { it.isNotBlank() }
                    .map { java.io.File(it).name },
            )
        }.toMutableList()

        val memoryBlock = buildMemoryBlock(relevantMemories)
        if (memoryBlock.isNotEmpty()) {
            val lastUserIndex = history.indexOfLast { it.role == MessageRole.USER }
            if (lastUserIndex >= 0) {
                val target = history[lastUserIndex]
                history[lastUserIndex] = target.copy(content = target.content + memoryBlock)
            }
        }

        return PreparedPrompt(
            messages = listOf(PromptMessage(MessageRole.SYSTEM, systemContent)) + history,
            memoryIds = relevantMemories.map { it.id },
            usedSummary = conversation.summary.isNotBlank() || conversation.outlinePrompt.isNotBlank(),
        )
    }

    /** 记忆块：附加在最后一条用户消息末尾，不进入系统提示词，保证前缀缓存稳定。 */
    private fun buildMemoryBlock(memories: List<com.lanyan.chat.data.local.MemoryEntity>): String {
        if (memories.isEmpty()) return ""
        return buildString {
            append("\n\n【可能相关的长期用户记忆】仅在适合当前问题时自然使用；不要复述列表，也不要当作绝对事实：\n")
            memories.forEach { memory ->
                append("- [").append(memory.category.label).append("] ").append(memory.content).append('\n')
            }
        }.trimEnd()
    }

    private companion object {
        /**
         * 一轮请求里所有附件正文的总预算（字符）。
         * 超出的历史附件只保留文件名占位，避免老文件把新问题的额度挤占干净。
         */
        const val ATTACHMENT_CHAR_BUDGET = 80_000

        /** 记忆检索使用的查询长度上限（长消息取首尾各一半）。 */
        const val MAX_MEMORY_QUERY_CHARS = 4_000
    }
}
