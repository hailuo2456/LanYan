package com.lanyan.chat.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lanyan.chat.R
import com.lanyan.chat.data.model.ColorSourceOption
import com.lanyan.chat.data.model.ThemeMode
import com.lanyan.chat.data.model.ThemeStyle
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

val BrandBlue = Color(0xFF3964FE)

/**
 * LanYan Sans：基于开源 Noto Sans SC（SIL OFL 1.1，见 assets/licenses/OFL-NotoSansSC.txt）
 * 裁剪常用汉字与符号的 400/500/700 三个字重。
 *
 * 生僻字不在子集内时由系统自动回退到设备默认中文字体，不会出现方块字。
 */
internal val LanYanFontFamily = FontFamily(
    Font(R.font.lanyan_sans_regular, FontWeight.Normal),
    Font(R.font.lanyan_sans_medium, FontWeight.Medium),
    Font(R.font.lanyan_sans_bold, FontWeight.Bold),
    Font(R.font.lanyan_sans_medium, FontWeight.SemiBold),
)

private fun TextStyle.withAppFont(spacing: Float = -0.15f): TextStyle =
    copy(fontFamily = LanYanFontFamily, letterSpacing = (letterSpacing.value + spacing).sp)

private val baseAppTypography = Typography()

/** 全局统一字体与字距：标题略收紧字距，更接近 Android 17 / Material 3 的现代排版。 */
internal val AppTypography: Typography = baseAppTypography.copy(
    displayLarge = baseAppTypography.displayLarge.withAppFont(-0.3f),
    displayMedium = baseAppTypography.displayMedium.withAppFont(-0.25f),
    displaySmall = baseAppTypography.displaySmall.withAppFont(-0.2f),
    headlineLarge = baseAppTypography.headlineLarge.withAppFont(-0.2f),
    headlineMedium = baseAppTypography.headlineMedium.withAppFont(-0.2f),
    headlineSmall = baseAppTypography.headlineSmall.withAppFont(-0.15f),
    titleLarge = baseAppTypography.titleLarge.withAppFont(-0.15f),
    titleMedium = baseAppTypography.titleMedium.withAppFont(-0.1f),
    titleSmall = baseAppTypography.titleSmall.withAppFont(-0.1f),
    bodyLarge = baseAppTypography.bodyLarge.withAppFont(-0.1f),
    bodyMedium = baseAppTypography.bodyMedium.withAppFont(-0.05f),
    bodySmall = baseAppTypography.bodySmall.withAppFont(-0.05f),
    labelLarge = baseAppTypography.labelLarge.withAppFont(),
    labelMedium = baseAppTypography.labelMedium.withAppFont(0f),
    labelSmall = baseAppTypography.labelSmall.withAppFont(0f),
)
private val LightColors = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4EDFD),
    onPrimaryContainer = Color(0xFF15265F),
    inversePrimary = Color(0xFF9DAEFF),
    secondary = Color(0xFF61666B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEEF2F6),
    onSecondaryContainer = Color(0xFF0F1115),
    tertiary = Color(0xFF3450D8),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDCE3FF),
    onTertiaryContainer = Color(0xFF15265F),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF0F1115),
    surface = Color.White,
    onSurface = Color(0xFF0F1115),
    surfaceVariant = Color(0xFFEEF0F3),
    onSurfaceVariant = Color(0xFF61666B),
    surfaceTint = BrandBlue,
    inverseSurface = Color(0xFF2E3136),
    inverseOnSurface = Color(0xFFF9FAFB),
    error = Color(0xFFD93025),
    onError = Color.White,
    errorContainer = Color(0xFFFFE5E5),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFFD8DDE3),
    outlineVariant = Color(0xFFE5E8EC),
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFF4F6F8),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF9FAFB),
    surfaceContainer = Color(0xFFF1F3F5),
    surfaceContainerHigh = Color(0xFFE9ECF0),
    surfaceContainerHighest = Color(0xFFE1E5EB),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF5686FE),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF283142),
    onPrimaryContainer = Color(0xFFDCE6FF),
    inversePrimary = Color(0xFF3964FE),
    secondary = Color(0xFFCFD3D6),
    onSecondary = Color(0xFF151517),
    secondaryContainer = Color(0xFF2C2C2E),
    onSecondaryContainer = Color(0xFFF9FAFB),
    tertiary = Color(0xFF9DAEFF),
    onTertiary = Color(0xFF10266F),
    tertiaryContainer = Color(0xFF24305A),
    onTertiaryContainer = Color(0xFFDCE3FF),
    background = Color(0xFF151517),
    onBackground = Color(0xFFF9FAFB),
    surface = Color(0xFF151517),
    onSurface = Color(0xFFF9FAFB),
    surfaceVariant = Color(0xFF2C2C2E),
    onSurfaceVariant = Color(0xFFADB2B8),
    surfaceTint = Color(0xFF5686FE),
    inverseSurface = Color(0xFFE5E7EB),
    inverseOnSurface = Color(0xFF1F1F21),
    error = Color(0xFFF25A5A),
    onError = Color(0xFF1A0000),
    errorContainer = Color(0xFF4A1C1C),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF44474C),
    outlineVariant = Color(0xFF2F3237),
    scrim = Color.Black,
    surfaceBright = Color(0xFF353536),
    surfaceDim = Color(0xFF101012),
    surfaceContainerLowest = Color(0xFF2C2C2E),
    surfaceContainerLow = Color(0xFF1B1B1C),
    surfaceContainer = Color(0xFF2C2C2E),
    surfaceContainerHigh = Color(0xFF353536),
    surfaceContainerHighest = Color(0xFF44464A),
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
    val cornerRadius: Int = 14,
    val sidebarStyle: SidebarStyle = SidebarStyle.DEEPSEEK,
    val settingsStyle: SettingsStyle = SettingsStyle.GROUPED,
    val sidebarWidth: Int = 261,
    val welcomeTitle: String = "今天有什么可以帮到你？",
    val welcomeSubtitle: String = "",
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
    val cornerRadius: Int = 14,
    /** 侧边栏风格：default / deepseek。 */
    val sidebarStyle: String = "deepseek",
    /** 设置页风格：cards / grouped。 */
    val settingsStyle: String = "grouped",
    /** 侧边栏宽度（dp）。 */
    val sidebarWidth: Int = 261,
    /** 首页欢迎语标题 / 副标题（副标题留空则不显示）。 */
    val welcomeTitle: String = "今天有什么可以帮到你？",
    val welcomeSubtitle: String = "",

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
    sidebarWidth = 261,
    welcomeTitle = "今天有什么可以帮到你？",
    welcomeSubtitle = "",
    primary = "#5686FE",
    onPrimary = "#FFFFFF",
    primaryContainer = "#283142",
    onPrimaryContainer = "#DCE6FF",
    inversePrimary = "#3964FE",
    secondary = "#CFD3D6",
    onSecondary = "#151517",
    secondaryContainer = "#2C2C2E",
    onSecondaryContainer = "#F9FAFB",
    tertiary = "#9DAEFF",
    onTertiary = "#10266F",
    tertiaryContainer = "#24305A",
    onTertiaryContainer = "#DCE3FF",
    background = "#151517",
    onBackground = "#F9FAFB",
    surface = "#151517",
    onSurface = "#F9FAFB",
    surfaceVariant = "#2C2C2E",
    onSurfaceVariant = "#ADB2B8",
    surfaceTint = "#5686FE",
    inverseSurface = "#E5E7EB",
    inverseOnSurface = "#1F1F21",
    error = "#F25A5A",
    onError = "#1A0000",
    errorContainer = "#4A1C1C",
    onErrorContainer = "#FFDAD6",
    outline = "#44474C",
    outlineVariant = "#2F3237",
    scrim = "#000000",
    surfaceBright = "#353536",
    surfaceDim = "#101012",
    surfaceContainerLowest = "#2C2C2E",
    surfaceContainerLow = "#1B1B1C",
    surfaceContainer = "#2C2C2E",
    surfaceContainerHigh = "#353536",
    surfaceContainerHighest = "#44464A",
)

