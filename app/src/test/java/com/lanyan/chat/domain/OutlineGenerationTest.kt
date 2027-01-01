package com.lanyan.chat.domain

import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.model.ApiSettings
import com.lanyan.chat.data.model.DeliveryStatus
import com.lanyan.chat.data.model.MessageRole
import com.lanyan.chat.data.repository.ChatRepository
import com.lanyan.chat.data.repository.MemoryRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 长会话大纲机制：
 * 用户消息超过 30 轮时自动生成大纲、原文转录与注入系统提示词的提示词。
 */
class OutlineGenerationTest {
    private val conversationDao = FakeConversationDao()
    private val messageDao = FakeMessageDao()
    private val memoryDao = FakeMemoryDao()
    private val gateway = FakeModelGateway(reply = "# 大纲\n- 要点一")
    private val transcriptStore = FakeOutlineTranscriptStore()
    private val chatRepository = ChatRepository(conversationDao, messageDao)
    private val memoryRepository = MemoryRepository(memoryDao)
    private val consolidator = MemoryConsolidator(
        memoryRepository,
        chatRepository,
        gateway,
        transcriptStore,
    )

    private fun addRounds(rounds: Int) {
        repeat(rounds) { index ->
            messageDao.rows += MessageEntity(
                id = "u$index",
                conversationId = "c1",
                role = MessageRole.USER,
                content = "用户问题 $index",
                createdAt = index * 2L,
            )
            messageDao.rows += MessageEntity(
                id = "a$index",
                conversationId = "c1",
                role = MessageRole.ASSISTANT,
                content = "助手回答 $index",
                createdAt = index * 2L + 1,
            )
        }
    }

    /** 每条约 1500 字符、约 9.3 万字，用于切成多个 24000 字分块的测试。 */
    private fun addLongRounds(rounds: Int) {
        repeat(rounds) { index ->
            messageDao.rows += MessageEntity(
                id = "u$index",
                conversationId = "c1",
                role = MessageRole.USER,
                content = "问".repeat(1500),
                createdAt = index * 2L,
            )
            messageDao.rows += MessageEntity(
                id = "a$index",
                conversationId = "c1",
                role = MessageRole.ASSISTANT,
                content = "答".repeat(1500),
                createdAt = index * 2L + 1,
            )
        }
    }

    private suspend fun prepareConversation() {
        conversationDao.upsert(
            com.lanyan.chat.data.local.ConversationEntity(id = "c1", title = "长对话"),
        )
    }

    @Test
    fun `short conversation does not trigger outline`() = runTest {
        prepareConversation()
        addRounds(30) // 30 轮：未超过阈值

        val generated = consolidator.generateOutlineIfNeeded("c1", ApiSettings())

        assertFalse(generated)
        assertTrue("不应调用模型", gateway.calls.isEmpty())
        assertEquals("", conversationDao.get("c1")!!.summary)
    }

    @Test
    fun `conversation over 30 rounds generates outline transcript and prompt`() = runTest {
        prepareConversation()
        addRounds(31)

        val generated = consolidator.generateOutlineIfNeeded("c1", ApiSettings())

        assertTrue(generated)
        val conversation = conversationDao.get("c1")!!
        assertEquals("# 大纲\n- 要点一", conversation.summary)
        // 完整转录写文件，数据库不再存全文
        val transcript = transcriptStore.read("c1")
        assertNotNull(transcript)
        assertTrue("原文转录应包含全部对话", transcript!!.contains("用户：用户问题 0"))
        assertTrue(transcript.contains("助手：助手回答 30"))
        assertEquals("", conversation.transcript)
        assertTrue("提示词应包含较早内容的权威记录", conversation.outlinePrompt.contains("【本会话较早内容的完整记录（权威）】"))
        assertFalse("不应再把 20k 原文节选塞进每轮提示词", conversation.outlinePrompt.contains("【原文转录（节选）】"))
        assertTrue("应带有按需查看的规则", conversation.outlinePrompt.contains("使用规则"))
        assertTrue("提示词应保持精简", conversation.outlinePrompt.length < 7_000)
        // 折叠掉大部分消息，保留最近 4 条原文
        assertEquals(62 - 4, conversation.summarizedMessageCount)
    }

    @Test
    fun `force regenerates even below threshold`() = runTest {
        prepareConversation()
        addRounds(3)

        val generated = consolidator.generateOutlineIfNeeded("c1", ApiSettings(), force = true)

        assertTrue(generated)
        assertTrue(conversationDao.get("c1")!!.summary.isNotBlank())
    }

