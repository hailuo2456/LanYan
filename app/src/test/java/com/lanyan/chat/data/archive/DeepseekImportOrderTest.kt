package com.lanyan.chat.data.archive

import com.lanyan.chat.data.model.MessageRole
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/**
 * 导入时的时间戳生成规则。
 *
 * 这里不碰数据库，只验证「按数组顺序生成单调递增时间戳」这个契约，
 * 因为它是修复乱序的关键。
 */
class DeepseekImportOrderTest {

    /** 模拟 DeepseekShareClient 里的时间戳生成逻辑。 */
    private fun buildTimestamps(messages: List<DeepseekSharedMessage>): List<Long> {
        val baseTs = messages.firstOrNull()?.createdAtMillis?.takeIf { it > 0 } ?: 0L
        return messages.indices.map { baseTs + it }
    }

    /**
     * 线上真实场景：inserted_at 存在倒挂（助手比用户早），
     * 但生成的 createdAt 必须单调递增，否则渲染会乱序。
     */
    @Test
    fun `generated timestamps are monotonic despite inverted source times`() {
        // 还原真实数据的倒挂特征：助手比用户早 12ms
        val messages = listOf(
            DeepseekSharedMessage(MessageRole.USER, "问题一", insertedAt = 1796568360.24),
            DeepseekSharedMessage(MessageRole.ASSISTANT, "回答一", insertedAt = 1796568360.232),
            DeepseekSharedMessage(MessageRole.USER, "问题二", insertedAt = 1796568784.948),
            DeepseekSharedMessage(MessageRole.ASSISTANT, "回答二", insertedAt = 1796568784.945),
        )
        val stamps = buildTimestamps(messages)

        // 严格递增
        for (index in 1 until stamps.size) {
            assertTrue(
                "第 $index 条时间戳应大于前一条：$stamps",
                stamps[index] > stamps[index - 1],
            )
        }
    }

    /**
     * 直接拿 inserted_at 排序会得到交错乱序 —— 这正是 bug 的成因，
     * 用测试把「不能这么做」固定下来。
     */
    @Test
    fun `sorting by source timestamp would break role alternation`() {
        val messages = listOf(
            DeepseekSharedMessage(MessageRole.USER, "u1", insertedAt = 1796568360.24),
            DeepseekSharedMessage(MessageRole.ASSISTANT, "a1", insertedAt = 1796568360.232),
            DeepseekSharedMessage(MessageRole.USER, "u2", insertedAt = 1796568784.948),
            DeepseekSharedMessage(MessageRole.ASSISTANT, "a2", insertedAt = 1796568784.945),
        )
        val sortedByTime = messages.sortedBy { it.insertedAt }
        // 按时间排序后首条变成助手消息 —— 角色交替被破坏
        assertEquals(MessageRole.ASSISTANT, sortedByTime.first().role)
        // 而原数组顺序是正确的交替
        assertEquals(MessageRole.USER, messages.first().role)
    }

    @Test
    fun `base timestamp comes from first message`() {
        val messages = listOf(
            DeepseekSharedMessage(MessageRole.USER, "q", insertedAt = 1796568360.24),
            DeepseekSharedMessage(MessageRole.ASSISTANT, "a", insertedAt = 1796568360.232),
        )
        val stamps = buildTimestamps(messages)
        assertEquals(1796568360240L, stamps[0])
        assertEquals(1796568360241L, stamps[1])
    }

    /** 时间戳缺失时也不能崩，且仍要单调。 */
    @Test
    fun `missing timestamps still produce monotonic sequence`() {
        val messages = listOf(
            DeepseekSharedMessage(MessageRole.USER, "q", insertedAt = null),
            DeepseekSharedMessage(MessageRole.ASSISTANT, "a", insertedAt = null),
        )
        val stamps = buildTimestamps(messages)
        assertEquals(2, stamps.size)
        assertTrue(stamps[1] > stamps[0])
    }
}
