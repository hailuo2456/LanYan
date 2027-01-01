package com.lanyan.chat.ui.theme

import androidx.compose.ui.graphics.Color
import com.lanyan.chat.data.model.ColorSourceOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 取色与配色生成。
 *
 * 这些都是纯函数，可以在 JVM 单测里跑；Android 相关的解码部分不在这里覆盖。
 */
class AccentPaletteTest {

    private fun near(actual: Float, expected: Float, tolerance: Float): Boolean =
        kotlin.math.abs(actual - expected) <= tolerance

    @Test
    fun `hue distance wraps around the circle`() {
        assertTrue(near(hueDistance(359f, 0f), 1f, 0.01f))
        assertTrue(near(hueDistance(350f, 0f), 10f, 0.01f))
        assertTrue(near(hueDistance(0f, 180f), 180f, 0.01f))
        assertTrue(near(hueDistance(120f, 120f), 0f, 0.01f))
    }

    @Test
    fun `oklab round trip keeps the color`() {
        val samples = listOf(
            Color(0xFFE8A0B4), // 粉
            Color(0xFF4D6BFE), // 蓝
            Color(0xFF2E7D32), // 绿
            Color(0xFF808080), // 灰
        )
        for (color in samples) {
            val (l, a, b) = srgbToOklab(color.red, color.green, color.blue)
            val back = oklabToColor(l, a, b)
            assertTrue(
                "往返后颜色偏太多：$color -> $back",
                near(color.red, back.red, 0.02f) &&
                    near(color.green, back.green, 0.02f) &&
                    near(color.blue, back.blue, 0.02f),
            )
        }
    }

    @Test
    fun `oklch keeps the hue of the source color`() {
        val pink = Color(0xFFE8A0B4)
        val ok = colorToOklch(pink)
        val rebuilt = oklchToColor(ok.l, ok.c, ok.h)
        assertTrue(near(pink.red, rebuilt.red, 0.02f))
        assertTrue(near(pink.green, rebuilt.green, 0.02f))
        assertTrue(near(pink.blue, rebuilt.blue, 0.02f))
    }

    @Test
    fun `accent comes from the dominant hue of the pixels`() {
        // 一堆粉色像素 + 少量灰色像素：主色应当是粉的色相
        val pixels = IntArray(200) { index ->
            if (index < 160) 0xFFE8A0B4.toInt() else 0xFF808080.toInt()
        }
        val accent = accentFromPixels(pixels)
        assertNotNull(accent)
        val hue = colorToOklch(accent!!).h
        val pinkHue = colorToOklch(Color(0xFFE8A0B4)).h
        assertTrue("色相应为粉（实际 $hue）", hueDistance(hue, pinkHue) < 15f)
    }

    @Test
    fun `grey and empty pixels give no accent`() {
        assertNull(accentFromPixels(IntArray(0)))
        assertNull(accentFromPixels(IntArray(50) { 0xFF101010.toInt() }))
    }

    @Test
    fun `palette keeps the source hue on every accent role`() {
        val accent = Color(0xFFE8A0B4)
        val scheme = accentScheme(accent, dark = true)
        val pinkHue = colorToOklch(accent).h
        assertTrue(
            "主色应沿用图片色相",
            hueDistance(colorToOklch(scheme.primary).h, pinkHue) < 15f,
        )
        assertTrue(
            "辅色应与主色拉开一段距离",
            hueDistance(colorToOklch(scheme.tertiary).h, pinkHue) > 30f,
        )
        // 深色主题里，主色要比表面亮得多，否则文字看不清
        assertTrue(colorToOklch(scheme.primary).l > colorToOklch(scheme.surface).l + 0.3f)
    }

    @Test
    fun `light palette keeps the source hue too`() {
        val accent = Color(0xFFE8A0B4)
        val scheme = accentScheme(accent, dark = false)
        val pinkHue = colorToOklch(accent).h
        assertTrue(
            "浅色主题主色应沿用图片色相",
            hueDistance(colorToOklch(scheme.primary).h, pinkHue) < 15f,
        )
        assertTrue(colorToOklch(scheme.surface).l > colorToOklch(scheme.primary).l + 0.2f)
    }

    @Test
    fun `auto source prefers the chat background image`() {
        val pink = Color(0xFFE8A0B4)
        val blue = Color(0xFF4D6BFE)
        assertEquals(
            ColorSourceOption.APP,
            resolveEffectiveSource(
                requested = ColorSourceOption.AUTO,
                chatBackgroundAccent = pink,
                wallpaperAccent = blue,
                systemAccent = blue,
            ),
        )
    }

    @Test
    fun `auto source uses system color when it tracks the wallpaper`() {
        val blue = Color(0xFF4D6BFE)
        assertEquals(
            ColorSourceOption.SYSTEM,
            resolveEffectiveSource(
                requested = ColorSourceOption.AUTO,
                chatBackgroundAccent = null,
                wallpaperAccent = blue,
                systemAccent = blue,
            ),
        )
    }

    @Test
    fun `auto source falls back to app color when system ignores the wallpaper`() {
        val pink = Color(0xFFE8A0B4)
        val blue = Color(0xFF4D6BFE)
        assertEquals(
            ColorSourceOption.APP,
            resolveEffectiveSource(
                requested = ColorSourceOption.AUTO,
                chatBackgroundAccent = null,
                wallpaperAccent = pink,
                systemAccent = blue,
            ),
        )
    }

    @Test
    fun `explicit source is respected`() {
        val pink = Color(0xFFE8A0B4)
        assertEquals(
            ColorSourceOption.SYSTEM,
            resolveEffectiveSource(
                requested = ColorSourceOption.SYSTEM,
                chatBackgroundAccent = pink,
                wallpaperAccent = pink,
                systemAccent = pink,
            ),
        )
        assertEquals(
            ColorSourceOption.FIXED,
            resolveEffectiveSource(
                requested = ColorSourceOption.FIXED,
                chatBackgroundAccent = pink,
                wallpaperAccent = pink,
                systemAccent = pink,
            ),
        )
    }

    @Test
    fun `description tells where the color comes from`() {
        val pink = Color(0xFFE8A0B4)
        val appText = accentSourceDescription(
            requested = ColorSourceOption.AUTO,
            chatBackgroundAccent = pink,
            wallpaperAccent = null,
            systemAccent = Color(0xFF4D6BFE),
        )
        assertTrue(appText.contains("聊天背景图"))
        assertTrue(appText.contains(hexOf(pink)))
        val fixedText = accentSourceDescription(
            requested = ColorSourceOption.FIXED,
            chatBackgroundAccent = pink,
            wallpaperAccent = pink,
            systemAccent = pink,
        )
        assertTrue(fixedText.contains("固定配色"))
    }
}
