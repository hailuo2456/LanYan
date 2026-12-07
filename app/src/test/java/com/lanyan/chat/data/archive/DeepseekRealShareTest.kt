package com.lanyan.chat.data.archive

import com.lanyan.chat.data.model.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 用线上真实响应体做端到端校验。
 *
 * 前面的单测用人工构造的 JSON，字段名对了但层级或类型可能和真实数据不一致；
 * 这里直接跑一次真实响应，确保解析器在线上数据上确实能工作。
 */
class DeepseekRealShareTest {

    @Test
    fun `real share response parses into full conversation`() {
        val chat = DeepseekShareParser.parse(REAL_SHARE_JSON)

        // 该分享含 3 轮问答，共 6 条消息
        assertEquals(6, chat.messages.size)
        assertTrue("应全部是用户或助手消息", chat.messages.all {
            it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT
        })

        // 角色必须交替出现，顺序不能乱
        chat.messages.forEachIndexed { index, message ->
            val expected = if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT
            assertEquals("第 $index 条角色不对", expected, message.role)
        }
    }

    @Test
    fun `real content is chinese and not mojibake`() {
        val chat = DeepseekShareParser.parse(REAL_SHARE_JSON)
        val first = chat.messages.first().text
        assertTrue("首条应是中文提问，实际：$first", first.contains("深圳"))
        // 乱码时会满屏 ? 或 Ã，这里做一次基本探测
        assertTrue("内容不应出现替换字符", !first.contains('\uFFFD'))
        assertTrue("不应出现 UTF-8 被按 Latin-1 解码的典型乱码", !first.contains("Ã") && !first.contains("â€"))
    }

    @Test
    fun `real assistant reply keeps markdown formatting`() {
        val chat = DeepseekShareParser.parse(REAL_SHARE_JSON)
        val reply = chat.messages.first { it.role == MessageRole.ASSISTANT }.text
        assertTrue("回复应保留粗体标记", reply.contains("**"))
        assertTrue("回复长度应完整，实际 ${reply.length}", reply.length > 200)
    }

    @Test
    fun `real timestamps are positive`() {
        val chat = DeepseekShareParser.parse(REAL_SHARE_JSON)
        assertTrue(
            "时间戳应已换算成毫秒",
            chat.messages.all { it.createdAtMillis > 1_600_000_000_000L },
        )
    }
}
