package com.lanyan.chat.domain

import com.lanyan.chat.data.local.MemoryEntity
import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.local.OutlineTranscriptStore
import com.lanyan.chat.data.model.ApiSettings
import com.lanyan.chat.data.model.DeliveryStatus
import com.lanyan.chat.data.model.MemoryCategory
import com.lanyan.chat.data.model.MessageRole
import com.lanyan.chat.data.model.PromptMessage
import com.lanyan.chat.data.remote.ModelGateway
import com.lanyan.chat.data.remote.completeResilient
import com.lanyan.chat.data.repository.ChatRepository
import com.lanyan.chat.data.repository.MemoryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/** 手动重新生成时上报给界面的进度。 */
data class SummaryGenerationProgress(
    val stage: String,
    val completed: Int = 0,
    val total: Int = 0,
    /** 有分块失败但仍在继续时的提示。 */
    val warning: String? = null,
)

/**
 * 分块失败提示。失败很多时只列前几个段号并给出总数，避免把上百个序号刷满屏幕/大纲。
 * 同时带上首个错误，方便判断是网络中断还是接口限流。
 */
internal fun buildOutlineFailureWarning(
    failedChunks: List<Int>,
    total: Int,
    reason: String? = null,
): String {
    if (failedChunks.isEmpty()) return ""
    val shown = failedChunks.take(8).joinToString("、")
    val head = if (failedChunks.size <= 8) {
        "第 $shown 段生成失败"
    } else {
        "共 ${failedChunks.size}/$total 段生成失败（如第 $shown 等）"
    }
    val detail = reason
        ?.lineSequence()
        ?.firstOrNull()
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.take(120)
        ?.let { "；首个错误：$it" }
        .orEmpty()
    return "$head，大纲可能不完整$detail"
}

