package com.lanyan.chat.data.archive

import com.lanyan.chat.data.model.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepseekShareParserTest {

    // ---------- share id 提取 ----------

    @Test
    fun `full share url extracts id`() {
        assertEquals(
            "9dxt69z4x4rxtdwari",
            DeepseekShareParser.extractShareId("https://chat.deepseek.com/share/9dxt69z4x4rxtdwari"),
        )
    }

    @Test
    fun `bare id is accepted`() {
        assertEquals("9dxt69z4x4rxtdwari", DeepseekShareParser.extractShareId("9dxt69z4x4rxtdwari"))
    }

    @Test
    fun `surrounding whitespace is trimmed`() {
        assertEquals("abc12345", DeepseekShareParser.extractShareId("  abc12345  "))
    }

    @Test
    fun `url with query and trailing slash still works`() {
        assertEquals(
            "9dxt69z4x4rxtdwari",
            DeepseekShareParser.extractShareId("https://chat.deepseek.com/share/9dxt69z4x4rxtdwari?from=timeline"),
        )
    }

    @Test
    fun `garbage input returns null`() {
        assertNull(DeepseekShareParser.extractShareId(""))
        assertNull(DeepseekShareParser.extractShareId("   "))
        // 含空格或中文的输入不是合法 id
        assertNull(DeepseekShareParser.extractShareId("这不是链接"))
        assertNull(DeepseekShareParser.extractShareId("abc"))
        // 注意：`not-a-link` 这类纯字母连字符是合法的 share id，会被接受
        assertEquals("not-a-link", DeepseekShareParser.extractShareId("not-a-link"))
    }

    // ---------- 解析真实结构 ----------

    private fun sampleJson(
        messages: String,
        title: String = "Shared Conversation",
        bizCode: Int = 0,
        bizMsg: String = "",
    ) = """
        {"code":0,"msg":"","data":{"biz_code":$bizCode,"biz_msg":"$bizMsg",
         "biz_data":{"title":"$title","model_type":"default","messages":[$messages]}}}
    """.trimIndent()

    private fun userMsg(id: Int, parent: String, text: String, ts: Double = 1796568360.24) = """
        {"message_id":$id,"parent_id":"$parent","role":"USER","status":"FINISHED",
         "inserted_at":$ts,"fragments":[{"id":1,"type":"REQUEST","content":"$text"}]}
    """.trimIndent()

    private fun assistantMsg(id: Int, parent: Int, text: String, ts: Double = 1796568361.5) = """
        {"message_id":$id,"parent_id":"$parent","role":"ASSISTANT","status":"FINISHED",
         "inserted_at":$ts,"fragments":[{"id":2,"type":"RESPONSE","content":"$text"}]}
    """.trimIndent()

    @Test
    fun `user and assistant messages are parsed in order`() {
        val chat = DeepseekShareParser.parse(
            sampleJson(
                """
                ${userMsg(1, "", "深圳秋景有哪些")},
                ${assistantMsg(2, 1, "深圳的秋天集中在粉紫色花海")}
                """.trimIndent(),
            ),
        )
        assertEquals(2, chat.messages.size)
        assertEquals(MessageRole.USER, chat.messages[0].role)
        assertEquals("深圳秋景有哪些", chat.messages[0].text)
        assertEquals(MessageRole.ASSISTANT, chat.messages[1].role)
    }

    @Test
    fun `markdown content is preserved verbatim`() {
        val body = "**1. 粉色花海**\\n\\n- 莲花山公园\\n- 大沙河生态长廊"
        val chat = DeepseekShareParser.parse(
            sampleJson("""${userMsg(1, "", "hi")}, ${assistantMsg(2, 1, body)}"""),
        )
        assertTrue(chat.messages[1].text.contains("**1. 粉色花海**"))
        assertTrue(chat.messages[1].text.contains("- 莲花山公园"))
    }

    /** 视作默认标题时丢弃，让导入方改用首条提问命名。 */
    @Test
    fun `placeholder title is dropped`() {
        val chat = DeepseekShareParser.parse(
            sampleJson("""${userMsg(1, "", "问题")}""", title = "Shared Conversation"),
        )
        assertNull(chat.title)
    }

    @Test
    fun `meaningful title is kept`() {
        val chat = DeepseekShareParser.parse(
            sampleJson("""${userMsg(1, "", "问题")}""", title = "深圳秋景"),
        )
        assertEquals("深圳秋景", chat.title)
    }

    @Test
    fun `timestamp is converted from seconds to millis`() {
        val chat = DeepseekShareParser.parse(
            sampleJson("""${userMsg(1, "", "问题", ts = 1796568360.24)}"""),
        )
        assertEquals(1796568360240L, chat.messages[0].createdAtMillis)
    }

    @Test
    fun `missing timestamp falls back to zero`() {
        val chat = DeepseekShareParser.parse(
            sampleJson("""{"message_id":1,"parent_id":"","role":"USER","fragments":[{"type":"REQUEST","content":"x"}]}"""),
        )
        assertEquals(0L, chat.messages[0].createdAtMillis)
    }

    // ---------- 分支处理 ----------

    /**
     * 同一轮「重新生成」会产生多个分支，全导进来会让对话顺序错乱。
     * 只跟随后一条消息的祖先链。
     */
    @Test
    fun `regenerated branches keep only the main chain`() {
        val json = sampleJson(
            """
            ${userMsg(1, "", "原问题")},
            ${assistantMsg(2, 1, "第一个回答")},
            ${assistantMsg(3, 1, "重新生成的回答")}
            """.trimIndent(),
        )
        val chat = DeepseekShareParser.parse(json)
        assertEquals(2, chat.messages.size)
        assertEquals("原问题", chat.messages[0].text)
        assertEquals("重新生成的回答", chat.messages[1].text)
    }

    @Test
    fun `broken parent chain falls back to original order`() {
        val json = sampleJson(
            """
            ${userMsg(1, "", "第一句")},
            ${assistantMsg(2, 99, "父节点不存在的回答")}
            """.trimIndent(),
        )
        val chat = DeepseekShareParser.parse(json)
        assertEquals(2, chat.messages.size)
    }

    // ---------- 错误处理 ----------

    @Test
    fun `nonexistent share gives clear message`() {
        val json = """{"code":0,"data":{"biz_code":1,"biz_msg":"share does not exist","biz_data":null}}"""
        val error = runCatching { DeepseekShareParser.parse(json) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        val message = error?.message.orEmpty()
        assertTrue("提示应易懂：$message", message.contains("不存在"))
    }

    @Test
    fun `other biz error surfaces server message`() {
        val json = """{"code":0,"data":{"biz_code":7,"biz_msg":"share is private","biz_data":null}}"""
        val error = runCatching { DeepseekShareParser.parse(json) }.exceptionOrNull()
        assertEquals("share is private", error?.message)
    }

    @Test
    fun `empty message list is rejected`() {
        val error = runCatching {
            DeepseekShareParser.parse(sampleJson(""))
        }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("没有可导入"))
    }

    @Test
    fun `malformed json is rejected`() {
        val error = runCatching { DeepseekShareParser.parse("not json") }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    /** THINKING 片段是推理过程，不该混进正文。 */
    @Test
    fun `thinking fragments are excluded`() {
        val msg = """
            {"message_id":1,"parent_id":"","role":"ASSISTANT","inserted_at":1.0,
             "fragments":[
               {"type":"THINKING","content":"这是内部推理过程"},
               {"type":"RESPONSE","content":"这是最终回答"}
             ]}
        """.trimIndent()
        val chat = DeepseekShareParser.parse(sampleJson(msg))
        assertEquals("这是最终回答", chat.messages[0].text)
        assertTrue(!chat.messages[0].text.contains("推理"))
    }

    /** SYSTEM 消息是分享者的系统提示词，不该带进别人的应用。 */
    @Test
    fun `system messages are skipped`() {
        val sys = """{"message_id":0,"parent_id":"","role":"SYSTEM","fragments":[{"type":"REQUEST","content":"你是助手"}]}"""
        val chat = DeepseekShareParser.parse(
            sampleJson("""$sys, ${userMsg(1, "0", "问题")}"""),
        )
        assertEquals(1, chat.messages.size)
        assertEquals(MessageRole.USER, chat.messages[0].role)
    }
}
