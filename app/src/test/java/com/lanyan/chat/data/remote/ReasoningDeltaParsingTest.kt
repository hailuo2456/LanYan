package com.lanyan.chat.data.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 推理模型流式响应里思考内容的解析。
 *
 * DeepSeek（deepseek-reasoner）把思考过程放在 `reasoning_content`，
 * 与正式答复 `content` 分开推送。若不单独处理，思考过程会混进正文，
 * 用户看到的就是「聊天记录里塞满了推理过程」。
 *
 * 部分兼容实现用 `reasoning` 字段，这里一并验证。
 */
class ReasoningDeltaParsingTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    /** 模拟 OpenAiClient 里对单个 SSE data 行的解析。 */
    private fun parseDelta(payload: String): Pair<String?, String?> {
        val root = json.parseToJsonElement(payload).jsonObject
        val delta = root["choices"]?.let { choices ->
            choices.jsonArrayFirst()?.get("delta")?.jsonObject
        } ?: return null to null
        val content = delta["content"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNullOf() }
        val reasoningContent = delta["reasoning_content"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNullOf() }
        val reasoning = delta["reasoning"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNullOf() }
        val thinking = reasoningContent?.takeIf { it.isNotEmpty() } ?: reasoning
        return content to thinking
    }

    private fun kotlinx.serialization.json.JsonElement.jsonArrayFirst(): JsonObject? =
        (this as? kotlinx.serialization.json.JsonArray)?.firstOrNull() as? JsonObject

    private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullOf(): String? =
        if (this is kotlinx.serialization.json.JsonNull) null else content

    @Test
    fun `reasoning content is separated from answer`() {
        val (content, thinking) = parseDelta(
            """{"choices":[{"delta":{"reasoning_content":"让我想想…"}}]}""",
        )
        assertNull("此刻还没有正文", content)
        assertEquals("让我想想…", thinking)
    }

    @Test
    fun `answer content is separated from reasoning`() {
        val (content, thinking) = parseDelta(
            """{"choices":[{"delta":{"content":"这是最终回答"}}]}""",
        )
        assertEquals("这是最终回答", content)
        assertNull(thinking)
    }

    /** 有些实现会在同一个 delta 里同时给两者。 */
    @Test
    fun `both fields in one delta are captured`() {
        val (content, thinking) = parseDelta(
            """{"choices":[{"delta":{"content":"正文","reasoning_content":"推理"}}]}""",
        )
        assertEquals("正文", content)
        assertEquals("推理", thinking)
    }

    /** 兼容使用 `reasoning` 字段名的实现。 */
    @Test
    fun `reasoning field name is also supported`() {
        val (_, thinking) = parseDelta(
            """{"choices":[{"delta":{"reasoning":"另一家的思考字段"}}]}""",
        )
        assertEquals("另一家的思考字段", thinking)
    }

    @Test
    fun `empty delta is harmless`() {
        val (content, thinking) = parseDelta("""{"choices":[{"delta":{}}]}""")
        assertNull(content)
        assertNull(thinking)
    }

    /** 空字符串不该被当成有效思考内容，否则会冒出空的折叠块。 */
    @Test
    fun `empty reasoning string is ignored`() {
        val (_, thinking) = parseDelta("""{"choices":[{"delta":{"reasoning_content":""}}]}""")
        assertTrue(thinking.isNullOrEmpty())
    }

    /** 普通对话模型（deepseek-chat）不返回思考字段，不应出错。 */
    @Test
    fun `non reasoning model yields no thinking`() {
        val (content, thinking) = parseDelta(
            """{"choices":[{"delta":{"content":"普通回答"}}]}""",
        )
        assertEquals("普通回答", content)
        assertNull(thinking)
    }

    /** 多段思考需要能拼接成完整过程。 */
    @Test
    fun `reasoning chunks concatenate`() {
        val chunks = listOf(
            """{"choices":[{"delta":{"reasoning_content":"第一步，"}}]}""",
            """{"choices":[{"delta":{"reasoning_content":"第二步。"}}]}""",
        )
        val builder = StringBuilder()
        chunks.forEach { builder.append(parseDelta(it).second.orEmpty()) }
        assertEquals("第一步，第二步。", builder.toString())
    }
}
