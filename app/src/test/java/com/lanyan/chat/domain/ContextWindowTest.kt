package com.lanyan.chat.domain

import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.model.DeliveryStatus
import com.lanyan.chat.data.model.MessageRole
import com.lanyan.chat.data.repository.ChatRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 锚定窗口：请求前缀必须跨轮稳定。
 *
 * DeepSeek 的硬盘缓存按「逐字一致的前缀」命中，命中价约为未命中价的 1/50。
 * 滑动窗口（每轮丢掉最前面几条历史）会让请求前缀整体错位，缓存几乎全部落空 ——
 * 官方文档把「客户端裁剪上下文时删掉最前面的历史」列为缓存未命中的首要原因。
 *
 * 正确做法：窗口起点固定在摘要边界，之后只增不减。
 */
class ContextWindowTest {
    private val conversationDao = FakeConversationDao()
    private val messageDao = FakeMessageDao()
    private val repository = ChatRepository(conversationDao, messageDao)

    private fun addMessages(count: Int, startIndex: Int = 0, failed: Boolean = false) {
        repeat(count) { offset ->
            val index = startIndex + offset
            messageDao.rows += MessageEntity(
                id = "m$index",
                conversationId = "c1",
                role = MessageRole.USER,
                content = "消息 $index",
                status = if (failed) DeliveryStatus.ERROR else DeliveryStatus.COMPLETE,
                createdAt = index.toLong(),
            )
        }
    }

    @Test
    fun `window start stays fixed while the summary anchor is unchanged`() = runTest {
        addMessages(30)

        val first = repository.contextWindow("c1", coveredCount = 20, buffer = 4)
        // 摘要边界没变，窗口起点必须不动
        addMessages(2, startIndex = 30)
        val second = repository.contextWindow("c1", coveredCount = 20, buffer = 4)

        assertEquals("摘要边界不变时窗口起点必须固定", first.first().id, second.first().id)
        assertTrue("窗口只增不减", second.size > first.size)
        assertEquals(
            "上一轮的内容必须逐字出现在这一轮的开头",
            first.map { it.content },
            second.take(first.size).map { it.content },
        )
    }

    @Test
    fun `a failed message does not shift the window start`() = runTest {
        addMessages(30)
        val first = repository.contextWindow("c1", coveredCount = 20, buffer = 4)

        // 失败的消息不计入上下文，它的出现不能把窗口起点带偏
        addMessages(1, startIndex = 30, failed = true)
        val second = repository.contextWindow("c1", coveredCount = 20, buffer = 4)

        assertEquals("失败的消息不该影响窗口起点", first.first().id, second.first().id)
    }

    @Test
    fun `without a summary anchor the window still grows from the beginning`() = runTest {
        addMessages(10)
        val first = repository.contextWindow("c1", coveredCount = 0, buffer = 4)

        addMessages(3, startIndex = 10)
        val second = repository.contextWindow("c1", coveredCount = 0, buffer = 4)

        assertEquals("没有摘要锚点时窗口起点也要固定", first.first().id, second.first().id)
        assertEquals(13, second.size)
    }

    @Test
    fun `the window never exceeds the hard cap`() = runTest {
        addMessages(200)

        val window = repository.contextWindow("c1", coveredCount = 0, buffer = 4)

        assertTrue("窗口必须有上限，否则长对话会撑爆上下文", window.size <= ChatRepository.MAX_CONTEXT_WINDOW)
    }
}
