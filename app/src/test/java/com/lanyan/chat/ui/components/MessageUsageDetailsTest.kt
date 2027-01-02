package com.lanyan.chat.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MessageUsageDetailsTest {

    @Test
    fun `breakdown computes miss total and hit rate`() {
        val b = buildUsageBreakdown(promptTokens = 12_000, cacheHitTokens = 9_600, completionTokens = 500)
        assertEquals(12_000, b.prompt)
        assertEquals(500, b.completion)
        assertEquals(9_600, b.cacheHit)
        assertEquals(2_400, b.cacheMiss)
        assertEquals(12_500, b.total)
        assertEquals(80, b.hitRatePercent)
    }

    @Test
    fun `breakdown handles zero prompt negative and over-reported cache safely`() {
        val zero = buildUsageBreakdown(0, 0, 120)
        assertNull(zero.hitRatePercent)
        assertEquals(120, zero.total)
        assertEquals(0, zero.cacheMiss)

        // 服务端异常返回命中数大于输入数时，未命中不为负、命中率夹在 0..100
        val weird = buildUsageBreakdown(1000, 1500, 10)
        assertEquals(0, weird.cacheMiss)
        assertEquals(100, weird.hitRatePercent)

        val negative = buildUsageBreakdown(-5, -2, -9)
        assertEquals(0, negative.prompt)
        assertEquals(0, negative.cacheHit)
        assertEquals(0, negative.completion)
        assertEquals(0, negative.total)
    }

    @Test
    fun `parseUsedMemoryIds trims drops blanks and deduplicates`() {
        assertEquals(listOf("a", "b", "c"), parseUsedMemoryIds(" a,b,a, ,c,,b "))
        assertEquals(emptyList<String>(), parseUsedMemoryIds(""))
        assertEquals(emptyList<String>(), parseUsedMemoryIds(" , , "))
    }

    @Test
    fun `formatTokenCount adds thousands separators`() {
        assertEquals("0", formatTokenCount(0))
        assertEquals("999", formatTokenCount(999))
        assertEquals("12,480", formatTokenCount(12_480))
        assertEquals("1,234,567", formatTokenCount(1_234_567))
    }
}
