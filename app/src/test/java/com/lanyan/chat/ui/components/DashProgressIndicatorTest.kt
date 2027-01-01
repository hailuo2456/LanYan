package com.lanyan.chat.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DashProgressIndicatorTest {

    @Test
    fun `dash slots span full width with exact uniform gaps`() {
        val width = 320f
        val gap = 4f
        val slots = computeDashSlots(width, targetDashPx = 32f, gapPx = gap)
        assertTrue(slots.size >= 4)
        // 相邻两节间距严格等于 gap，且最后一节右边缘贴齐轨道末端
        for (i in 1 until slots.size) {
            val expectedStart = slots[i - 1].first + slots[i - 1].second + gap
            assertEquals(expectedStart, slots[i].first, 0.01f)
        }
        assertEquals(width, slots.last().first + slots.last().second, 0.05f)
        // 每一节宽度相等，且不会被拉成负值或零宽
        assertTrue(slots.all { it.second > 0f })
        assertEquals(slots.first().second, slots[2].second, 0.01f)
    }

    @Test
    fun `narrow or degenerate width falls back safely`() {
        val tiny = computeDashSlots(widthPx = 10f, targetDashPx = 32f, gapPx = 4f)
        assertEquals(1, tiny.size)
        assertEquals(10f, tiny[0].second, 0.01f)
        assertTrue(computeDashSlots(0f, 32f, 4f).isEmpty())
        assertTrue(computeDashSlots(100f, 0f, 4f).isEmpty())
    }

    @Test
    fun `fill fractions fill earlier dashes and leave later ones empty`() {
        assertEquals(listOf(0f, 0f, 0f, 0f), dashFillFractions(0f, 4))
        assertEquals(listOf(1f, 1f, 1f, 1f), dashFillFractions(1f, 4))
        assertEquals(listOf(1f, 1f, 0f, 0f), dashFillFractions(0.5f, 4))
        val thirtyPercent = dashFillFractions(0.3f, 10)
        assertEquals(1f, thirtyPercent[0], 0.001f)
        assertEquals(1f, thirtyPercent[2], 0.001f)
        assertEquals(0f, thirtyPercent[3], 0.001f)
        assertEquals(0f, thirtyPercent[4], 0.001f)
        // 35%：前三节满，第四节填一半左右
        assertEquals(0.5f, dashFillFractions(0.35f, 10)[3], 0.01f)
        // 越界输入被夹紧
        assertEquals(listOf(1f, 1f), dashFillFractions(2f, 2))
        assertEquals(listOf(0f, 0f), dashFillFractions(-1f, 2))
        assertTrue(dashFillFractions(0.5f, 0).isEmpty())
    }

    @Test
    fun `chase intensity peaks at head and decays in trailing tail`() {
        val count = 20
        // phase = 0 时头在第 0 节（position = 0）
        assertEquals(1f, dashChaseIntensity(0f, 0, count), 0.001f)
        // 第 1 节在前面、还没被点亮（落后头部 0.95 圈，超出 0.4 尾巴）
        assertEquals(0f, dashChaseIntensity(0f, 1, count), 0.001f)
        // 第 19 节紧跟在头部后面 0.05 圈 -> 在尾巴内亮度 > 0
        val trailing = dashChaseIntensity(0f, 19, count)
        assertTrue(trailing in 0.8f..1f)
        // 所有输出都在 0..1 内
        for (p in listOf(0f, 0.25f, 0.5f, 0.75f, 1f, 1.3f, -0.2f)) {
            for (i in 0 until count) {
                val v = dashChaseIntensity(p, i, count)
                assertTrue(v in 0f..1f)
            }
        }
        assertEquals(0f, dashChaseIntensity(0.5f, 0, 0), 0.001f)
    }
}
