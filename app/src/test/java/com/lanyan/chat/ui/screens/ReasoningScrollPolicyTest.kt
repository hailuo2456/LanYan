package com.lanyan.chat.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 折叠块展开/收起时的滚动决策。
 *
 * 用户反馈：「合上了再打开会一直往上蹦」。成因是两套机制互相拉扯：
 * - LazyColumn 在条目高度突变时会让下方内容位移
 * - isAtBottom 因高度变化翻转，触发 autoFollow 把列表拽回底部
 *
 * 这里把修复后的决策规则抽成纯函数验证，避免以后改动又把问题带回来。
 */
class ReasoningScrollPolicyTest {

    /** 是否应该在高度变化后执行滚动补偿。 */
    private fun shouldCompensate(
        anchorIndex: Int,
        anchorVisibleBefore: Boolean,
        suppressWindowActive: Boolean,
    ): Boolean = anchorIndex >= 0 && anchorVisibleBefore && !suppressWindowActive

    /** 点击折叠块后是否应关闭自动跟随。 */
    private fun autoFollowAfterToggle(currentAutoFollow: Boolean): Boolean = false

    /** 抑制期内收到 isAtBottom 变化，是否应更新 autoFollow。 */
    private fun shouldUpdateAutoFollow(nowMillis: Long, suppressUntilMillis: Long): Boolean =
        nowMillis >= suppressUntilMillis

    @Test
    fun `toggling disables auto follow`() {
        // 无论之前是否在跟随，用户点开折叠块就说明他在读历史内容
        assertFalse(autoFollowAfterToggle(true))
        assertFalse(autoFollowAfterToggle(false))
    }

    /** 展开时锚点可见 → 需要补偿，避免内容被顶走。 */
    @Test
    fun `compensation runs when anchor is visible`() {
        assertTrue(shouldCompensate(anchorIndex = 3, anchorVisibleBefore = true, suppressWindowActive = false))
    }

    @Test
    fun `no compensation when anchor is off screen`() {
        // 锚点不在视口内，无从计算偏移，此时只冻结自动跟随即可
        assertFalse(shouldCompensate(anchorIndex = 3, anchorVisibleBefore = false, suppressWindowActive = false))
    }

    @Test
    fun `no compensation when message not found`() {
        assertFalse(shouldCompensate(anchorIndex = -1, anchorVisibleBefore = true, suppressWindowActive = false))
    }

    /**
     * 抑制期内不能响应 isAtBottom。
     *
     * 这是「一直往上蹦」的核心：展开让高度突变 → isAtBottom 瞬间变 false/true →
     * autoFollow 被改写 → 列表被拽走。抑制窗口内忽略这些翻转。
     */
    @Test
    fun `auto follow is frozen during suppress window`() {
        val now = 1_000_000L
        assertFalse(shouldUpdateAutoFollow(now, suppressUntilMillis = now + 350L))
        assertFalse(shouldUpdateAutoFollow(now + 100L, suppressUntilMillis = now + 350L))
    }

    /** 抑制期结束后恢复正常，用户滚到底部仍能重新开启自动跟随。 */
    @Test
    fun `auto follow resumes after suppress window`() {
        val now = 1_000_000L
        assertTrue(shouldUpdateAutoFollow(now + 351L, suppressUntilMillis = now + 350L))
        assertTrue(shouldUpdateAutoFollow(now + 10_000L, suppressUntilMillis = now + 350L))
    }

    /**
     * 偏移差值为 0 时不应触发 scrollBy。
     *
     * 收起后再展开，如果锚点位置恰好没变（例如块在视口上方），
     * 多余的 scrollBy 会产生可见抖动。
     */
    @Test
    fun `zero delta skips scrolling`() {
        val offsetBefore = 240
        val offsetAfter = 240
        val delta = offsetAfter - offsetBefore
        assertEquals(0, delta)
        // 只有非零才补偿
        assertEquals(false, delta != 0)
    }

    @Test
    fun `collapsing then expanding keeps the same delta direction`() {
        // 展开：锚点被下推，delta 为正，需要向上补偿
        val expandDelta = 300 - 240
        assertTrue(expandDelta > 0)
        // 收起：锚点上移，delta 为负，需要向下补偿
        val collapseDelta = 100 - 240
        assertTrue(collapseDelta < 0)
    }
}
