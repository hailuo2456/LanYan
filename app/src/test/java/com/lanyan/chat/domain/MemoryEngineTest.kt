package com.lanyan.chat.domain

import com.lanyan.chat.data.local.ConversationEntity
import com.lanyan.chat.data.local.MemoryEntity
import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.model.ApiSettings
import com.lanyan.chat.data.model.DeliveryStatus
import com.lanyan.chat.data.model.MemoryCategory
import com.lanyan.chat.data.model.MessageRole
import com.lanyan.chat.data.repository.MemoryRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryEngineTest {
    @Test
    fun `outline is injected on demand as compact context without old transcript excerpt`() = runTest {
        val engine = MemoryEngine(MemoryRepository(FakeMemoryDao()))
        val conversation = ConversationEntity(
            id = "c1",
            title = "长对话",
            summary = "# 主题\n- 关键结论",
            outlinePrompt = "旧版提示词：20k 原文节选",
            summarizedMessageCount = 40,
        )
        val messages = listOf(
            MessageEntity(
                id = "m1",
                conversationId = "c1",
                role = MessageRole.USER,
                content = "刚才的结论是什么？",
                status = DeliveryStatus.COMPLETE,
                createdAt = 1,
            ),
        )

        val prepared = engine.prepare(conversation, messages, ApiSettings(memoryEnabled = false))
        val system = prepared.messages.first().content

        assertTrue(system.contains("较早内容的完整记录"))
        assertTrue(system.contains("# 主题"))
        assertFalse(system.contains("旧版提示词"))
        assertFalse(system.contains("【原文转录（节选）】"))
    }

    /** 长会话不能只剩 4 条原文：必须按「近期消息数」保留最近的原文。 */
    @Test
    fun `long conversation keeps the most recent raw messages`() = runTest {
        val engine = MemoryEngine(MemoryRepository(FakeMemoryDao()))
        val conversation = ConversationEntity(
            id = "c1",
            title = "长对话",
            summary = "# 大纲",
            outlinePrompt = "大纲上下文",
            summarizedMessageCount = 400,
        )
        val messages = (1..30).map { index ->
            MessageEntity(
                id = "m$index",
                conversationId = "c1",
                role = if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT,
                content = "第 $index 条",
                status = DeliveryStatus.COMPLETE,
                createdAt = index.toLong(),
            )
        }

        val prepared = engine.prepare(conversation, messages, ApiSettings(contextMessages = 12, memoryEnabled = false))
        val history = prepared.messages.drop(1)

        assertEquals(12, history.size)
        assertEquals("第 19 条", history.first().content)
        assertEquals("第 30 条", history.last().content)
    }

    /**
     * 长期记忆不能进系统提示词：它每轮都可能变，一旦变化整段历史的前缀缓存全部失效。
     * 记忆块附加在最后一条用户消息末尾，系统提示词保持逐字不变。
     */
    @Test
    fun `memories go to the last user message so the system prompt stays stable`() = runTest {
        val memoryDao = FakeMemoryDao()
        memoryDao.rows += MemoryEntity(
            category = MemoryCategory.PROJECT,
            content = "用户正在开发记账 App",
            importance = 4,
            createdAt = 1,
            updatedAt = 1,
        )
        val engine = MemoryEngine(MemoryRepository(memoryDao))
        val conversation = ConversationEntity(id = "c1", title = "对话")
        val messages = listOf(
            MessageEntity(
                id = "m1",
                conversationId = "c1",
                role = MessageRole.USER,
                content = "我的项目进展如何",
                status = DeliveryStatus.COMPLETE,
                createdAt = 1,
            ),
        )

        val prepared = engine.prepare(conversation, messages, ApiSettings(memoryEnabled = true))
        val system = prepared.messages.first().content
        val lastUser = prepared.messages.last()

        assertFalse("记忆不应出现在系统提示词里", system.contains("长期用户记忆"))
        assertEquals(MessageRole.USER, lastUser.role)
        assertTrue("记忆应附加在最后一条用户消息末尾", lastUser.content.contains("长期用户记忆"))
        assertTrue(lastUser.content.contains("记账 App"))
        assertTrue(lastUser.content.startsWith("我的项目进展如何"))
    }
}
