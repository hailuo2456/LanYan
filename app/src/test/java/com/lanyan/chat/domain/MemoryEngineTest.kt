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
import java.io.File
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
                content = "记账 App 的项目进展如何",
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
        assertTrue(lastUser.content.startsWith("记账 App 的项目进展如何"))
    }

    /** 编辑消息后旧大纲仍在（summarizedMessageCount 被归零），此时不能再说「权威完整记录」。 */
    @Test
    fun `stale outline is marked as reference only`() = runTest {
        val engine = MemoryEngine(MemoryRepository(FakeMemoryDao()))
        val conversation = ConversationEntity(
            id = "c1",
            title = "长对话",
            summary = "# 旧大纲",
            outlinePrompt = "旧提示词",
            summarizedMessageCount = 0,
        )
        val messages = listOf(
            MessageEntity(
                id = "m1",
                conversationId = "c1",
                role = MessageRole.USER,
                content = "改过的问题",
                status = DeliveryStatus.COMPLETE,
                createdAt = 1,
            ),
        )

        val system = engine.prepare(conversation, messages, ApiSettings(memoryEnabled = false))
            .messages.first().content

        assertTrue(system.contains("可能已过期"))
        assertTrue(system.contains("# 旧大纲"))
        assertFalse("过期的旧大纲不能说成权威完整记录", system.contains("权威"))
    }

    /** 附件预算从最新消息倒着分：旧的大附件不能把刚上传的附件挤掉。 */
    @Test
    fun `attachment budget is allocated newest first`() = runTest {
        val dir = File(System.getProperty("java.io.tmpdir") ?: ".", "lanyan-test-${System.nanoTime()}")
        dir.mkdirs()
        val oldFile = File(dir, "old.txt")
        val newFile = File(dir, "new.txt")
        try {
            oldFile.writeText("旧".repeat(120_000))
            newFile.writeText("新上传附件的内容")
            val engine = MemoryEngine(MemoryRepository(FakeMemoryDao()), AttachmentReader())
            val conversation = ConversationEntity(id = "c1", title = "对话")
            val messages = listOf(
                MessageEntity(
                    id = "m1",
                    conversationId = "c1",
                    role = MessageRole.USER,
                    content = "看这个旧文件",
                    status = DeliveryStatus.COMPLETE,
                    attachmentPaths = oldFile.absolutePath,
                    createdAt = 1,
                ),
                MessageEntity(
                    id = "m2",
                    conversationId = "c1",
                    role = MessageRole.ASSISTANT,
                    content = "收到",
                    status = DeliveryStatus.COMPLETE,
                    createdAt = 2,
                ),
                MessageEntity(
                    id = "m3",
                    conversationId = "c1",
                    role = MessageRole.USER,
                    content = "再看这个新文件",
                    status = DeliveryStatus.COMPLETE,
                    attachmentPaths = newFile.absolutePath,
                    createdAt = 3,
                ),
            )

            val prepared = engine.prepare(conversation, messages, ApiSettings(contextMessages = 12, memoryEnabled = false))
            val lastUser = prepared.messages.last()

            assertTrue("最新附件必须被展开", lastUser.content.contains("新上传附件的内容"))
            assertTrue(lastUser.content.contains("new.txt"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