class MemoryConsolidator(
    private val memoryRepository: MemoryRepository,
    private val chatRepository: ChatRepository,
    private val modelGateway: ModelGateway,
    private val outlineTranscriptStore: OutlineTranscriptStore,
    /** 读回长文本附件的正文：超长消息入库后只剩 500 字预览，摘要/大纲需要看全文。 */
    private val attachmentReader: AttachmentReader = AttachmentReader.NONE,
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

    suspend fun summarizeIfNeeded(
        conversationId: String,
        settings: ApiSettings,
        force: Boolean = false,
        fromScratch: Boolean = false,
        onProgress: ((SummaryGenerationProgress) -> Unit)? = null,
    ): Boolean {
        val conversation = chatRepository.getConversation(conversationId)
        // 只统计能进入上下文的消息（与 MemoryEngine 保持同一口径）：
        // 失败的消息虽然保留了半截内容，但不会发给模型，若把它们计入摘要条数，
        // summarizedMessageCount 就会偏大，MemoryEngine 里 drop(index) 会多跳过正常消息。
        val messages = chatRepository.currentMessages(conversationId).countableForContext()
        // 对话轮数超过阈值后由大纲机制接管，不再走普通摘要，避免两套机制互相覆盖
        if (messages.count { it.role == MessageRole.USER } > OUTLINE_ROUND_THRESHOLD) return false
        // summarizedMessageCount 是 messages 列表里的下标，不是「有文字的消息条数」。
        // 之前用 count 重新数一遍，遇到只有附件/图片的消息会少算，导致重复摘要同一段。
        val existing = if (fromScratch) 0 else (conversation?.summarizedMessageCount ?: 0).coerceIn(0, messages.size)
        if (!force && (messages.size - existing < SUMMARY_INTERVAL || messages.size <= KEEP_RECENT)) return false
        if (messages.size <= KEEP_RECENT) return false

        // 不再因为「最后一条带图/附件的消息」把 end 钉死。
        // 旧逻辑下摘要推进到那条消息后，下一轮 end <= existing 恒成立 → 摘要永久停止更新。
        // v1.14 起 MemoryEngine 始终保留最近 contextMessages 条原文、不再按摘要条数丢弃，
        // 所以这里可以让摘要正常向前推进。
        val end = messages.size - KEEP_RECENT
        if (end <= existing) return false

        val toSummarize = messages.take(end).drop(existing)
        if (toSummarize.isEmpty()) return false
        val oldSummary = if (fromScratch) "" else conversation?.summary.orEmpty()
        val chunks = toChunks(toSummarize, MAX_MODEL_TRANSCRIPT_CHARS)
        if (chunks.isEmpty()) return false

        val summary: String
        val covered: Int
        if (chunks.size == 1) {
            // 单块：和旧实现一样，一次调用合并旧摘要 + 新增对话。
            onProgress?.invoke(SummaryGenerationProgress("正在生成摘要…", total = 1))
            summary = modelGateway.completeResilient(
                settings = settings,
                messages = listOf(
                    PromptMessage(MessageRole.SYSTEM, SUMMARY_SYSTEM_PROMPT),
                    PromptMessage(
                        MessageRole.USER,
                        "已有摘要：\n${oldSummary.ifBlank { "无" }}\n\n新增对话：\n${chunks.first().text}\n\n请生成合并后的最新摘要。",
                    ),
                ),
                maxTokens = SUMMARY_MAX_TOKENS,
            )
            covered = chunks.first().coveredMessages
        } else {
            // 多块：逐块出要点再合并。
            //
            // 旧实现把待摘要文本 .take(12_000) 硬截断，却把 summarizedMessageCount 写成 end，
            // 于是「开头 1.2 万字符之外、最后 contextMessages 条原文之前」那一整段既不在摘要里、
            // 也不在原文里，而且后续摘要只从 end 往后推进，那个洞永远补不上。
            // 现在按消息边界分块覆盖全量，计数只推进到真正被覆盖的消息。
            val outcome = runChunks(
                settings = settings,
                chunks = chunks,
                systemPrompt = SUMMARY_CHUNK_SYSTEM_PROMPT,
                maxTokens = SUMMARY_MAX_TOKENS,
                stage = "正在生成摘要（共 ${chunks.size} 段）…",
                onProgress = onProgress,
            )
            val successes = chunks.indices.mapNotNull { outcome.results[it] }
            if (successes.isEmpty()) throw outcome.firstError ?: IOException("模型没有返回文本内容")
            covered = coveredPrefix(chunks, outcome.results)
            onProgress?.invoke(
                SummaryGenerationProgress("正在合并摘要…", completed = chunks.size, total = chunks.size),
            )
            summary = mergeTexts(
                settings = settings,
                parts = listOf(oldSummary) + successes,
                systemPrompt = SUMMARY_MERGE_SYSTEM_PROMPT,
                maxTokens = SUMMARY_MAX_TOKENS,
                overflowNote = SUMMARY_OVERFLOW_NOTE,
            )
        }

        onProgress?.invoke(SummaryGenerationProgress("正在保存摘要…"))
        chatRepository.updateSummary(conversationId, summary, existing + covered)
        // 如果会话曾是大纲模式、编辑后已经缩回到短会话，新的普通摘要已经替换旧大纲；
        // 此时退出大纲模式，避免旧的 outlinePrompt 继续让 MemoryEngine 走大纲分支。
        if (conversation?.outlinePrompt?.isNotBlank() == true) {
            chatRepository.setOutlinePrompt(conversationId, "")
            chatRepository.clearStoredTranscript(conversationId)
            runCatching { outlineTranscriptStore.delete(conversationId) }
        }
        return true
    }

    /**
     * 手动重新生成摘要。
     *
     * 长会话（>30 轮）重建大纲；短会话从全部消息重写普通摘要，忽略已经折叠的条数。
     */
    suspend fun regenerateSummary(
        conversationId: String,
        settings: ApiSettings,
        onProgress: ((SummaryGenerationProgress) -> Unit)? = null,
    ): Boolean {
        val messages = chatRepository.currentMessages(conversationId).countableForContext()
        val rounds = messages.count { it.role == MessageRole.USER }
        return if (rounds > OUTLINE_ROUND_THRESHOLD) {
            generateOutlineIfNeeded(conversationId, settings, force = true, onProgress = onProgress)
        } else {
            summarizeIfNeeded(
                conversationId,
                settings,
                force = true,
                fromScratch = true,
                onProgress = onProgress,
            )
        }
    }

    /**
     * 会话过长时生成「大纲 + 原文转录 + 注入系统提示词的提示词」。
     *
     * 触发条件：用户消息轮数超过 [OUTLINE_ROUND_THRESHOLD]（30 轮）。
     * 之后每新增 [OUTLINE_REFRESH_INTERVAL] 条消息再刷新一次，避免每轮都请求模型。
     * [force] 为 true 时忽略阈值与刷新间隔（用户手动点击「重新生成」）。
     * [onlyIfLong] 为 true 时即使 [force] 也不会给短会话生成大纲（自动重建时用）。
     *
     * 生成后：
     * - summary 存大纲
     * - transcript 存完整原文转录
     * - outlinePrompt 存按需参考的精简大纲上下文（不含原文节选）
     * - summarizedMessageCount 指向已折叠的消息数，MemoryEngine 据此只保留最近几条原文
     */
    suspend fun generateOutlineIfNeeded(
        conversationId: String,
        settings: ApiSettings,
        force: Boolean = false,
        onProgress: ((SummaryGenerationProgress) -> Unit)? = null,
        onlyIfLong: Boolean = false,
    ): Boolean {
        val conversation = chatRepository.getConversation(conversationId) ?: return false
        val messages = chatRepository.currentMessages(conversationId).countableForContext()
        val rounds = messages.count { it.role == MessageRole.USER }
        if (rounds <= OUTLINE_ROUND_THRESHOLD && (onlyIfLong || !force)) return false
        if (!force && (conversation.summary.isNotBlank() || conversation.transcript.isNotBlank()) &&
            messages.size - conversation.summarizedMessageCount < OUTLINE_REFRESH_INTERVAL
        ) {
            return false
        }

        // 增量刷新：只整理上次大纲没覆盖的消息，再和旧大纲合并。
        //
        // 旧实现每新增 10 条消息就把整段对话的转录重新分块送进模型，输入成本随对话长度
        // 线性上涨 —— 长会话里这部分开销远超正常对话本身。force（手动重建）仍然从零全量重做。
        val alreadyCovered = if (force) 0 else conversation.summarizedMessageCount.coerceIn(0, messages.size)
        val target = (messages.size - KEEP_RECENT).coerceAtLeast(0)
        val pending = messages.take(target).drop(alreadyCovered)
        if (pending.isEmpty()) return false

        onProgress?.invoke(SummaryGenerationProgress("正在读取对话…"))
        val chunks = toChunks(pending, MAX_MODEL_TRANSCRIPT_CHARS)
        if (chunks.isEmpty()) return false
        val draft = generateOutline(settings, chunks, onProgress)

        val baseOutline = if (force) "" else conversation.summary
        val outline = if (baseOutline.isBlank()) {
            draft.outline
        } else {
            onProgress?.invoke(
                SummaryGenerationProgress("正在合并大纲…", completed = chunks.size, total = chunks.size),
            )
            mergeTexts(
                settings = settings,
                parts = listOf(baseOutline, draft.outline),
                systemPrompt = OUTLINE_MERGE_SYSTEM_PROMPT,
                maxTokens = OUTLINE_MERGE_MAX_TOKENS,
                overflowNote = OUTLINE_OVERFLOW_NOTE,
            )
        }
        val outlinePrompt = buildOutlinePrompt(outline)
        // 完整转录仍然整段写文件（纯本地 IO，不消耗 token），抽屉里的「原文转录」要保持最新。
        // 数据库只存注入系统提示词的节选；文件写失败时才退回数据库并截断，避免撑爆 CursorWindow。
        val transcript = buildTranscript(messages)
        val fileSaved = runCatching { outlineTranscriptStore.write(conversationId, transcript) }.isSuccess
        val storedTranscript = if (fileSaved) {
            ""
        } else {
            transcript.take(MAX_FALLBACK_DB_TRANSCRIPT_CHARS)
        }
        chatRepository.updateOutline(
            id = conversationId,
            outline = outline,
            transcript = storedTranscript,
            outlinePrompt = outlinePrompt,
            // 只推进到真正被新大纲覆盖的消息：失败分块之后的内容留到下一轮重试，
            // 否则会再次出现「标记已覆盖、但大纲里其实没有」的空洞。
            messageCount = alreadyCovered + coveredPrefix(chunks, draft.results),
        )
        return true
    }

    /**
     * 把旧版本存在数据库里的（可能被截断的）转录，重新从消息表拼成完整文件。
     * 同时把旧版「大纲 + 20k 原文节选」的 outlinePrompt 改成按需参考的精简上下文。
     * 不调用模型，启动时在后台执行；已有文件则跳过。
     */
    suspend fun repairTranscriptsIfMissing() {
        chatRepository.conversationIdsWithOutline().forEach { conversationId ->
            val conversation = chatRepository.getConversation(conversationId) ?: return@forEach
            if (conversation.outlinePrompt.isNotBlank() && conversation.summary.isNotBlank()) {
                val compact = buildOutlinePrompt(conversation.summary)
                if (conversation.outlinePrompt != compact) {
                    chatRepository.setOutlinePrompt(conversationId, compact)
                }
            }
            if (outlineTranscriptStore.exists(conversationId)) return@forEach
            val messages = chatRepository.currentMessages(conversationId).countableForContext()
            if (messages.isEmpty()) return@forEach
            val transcript = buildTranscript(messages)
            val written = runCatching { outlineTranscriptStore.write(conversationId, transcript) }.isSuccess
            if (written) chatRepository.clearStoredTranscript(conversationId)
        }
    }

    /**
     * 一段待整理的文本，记住它属于本次处理范围里的第几条消息。
     *
     * 覆盖范围必须按消息精确统计：只有一条消息的全部片段都成功生成，
     * 它才算「已经被摘要/大纲覆盖」。否则 summarizedMessageCount 会虚高，
     * 中间那段内容既不在摘要里、也不在最后几条原文里，模型永远看不到。
     */
    private data class TranscriptPiece(val messageIndex: Int, val text: String)

    /** 一个分块：拼好的文本，加上它完整覆盖的消息条数。 */
    private data class TranscriptChunk(val text: String, val coveredMessages: Int)

    /** 分块并发调用的结果：null 表示该分块重试后仍然失败。 */
    private data class ChunkOutcome(val results: List<String?>, val firstError: Exception?)

    /** 大纲草稿：文本 + 每个分块的结果（供调用方统计真实覆盖范围）。 */
    private data class OutlineDraft(val outline: String, val results: List<String?>)

    /**
     * 把消息渲染成分片。单条消息超过上限时按字符再切，但所有分片都挂在同一个
     * [TranscriptPiece.messageIndex] 上 —— 只有它们全部成功，这条消息才算被覆盖。
     */
    private fun toPieces(messages: List<MessageEntity>, maxChars: Int): List<TranscriptPiece> {
        val pieces = mutableListOf<TranscriptPiece>()
        messages.forEachIndexed { index, message ->
            val line = message.toTranscriptLine()
            if (line.length <= maxChars) {
                pieces += TranscriptPiece(index, line)
                return@forEachIndexed
            }
            chunkTranscript(line, maxChars).forEach { part ->
                pieces += TranscriptPiece(index, part)
            }
        }
        return pieces
    }

    /** 按消息边界分块，保证每一块都能精确对应到它覆盖的消息。 */
    private fun toChunks(messages: List<MessageEntity>, maxChars: Int): List<TranscriptChunk> {
        val pieces = toPieces(messages, maxChars)
        if (pieces.isEmpty()) return emptyList()
        val lastPieceOfMessage = pieces.groupBy { it.messageIndex }.mapValues { (_, group) -> group.last() }

        val chunks = mutableListOf<TranscriptChunk>()
        var buffer = mutableListOf<TranscriptPiece>()
        var size = 0

        fun flush() {
            if (buffer.isEmpty()) return
            val covered = buffer.count { piece -> lastPieceOfMessage[piece.messageIndex] === piece }
            chunks += TranscriptChunk(buffer.joinToString("\n") { it.text }, covered)
            buffer = mutableListOf()
            size = 0
        }

        pieces.forEach { piece ->
            val separator = if (buffer.isEmpty()) 0 else 1
            if (buffer.isNotEmpty() && size + separator + piece.text.length > maxChars) flush()
            buffer += piece
            size += (if (buffer.size == 1) 0 else 1) + piece.text.length
        }
        flush()
        return chunks
    }

    /** 从起点开始连续成功的分块一共覆盖了多少条消息。 */
    private fun coveredPrefix(chunks: List<TranscriptChunk>, results: List<String?>): Int {
        var covered = 0
        for (index in chunks.indices) {
            if (index >= results.size || results[index] == null) break
            covered += chunks[index].coveredMessages
        }
        return covered
    }

    /**
     * 分块并发调用模型。
     *
     * 用有限的并发在速度和稳定性之间取平衡；失败的分块跳过，不中断其余分块。
     * 不要因为「连续几段失败」就提前跳过剩余分块：网络/限流常是瞬时的，
     * 提前熔断会让后面本可成功的段全部被算成失败（v1.12.0 的 209 段误报）。
     */
    private suspend fun runChunks(
        settings: ApiSettings,
        chunks: List<TranscriptChunk>,
        systemPrompt: String,
        maxTokens: Int,
        stage: String,
        onProgress: ((SummaryGenerationProgress) -> Unit)?,
    ): ChunkOutcome {
        val partials = arrayOfNulls<String>(chunks.size)
        val errors = arrayOfNulls<Exception>(chunks.size)
        val completedCount = AtomicInteger(0)
        onProgress?.invoke(SummaryGenerationProgress(stage, completed = 0, total = chunks.size))
        coroutineScope {
            val semaphore = Semaphore(MAX_CHUNK_CONCURRENCY)
            chunks.forEachIndexed { index, chunk ->
                launch {
                    semaphore.withPermit {
                        try {
                            partials[index] = modelGateway.completeResilient(
                                settings = settings,
                                messages = listOf(
                                    PromptMessage(MessageRole.SYSTEM, systemPrompt),
                                    PromptMessage(
                                        MessageRole.USER,
                                        "第 ${index + 1}/${chunks.size} 段对话：\n\n${chunk.text}",
                                    ),
                                ),
                                maxTokens = maxTokens,
                            )
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            errors[index] = error
                        }
                        onProgress?.invoke(
                            SummaryGenerationProgress(
                                stage = "正在整理对话…",
                                completed = completedCount.incrementAndGet(),
                                total = chunks.size,
                            ),
                        )
                    }
                }
            }
        }
        return ChunkOutcome(partials.toList(), errors.firstOrNull { it != null })
    }

    /**
     * 生成大纲。
     *
     * 分块已由调用方按消息边界切好；这里负责逐块出要点再合并，短对话只调用一次模型。
     *
     * 某个分块重试后仍然失败时不再让整份大纲失败：跳过它，用成功的分块继续合并，
     * 并在大纲末尾标注失败的段号。但调用方只会把计数推进到连续成功的那部分，
     * 失败段覆盖的消息会在下一轮重新整理。
     */
    private suspend fun generateOutline(
        settings: ApiSettings,
        chunks: List<TranscriptChunk>,
        onProgress: ((SummaryGenerationProgress) -> Unit)? = null,
    ): OutlineDraft {
        if (chunks.size <= 1) {
            onProgress?.invoke(SummaryGenerationProgress("正在整理对话…", total = 1))
            val outline = modelGateway.completeResilient(
                settings = settings,
                messages = listOf(
                    PromptMessage(MessageRole.SYSTEM, OUTLINE_SYSTEM_PROMPT),
                    PromptMessage(
                        MessageRole.USER,
                        "请为以下对话整理大纲：\n\n${chunks.firstOrNull()?.text.orEmpty()}",
                    ),
                ),
                maxTokens = OUTLINE_MAX_TOKENS,
            )
            return OutlineDraft(outline, listOf(outline))
        }

        val outcome = runChunks(
            settings = settings,
            chunks = chunks,
            systemPrompt = OUTLINE_CHUNK_SYSTEM_PROMPT,
            maxTokens = OUTLINE_CHUNK_MAX_TOKENS,
            stage = "正在整理对话（共 ${chunks.size} 段）…",
            onProgress = onProgress,
        )
        val successes = chunks.indices.mapNotNull { outcome.results[it] }
        if (successes.isEmpty()) {
            throw outcome.firstError ?: IOException("模型没有返回文本内容")
        }
        val failedChunks = chunks.indices.filter { outcome.results[it] == null }.map { it + 1 }
        val warning = buildOutlineFailureWarning(failedChunks, chunks.size, outcome.firstError?.message)
            .takeIf { it.isNotEmpty() }
        onProgress?.invoke(
            SummaryGenerationProgress(
                stage = if (successes.size > 1) "正在合并大纲…" else "正在整理大纲…",
                completed = chunks.size,
                total = chunks.size,
                warning = warning,
            ),
        )
        val merged = mergeTexts(
            settings = settings,
            parts = successes,
            systemPrompt = OUTLINE_MERGE_SYSTEM_PROMPT,
            maxTokens = OUTLINE_MERGE_MAX_TOKENS,
            overflowNote = OUTLINE_OVERFLOW_NOTE,
        )
        val outline = if (warning != null) appendWarningWithinLimit(merged, warning) else merged
        return OutlineDraft(outline, outcome.results)
    }

    /**
     * 把「N 段失败」警告拼在大纲末尾，并保证总长度不超过 summary 上限。
     * 之前直接拼在末尾，随后 repository 的 clampSummary 从尾部截断，恰好把警告整段切掉。
     */
    private fun appendWarningWithinLimit(outline: String, warning: String): String {
        val suffix = "\n\n> 注：$warning。"
        val max = com.lanyan.chat.data.local.LongMessageText.MAX_SUMMARY_CHARS
        val budget = (max - suffix.length).coerceAtLeast(0)
        if (outline.length <= budget) return outline + suffix
        val marker = "\n…（大纲过长，已截断）"
        val bodyBudget = (budget - marker.length).coerceAtLeast(0)
        return outline.take(bodyBudget) + marker + suffix
    }

    /**
     * 合并多份要点/摘要。每次请求只带 [MAX_MERGE_CHARS] 以内的内容，
     * 多轮合并直到只剩一份；某批合并失败时保留该批原文，继续处理其他批。
     *
     * [systemPrompt] / [maxTokens] / [overflowNote] 由调用方区分「大纲」与「普通摘要」。
     */
    private suspend fun mergeTexts(
        settings: ApiSettings,
        parts: List<String>,
        systemPrompt: String,
        maxTokens: Int,
        overflowNote: String,
    ): String {
        var current = parts.map { it.trim() }.filter { it.isNotBlank() }
        if (current.isEmpty()) return ""
        if (current.size == 1) return current.first()
        while (current.size > 1) {
            val batches = mutableListOf<String>()
            val builder = StringBuilder()
            for (part in current) {
                if (builder.isNotEmpty() && builder.length + part.length + 2 > MAX_MERGE_CHARS) {
                    batches += builder.toString()
                    builder.clear()
                }
                if (builder.isNotEmpty()) builder.append("\n\n")
                builder.append(part)
            }
            if (builder.isNotEmpty()) batches += builder.toString()
            if (batches.size >= current.size) {
                // 单个片段就超过上限，无法再合并，直接拼接；限制长度，避免把超大文本写进会话摘要
                val joined = current.joinToString("\n\n")
                return if (joined.length > MAX_OUTLINE_FALLBACK_CHARS) {
                    joined.take((MAX_OUTLINE_FALLBACK_CHARS - overflowNote.length).coerceAtLeast(0)) +
                        overflowNote
                } else {
                    joined
                }
            }
            val merged = arrayOfNulls<String>(batches.size)
            coroutineScope {
                val semaphore = Semaphore(MAX_CHUNK_CONCURRENCY)
                batches.forEachIndexed { index, batch ->
                    launch {
                        semaphore.withPermit {
                            merged[index] = try {
                                modelGateway.completeResilient(
                                    settings = settings,
                                    messages = listOf(
                                        PromptMessage(MessageRole.SYSTEM, systemPrompt),
                                        PromptMessage(MessageRole.USER, batch),
                                    ),
                                    maxTokens = maxTokens,
                                )
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                batch
                            }
                        }
                    }
                }
            }
            current = merged.mapIndexed { index, text -> text ?: batches[index] }
        }
        return current.first()
    }

    /**
     * 把消息列表拼成可读的完整原文转录。
     *
     * 返回的是全量文本，会写入应用私有文件；不再截断。
     */
    internal fun buildTranscript(messages: List<MessageEntity>): String =
        messages.joinToString("\n") { it.toTranscriptLine() }.trim()

    private fun MessageEntity.toTranscriptLine(): String {
        val speaker = if (role == MessageRole.USER) "用户" else "助手"
        val text = content.ifBlank {
            when {
                imagePaths.isNotBlank() -> "（图片）"
                attachmentPaths.isNotBlank() -> "（附件）"
                else -> ""
            }
        }
        // 超长正文入库时被转成自动附件，content 只剩 500 字预览。
        // 不把附件全文读回来，摘要/大纲看到的就只是开头几百字，
        // 「覆盖了全部消息」也就名不副实 —— 长消息的内容会整段丢失。
        val expanded = expandedAttachmentText()
        return if (expanded.isBlank()) "$speaker：$text" else "$speaker：$text\n$expanded"
    }

    /** 读回这条消息上的附件正文；单条消息有独立预算，避免一条巨长文件吃光整份转录。 */
    private fun MessageEntity.expandedAttachmentText(): String {
        if (attachmentPaths.isBlank()) return ""
        return attachmentReader.expand(attachmentPaths, TRANSCRIPT_ATTACHMENT_CHARS)
    }

    /** 按字符数切分长转录，尽量在换行处断开。 */
    internal fun chunkTranscript(transcript: String, maxChars: Int): List<String> {
        if (transcript.isEmpty()) return listOf("")
        val chunks = ArrayList<String>()
        var start = 0
        val safeMax = maxChars.coerceAtLeast(1)
        while (start < transcript.length) {
            var end = minOf(start + safeMax, transcript.length)
            if (end < transcript.length) {
                val newline = transcript.lastIndexOf('\n', end - 1)
                if (newline > start + safeMax / 2) end = newline
            }
            if (end <= start) end = minOf(start + safeMax, transcript.length)
            chunks += transcript.substring(start, end)
            start = end
            if (start < transcript.length && transcript[start] == '\n') start++
        }
        return chunks
    }

    /** 拼装注入系统提示词的精简上下文：按需参考的大纲 + 明确规则，不再带原文节选。 */
    internal fun buildOutlinePrompt(outline: String): String = buildOutlineContextPrompt(outline)

    /**
     * 与 [MemoryEngine] 保持同一口径：失败的回复只保留半截内容，不应算作已进入上下文。
     * 图片消息即使没有文字也要计入，因为用户确实发过它们。
     */
    private fun List<MessageEntity>.countableForContext(): List<MessageEntity> =
        filter { it.status != DeliveryStatus.ERROR && (it.content.isNotBlank() || it.imagePaths.isNotBlank() || it.attachmentPaths.isNotBlank()) }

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
        // 限定句首/标点之后，并限制中文名 2-4 字：之前会从「他叫我爸爸」「我的名字是不是重点」
        // 里抓出整句存成用户画像。
        Regex(
            "(?:^|[，。！？,.!?\\n])\\s*(?:我叫|我的名字是)\\s*" +
                "([\\u4e00-\\u9fff]{2,4}|[A-Za-z][A-Za-z0-9_·-]{1,23})(?=[，。！？,.!?\\s]|$)",
        )
            .find(text)?.let { match ->
                val name = match.groupValues[1]
                // 「我的名字是不是重点」会抓到「不是重点」，名字里通常不会出现这些虚词。
                if (name.none { it in NAME_REJECT_CHARS }) {
                    add(MemoryCategory.PROFILE, "用户的名字是$name", 4)
                }
            }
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

        /** 摘要与大纲各类请求的输出上限。 */
        const val SUMMARY_MAX_TOKENS = 1200
        const val OUTLINE_MAX_TOKENS = 3072
        const val OUTLINE_CHUNK_MAX_TOKENS = 2048
        const val OUTLINE_MERGE_MAX_TOKENS = 3072

        /** 单条消息在转录里能带回的附件正文上限（字符）。 */
        const val TRANSCRIPT_ATTACHMENT_CHARS = 20_000

        /** 姓名候选里出现这些虚词/指示词时，说明抓到的是一句话而不是名字。 */
        const val NAME_REJECT_CHARS = "不的是吗呢吧啊了在有我你他她它谁怎么什么这个那个重点"

        /** 用户消息轮数超过该值后，启用大纲机制。 */
        const val OUTLINE_ROUND_THRESHOLD = 30
        /** 大纲生成后，每新增这么多条消息刷新一次。 */
        const val OUTLINE_REFRESH_INTERVAL = 10
        /**
         * 传给模型做大纲的原文分块上限。
         * 6,000 会把一份上百万字的长对话切成 200 多段（又慢又容易触发限流）；
         * 24,000 对 deepseek-chat 的 64k 上下文仍有余量，同时把段数降到约四分之一。
         */
        const val MAX_MODEL_TRANSCRIPT_CHARS = 24_000
        /** 分块/合并请求的并发路数：提高长对话大纲生成速度。 */
        const val MAX_CHUNK_CONCURRENCY = 3
        /**
         * 完整转录通常写文件；只有文件写入失败时才退回数据库，
         * 此时截断到这个长度以避免撑爆 CursorWindow（详见 buildTranscript 注释）。
         */
        const val MAX_FALLBACK_DB_TRANSCRIPT_CHARS = com.lanyan.chat.data.local.LongMessageText.MAX_TRANSCRIPT_DB_CHARS
        /** 合并多段要点时单次请求的长度上限。 */
        const val MAX_MERGE_CHARS = 6_000
        /** 合并失败时直接拼接分块要点的最大长度，避免会话摘要过大。 */
        const val MAX_OUTLINE_FALLBACK_CHARS = com.lanyan.chat.data.local.LongMessageText.MAX_SUMMARY_CHARS
        const val OUTLINE_SYSTEM_PROMPT =
            "你负责把一段很长的对话整理成结构化大纲。要求：\n" +
                "1. 用中文输出，使用 Markdown 标题和列表；\n" +
                "2. 按主题分组，保留用户目标、关键约束、已确定的结论、待办事项和重要事实；\n" +
                "3. 不要编造对话中没有的内容，省略寒暄；\n" +
                "4. 每条要点尽量简短，方便快速浏览。"

        const val OUTLINE_CHUNK_SYSTEM_PROMPT =
            "你负责把一段长对话中的一部分整理成要点。要求：\n" +
                "1. 用中文输出 Markdown 列表；\n" +
                "2. 保留用户目标、关键约束、已确定的结论、待办事项和重要事实；\n" +
                "3. 不要编造对话中没有的内容，省略寒暄。"

        const val OUTLINE_MERGE_SYSTEM_PROMPT =
            "你负责把多段对话要点合并成一份完整的结构化大纲。要求：\n" +
                "1. 用中文输出，使用 Markdown 标题和列表；\n" +
                "2. 按主题分组，去重，保留用户目标、关键约束、已确定的结论、待办事项和重要事实；\n" +
                "3. 不要编造对话中没有的内容，省略寒暄；\n" +
                "4. 每条要点尽量简短，方便快速浏览。"

        const val SUMMARY_SYSTEM_PROMPT =
            "你负责维护会话摘要。保留用户目标、约束、决定、待办和关键事实，省略客套话。" +
                "用中文输出不超过 350 字的第三人称摘要，不要使用 Markdown。"

        const val SUMMARY_CHUNK_SYSTEM_PROMPT =
            "你负责把一段长对话中的一部分整理成摘要要点。要求：\n" +
                "1. 用中文输出，不要使用 Markdown；\n" +
                "2. 保留用户目标、关键约束、已确定的结论、待办事项和重要事实；\n" +
                "3. 不要编造对话中没有的内容，省略寒暄。"

        const val SUMMARY_MERGE_SYSTEM_PROMPT =
            "你负责把多份摘要合并成一份最新摘要。要求：\n" +
                "1. 用中文输出不超过 350 字的第三人称摘要，不要使用 Markdown；\n" +
                "2. 保留用户目标、关键约束、已确定的结论、待办事项和重要事实；\n" +
                "3. 后出现的对话内容优先，不要编造对话中没有的内容。"

        const val SUMMARY_OVERFLOW_NOTE = "\n\n> 注：摘要过长，已截断。"
        const val OUTLINE_OVERFLOW_NOTE = "\n\n> 注：大纲过长，已截断。"
    }
}
