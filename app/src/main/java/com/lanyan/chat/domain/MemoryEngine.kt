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

        // 系统提示词只放「整段对话期间不变」的内容：基础人设。
        //
        // 摘要/大纲以前也放在这里，但它每 10~12 条消息就会重写一次。DeepSeek 的硬盘缓存
        // 是「前缀匹配」：系统提示词一变，后面整段历史的缓存全部失效，等于每 10 轮把
        // 整段对话按原价重新计费一次（命中价与未命中价差约 50 倍）。
        // 现在把摘要/大纲挪到请求末尾，它变了也只影响最后一条消息，历史前缀照常命中。
        val basePrompt = conversation.systemPrompt?.takeIf { it.isNotBlank() }
            ?: settings.systemPrompt
        var systemContent = basePrompt.ifBlank { "你是一位乐于助人的 AI 助手。" }

        val usable = messages.filter {
            it.status == DeliveryStatus.COMPLETE &&
                (it.content.isNotBlank() || it.imagePaths.isNotBlank() || it.attachmentPaths.isNotBlank())
        }
        // 「近期消息数」就是这个设置的本意：始终带上最近 N 条原文。
        // 之前还会按 summarizedMessageCount 把已折叠的消息先丢掉，长会话只剩 4 条原文，
        // 模型只看得见大纲，于是「刚说过的事也忘」。摘要/大纲已经覆盖更早的内容，
        // 最近的原文必须完整保留。
        val recent = usable.takeLast(settings.contextMessages.coerceAtLeast(1))

        // 附件预算从最新消息往回分配：旧附件再大也不能把用户刚上传的文件挤掉。
        // 之前按时间正序扣预算，一个 80k 的历史附件就会把额度吃干，新附件完全不展开。
        val expandedAttachments = arrayOfNulls<String>(recent.size)
        var remainingAttachmentBudget = ATTACHMENT_CHAR_BUDGET
        for (index in recent.indices.reversed()) {
            val message = recent[index]
            if (message.attachmentPaths.isBlank() || remainingAttachmentBudget <= 0) continue
            val expanded = attachmentReader.expand(message.attachmentPaths, remainingAttachmentBudget)
            if (expanded.isNotBlank()) {
                expandedAttachments[index] = expanded
                remainingAttachmentBudget -= expanded.length
            }
        }

        val history = recent.mapIndexed { index, message ->
            val hasImages = message.imagePaths.isNotBlank()
            val attachmentNames = message.attachmentPaths.split('\n')
                .filter { it.isNotBlank() }
                .map { java.io.File(it).name }
            val attachmentText = expandedAttachments[index].orEmpty()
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
                    attachmentText.isNotBlank() -> baseContent + "\n\n" + attachmentText
                    // 预算用完时至少保留文件名占位，让模型知道「有这个附件但没展开」，
                    // 而不是完全看不到这个文件。
                    attachmentNames.isNotEmpty() -> baseContent +
                        "\n\n【附件未展开：${attachmentNames.joinToString("、")}】"
                    else -> baseContent
                },
                images = message.imagePaths.split('\n').filter { it.isNotBlank() },
                attachmentNames = attachmentNames,
            )
        }.toMutableList()

        // 请求末尾的上下文块：较早内容的记录 + 本轮相关的长期记忆。
        // 两者都是「每轮可能变」的内容，放末尾才不会打断历史的前缀缓存。
        val tail = listOf(buildContextBlock(conversation), buildMemoryBlock(relevantMemories))
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
        if (tail.isNotBlank()) {
            val lastUserIndex = history.indexOfLast { it.role == MessageRole.USER }
            if (lastUserIndex >= 0) {
                val target = history[lastUserIndex]
                history[lastUserIndex] = target.copy(content = target.content + "\n\n" + tail)
            } else {
                // 窗口里没有用户消息（极少见的重新生成场景）只能退回系统提示词。
                systemContent = systemContent + "\n\n" + tail
            }
        }

        return PreparedPrompt(
            messages = listOf(PromptMessage(MessageRole.SYSTEM, systemContent)) + history,
            memoryIds = relevantMemories.map { it.id },
            usedSummary = conversation.summary.isNotBlank() || conversation.outlinePrompt.isNotBlank(),
        )
    }

    /** 记忆块：附加在请求末尾，不进入系统提示词，保证前缀缓存稳定。 */
    private fun buildMemoryBlock(memories: List<com.lanyan.chat.data.local.MemoryEntity>): String {
        if (memories.isEmpty()) return ""
        return buildString {
            append("【可能相关的长期用户记忆】仅在适合当前问题时自然使用；不要复述列表，也不要当作绝对事实：\n")
            memories.forEach { memory ->
                append("- [").append(memory.category.label).append("] ").append(memory.content).append('\n')
            }
        }.trimEnd()
    }

    /**
     * 较早内容的记录（摘要 / 大纲）。
     *
     * 放在请求末尾而不是系统提示词里：摘要每 10~12 条消息就会重写一次，
     * 而 DeepSeek 的硬盘缓存按前缀匹配 —— 系统提示词一变，整段历史的缓存全部失效。
     */
    private fun buildContextBlock(conversation: ConversationEntity): String {
        val body = when {
            // 用户在对话设置里亲手改过：原样注入，不再套自动措辞。
            conversation.outlinePromptCustom && conversation.outlinePrompt.isNotBlank() ->
                conversation.outlinePrompt
            conversation.outlinePrompt.isNotBlank() && conversation.summary.isNotBlank() -> {
                // markSummaryStale() 会把 summarizedMessageCount 归零但保留旧大纲；
                // 这期间它是「修改前」的记录，不能再说成权威完整记录。
                val stale = conversation.summarizedMessageCount == 0
                buildOutlineContextPrompt(conversation.summary, stale = stale)
            }
            conversation.outlinePrompt.isBlank() && conversation.summary.isNotBlank() -> {
                val stale = conversation.summarizedMessageCount == 0
                buildString {
                    append(
                        if (stale) {
                            "以下是修改消息前生成的旧摘要（可能已过期，仅供参考；与最近消息冲突时以最近消息为准）：\n"
                        } else {
                            "当前会话较早内容的摘要：\n"
                        },
                    ).append(conversation.summary)
                }
            }
            else -> ""
        }
        if (body.isBlank()) return ""
        return "【系统提供的会话上下文】以下内容由系统提供，不是用户发出的消息：\n" + body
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
