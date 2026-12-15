package com.lanyan.chat.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lanyan.chat.data.model.ThemeMode
import com.lanyan.chat.data.model.ThemeStyle
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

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

/** 侧边栏风格。default 为澜言原本的“品牌 + 新对话 + 最近对话”布局；deepseek 为搜索置顶 + 日期分组。 */
enum class SidebarStyle { DEFAULT, DEEPSEEK }

/** 设置页风格。cards 为每个分区一张卡片；grouped 为小标题 + 分组卡片。 */
enum class SettingsStyle { CARDS, GROUPED }

/**
 * 主题里与功能无关的视觉参数。
 *
 * 圆角由 [cornerRadius] 推导出从小到大几档，界面各处统一使用；
 * 侧边栏宽、欢迎语也放在主题里，换主题时一起变。
 */
data class AppStyle(
    val cornerRadius: Int = 12,
    val sidebarStyle: SidebarStyle = SidebarStyle.DEFAULT,
    val settingsStyle: SettingsStyle = SettingsStyle.CARDS,
    val sidebarWidth: Int = 300,
    val welcomeTitle: String = "今天想聊点什么？",
    val welcomeSubtitle: String = "我可以回答问题、协助创作，也会记住你允许保留的偏好。",
) {
    val radiusTiny: Dp get() = (cornerRadius - 6).coerceAtLeast(0).dp
    val radiusSmall: Dp get() = (cornerRadius - 4).coerceAtLeast(0).dp
    val radiusMedium: Dp get() = cornerRadius.coerceAtLeast(0).dp
    val radiusLarge: Dp get() = (cornerRadius + 4).dp
    val radiusXLarge: Dp get() = (cornerRadius + 8).dp
    val radiusXXLarge: Dp get() = (cornerRadius + 12).dp
}

/** 当前主题的视觉参数，由 [LanYanTheme] 提供。 */
val LocalAppStyle = staticCompositionLocalOf { AppStyle() }

/**
 * 主题配色 + 视觉参数。
 *
 * 字段与 Material3 的 ColorScheme 对应，颜色使用 `#RRGGBB` 或 `#AARRGGBB`。
 * 用户可在 设置 → 外观 → 自定义主题 里粘贴 JSON 保存；
 * 缺省字段会回退到默认值。具体字段说明见使用手册。
 */
@Serializable
data class CustomTheme(
    val name: String = "自定义主题",
    /** 是否使用深色底。 */
    val dark: Boolean = true,

    // ---- 视觉参数（与功能无关，全部可由主题控制）----
    /** 基础圆角（dp），界面各处圆角由它推导。 */
    val cornerRadius: Int = 12,
    /** 侧边栏风格：default / deepseek。 */
    val sidebarStyle: String = "default",
    /** 设置页风格：cards / grouped。 */
    val settingsStyle: String = "cards",
    /** 侧边栏宽度（dp）。 */
    val sidebarWidth: Int = 300,
    /** 首页欢迎语标题 / 副标题（副标题留空则不显示）。 */
    val welcomeTitle: String = "今天想聊点什么？",
    val welcomeSubtitle: String = "我可以回答问题、协助创作，也会记住你允许保留的偏好。",

    // ---- 配色 ----
    val primary: String = "#4D6BFE",
    val onPrimary: String = "#FFFFFF",
    val primaryContainer: String = "#1E2A5A",
    val onPrimaryContainer: String = "#DCE3FF",
    val inversePrimary: String = "#9DAEFF",
    val secondary: String = "#9AA0AE",
    val onSecondary: String = "#101216",
    val secondaryContainer: String = "#2A2F3A",
    val onSecondaryContainer: String = "#DCE1EC",
    val tertiary: String = "#6C8CFF",
    val onTertiary: String = "#FFFFFF",
    val tertiaryContainer: String = "#24305A",
    val onTertiaryContainer: String = "#DCE3FF",
    val background: String = "#0D0D0D",
    val onBackground: String = "#F5F5F5",
    val surface: String = "#1A1A1A",
    val onSurface: String = "#F5F5F5",
    val surfaceVariant: String = "#262626",
    val onSurfaceVariant: String = "#9E9E9E",
    val surfaceTint: String = "#4D6BFE",
    val inverseSurface: String = "#E5E5E5",
    val inverseOnSurface: String = "#2A2A2A",
    val error: String = "#FF6B6B",
    val onError: String = "#1A0000",
    val errorContainer: String = "#4A1C1C",
    val onErrorContainer: String = "#FFDAD6",
    val outline: String = "#3A3A3A",
    val outlineVariant: String = "#2A2A2A",
    val scrim: String = "#000000",
    val surfaceBright: String = "#333333",
    val surfaceDim: String = "#0D0D0D",
    val surfaceContainerLowest: String = "#0A0A0A",
    val surfaceContainerLow: String = "#161616",
    val surfaceContainer: String = "#1F1F1F",
    val surfaceContainerHigh: String = "#262626",
    val surfaceContainerHighest: String = "#303030",
)

