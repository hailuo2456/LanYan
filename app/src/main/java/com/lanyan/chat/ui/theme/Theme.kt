package com.lanyan.chat.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.lanyan.chat.data.model.ThemeMode
import com.lanyan.chat.data.model.ThemeStyle
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val BrandBlue = Color(0xFF4D6BFE)
private val LightColors = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE8ECFF),
    onPrimaryContainer = Color(0xFF15265F),
    secondary = Color(0xFF5D6272),
    background = Color(0xFFF8F9FC),
    onBackground = Color(0xFF0F1217),
    surface = Color.White,
    onSurface = Color(0xFF0F1217),
    surfaceVariant = Color(0xFFF0F2F6),
    onSurfaceVariant = Color(0xFF565D6B),
    outline = Color(0xFFD9DDE7),
    outlineVariant = Color(0xFFE9ECF2),
    error = Color(0xFFBA1A1A),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9DAEFF),
    onPrimary = Color(0xFF10266F),
    primaryContainer = Color(0xFF2E438F),
    onPrimaryContainer = Color(0xFFE4E8FF),
    background = Color(0xFF101216),
    onBackground = Color(0xFFF7F8FC),
    surface = Color(0xFF17191F),
    onSurface = Color(0xFFF7F8FC),
    surfaceVariant = Color(0xFF24272E),
    onSurfaceVariant = Color(0xFFC6CBD6),
    outline = Color(0xFF484D59),
    outlineVariant = Color(0xFF2C3038),
    error = Color(0xFFBA1A1A),
)

/**
 * 自定义主题配色。
 *
 * 字段与 Material3 的 ColorScheme 对应，颜色使用 `#RRGGBB` 或 `#AARRGGBB`。
 * 用户可在 设置 → 外观 → 自定义主题 里粘贴 JSON 保存；
 * 缺省字段会回退到默认配色。
 */
@Serializable
data class CustomTheme(
    val name: String = "自定义主题",
    /** 是否使用深色底（决定文字、分割线等基础色）。 */
    val dark: Boolean = true,
    val primary: String = "#4D6BFE",
    val onPrimary: String = "#FFFFFF",
    val primaryContainer: String = "#1E2A5A",
    val onPrimaryContainer: String = "#DCE3FF",
    val secondary: String = "#8A8F9C",
    val background: String = "#0D0D0D",
    val onBackground: String = "#F5F5F5",
    val surface: String = "#1A1A1A",
    val onSurface: String = "#F5F5F5",
    val surfaceVariant: String = "#262626",
    val onSurfaceVariant: String = "#9E9E9E",
    val outline: String = "#3A3A3A",
    val outlineVariant: String = "#2A2A2A",
    val error: String = "#FF6B6B",
)

/** DeepSeek 风格深色主题（参考其设置页与首页配色）。 */
internal val DeepSeekDark = CustomTheme(
    name = "DeepSeek 深色",
    dark = true,
    primary = "#4D6BFE",
    onPrimary = "#FFFFFF",
    primaryContainer = "#1E2A5A",
    onPrimaryContainer = "#DCE3FF",
    secondary = "#8A8F9C",
    background = "#0D0D0D",
    onBackground = "#F5F5F5",
    surface = "#1A1A1A",
    onSurface = "#F5F5F5",
    surfaceVariant = "#262626",
    onSurfaceVariant = "#9E9E9E",
    outline = "#3A3A3A",
    outlineVariant = "#2A2A2A",
    error = "#FF6B6B",
)

/** DeepSeek 风格浅色主题。 */
internal val DeepSeekLight = CustomTheme(
    name = "DeepSeek 浅色",
    dark = false,
    primary = "#4D6BFE",
    onPrimary = "#FFFFFF",
    primaryContainer = "#E8ECFF",
    onPrimaryContainer = "#15265F",
    secondary = "#5D6272",
    background = "#FFFFFF",
    onBackground = "#111111",
    surface = "#F7F7F8",
    onSurface = "#111111",
    surfaceVariant = "#ECECEF",
    onSurfaceVariant = "#555555",
    outline = "#D9D9D9",
    outlineVariant = "#E8E8E8",
    error = "#BA1A1A",
)

