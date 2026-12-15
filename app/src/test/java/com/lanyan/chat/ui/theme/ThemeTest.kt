package com.lanyan.chat.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {

    @Test
    fun `parse hex color with 6 digits`() {
        assertEquals(Color(0xFF4D6BFE), parseHexColor("#4D6BFE", Color.Black))
    }

    @Test
    fun `parse hex color with alpha`() {
        assertEquals(Color(0x804D6BFE), parseHexColor("#804D6BFE", Color.Black))
    }

    @Test
    fun `invalid color falls back`() {
        assertEquals(Color.Black, parseHexColor("not-a-color", Color.Black))
        assertEquals(Color.Black, parseHexColor("#12345", Color.Black))
    }

    @Test
    fun `valid custom theme json parses`() {
        val json = """
            {"name":"我的主题","dark":true,"primary":"#112233","background":"#000000"}
        """.trimIndent()
        val theme = parseCustomTheme(json)
        assertNotNull(theme)
        assertEquals("我的主题", theme!!.name)
        assertTrue(theme.dark)
        assertEquals("#112233", theme.primary)
    }

    @Test
    fun `invalid custom theme json returns null`() {
        assertNull(parseCustomTheme("not json"))
        assertNull(parseCustomTheme(""))
    }

    @Test
    fun `missing fields use defaults`() {
        val theme = parseCustomTheme("""{"name":"仅名字"}""")
        assertNotNull(theme)
        assertEquals("#4D6BFE", theme!!.primary)
        assertTrue(theme.dark)
    }

    @Test
    fun `deepseek theme has near black background`() {
        assertEquals("#0D0D0D", DeepSeekDark.background)
        assertEquals("#4D6BFE", DeepSeekDark.primary)
    }

    @Test
    fun `template is valid json`() {
        assertNotNull(parseCustomTheme(customThemeTemplate()))
    }

    @Test
    fun `scheme is built from custom theme`() {
        val theme = CustomTheme(
            name = "测试",
            dark = true,
            primary = "#FF0000",
            background = "#000000",
            surface = "#111111",
        )
        val scheme = schemeFrom(theme)
        assertEquals(Color(0xFFFF0000), scheme.primary)
        assertEquals(Color(0xFF000000), scheme.background)
        assertEquals(Color(0xFF111111), scheme.surface)
    }
}
