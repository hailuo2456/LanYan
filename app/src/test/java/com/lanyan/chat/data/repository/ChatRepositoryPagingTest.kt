package com.lanyan.chat.data.repository

import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.model.DeliveryStatus
import com.lanyan.chat.data.model.MessageRole
import com.lanyan.chat.domain.FakeConversationDao
import com.lanyan.chat.domain.FakeMessageDao
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 分页读取：长会话不再用一条 `SELECT *` 读全量，
 * 避免结果集超出 CursorWindow 时在并发写入下崩溃。
 */
class ChatRepositoryPagingTest {
    private val conversationDao = FakeConversationDao()
    private val messageDao = FakeMessageDao()
    private val repository = ChatRepository(conversationDao, messageDao)

    private fun seed(count: Int) {
        repeat(count) { index ->
            messageDao.rows += MessageEntity(
                id = "m$index".padStart(4, '0'),
                conversationId = "c1",
                role = if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT,
                content = "内容 $index",
                createdAt = index.toLong(),
                status = DeliveryStatus.COMPLETE,
            )
        }
    }

    @Test
    fun `recent window returns the newest messages in ascending order`() = runTest {
        seed(200)

        val window = repository.recentMessages("c1", 60)

        assertEquals(60, window.size)
        assertEquals("内容 140", window.first().content)
        assertEquals("内容 199", window.last().content)
        assertTrue("必须按时间正序", window.zipWithNext().all { (a, b) -> a.createdAt <= b.createdAt })
    }

    @Test
    fun `keyset paging walks backwards without gaps or duplicates`() = runTest {
        seed(200)

        val first = repository.recentMessages("c1", 80)
        val oldest = first.first()
        val older = repository.messagesBefore("c1", oldest.createdAt, oldest.id, 80)

        assertEquals(80, older.size)
        assertEquals("内容 40", older.first().content)
        assertEquals("内容 119", older.last().content)
        assertEquals(0, older.count { it.id in first.map { m -> m.id } })
    }

    @Test
    fun `full load returns every message in order`() = runTest {
        seed(250)

        val all = repository.currentMessages("c1")

        assertEquals(250, all.size)
        assertEquals("内容 0", all.first().content)
        assertEquals("内容 249", all.last().content)
        assertEquals(250, repository.countMessages("c1"))
    }

    @Test
    fun `oversized reasoning is clamped when saving`() = runTest {
        val message = MessageEntity(
            id = "m1",
            conversationId = "c1",
            role = MessageRole.ASSISTANT,
            content = "回答",
            reasoning = "思".repeat(50_000),
        )

        repository.saveMessage(message)

        val stored = messageDao.get("m1")!!
        assertTrue(stored.reasoning.length <= com.lanyan.chat.data.local.LongMessageText.MAX_REASONING_CHARS + 40)
    }

    /** 助手回复（updateMessage）同样要过正文上限，不能只拦用户输入。 */
    @Test
    fun `oversized assistant reply content is clamped when updating`() = runTest {
        repository.saveMessage(
            MessageEntity(
                id = "m1",
                conversationId = "c1",
                role = MessageRole.ASSISTANT,
                content = "",
                status = DeliveryStatus.STREAMING,
            ),
        )
        val huge = "回".repeat(com.lanyan.chat.data.local.LongMessageText.MAX_INLINE_CHARS + 5_000)

        repository.updateMessage(messageDao.get("m1")!!.copy(content = huge, status = DeliveryStatus.COMPLETE))

        val stored = messageDao.get("m1")!!
        assertTrue(
            "正文应被截到上限附近，实际 ${stored.content.length}",
            stored.content.length <= com.lanyan.chat.data.local.LongMessageText.MAX_INLINE_CHARS + 40,
        )
    }
}