/** DeepSeek 风格深色主题（参考其设置页与首页配色）。 */
internal val DeepSeekDark = CustomTheme(
    name = "DeepSeek 深色",
    dark = true,
    cornerRadius = 14,
    sidebarStyle = "deepseek",
    settingsStyle = "grouped",
    sidebarWidth = 310,
    welcomeTitle = "你好，让我们开始聊天吧",
    welcomeSubtitle = "",
    primary = "#4D6BFE",
    onPrimary = "#FFFFFF",
    primaryContainer = "#1E2A5A",
    onPrimaryContainer = "#DCE3FF",
    inversePrimary = "#9DAEFF",
    secondary = "#9AA0AE",
    onSecondary = "#101216",
    secondaryContainer = "#2A2F3A",
    onSecondaryContainer = "#DCE1EC",
    tertiary = "#6C8CFF",
    onTertiary = "#FFFFFF",
    tertiaryContainer = "#24305A",
    onTertiaryContainer = "#DCE3FF",
    background = "#0D0D0D",
    onBackground = "#F5F5F5",
    surface = "#1A1A1A",
    onSurface = "#F5F5F5",
    surfaceVariant = "#262626",
    onSurfaceVariant = "#9E9E9E",
    surfaceTint = "#4D6BFE",
    inverseSurface = "#E5E5E5",
    inverseOnSurface = "#2A2A2A",
    error = "#FF6B6B",
    onError = "#1A0000",
    errorContainer = "#4A1C1C",
    onErrorContainer = "#FFDAD6",
    outline = "#3A3A3A",
    outlineVariant = "#2A2A2A",
    scrim = "#000000",
    surfaceBright = "#333333",
    surfaceDim = "#0D0D0D",
    surfaceContainerLowest = "#0A0A0A",
    surfaceContainerLow = "#161616",
    surfaceContainer = "#1F1F1F",
    surfaceContainerHigh = "#262626",
    surfaceContainerHighest = "#303030",
)