    @Test
    fun `auto outline refresh respects long conversation threshold`() = runTest {
        prepareConversation()
        addRounds(3)

        val generated = consolidator.generateOutlineIfNeeded(
            "c1",
            ApiSettings(),
            force = true,
            onlyIfLong = true,
        )

        assertFalse(generated)
        assertTrue("短会话的自动重建不应生成大纲", gateway.calls.isEmpty())
    }

    @Test
    fun `repair normalizes old outline prompt to compact on-demand context`() = runTest {
        prepareConversation()
        addRounds(31)
        val oldPrompt = "【本会话上下文大纲】\n旧大纲\n\n【原文转录（节选）】\n" + "旧原文".repeat(5000)
        conversationDao.upsert(
            conversationDao.get("c1")!!.copy(
                summary = "# 大纲\n- 要点",
                outlinePrompt = oldPrompt,
            ),
        )
        transcriptStore.write("c1", "已有转录")

        consolidator.repairTranscriptsIfMissing()

        val updated = conversationDao.get("c1")!!
        assertEquals(consolidator.buildOutlinePrompt(updated.summary), updated.outlinePrompt)
        assertFalse(updated.outlinePrompt.contains("【原文转录（节选）】"))
        assertTrue(updated.outlinePrompt.length < 7_000)
    }

    @Test
    fun `marking summary stale keeps old summary and outline`() = runTest {
        prepareConversation()
        conversationDao.upsert(
            conversationDao.get("c1")!!.copy(
                summary = "旧大纲",
                outlinePrompt = "旧提示词",
                summarizedMessageCount = 40,
                transcript = "旧转录",
            ),
        )

        chatRepository.markSummaryStale("c1")

        val updated = conversationDao.get("c1")!!
        assertEquals("旧大纲", updated.summary)
        assertEquals("旧提示词", updated.outlinePrompt)
        assertEquals("旧转录", updated.transcript)
        assertEquals(0, updated.summarizedMessageCount)
    }

    @Test
    fun `does not regenerate before refresh interval`() = runTest {
        prepareConversation()
        addRounds(31)
        assertTrue(consolidator.generateOutlineIfNeeded("c1", ApiSettings()))
        val callsAfterFirst = gateway.calls.size

        // 没有新增消息，第二次不应再请求模型
        assertFalse(consolidator.generateOutlineIfNeeded("c1", ApiSettings()))
        assertEquals(callsAfterFirst, gateway.calls.size)
    }

    @Test
    fun `transcript uses placeholders for image and attachment messages`() = runTest {
        val messages = listOf(
            MessageEntity(
                id = "m1", conversationId = "c1", role = MessageRole.USER,
                content = "", imagePaths = "/tmp/a.jpg", createdAt = 1,
            ),
            MessageEntity(
                id = "m2", conversationId = "c1", role = MessageRole.USER,
                content = "", attachmentPaths = "/tmp/b.txt", createdAt = 2,
            ),
        )
        val transcript = consolidator.buildTranscript(messages)
        assertTrue(transcript.contains("用户：（图片）"))
        assertTrue(transcript.contains("用户：（附件）"))
    }

    @Test
    fun `outline prompt is compact and contains on-demand rule`() = runTest {
        val prompt = consolidator.buildOutlinePrompt("# 标题\n- 要点")
        assertTrue(prompt.contains("# 标题"))
        assertTrue(prompt.contains("较早内容的完整记录"))
        assertFalse(prompt.contains("【原文转录（节选）】"))
        assertTrue("必须要求模型在涉及历史时先查记录", prompt.contains("必须先在这份记录里定位"))
        assertTrue(prompt.contains("使用规则"))
    }

    @Test
    fun `full transcript is not truncated`() = runTest {
        val messages = (1..40).map { index ->
            MessageEntity(
                id = "m$index",
                conversationId = "c1",
                role = if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT,
                content = "第${index}条：" + "内容".repeat(300),
                createdAt = index.toLong(),
            )
        }
        val transcript = consolidator.buildTranscript(messages)

        assertTrue("应保留最早的消息", transcript.contains("第1条："))
        assertTrue("应保留最后一条消息", transcript.contains("第40条"))
        assertFalse("不应该再出现截断提示", transcript.startsWith("（较早内容已省略）"))
    }

