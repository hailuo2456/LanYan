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
        val lastUser = prepared.messages.last()

        assertFalse("摘要不能进系统提示词，否则每次重写都会打废前缀缓存", system.contains("较早内容的完整记录"))
        assertTrue("摘要应随本轮问题一起放在请求末尾", lastUser.content.contains("较早内容的完整记录"))
        assertTrue(lastUser.content.contains("# 主题"))
        assertFalse(lastUser.content.contains("旧版提示词"))
        assertFalse(lastUser.content.contains("【原文转录（节选）】"))
    }

    /**
     * 回归测试：摘要重写不能改变系统提示词。
     *
     * DeepSeek 的硬盘缓存按前缀匹配，系统提示词一变，整段历史的缓存全部失效
     * （命中价与未命中价差约 50 倍）。摘要每 10~12 条消息就会重写一次，
     * 所以它必须待在请求末尾，不能进系统提示词。
     */
    @Test
    fun `rewriting the summary must not change the system prompt`() = runTest {
        val engine = MemoryEngine(MemoryRepository(FakeMemoryDao()))
        val messages = listOf(
            MessageEntity(
                id = "m1",
                conversationId = "c1",
                role = MessageRole.USER,
                content = "问题",
                status = DeliveryStatus.COMPLETE,
                createdAt = 1,
            ),
        )

        val before = engine.prepare(
            ConversationEntity(id = "c1", title = "对话", summary = "旧摘要", summarizedMessageCount = 10),
            messages,
            ApiSettings(memoryEnabled = false),
        )
        val after = engine.prepare(
            ConversationEntity(id = "c1", title = "对话", summary = "新摘要", summarizedMessageCount = 20),
            messages,
            ApiSettings(memoryEnabled = false),
        )

        assertEquals(
            "摘要变化时系统提示词必须逐字不变，否则历史前缀缓存全部失效",
            before.messages.first().content,
            after.messages.first().content,
        )
        assertTrue("新摘要必须出现在请求里", after.messages.last().content.contains("新摘要"))
    }

    /**
     * 原文窗口由调用方决定，引擎不再二次裁剪。
     *
     * 以前引擎固定取「最近 N 条」：每轮丢掉最前面几条历史，请求前缀整体错位，
     * DeepSeek 的前缀缓存几乎全部落空（命中价约为未命中价的 1/50）。
     * 现在由 ChatRepository.contextWindow 组装锚定窗口（起点固定在摘要边界），
     * 引擎给多少条就用多少条。
     */
    @Test
    fun `engine keeps the window it is given instead of re-trimming`() = runTest {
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

        assertEquals("引擎不应再按「近期消息数」裁剪窗口", 30, history.size)
        assertTrue("窗口起点必须是调用方给的第一条", history.first().content.startsWith("第 1 条"))
        // 摘要/大纲挂在最后一条用户消息末尾，原文本身必须一字不动。
        assertTrue(history.last().content.startsWith("第 30 条"))
        assertTrue("会话上下文应附在最后一条用户消息上", history.last().content.contains("系统提供的会话上下文"))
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

        val prepared = engine.prepare(conversation, messages, ApiSettings(memoryEnabled = false))
        val system = prepared.messages.first().content
        val lastUser = prepared.messages.last()

        assertFalse(system.contains("可能已过期"))
        assertTrue(lastUser.content.contains("可能已过期"))
        assertTrue(lastUser.content.contains("# 旧大纲"))
        assertFalse("过期的旧大纲不能说成权威完整记录", lastUser.content.contains("权威"))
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

    /**
     * 用户在对话设置里手改过历史提示词：必须原样注入，不能再套自动措辞。
     *
     * 以前 outlinePrompt 只是「是否走大纲模式」的开关，注入文本每次都从 summary 重新拼，
     * 用户改了不生效 —— 这条测试锁住「改了就要算数」。
     */
    @Test
    fun `user edited outline prompt is injected verbatim`() = runTest {
        val engine = MemoryEngine(MemoryRepository(FakeMemoryDao()))
        val conversation = ConversationEntity(
            id = "c1",
            title = "长对话",
            summary = "# 自动大纲",
            outlinePrompt = "我亲手写的历史提示词：只关心部署脚本",
            outlinePromptCustom = true,
            summarizedMessageCount = 40,
        )
        val messages = listOf(
            MessageEntity(
                id = "m1",
                conversationId = "c1",
                role = MessageRole.USER,
                content = "上次说的部署脚本呢",
                status = DeliveryStatus.COMPLETE,
                createdAt = 1,
            ),
        )

        val prepared = engine.prepare(conversation, messages, ApiSettings(memoryEnabled = false))
        val system = prepared.messages.first().content
        val lastUser = prepared.messages.last()

        assertTrue("手改的内容必须原样注入", lastUser.content.contains("我亲手写的历史提示词：只关心部署脚本"))
        assertFalse("手改后不再套自动措辞", lastUser.content.contains("较早内容的完整记录"))
        assertFalse("手改的内容同样不能进系统提示词", system.contains("我亲手写的历史提示词"))
    }
}