/** DeepSeek 风格浅色主题。 */
internal val DeepSeekLight = CustomTheme(
    name = "DeepSeek 浅色",
    dark = false,
    cornerRadius = 14,
    sidebarStyle = "deepseek",
    settingsStyle = "grouped",
    sidebarWidth = 310,
    welcomeTitle = "你好，让我们开始聊天吧",
    welcomeSubtitle = "",
    primary = "#4D6BFE",
    onPrimary = "#FFFFFF",
    primaryContainer = "#E8ECFF",
    onPrimaryContainer = "#15265F",
    inversePrimary = "#9DAEFF",
    secondary = "#5D6272",
    onSecondary = "#FFFFFF",
    secondaryContainer = "#E3E5EE",
    onSecondaryContainer = "#1A1C24",
    tertiary = "#3450D8",
    onTertiary = "#FFFFFF",
    tertiaryContainer = "#DCE3FF",
    onTertiaryContainer = "#15265F",
    background = "#FFFFFF",
    onBackground = "#111111",
    surface = "#F7F7F8",
    onSurface = "#111111",
    surfaceVariant = "#ECECEF",
    onSurfaceVariant = "#5F5F66",
    surfaceTint = "#4D6BFE",
    inverseSurface = "#2E2E33",
    inverseOnSurface = "#F5F5F5",
    error = "#BA1A1A",
    onError = "#FFFFFF",
    errorContainer = "#FFDAD6",
    onErrorContainer = "#410002",
    outline = "#D9D9D9",
    outlineVariant = "#E8E8E8",
    scrim = "#000000",
    surfaceBright = "#FFFFFF",
    surfaceDim = "#E8E8EC",
    surfaceContainerLowest = "#FFFFFF",
    surfaceContainerLow = "#F5F5F7",
    surfaceContainer = "#F0F0F3",
    surfaceContainerHigh = "#E8E8EC",
    surfaceContainerHighest = "#E0E0E5",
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
    fun c(hex: String, fallback: Color) = parseHexColor(hex, fallback)
    return if (theme.dark) {
        darkColorScheme(
            primary = c(theme.primary, base.primary),
            onPrimary = c(theme.onPrimary, base.onPrimary),
            primaryContainer = c(theme.primaryContainer, base.primaryContainer),
            onPrimaryContainer = c(theme.onPrimaryContainer, base.onPrimaryContainer),
            inversePrimary = c(theme.inversePrimary, base.inversePrimary),
            secondary = c(theme.secondary, base.secondary),
            onSecondary = c(theme.onSecondary, base.onSecondary),
            secondaryContainer = c(theme.secondaryContainer, base.secondaryContainer),
            onSecondaryContainer = c(theme.onSecondaryContainer, base.onSecondaryContainer),
            tertiary = c(theme.tertiary, base.tertiary),
            onTertiary = c(theme.onTertiary, base.onTertiary),
            tertiaryContainer = c(theme.tertiaryContainer, base.tertiaryContainer),
            onTertiaryContainer = c(theme.onTertiaryContainer, base.onTertiaryContainer),
            background = c(theme.background, base.background),
            onBackground = c(theme.onBackground, base.onBackground),
            surface = c(theme.surface, base.surface),
            onSurface = c(theme.onSurface, base.onSurface),
            surfaceVariant = c(theme.surfaceVariant, base.surfaceVariant),
            onSurfaceVariant = c(theme.onSurfaceVariant, base.onSurfaceVariant),
            surfaceTint = c(theme.surfaceTint, base.surfaceTint),
            inverseSurface = c(theme.inverseSurface, base.inverseSurface),
            inverseOnSurface = c(theme.inverseOnSurface, base.inverseOnSurface),
            error = c(theme.error, base.error),
            onError = c(theme.onError, base.onError),
            errorContainer = c(theme.errorContainer, base.errorContainer),
            onErrorContainer = c(theme.onErrorContainer, base.onErrorContainer),
            outline = c(theme.outline, base.outline),
            outlineVariant = c(theme.outlineVariant, base.outlineVariant),
            scrim = c(theme.scrim, base.scrim),
            surfaceBright = c(theme.surfaceBright, base.surfaceBright),
            surfaceDim = c(theme.surfaceDim, base.surfaceDim),
            surfaceContainerLowest = c(theme.surfaceContainerLowest, base.surfaceContainerLowest),
            surfaceContainerLow = c(theme.surfaceContainerLow, base.surfaceContainerLow),
            surfaceContainer = c(theme.surfaceContainer, base.surfaceContainer),
            surfaceContainerHigh = c(theme.surfaceContainerHigh, base.surfaceContainerHigh),
            surfaceContainerHighest = c(theme.surfaceContainerHighest, base.surfaceContainerHighest),
        )
    } else {
        lightColorScheme(
            primary = c(theme.primary, base.primary),
            onPrimary = c(theme.onPrimary, base.onPrimary),
            primaryContainer = c(theme.primaryContainer, base.primaryContainer),
            onPrimaryContainer = c(theme.onPrimaryContainer, base.onPrimaryContainer),
            inversePrimary = c(theme.inversePrimary, base.inversePrimary),
            secondary = c(theme.secondary, base.secondary),
            onSecondary = c(theme.onSecondary, base.onSecondary),
            secondaryContainer = c(theme.secondaryContainer, base.secondaryContainer),
            onSecondaryContainer = c(theme.onSecondaryContainer, base.onSecondaryContainer),
            tertiary = c(theme.tertiary, base.tertiary),
            onTertiary = c(theme.onTertiary, base.onTertiary),
            tertiaryContainer = c(theme.tertiaryContainer, base.tertiaryContainer),
            onTertiaryContainer = c(theme.onTertiaryContainer, base.onTertiaryContainer),
            background = c(theme.background, base.background),
            onBackground = c(theme.onBackground, base.onBackground),
            surface = c(theme.surface, base.surface),
            onSurface = c(theme.onSurface, base.onSurface),
            surfaceVariant = c(theme.surfaceVariant, base.surfaceVariant),
            onSurfaceVariant = c(theme.onSurfaceVariant, base.onSurfaceVariant),
            surfaceTint = c(theme.surfaceTint, base.surfaceTint),
            inverseSurface = c(theme.inverseSurface, base.inverseSurface),
            inverseOnSurface = c(theme.inverseOnSurface, base.inverseOnSurface),
            error = c(theme.error, base.error),
            onError = c(theme.onError, base.onError),
            errorContainer = c(theme.errorContainer, base.errorContainer),
            onErrorContainer = c(theme.onErrorContainer, base.onErrorContainer),
            outline = c(theme.outline, base.outline),
            outlineVariant = c(theme.outlineVariant, base.outlineVariant),
            scrim = c(theme.scrim, base.scrim),
            surfaceBright = c(theme.surfaceBright, base.surfaceBright),
            surfaceDim = c(theme.surfaceDim, base.surfaceDim),
            surfaceContainerLowest = c(theme.surfaceContainerLowest, base.surfaceContainerLowest),
            surfaceContainerLow = c(theme.surfaceContainerLow, base.surfaceContainerLow),
            surfaceContainer = c(theme.surfaceContainer, base.surfaceContainer),
            surfaceContainerHigh = c(theme.surfaceContainerHigh, base.surfaceContainerHigh),
            surfaceContainerHighest = c(theme.surfaceContainerHighest, base.surfaceContainerHighest),
        )
    }
}