/** DeepSeek 风格浅色主题。 */
internal val DeepSeekLight = CustomTheme(
    name = "DeepSeek 浅色",
    dark = false,
    cornerRadius = 14,
    sidebarStyle = "deepseek",
    settingsStyle = "grouped",
    sidebarWidth = 261,
    welcomeTitle = "今天有什么可以帮到你？",
    welcomeSubtitle = "",
    primary = "#3964FE",
    onPrimary = "#FFFFFF",
    primaryContainer = "#E4EDFD",
    onPrimaryContainer = "#15265F",
    inversePrimary = "#9DAEFF",
    secondary = "#61666B",
    onSecondary = "#FFFFFF",
    secondaryContainer = "#EEF2F6",
    onSecondaryContainer = "#0F1115",
    tertiary = "#3450D8",
    onTertiary = "#FFFFFF",
    tertiaryContainer = "#DCE3FF",
    onTertiaryContainer = "#15265F",
    background = "#FFFFFF",
    onBackground = "#0F1115",
    surface = "#FFFFFF",
    onSurface = "#0F1115",
    surfaceVariant = "#EEF0F3",
    onSurfaceVariant = "#61666B",
    surfaceTint = "#3964FE",
    inverseSurface = "#2E3136",
    inverseOnSurface = "#F9FAFB",
    error = "#D93025",
    onError = "#FFFFFF",
    errorContainer = "#FFE5E5",
    onErrorContainer = "#410002",
    outline = "#D8DDE3",
    outlineVariant = "#E5E8EC",
    scrim = "#000000",
    surfaceBright = "#FFFFFF",
    surfaceDim = "#F4F6F8",
    surfaceContainerLowest = "#FFFFFF",
    surfaceContainerLow = "#F9FAFB",
    surfaceContainer = "#F1F3F5",
    surfaceContainerHigh = "#E9ECF0",
    surfaceContainerHighest = "#E1E5EB",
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
      "cornerRadius": 14,
      "sidebarStyle": "deepseek",
      "settingsStyle": "grouped",
      "sidebarWidth": 261,
      "welcomeTitle": "今天有什么可以帮到你？",
      "welcomeSubtitle": "",
      "primary": "#5686FE",
      "onPrimary": "#FFFFFF",
      "background": "#151517",
      "onBackground": "#F9FAFB",
      "surface": "#151517",
      "onSurface": "#F9FAFB",
      "surfaceVariant": "#2C2C2E",
      "onSurfaceVariant": "#ADB2B8",
      "surfaceContainer": "#2C2C2E",
      "surfaceContainerHigh": "#353536",
      "surfaceContainerLow": "#1B1B1C",
      "outline": "#44474C",
      "outlineVariant": "#2F3237",
      "primaryContainer": "#283142",
      "onPrimaryContainer": "#DCE6FF",
      "error": "#F25A5A"
    }
