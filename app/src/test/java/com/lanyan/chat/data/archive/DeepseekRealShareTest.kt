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

    /**
     * 回归测试：线上数据的 inserted_at 是「开始生成」时刻，
     * 助手消息比触发它的用户消息早 8~12 毫秒。
     *
     * 如果直接拿它当 createdAt 落库，澜言按 createdAt 排序渲染会得到
     * ASSISTANT → USER → ASSISTANT → USER 的交错乱序 —— 这正是用户
     * 反馈的「解析的对话有点错乱」。
     *
     * 这里断言解析器输出的顺序是消息数组的原始顺序（U/A 交替），
     * 并确认时间戳确实不单调，证明不能用时间排序。
     */
    @Test
    fun `timestamp does not reflect chronological order in real data`() {
        val chat = DeepseekShareParser.parse(REAL_SHARE_JSON)
        val stamps = chat.messages.map { it.createdAtMillis }

        // 相邻两条之间，助手消息的时间戳小于前一条用户消息
        var inversions = 0
        for (index in 1 until stamps.size) {
            if (stamps[index] < stamps[index - 1]) inversions++
        }
        assertTrue(
            "线上数据应存在时间戳倒挂（这正是不能按时间排序的原因），实际 $inversions 处",
            inversions > 0,
        )

        // 解析器输出必须保持数组原始顺序：用户与助手交替
        chat.messages.forEachIndexed { index, message ->
            val expected = if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT
            assertEquals("第 $index 条顺序错了", expected, message.role)
        }
    }

    @Test
    fun `parsed order matches raw array order`() {
        val chat = DeepseekShareParser.parse(REAL_SHARE_JSON)
        assertEquals("深圳秋景有哪些", chat.messages[0].text)
        assertTrue("第一条应是用户提问", chat.messages[0].role == MessageRole.USER)
        assertTrue(
            "第二条应是助手回复",
            chat.messages[1].role == MessageRole.ASSISTANT,
        )
        assertTrue(chat.messages[1].text.contains("深圳的秋天"))
    }
}