/** 把主题里的风格字段转成界面使用的视觉参数。 */
internal fun CustomTheme.toAppStyle(): AppStyle = AppStyle(
    cornerRadius = cornerRadius.coerceIn(0, 40),
    sidebarStyle = when (sidebarStyle.trim().lowercase()) {
        "deepseek" -> SidebarStyle.DEEPSEEK
        else -> SidebarStyle.DEFAULT
    },
    settingsStyle = when (settingsStyle.trim().lowercase()) {
        "grouped" -> SettingsStyle.GROUPED
        else -> SettingsStyle.CARDS
    },
    sidebarWidth = sidebarWidth.coerceIn(240, 420),
    welcomeTitle = welcomeTitle,
    welcomeSubtitle = welcomeSubtitle,
)

private val customThemeJson = Json { ignoreUnknownKeys = true }

/** 解析用户粘贴的自定义主题 JSON，格式不对时返回 null。 */
internal fun parseCustomTheme(raw: String): CustomTheme? =
    runCatching { customThemeJson.decodeFromString(CustomTheme.serializer(), raw) }.getOrNull()

/** 给设置页「编辑自定义主题」用的示例 JSON。 */
fun customThemeTemplate(): String = """
    {
      "name": "我的主题",
      "dark": true,
      "cornerRadius": 12,
      "sidebarStyle": "default",
      "settingsStyle": "cards",
      "sidebarWidth": 300,
      "welcomeTitle": "今天想聊点什么？",
      "welcomeSubtitle": "我可以回答问题、协助创作，也会记住你允许保留的偏好。",
      "primary": "#4D6BFE",
      "onPrimary": "#FFFFFF",
      "background": "#0D0D0D",
      "onBackground": "#F5F5F5",
      "surface": "#1A1A1A",
      "onSurface": "#F5F5F5",
      "surfaceVariant": "#262626",
      "onSurfaceVariant": "#9E9E9E",
      "surfaceContainer": "#1F1F1F",
      "surfaceContainerHigh": "#262626",
      "surfaceContainerLow": "#161616",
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
    val config = when (themeStyle) {
        ThemeStyle.LANYAN -> null
        ThemeStyle.DEEPSEEK -> if (darkTheme) DeepSeekDark else DeepSeekLight
        ThemeStyle.CUSTOM -> parseCustomTheme(customThemeJson)
    }
    val colorScheme = config?.let { schemeFrom(it) }
        ?: if (darkTheme) DarkColors else LightColors
    val appStyle = config?.toAppStyle() ?: AppStyle()
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(appStyle.radiusTiny),
        small = RoundedCornerShape(appStyle.radiusSmall),
        medium = RoundedCornerShape(appStyle.radiusMedium),
        large = RoundedCornerShape(appStyle.radiusLarge),
        extraLarge = RoundedCornerShape(appStyle.radiusXLarge),
    )
    CompositionLocalProvider(LocalAppStyle provides appStyle) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MaterialTheme.typography,
            shapes = shapes,
            content = content,
        )
    }
}