""".trimIndent()

/**
 * 配色来源：决定全局窗口用哪套颜色。
 *
 * - [APP]：应用自己从图片（聊天背景图 / 系统壁纸）取色生成的 Material 配色。
 * - [DYNAMIC]：系统 Material You 动态取色（Android 12+）。
 * - [PRESET]：内置预设（澜言默认 / DeepSeek 风格）。
 * - [CUSTOM]：用户自定义主题 JSON 里显式写下的配色。
 */
internal enum class ColorSource { APP, DYNAMIC, PRESET, CUSTOM }

/**
 * 决定配色来源。
 *
 * 优先级：用户自定义配色 > 应用内取色 > 系统动态取色 > 内置预设。
 * 自定义主题里每一个色槽都是用户自己写的，动态取色不该把它覆盖掉；
 * 应用内取色拿不到主色时，退回系统动态取色，系统也不支持（Android 11 及以下）时退回内置配色。
 */
internal fun resolveColorSource(
    themeStyle: ThemeStyle,
    hasCustomTheme: Boolean,
    effective: ColorSourceOption,
    hasAccent: Boolean,
    dynamicSupported: Boolean,
): ColorSource = when {
    themeStyle == ThemeStyle.CUSTOM && hasCustomTheme -> ColorSource.CUSTOM
    effective == ColorSourceOption.FIXED -> ColorSource.PRESET
    effective == ColorSourceOption.APP && hasAccent -> ColorSource.APP
    dynamicSupported -> ColorSource.DYNAMIC
    else -> ColorSource.PRESET
}

/** Material You 风格下的基础圆角（对应 Material 3 的 large 档）。 */
internal const val MATERIAL_CORNER_RADIUS = 16

/** 系统是否支持 Material You 动态取色（Android 12 / API 31 起）。 */
internal val dynamicColorSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun LanYanTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    themeStyle: ThemeStyle = ThemeStyle.LANYAN,
    customThemeJson: String = "",
    /** 配色来源：自动 / 系统取色 / 应用内取色 / 固定配色。 */
    colorSource: ColorSourceOption = ColorSourceOption.AUTO,
    /** 聊天背景图取到的主色。 */
    chatBackgroundAccent: Color? = null,
    /** 系统壁纸取到的主色。 */
    wallpaperAccent: Color? = null,
    /** 系统 Material You 强调色（Android 12+）。 */
    systemAccent: Color? = null,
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
    val effective = resolveEffectiveSource(
        requested = colorSource,
        chatBackgroundAccent = chatBackgroundAccent,
        wallpaperAccent = wallpaperAccent,
        systemAccent = systemAccent,
    )
    // 应用内取色：优先用聊天背景图，其次用系统壁纸。
    val accent = if (effective == ColorSourceOption.APP) {
        chatBackgroundAccent ?: wallpaperAccent
    } else {
        null
    }
    val source = resolveColorSource(
        themeStyle = themeStyle,
        hasCustomTheme = config != null,
        effective = effective,
        hasAccent = accent != null,
        dynamicSupported = dynamicColorSupported,
    )
    // 动态取色只在 Android 12+ 可用；低版本自动回退到内置配色。
    val dynamicScheme = if (source == ColorSource.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else null
    val presetScheme = config?.let { schemeFrom(it) }
        ?: if (darkTheme) DarkColors else LightColors
    val colorScheme = when (source) {
        ColorSource.CUSTOM -> schemeFrom(config!!)
        ColorSource.APP -> accentScheme(accent!!, darkTheme)
        ColorSource.DYNAMIC -> dynamicScheme ?: presetScheme
        ColorSource.PRESET -> presetScheme
    }
    // 动态取色时统一走 Material You 的圆润造型；自定义主题保留用户自己写的圆角。
    val materialStyle = source == ColorSource.APP || source == ColorSource.DYNAMIC
    val appStyle = if (materialStyle) {
        (config?.toAppStyle() ?: AppStyle()).copy(cornerRadius = MATERIAL_CORNER_RADIUS)
    } else {
        config?.toAppStyle() ?: AppStyle()
    }
    val shapes = if (materialStyle) {
        Shapes(
            extraSmall = RoundedCornerShape(12.dp),
            small = RoundedCornerShape(10.dp),
            medium = RoundedCornerShape(14.dp),
            large = RoundedCornerShape(20.dp),
            extraLarge = RoundedCornerShape(28.dp),
        )
    } else {
        Shapes(
            // extraSmall 驱动下拉菜单/Tooltip 默认圆角：至少 12dp，避免 4dp 老方框感。
            extraSmall = RoundedCornerShape(maxOf(12.dp, appStyle.radiusSmall)),
            small = RoundedCornerShape(maxOf(10.dp, appStyle.radiusSmall)),
            medium = RoundedCornerShape(appStyle.radiusMedium),
            large = RoundedCornerShape(appStyle.radiusLarge),
            extraLarge = RoundedCornerShape(maxOf(26.dp, appStyle.radiusXLarge)),
        )
    }
    CompositionLocalProvider(LocalAppStyle provides appStyle) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = shapes,
            content = content,
        )
    }
}
