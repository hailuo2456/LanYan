package com.lanyan.chat.domain

import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.model.ApiSettings
import com.lanyan.chat.data.model.MessageRole
import com.lanyan.chat.data.model.PromptMessage
import com.lanyan.chat.data.remote.ModelGateway
import com.lanyan.chat.data.remote.completeResilient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/** 分块/合并请求的并发路数：提高长对话整理速度，同时别把服务端打爆。 */
internal const val MAX_CHUNK_CONCURRENCY = 3

/**
 * 整轮分块整理的总时限。
 *
 * 一次导入的长对话可能有十几块，每块都是一次完整模型调用；
 * 没有总时限的话，界面会一直停在「正在整理…」而用户什么都做不了。
 * 超时后已成功的分块照常保留，失败的留到下一轮重试。
 */
internal const val CHUNK_STAGE_TIMEOUT_MS = 600_000L

/**
 * 一段待整理的文本，记住它属于本次处理范围里的第几条消息。
 *
 * 覆盖范围必须按消息精确统计：只有一条消息的全部片段都成功生成，
 * 它才算「已经被摘要/大纲覆盖」。否则 summarizedMessageCount 会虚高，
 * 中间那段内容既不在摘要里、也不在最后几条原文里，模型永远看不到。
 */
internal data class TranscriptPiece(val messageIndex: Int, val text: String)

/** 一个分块：拼好的文本，加上它完整覆盖的消息条数。 */
internal data class TranscriptChunk(val text: String, val coveredMessages: Int)

/** 分块并发调用的结果：null 表示该分块重试后仍然失败。 */
internal data class ChunkOutcome(val results: List<String?>, val firstError: Exception?)

/** 大纲草稿：文本 + 每个分块的结果（供调用方统计真实覆盖范围）。 */
internal data class OutlineDraft(val outline: String, val results: List<String?>)

/**
 * 把消息渲染成分片。
 *
 * 单条消息超过上限时按字符再切，但所有分片都挂在同一个 [TranscriptPiece.messageIndex] 上 ——
 * 只有它们全部成功，这条消息才算被覆盖。
 *
 * [render] 决定一条消息怎么变成文本：送模型的转录要带上长文本附件的全文，
 * 存档用的转录只用预览（省掉每次刷新都重读一遍附件文件的 IO）。
 */
internal fun toPieces(
    messages: List<MessageEntity>,
    maxChars: Int,
    render: (MessageEntity) -> String,
): List<TranscriptPiece> {
    val pieces = mutableListOf<TranscriptPiece>()
    messages.forEachIndexed { index, message ->
        val line = render(message)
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
internal fun toChunks(
    messages: List<MessageEntity>,
    maxChars: Int,
    render: (MessageEntity) -> String,
): List<TranscriptChunk> {
    val pieces = toPieces(messages, maxChars, render)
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
internal fun coveredPrefix(chunks: List<TranscriptChunk>, results: List<String?>): Int {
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
internal suspend fun runChunks(
    gateway: ModelGateway,
    settings: ApiSettings,
    chunks: List<TranscriptChunk>,
    systemPrompt: String,
    maxTokens: Int,
    stage: String,
    onProgress: ((SummaryGenerationProgress) -> Unit)?,
    /** 整轮分块的总时限；超时保留已完成的部分。 */
    timeoutMs: Long = CHUNK_STAGE_TIMEOUT_MS,
): ChunkOutcome {
    val partials = arrayOfNulls<String>(chunks.size)
    val errors = arrayOfNulls<Exception>(chunks.size)
    val completedCount = AtomicInteger(0)
    onProgress?.invoke(SummaryGenerationProgress(stage, completed = 0, total = chunks.size))
    val finished = withTimeoutOrNull(timeoutMs) {
        coroutineScope {
            val semaphore = Semaphore(MAX_CHUNK_CONCURRENCY)
            chunks.forEachIndexed { index, chunk ->
                launch {
                    semaphore.withPermit {
                        try {
                            partials[index] = gateway.completeResilient(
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
                        } catch (timeout: TimeoutCancellationException) {
                            // 单块超时按失败处理：跳过它，其余分块照常继续。
                            errors[index] = IOException("第 ${index + 1} 段整理超时")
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
    }
    if (finished == null) {
        // 整轮超时：已经成功的分块保留，剩下的留到下一轮重试。
        return ChunkOutcome(partials.toList(), IOException("整理超时，已保留完成的部分"))
    }
    return ChunkOutcome(partials.toList(), errors.firstOrNull { it != null })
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
