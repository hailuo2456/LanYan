package com.lanyan.chat.data.remote

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SSE 流式解析的健壮性。
 *
 * 长文本被「拦腰截断」有两个与解析相关的成因，这里用测试固定修复后的行为：
 * 1. 一个事件由多行 `data:` 组成时，逐行当独立 JSON 解析会丢内容
 * 2. 单条坏帧直接抛异常会中断整条流，已收到的长文本全被丢弃
 *
 * 解析逻辑与 [OpenAiClient.consumeSsePayload] 保持一致。
 */
class SseStreamParsingTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    /** 极简版 StreamResponse，字段与生产代码对齐。 */
    @kotlinx.serialization.Serializable
    private data class Choice(
        val delta: DeltaBody = DeltaBody(),
        @kotlinx.serialization.SerialName("finish_reason") val finishReason: String? = null,
    )

    @kotlinx.serialization.Serializable
    private data class DeltaBody(
        val content: String? = null,
        @kotlinx.serialization.SerialName("reasoning_content") val reasoningContent: String? = null,
    )

    @kotlinx.serialization.Serializable
    private data class Resp(
        val choices: List<Choice> = emptyList(),
        val error: Err? = null,
    )

    @kotlinx.serialization.Serializable
    private data class Err(val message: String = "")

    /** 复刻生产代码的负载处理：解析失败返回 null 而不是抛异常。 */
    private fun consume(payload: String): Resp? {
        val candidate = payload.trim()
        if (candidate.isEmpty()) return null
        return runCatching { json.decodeFromString<Resp>(candidate) }.getOrNull()
            ?: runCatching { json.decodeFromString<Resp>(candidate.replace("\n", "")) }.getOrNull()
    }

    @Test
    fun `single line data parses normally`() {
        val r = consume("""{"choices":[{"delta":{"content":"片段"}}]}""")
        assertEquals("片段", r?.choices?.first()?.delta?.content)
    }

    /**
     * SSE 规范允许一个事件拆成多行 data:，客户端应用 \n 连接后再解析。
     * 逐行独立解析时这里会得到两个非法 JSON，内容全丢。
     */
    @Test
    fun `multi line data is joined before parsing`() {
        val lines = listOf(
            """{"choices":[{"delta":""",
            """{"content":"拼接后的内容"}}]}""",
        )
        // 模拟按空行分组：多行用 \n 连接
        val joined = lines.joinToString("\n")
        assertEquals("拼接后的内容", consume(joined)?.choices?.first()?.delta?.content)
    }

    /** 部分服务端不做转义，JSON 里带裸换行；去掉换行后应能解析。 */
    @Test
    fun `raw newline inside payload is recoverable`() {
        val payload = """{"choices":[{"delta":{"content":"第一行
第二行"}}]}"""
        val parsed = consume(payload)
        assertTrue("应能容错解析", parsed != null)
        // 去换行后内容会被拼在一起（缩进空格如存在则保留）
        val text = parsed?.choices?.first()?.delta?.content.orEmpty()
        assertTrue("应包含两行的内容：$text", text.contains("第一行") && text.contains("第二行"))
    }

    /** 坏帧不应抛异常，返回 null 让调用方跳过并继续。 */
    @Test
    fun `malformed frame returns null instead of throwing`() {
        assertEquals(null, consume("{这不是合法 JSON"))
        assertEquals(null, consume(""))
        assertEquals(null, consume("   "))
    }

    /** 一帧坏掉后，后续帧仍要能继续累积。 */
    @Test
    fun `stream continues after a bad frame`() {
        val frames = listOf(
            """{"choices":[{"delta":{"content":"A"}}]}""",
            "坏帧",
            """{"choices":[{"delta":{"content":"C"}}]}""",
        )
        val builder = StringBuilder()
        val bad = mutableListOf<Int>()
        frames.forEachIndexed { index, frame ->
            val parsed = consume(frame)
            if (parsed == null) {
                bad += index
            } else {
                builder.append(parsed.choices.firstOrNull()?.delta?.content.orEmpty())
            }
        }
        assertEquals("AC", builder.toString())
        assertEquals(listOf(1), bad)
    }

    /** finish_reason=length 是判断被 max_tokens 截断的唯一可靠信号。 */
    @Test
    fun `finish reason length indicates truncation`() {
        val r = consume("""{"choices":[{"delta":{},"finish_reason":"length"}]}""")
        assertEquals("length", r?.choices?.first()?.finishReason)
    }

    @Test
    fun `finish reason stop means normal completion`() {
        val r = consume("""{"choices":[{"delta":{},"finish_reason":"stop"}]}""")
        assertEquals("stop", r?.choices?.first()?.finishReason)
    }

    /** 思考与正文在同一流里交错推送时都要收集。 */
    @Test
    fun `reasoning and content in one event are both captured`() {
        val r = consume(
            """{"choices":[{"delta":{"reasoning_content":"思考","content":"正文"}}]}""",
        )
        assertEquals("思考", r?.choices?.first()?.delta?.reasoningContent)
        assertEquals("正文", r?.choices?.first()?.delta?.content)
    }

    /** 长文本由大量小帧拼接，顺序不能乱。 */
    @Test
    fun `many chunks concatenate in order`() {
        val builder = StringBuilder()
        repeat(200) { index ->
            val parsed = consume("""{"choices":[{"delta":{"content":"$index,"}}]}""")
            builder.append(parsed?.choices?.firstOrNull()?.delta?.content.orEmpty())
        }
        val expected = (0 until 200).joinToString("") { "$it," }
        assertEquals(expected, builder.toString())
    }
}