    @Test
    fun `falls back to database transcript when file write fails`() = runTest {
        prepareConversation()
        addRounds(31)
        transcriptStore.failWrites = true

        assertTrue(consolidator.generateOutlineIfNeeded("c1", ApiSettings()))

        val conversation = conversationDao.get("c1")!!
        assertTrue("写入失败时数据库要有兜底转录", conversation.transcript.isNotBlank())
        assertTrue("兜底转录不能超过安全长度", conversation.transcript.length <= 60_000)
    }

    @Test
    fun `repair rebuilds full transcript file from messages`() = runTest {
        prepareConversation()
        addRounds(31)
        // 模拟旧版：数据库里只有截断转录，文件不存在
        val old = conversationDao.get("c1")!!
        conversationDao.upsert(
            old.copy(summary = "旧大纲", transcript = "（较早内容已省略）\n旧数据"),
        )

        consolidator.repairTranscriptsIfMissing()

        val transcript = transcriptStore.read("c1")
        assertNotNull(transcript)
        assertTrue(transcript!!.contains("用户：用户问题 0"))
        assertTrue(transcript.contains("助手：助手回答 30"))
        assertEquals("", conversationDao.get("c1")!!.transcript)
    }

    @Test
    fun `chunking covers every line`() = runTest {
        val text = (1..100).joinToString("\n") { "第 $it 行内容" }
        val chunks = chunkTranscript(text, 100)

        assertTrue(chunks.size > 1)
        val joined = chunks.joinToString("\n")
        text.split("\n").forEach { line ->
            assertTrue("缺少：$line", joined.contains(line))
        }
    }

    @Test
    fun `long conversation is outlined in chunks`() = runTest {
        prepareConversation()
        // 31 轮，每条约 1500 字符 → 转录远超 24000 字分块上限，需要多次分块
        repeat(31) { index ->
            messageDao.rows += MessageEntity(
                id = "u$index",
                conversationId = "c1",
                role = MessageRole.USER,
                content = "问".repeat(1500),
                createdAt = index * 2L,
            )
            messageDao.rows += MessageEntity(
                id = "a$index",
                conversationId = "c1",
                role = MessageRole.ASSISTANT,
                content = "答".repeat(1500),
                createdAt = index * 2L + 1,
            )
        }

        val generated = consolidator.generateOutlineIfNeeded("c1", ApiSettings())

        assertTrue(generated)
        assertTrue("分块后应有多次模型调用", gateway.calls.size > 1)
        val transcript = transcriptStore.read("c1")
        assertNotNull(transcript)
        assertTrue("完整转录应超过 60k，不能再被截断", transcript!!.length > 60_000)
        assertEquals("", conversationDao.get("c1")!!.transcript)
    }

    @Test
    fun `network abort during outline generation is retried`() = runTest {
        prepareConversation()
        addRounds(31)
        gateway.streamFailuresRemaining = 2

        val generated = consolidator.generateOutlineIfNeeded("c1", ApiSettings())

        assertTrue("重试后应成功生成大纲", generated)
        assertEquals("两次失败 + 一次成功", 3, gateway.calls.size)
        assertTrue(conversationDao.get("c1")!!.summary.isNotBlank())
    }

    @Test
    fun `failed chunk is skipped but outline and progress are still produced`() = runTest {
        prepareConversation()
        addLongRounds(31)
        // 第一段重试 4 次全部失败，其他分块正常
        gateway.failWhenMessageContains = "第 1/"
        val events = mutableListOf<SummaryGenerationProgress>()

        val generated = consolidator.generateOutlineIfNeeded(
            "c1",
            ApiSettings(),
            force = true,
            onProgress = { events += it },
        )

        assertTrue(generated)
        val conversation = conversationDao.get("c1")!!
        assertTrue("应保留失败段提示", conversation.summary.contains("第 1 段生成失败"))
        assertTrue("失败后应继续处理后续分块", gateway.calls.size > 4)
        assertTrue("应上报分块总数", events.any { it.total > 1 })
        assertTrue("应上报失败警告", events.any { it.warning?.contains("第 1 段") == true })
        assertTrue("合并阶段应到 100%", events.any { it.total > 1 && it.completed == it.total })
    }

    @Test
    fun `three failing chunks do not stop the remaining chunks`() = runTest {
        prepareConversation()
        addLongRounds(31)
        gateway.failChunkNumbers = setOf(1, 2, 3)

        val generated = consolidator.generateOutlineIfNeeded("c1", ApiSettings(), force = true)

        assertTrue(generated)
        val summary = conversationDao.get("c1")!!.summary
        assertTrue(summary.contains("第 1、2、3 段生成失败"))
        assertFalse("第 4 段应继续生成，不能被提前跳过", summary.contains("第 4 段生成失败"))
    }

