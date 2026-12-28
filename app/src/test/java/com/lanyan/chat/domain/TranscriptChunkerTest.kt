package com.lanyan.chat.domain

import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.model.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 转录分块与覆盖统计。
 *
 * 覆盖范围必须按消息精确统计：只有一条消息的全部片段都成功，它才算「已经被覆盖」。
 * 否则 summarizedMessageCount 会虚高，中间那段内容既不在摘要里、也不在最后几条原文里。
 */
class TranscriptChunkerTest {

    private fun message(index: Int, content: String) = MessageEntity(
        id = "m$index",
        conversationId = "c1",
        role = MessageRole.USER,
        content = content,
        createdAt = index.toLong(),
    )

    @Test
    fun `chunks cover every message exactly once`() {
        val messages = (1..10).map { message(it, "第 $it 条") }

        val chunks = toChunks(messages, 40) { it.content }

        assertTrue("内容太长必须切开", chunks.size > 1)
        assertEquals(10, chunks.sumOf { it.coveredMessages })
    }

    @Test
    fun `an oversized message is split but still counted once`() {
        val messages = listOf(
            message(1, "甲".repeat(300)),
            message(2, "乙"),
        )

        val chunks = toChunks(messages, 100) { it.content }

        assertEquals(2, chunks.sumOf { it.coveredMessages })
    }

    @Test
    fun `covered prefix stops at the first failed chunk`() {
        val chunks = listOf(
            TranscriptChunk("a", 3),
            TranscriptChunk("b", 4),
            TranscriptChunk("c", 5),
        )

        // 第 2 块失败：只认第 1 块覆盖的 3 条
        assertEquals(3, coveredPrefix(chunks, listOf("x", null, "z")))
        // 全部成功：3 + 4 + 5
        assertEquals(12, coveredPrefix(chunks, listOf("x", "y", "z")))
        // 第 1 块失败：一条都不能算
        assertEquals(0, coveredPrefix(chunks, listOf(null, "y", "z")))
    }

    @Test
    fun `render decides whether attachments are expanded`() {
        val messages = listOf(message(1, "预览"))

        val withoutAttachment = toChunks(messages, 100) { it.content }
        val withAttachment = toChunks(messages, 100) { it.content + "（附件全文）" }

        assertEquals("预览", withoutAttachment.first().text)
        assertEquals("预览（附件全文）", withAttachment.first().text)
    }
}