/** 解析 `#RRGGBB` / `#AARRGGBB`；格式不对时返回 [fallback]。 */
internal fun parseHexColor(hex: String, fallback: Color): Color {
    val cleaned = hex.trim().removePrefix("#")
    val value = when (cleaned.length) {
        6 -> cleaned.toLongOrNull(16)?.let { 0xFF000000L or it }
        8 -> cleaned.toLongOrNull(16)
        else -> null
    } ?: return fallback
    return Color(value)
}

/** 把自定义主题转成 Material3 的 ColorScheme。 */
internal fun schemeFrom(theme: CustomTheme): ColorScheme {
    val base = if (theme.dark) darkColorScheme() else lightColorScheme()
    return if (theme.dark) {
        darkColorScheme(
            primary = parseHexColor(theme.primary, base.primary),
            onPrimary = parseHexColor(theme.onPrimary, base.onPrimary),
            primaryContainer = parseHexColor(theme.primaryContainer, base.primaryContainer),
            onPrimaryContainer = parseHexColor(theme.onPrimaryContainer, base.onPrimaryContainer),
            secondary = parseHexColor(theme.secondary, base.secondary),
            background = parseHexColor(theme.background, base.background),
            onBackground = parseHexColor(theme.onBackground, base.onBackground),
            surface = parseHexColor(theme.surface, base.surface),
            onSurface = parseHexColor(theme.onSurface, base.onSurface),
            surfaceVariant = parseHexColor(theme.surfaceVariant, base.surfaceVariant),
            onSurfaceVariant = parseHexColor(theme.onSurfaceVariant, base.onSurfaceVariant),
            outline = parseHexColor(theme.outline, base.outline),
            outlineVariant = parseHexColor(theme.outlineVariant, base.outlineVariant),
            error = parseHexColor(theme.error, base.error),
        )
    } else {
        lightColorScheme(
            primary = parseHexColor(theme.primary, base.primary),
            onPrimary = parseHexColor(theme.onPrimary, base.onPrimary),
            primaryContainer = parseHexColor(theme.primaryContainer, base.primaryContainer),
            onPrimaryContainer = parseHexColor(theme.onPrimaryContainer, base.onPrimaryContainer),
            secondary = parseHexColor(theme.secondary, base.secondary),
            background = parseHexColor(theme.background, base.background),
            onBackground = parseHexColor(theme.onBackground, base.onBackground),
            surface = parseHexColor(theme.surface, base.surface),
            onSurface = parseHexColor(theme.onSurface, base.onSurface),
            surfaceVariant = parseHexColor(theme.surfaceVariant, base.surfaceVariant),
            onSurfaceVariant = parseHexColor(theme.onSurfaceVariant, base.onSurfaceVariant),
            outline = parseHexColor(theme.outline, base.outline),
            outlineVariant = parseHexColor(theme.outlineVariant, base.outlineVariant),
            error = parseHexColor(theme.error, base.error),
        )
    }
}

private val customThemeJson = Json { ignoreUnknownKeys = true }

/** 解析用户粘贴的自定义主题 JSON，格式不对时返回 null。 */
internal fun parseCustomTheme(raw: String): CustomTheme? =
    runCatching { customThemeJson.decodeFromString(CustomTheme.serializer(), raw) }.getOrNull()

/** 给设置页「编辑自定义主题」用的示例 JSON。 */
fun customThemeTemplate(): String = """
    {
      "name": "我的主题",
      "dark": true,
      "primary": "#4D6BFE",
      "background": "#0D0D0D",
      "onBackground": "#F5F5F5",
      "surface": "#1A1A1A",
      "onSurface": "#F5F5F5",
      "surfaceVariant": "#262626",
      "onSurfaceVariant": "#9E9E9E",
      "outline": "#3A3A3A",
      "outlineVariant": "#2A2A2A",
      "primaryContainer": "#1E2A5A",
      "onPrimaryContainer": "#DCE3FF",
      "error": "#FF6B6B"
    }
""".trimIndent()

@Composable
fun LanYanTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    themeStyle: ThemeStyle = ThemeStyle.LANYAN,
    customThemeJson: String = "",
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = when (themeStyle) {
        ThemeStyle.LANYAN -> if (darkTheme) DarkColors else LightColors
        ThemeStyle.DEEPSEEK -> schemeFrom(if (darkTheme) DeepSeekDark else DeepSeekLight)
        ThemeStyle.CUSTOM -> parseCustomTheme(customThemeJson)?.let { schemeFrom(it) }
            ?: (if (darkTheme) DarkColors else LightColors)
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = MaterialTheme.typography,
        content = content,
    )
}
