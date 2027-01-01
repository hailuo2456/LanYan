package com.lanyan.chat.ui.theme

import androidx.compose.ui.graphics.Color
import com.lanyan.chat.data.model.ColorSourceOption
import com.lanyan.chat.data.model.ThemeStyle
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
        assertEquals("#151517", DeepSeekDark.background)
        assertEquals("#5686FE", DeepSeekDark.primary)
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

    @Test
    fun `custom theme controls corner radius sidebar and settings style`() {
        val json = """
            {
              "name": "扁平",
              "dark": true,
              "cornerRadius": 4,
              "sidebarStyle": "deepseek",
              "settingsStyle": "grouped",
              "sidebarWidth": 340,
              "welcomeTitle": "欢迎",
              "welcomeSubtitle": ""
            }
        """.trimIndent()
        val theme = parseCustomTheme(json)
        assertNotNull(theme)
        val style = theme!!.toAppStyle()
        assertEquals(4, style.cornerRadius)
        assertEquals(SidebarStyle.DEEPSEEK, style.sidebarStyle)
        assertEquals(SettingsStyle.GROUPED, style.settingsStyle)
        assertEquals(340, style.sidebarWidth)
        assertEquals("欢迎", style.welcomeTitle)
        assertEquals("", style.welcomeSubtitle)
    }

    @Test
    fun `default style matches deepseek demo layout`() {
        val style = CustomTheme().toAppStyle()
        assertEquals(14, style.cornerRadius)
        assertEquals(SidebarStyle.DEEPSEEK, style.sidebarStyle)
        assertEquals(SettingsStyle.GROUPED, style.settingsStyle)
        assertEquals(261, style.sidebarWidth)
    }

    @Test
    fun `radius scale grows with corner radius`() {
        val small = AppStyle(cornerRadius = 8)
        val large = AppStyle(cornerRadius = 20)
        assertTrue(small.radiusMedium < large.radiusMedium)
        assertEquals(8f, small.radiusMedium.value)
        assertEquals(20f, large.radiusMedium.value)
        assertEquals(4f, small.radiusSmall.value)
        assertEquals(2f, small.radiusTiny.value)
        assertEquals(32f, large.radiusXXLarge.value)
    }

    @Test
    fun `deepseek preset uses grouped settings and date sidebar`() {
        val style = DeepSeekDark.toAppStyle()
        assertEquals(SidebarStyle.DEEPSEEK, style.sidebarStyle)
        assertEquals(SettingsStyle.GROUPED, style.settingsStyle)
        assertEquals(14, style.cornerRadius)
        assertEquals(261, style.sidebarWidth)
        assertEquals("今天有什么可以帮到你？", style.welcomeTitle)
    }

    @Test
    fun `full color roles are replaceable`() {
        val theme = CustomTheme(
            dark = true,
            surfaceContainer = "#123456",
            surfaceContainerHigh = "#223456",
            outlineVariant = "#334455",
        )
        val scheme = schemeFrom(theme)
        assertEquals(Color(0xFF123456), scheme.surfaceContainer)
        assertEquals(Color(0xFF223456), scheme.surfaceContainerHigh)
        assertEquals(Color(0xFF334455), scheme.outlineVariant)
    }

    @Test
    fun `sidebar width is clamped to a usable range`() {
        assertEquals(240, CustomTheme(sidebarWidth = 10).toAppStyle().sidebarWidth)
        assertEquals(420, CustomTheme(sidebarWidth = 9999).toAppStyle().sidebarWidth)
    }

    @Test
    fun `app palette wins over system dynamic color`() {
        assertEquals(
            ColorSource.APP,
            resolveColorSource(
                themeStyle = ThemeStyle.LANYAN,
                hasCustomTheme = false,
                effective = ColorSourceOption.APP,
                hasAccent = true,
                dynamicSupported = true,
            ),
        )
        assertEquals(
            ColorSource.DYNAMIC,
            resolveColorSource(
                themeStyle = ThemeStyle.LANYAN,
                hasCustomTheme = false,
                effective = ColorSourceOption.SYSTEM,
                hasAccent = false,
                dynamicSupported = true,
            ),
        )
    }

    @Test
    fun `app palette without accent falls back to system or preset`() {
        assertEquals(
            ColorSource.DYNAMIC,
            resolveColorSource(
                themeStyle = ThemeStyle.LANYAN,
                hasCustomTheme = false,
                effective = ColorSourceOption.APP,
                hasAccent = false,
                dynamicSupported = true,
            ),
        )
        assertEquals(
            ColorSource.PRESET,
            resolveColorSource(
                themeStyle = ThemeStyle.LANYAN,
                hasCustomTheme = false,
                effective = ColorSourceOption.APP,
                hasAccent = false,
                dynamicSupported = false,
            ),
        )
    }

    @Test
    fun `custom theme keeps its own colors even with dynamic color on`() {
        assertEquals(
            ColorSource.CUSTOM,
            resolveColorSource(
                themeStyle = ThemeStyle.CUSTOM,
                hasCustomTheme = true,
                effective = ColorSourceOption.APP,
                hasAccent = true,
                dynamicSupported = true,
            ),
        )
        // 自定义主题的 JSON 解析失败时没有配色可用，退回应用内取色
        assertEquals(
            ColorSource.APP,
            resolveColorSource(
                themeStyle = ThemeStyle.CUSTOM,
                hasCustomTheme = false,
                effective = ColorSourceOption.APP,
                hasAccent = true,
                dynamicSupported = true,
            ),
        )
    }

    @Test
    fun `fixed source keeps built in colors`() {
        assertEquals(
            ColorSource.PRESET,
            resolveColorSource(
                themeStyle = ThemeStyle.LANYAN,
                hasCustomTheme = false,
                effective = ColorSourceOption.FIXED,
                hasAccent = true,
                dynamicSupported = true,
            ),
        )
    }

    @Test
    fun `material corner radius follows material you scale`() {
        assertEquals(16, MATERIAL_CORNER_RADIUS)
    }
}

// ---- 字体与圆角回归检查（追加在类外不方便测 private，这里独立测试类） ----
class AppTypographyAndShapeTest {
    @Test
    fun `global typography uses bundled font family`() {
        org.junit.Assert.assertEquals(LanYanFontFamily, AppTypography.bodyLarge.fontFamily)
        org.junit.Assert.assertEquals(LanYanFontFamily, AppTypography.titleLarge.fontFamily)
    }
}
