package com.lanyan.chat.domain

import com.lanyan.chat.data.local.MemoryEntity
import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.model.ApiSettings
import com.lanyan.chat.data.model.DeliveryStatus
import com.lanyan.chat.data.model.MemoryCategory
import com.lanyan.chat.data.model.MessageRole
import com.lanyan.chat.data.repository.ChatRepository
import com.lanyan.chat.data.repository.MemoryRepository
import kotlinx.coroutines.test.runTest
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryConsolidatorTest {
    private val conversationDao = FakeConversationDao()
    private val messageDao = FakeMessageDao()
    private val memoryDao = FakeMemoryDao()
    private val gateway = FakeModelGateway()
    private val chatRepository = ChatRepository(conversationDao, messageDao)
    private val memoryRepository = MemoryRepository(memoryDao)
    private val consolidator = MemoryConsolidator(
        memoryRepository,
        chatRepository,
        gateway,
        FakeOutlineTranscriptStore(),
    )

    // ---------- 记忆提取 ----------

    @Test
    fun `explicit remember instruction becomes a high importance fact`() = runTest {
        consolidator.learnFromTurn("请记住我的项目代号是 Caspian", "c1")

        val saved = memoryDao.getAll().single()
        assertEquals(MemoryCategory.FACT, saved.category)
        assertEquals("我的项目代号是 Caspian", saved.content)
        assertEquals(5, saved.importance)
        assertEquals("c1", saved.sourceConversationId)
    }

    @Test
    fun `name residence job and preference are captured with right categories`() = runTest {
        consolidator.learnFromTurn(
            "我叫小林。我住在杭州。我的职业是产品经理。我喜欢简洁直接的回答。",
            "c1",
        )

        val byContent = memoryDao.getAll().associateBy { it.content }
        assertTrue(byContent.containsKey("用户的名字是小林"))
        assertTrue(byContent.containsKey("用户居住在杭州"))
        assertTrue(byContent.containsKey("用户的职业是产品经理"))
        assertTrue(byContent.containsKey("用户喜欢或偏好简洁直接的回答"))

        assertEquals(MemoryCategory.PROFILE, byContent.getValue("用户的名字是小林").category)
        assertEquals(MemoryCategory.PREFERENCE, byContent.getValue("用户喜欢或偏好简洁直接的回答").category)
    }

    @Test
    fun `project and standing instruction are separated`() = runTest {
        consolidator.learnFromTurn("我正在开发一个记账 App。以后请用英文回答。", "c1")

        val contents = memoryDao.getAll().map { it.content }
        assertTrue(contents.any { it.startsWith("用户正在进行") })
        assertTrue(contents.any { it.startsWith("用户希望助手始终") })
    }

    @Test
    fun `neutral text extracts nothing`() = runTest {
        val changes = consolidator.learnFromTurn("今天天气不错，随便聊聊。", "c1")

        assertEquals(0, changes)
        assertTrue(memoryDao.getAll().isEmpty())
    }

    @Test
    fun `nickname sentence is not stored as profile memory`() = runTest {
        consolidator.learnFromTurn("他叫我爸爸，我叫你怎么又熬夜，我的名字是不是重点", "c1")

        assertTrue(
            "不应把整句话当成名字：${memoryDao.getAll().map { it.content }}",
            memoryDao.getAll().none { it.content.startsWith("用户的名字是") },
        )
    }

    @Test
    fun `duplicate memory is not inserted twice`() = runTest {
        consolidator.learnFromTurn("请记住我的生日是一月一日", "c1")
        val changes = consolidator.learnFromTurn("请记住我的生日是一月一日", "c2")

        assertEquals(1, memoryDao.getAll().size)
        // 内容完全相同、分类相同、相似度超阈值，属于重复，不算变更
        assertTrue(changes == 0 || changes == 1)
    }

    @Test
    fun `similar memory updates existing row instead of adding another`() = runTest {
        consolidator.learnFromTurn("我喜欢简洁的回答", "c1")
        val before = memoryDao.getAll().size

        consolidator.learnFromTurn("我喜欢简洁直接的回答", "c2")

        assertEquals("相似记忆应该合并而不是新增", before, memoryDao.getAll().size)
        assertTrue(memoryDao.getAll().single().content.contains("简洁直接"))
    }

    @Test
    fun `extracted content is trimmed and length capped`() = runTest {
        val longTail = "细节".repeat(200)
        consolidator.learnFromTurn("请记住$longTail", "c1")

        val saved = memoryDao.getAll().single()
        assertTrue("内容应被截断到 180 字以内，实际 ${saved.content.length}", saved.content.length <= 180)
        assertFalse(saved.content.endsWith("。"))
    }

    // ---------- 摘要 ----------

    @Test
    fun `short conversation does not trigger summarization`() = runTest {
        val conversation = conversation(id = "c1")
        repeat(5) { index -> messageDao.upsert(turn("c1", index)) }

        val summarized = consolidator.summarizeIfNeeded("c1", ApiSettings())

        assertFalse(summarized)
        assertTrue("不该调用模型", gateway.calls.isEmpty())
        assertEquals(0, conversationDao.get("c1")!!.summarizedMessageCount)
        assertEquals(0, conversation.summarizedMessageCount)
    }

    @Test
    fun `force regenerates summary even below the interval`() = runTest {
        conversation(id = "c1")
        repeat(6) { index -> messageDao.upsert(turn("c1", index)) }

        assertFalse("未到间隔时不会自动生成", consolidator.summarizeIfNeeded("c1", ApiSettings()))
        val summarized = consolidator.summarizeIfNeeded("c1", ApiSettings(), force = true)

        assertTrue(summarized)
        assertEquals("模拟摘要", conversationDao.get("c1")!!.summary)
    }

    @Test
    fun `regenerate summary rewrites from scratch even when up to date`() = runTest {
        conversation(id = "c1")
        repeat(20) { index -> messageDao.upsert(turn("c1", index)) }
        assertTrue(consolidator.summarizeIfNeeded("c1", ApiSettings()))
        assertEquals("模拟摘要", conversationDao.get("c1")!!.summary)

        gateway.nextReply = "新的摘要"
        val regenerated = consolidator.regenerateSummary("c1", ApiSettings())

        assertTrue(regenerated)
        assertEquals("新的摘要", conversationDao.get("c1")!!.summary)
    }

    @Test
    fun `forty messages fold the early ones and keep the recent four`() = runTest {
        conversation(id = "c1")
        repeat(20) { index -> messageDao.upsert(turn("c1", index)) }

        val summarized = consolidator.summarizeIfNeeded("c1", ApiSettings())

        assertTrue(summarized)
        val stored = conversationDao.get("c1")!!
        // 20 条消息，保留最近 4 条原文，其余 16 条进摘要
        assertEquals(16, stored.summarizedMessageCount)
        assertEquals("模拟摘要", stored.summary)
    }

    /**
     * 回归测试：失败的消息（ERROR）在存储里保留了半截内容。
     *
     * MemoryConsolidator 统计摘要条数时按「有内容」过滤，把这些半截回复也算进了
     * summarizedMessageCount；但 MemoryEngine 构造上下文时只认 COMPLETE，
     * 会把它们排除掉。两边口径不一致，drop(index) 就会多跳过若干条正常消息，
     * 表现为「上下文凭空少了几轮」。
     *
     * 场景：4 条失败 + 12 条成功 → 触发摘要 → 再聊 6 条。
     * 正确结果应是保留 10 条有效消息，而不是 6 条。
     */
    @Test
    fun `error messages must not eat into the context window`() = runTest {
        conversation(id = "c1")
        repeat(4) { index ->
            messageDao.upsert(
                turn("c1", index, status = DeliveryStatus.ERROR, content = "失败$index"),
            )
        }
        repeat(12) { index -> messageDao.upsert(turn("c1", 100 + index)) }

        consolidator.summarizeIfNeeded("c1", ApiSettings())

        // 摘要之后再聊几轮
        repeat(6) { index -> messageDao.upsert(turn("c1", 200 + index)) }

        val engine = MemoryEngine(memoryRepository)
        val prompt = engine.prepare(
            conversation = conversationDao.get("c1")!!,
            messages = messageDao.getForConversation("c1"),
            settings = ApiSettings(contextMessages = 50),
        )

        val contextTurns = prompt.messages.drop(1)
        // 上下文按「近期消息数」保留最近的有效原文：12 + 6 = 18 条，失败消息不进上下文
        assertEquals(
            "上下文应保留 18 条有效消息（失败的 4 条不算），实际 ${contextTurns.size} 条",
            18,
            contextTurns.size,
        )
        assertFalse("失败的消息不应进入上下文", contextTurns.any { it.content.startsWith("失败") })
        // 摘要计数只应统计 COMPLETE 消息：12 条有效消息保留 4 条，其余 8 条进摘要
        assertEquals(8, conversationDao.get("c1")!!.summarizedMessageCount)
    }

    /** 带图片的消息不能让后续摘要永久停住（旧 pin 逻辑的回归测试）。 */
    @Test
    fun `image message does not freeze summarization`() = runTest {
        conversation("c1")
        repeat(12) { index ->
            val message = if (index == 4) {
                turn("c1", index).copy(imagePaths = "/tmp/pic.jpg")
            } else {
                turn("c1", index)
            }
            messageDao.upsert(message)
        }

        assertTrue(consolidator.summarizeIfNeeded("c1", ApiSettings()))
        assertEquals(8, conversationDao.get("c1")!!.summarizedMessageCount)

        repeat(12) { index -> messageDao.upsert(turn("c1", 100 + index)) }
        assertTrue("带图消息之后的摘要必须能继续推进", consolidator.summarizeIfNeeded("c1", ApiSettings()))
        assertEquals(20, conversationDao.get("c1")!!.summarizedMessageCount)
    }

    /**
     * 回归测试：摘要必须覆盖「本次要折叠的全部消息」。
     *
     * 旧实现把待摘要文本 .take(12_000) 硬截断，却把 summarizedMessageCount 写成 end。
     * 于是「开头 1.2 万字符之外、最后 contextMessages 条原文之前」那一整段既不在摘要里、
     * 也不在原文里，而且后续摘要只从 end 往后推进，那个洞永远补不上 —— 用户反馈的
     * 「迁移过来就记不起最近聊的内容」正是这个洞。
     */
    @Test
    fun `summary must cover the whole range not just the first 12000 chars`() = runTest {
        conversation(id = "c1")
        repeat(20) { index ->
            messageDao.upsert(turn("c1", index, content = "消息$index-" + "填".repeat(2000)))
        }

        assertTrue(consolidator.summarizeIfNeeded("c1", ApiSettings()))

        val prompts = gateway.calls.joinToString("\n") { call -> call.joinToString("\n") { it.content } }
        assertTrue("摘要输入应包含最早的消息", prompts.contains("消息0-"))
        assertTrue(
            "摘要输入必须覆盖到最后一条被折叠的消息（旧的 12000 字符截断会漏掉它）",
            prompts.contains("消息15-"),
        )
        assertEquals(16, conversationDao.get("c1")!!.summarizedMessageCount)
    }

    /**
     * 回归测试：摘要/大纲必须看到长文本附件的全文，而不是 500 字预览。
     *
     * 超长消息入库时正文会被转成自动附件，content 只留 500 字预览。
     * 摘要/大纲不把附件全文读回来，那条消息的内容就只剩开头几百字 ——
     * 「覆盖了全部消息」名不副实，长消息的结论会被整段丢掉。
     */
    @Test
    fun `transcript must include the full text of long message attachments`() = runTest {
        val dir = File(System.getProperty("java.io.tmpdir") ?: ".", "lanyan-attach-${System.nanoTime()}")
        dir.mkdirs()
        val file = File(dir, "长文本_自动_test.txt")
        file.writeText("完整正文".repeat(2000))
        try {
            conversation(id = "c1")
            messageDao.upsert(
                MessageEntity(
                    id = "m0",
                    conversationId = "c1",
                    role = MessageRole.ASSISTANT,
                    content = "前 500 字预览…（内容过长，完整内容已保存为附件）",
                    createdAt = 0,
                    attachmentPaths = file.absolutePath,
                ),
            )
            repeat(12) { index -> messageDao.upsert(turn("c1", 100 + index)) }

            val withReader = MemoryConsolidator(
                memoryRepository,
                chatRepository,
                gateway,
                FakeOutlineTranscriptStore(),
                AttachmentReader(),
            )
            assertTrue(withReader.summarizeIfNeeded("c1", ApiSettings()))

            val sent = gateway.calls.joinToString("\n") { call -> call.joinToString("\n") { it.content } }
            assertTrue("摘要输入必须包含附件里的完整正文", sent.contains("完整正文".repeat(50)))
        } finally {
            dir.deleteRecursively()
        }
    }

    /** 回归测试：某个分块失败时，不能把没被摘要覆盖的消息算进 summarizedMessageCount。 */
    @Test
    fun `failed summary chunk must not advance the covered count`() = runTest {
        conversation(id = "c1")
        repeat(20) { index ->
            messageDao.upsert(turn("c1", index, content = "消息$index-" + "填".repeat(2000)))
        }
        gateway.failChunkNumbers = setOf(1)

        assertTrue(consolidator.summarizeIfNeeded("c1", ApiSettings()))

        val stored = conversationDao.get("c1")!!
        assertEquals("第 1 段失败时不能声称覆盖了任何消息", 0, stored.summarizedMessageCount)
        assertTrue("已成功分块的要点仍应保留下来", stored.summary.isNotBlank())
    }

    private suspend fun conversation(id: String) = com.lanyan.chat.data.local.ConversationEntity(
        id = id,
        title = "测试会话",
    ).also { conversationDao.upsert(it) }

    private fun turn(
        conversationId: String,
        index: Int,
        status: DeliveryStatus = DeliveryStatus.COMPLETE,
        content: String = "第 $index 条消息",
    ) = MessageEntity(
        id = "m$index",
        conversationId = conversationId,
        role = if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT,
        content = content,
        createdAt = index.toLong(),
        status = status,
    )
}