    @Test
    fun `failure warning caps a huge failed chunk list`() {
        val warning = buildOutlineFailureWarning(
            failedChunks = (1..209).toList(),
            total = 209,
            reason = "请求失败（HTTP 429）：rate limited",
        )

        assertTrue(warning.contains("共 209/209 段生成失败"))
        assertTrue(warning.contains("首个错误"))
        assertTrue("不应把 209 个段号全列出来", warning.length < 300)
    }

    @Test
    fun `all chunks failing still throws instead of saving an empty outline`() = runTest {
        prepareConversation()
        addLongRounds(31)
        gateway.failWhenMessageContains = "段对话"

        val failed = runCatching {
            consolidator.generateOutlineIfNeeded("c1", ApiSettings(), force = true)
        }.isFailure

        assertTrue(failed)
        assertEquals("全部失败时不应覆盖旧大纲", "", conversationDao.get("c1")!!.summary)
    }

    private fun addMoreRounds(startIndex: Int, rounds: Int) {
        repeat(rounds) { offset ->
            val index = startIndex + offset
            messageDao.rows += MessageEntity(
                id = "u$index",
                conversationId = "c1",
                role = MessageRole.USER,
                content = "用户问题 $index",
                createdAt = index * 2L,
            )
            messageDao.rows += MessageEntity(
                id = "a$index",
                conversationId = "c1",
                role = MessageRole.ASSISTANT,
                content = "助手回答 $index",
                createdAt = index * 2L + 1,
            )
        }
    }

    /**
     * 回归测试：大纲刷新必须是增量的。
     *
     * 旧实现每新增 10 条消息就把整段对话的转录重新分块送进模型，输入成本随对话长度
     * 线性上涨 —— 长会话里这部分开销远超正常对话本身。刷新只应送「上次没覆盖的新消息」。
     */
    @Test
    fun `outline refresh only sends messages not covered yet`() = runTest {
        prepareConversation()
        addRounds(31)
        assertTrue(consolidator.generateOutlineIfNeeded("c1", ApiSettings()))
        assertEquals(62 - 4, conversationDao.get("c1")!!.summarizedMessageCount)

        addMoreRounds(31, 6)
        val callsBeforeRefresh = gateway.calls.size

        assertTrue(consolidator.generateOutlineIfNeeded("c1", ApiSettings()))

        val refreshPrompts = gateway.calls
            .drop(callsBeforeRefresh)
            .joinToString("\n") { call -> call.joinToString("\n") { it.content } }
        assertFalse(
            "刷新时不应重读早已被大纲覆盖的最早消息",
            refreshPrompts.contains("用户问题 0"),
        )
        assertTrue("刷新必须包含新增的消息", refreshPrompts.contains("用户问题 31"))
        assertEquals(74 - 4, conversationDao.get("c1")!!.summarizedMessageCount)
    }

    /** 回归测试：分块失败时不能把没被大纲覆盖的消息算进 summarizedMessageCount。 */
    @Test
    fun `failed outline chunk does not advance past uncovered messages`() = runTest {
        prepareConversation()
        addLongRounds(31)
        gateway.failChunkNumbers = setOf(1)

        assertTrue(consolidator.generateOutlineIfNeeded("c1", ApiSettings(), force = true))

        assertEquals(
            "第 1 段失败时不能声称覆盖了任何消息",
            0,
            conversationDao.get("c1")!!.summarizedMessageCount,
        )
    }

    /**
     * 回归测试：合并阶段模型不返回时，不能一直卡在「正在合并…」。
     *
     * 合并是整理流程的最后一步：模型挂住时要退回「按要点拼接」。
     * 宁可拿一份没合并的大纲（各段要点依次排开，本来就完全可用），
     * 也不能让界面永远停在同一个阶段。
     */
    @Test
    fun `merge falls back to joined parts when the model never returns`() = runTest {
        gateway.hangForever = true

        val merged = consolidator.mergeTexts(
            settings = ApiSettings(),
            parts = listOf("要点一", "要点二"),
            systemPrompt = "合并要点",
            maxTokens = 512,
            overflowNote = "",
            timeoutMs = 1_000,
        )

        assertTrue("超时应退回拼接结果，不能是空", merged.contains("要点一"))
        assertTrue("超时应退回拼接结果，不能丢掉任何一段", merged.contains("要点二"))
    }
}
