// 配色来源的选择规则与取色实现。
// 枚举本身放在 com.lanyan.chat.data.model.ColorSourceOption，设置与主题共用一份。
package com.lanyan.chat.ui.theme

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import com.lanyan.chat.data.model.ColorSourceOption
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** OKLCh：L 为亮度（0..1），C 为彩度，h 为色相角（度）。 */
internal data class Oklch(val l: Float, val c: Float, val h: Float)

/** 取代表色时，忽略太暗 / 太亮 / 太灰的像素。 */
private const val ACCENT_MIN_L = 0.18f
private const val ACCENT_MAX_L = 0.95f
private const val ACCENT_MIN_C = 0.035f

/** 色相直方图的分箱数（每箱 10 度）。 */
private const val HUE_BINS = 36

/** 取色时的采样边长（像素）。 */
private const val ACCENT_SAMPLE = 64

/**
 * 两个色相之间的最短夹角（度）。
 *
 * 0 度和 359 度只差 1 度，直接相减会得到 359 度，要用环形差值。
 */
internal fun hueDistance(a: Float, b: Float): Float {
    val diff = abs(((a - b) % 360f + 360f) % 360f)
    return if (diff > 180f) 360f - diff else diff
}

/**
 * 决定最终用哪套配色。
 *
 * [AUTO] 的判断依据：
 * - 设了聊天背景图 → 就用这张图取色（用户的意图最明确）；
 * - 否则比较系统强调色与壁纸主色的色相：差得远说明系统没在跟壁纸取色
 *   （国产 ROM 常见，或系统的「壁纸取色」开关没开），这时由应用自己读壁纸；
 * - 其余情况用系统取色。
 */
internal fun resolveEffectiveSource(
    requested: ColorSourceOption,
    chatBackgroundAccent: Color?,
    wallpaperAccent: Color?,
    systemAccent: Color?,
): ColorSourceOption = when (requested) {
    ColorSourceOption.SYSTEM -> ColorSourceOption.SYSTEM
    ColorSourceOption.APP -> ColorSourceOption.APP
    ColorSourceOption.FIXED -> ColorSourceOption.FIXED
    ColorSourceOption.AUTO -> when {
        chatBackgroundAccent != null -> ColorSourceOption.APP
        systemAccent != null && wallpaperAccent != null &&
            hueDistance(colorToOklch(systemAccent).h, colorToOklch(wallpaperAccent).h) <= 30f ->
            ColorSourceOption.SYSTEM
        wallpaperAccent != null -> ColorSourceOption.APP
        else -> ColorSourceOption.SYSTEM
    }
}

/**
 * 说明当前配色是怎么来的，给设置页显示。
 *
 * 自动模式下如果系统没在跟壁纸取色，会明确告诉用户已经改用应用内取色，
 * 免得看到「壁纸换了但颜色没变」却不知道原因。
 */
internal fun accentSourceDescription(
    requested: ColorSourceOption,
    chatBackgroundAccent: Color?,
    wallpaperAccent: Color?,
    systemAccent: Color?,
): String {
    val effective = resolveEffectiveSource(requested, chatBackgroundAccent, wallpaperAccent, systemAccent)
    return when (effective) {
        ColorSourceOption.FIXED -> "固定配色：使用澜言内置配色，不随图片变化"
        ColorSourceOption.SYSTEM -> {
            val accent = systemAccent?.let { "（系统强调色 ${hexOf(it)}）" } ?: ""
            "系统取色：跟随 Android 12+ 的 Material You 强调色$accent"
        }
        ColorSourceOption.APP -> {
            val from = if (chatBackgroundAccent != null) "聊天背景图" else "系统壁纸"
            val accent = (chatBackgroundAccent ?: wallpaperAccent)?.let { "（主色 ${hexOf(it)}）" } ?: ""
            val reason = if (requested == ColorSourceOption.AUTO && systemAccent != null) {
                "系统没有跟着壁纸取色，已改由应用自己取色"
            } else {
                "应用自己从图片取色"
            }
            "$reason：取自$from$accent"
        }
        ColorSourceOption.AUTO -> "自动：优先跟着聊天背景图走"
    }
}

/** 颜色转 #RRGGBB。 */
internal fun hexOf(color: Color): String {
    val r = (color.red * 255f).roundToInt().coerceIn(0, 255)
    val g = (color.green * 255f).roundToInt().coerceIn(0, 255)
    val b = (color.blue * 255f).roundToInt().coerceIn(0, 255)
    return "#%02X%02X%02X".format(r, g, b)
}

// ---------------------------------------------------------------- 色彩空间换算

private fun srgbToLinear(v: Float): Float =
    if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)

private fun linearToSrgb(v: Float): Float =
    if (v <= 0.0031308f) v * 12.92f else 1.055f * v.pow(1f / 2.4f) - 0.055f

private fun cbrt(v: Float): Float = kotlin.math.cbrt(v.toDouble()).toFloat()

/** sRGB（0..1）转 OKLab，返回 (L, a, b)。 */
internal fun srgbToOklab(r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
    val lr = srgbToLinear(r)
    val lg = srgbToLinear(g)
    val lb = srgbToLinear(b)
    val l = 0.4122214708f * lr + 0.5363325363f * lg + 0.0514459929f * lb
    val m = 0.2119034982f * lr + 0.6806995451f * lg + 0.1073969566f * lb
    val s = 0.0883024619f * lr + 0.2817188376f * lg + 0.6299787005f * lb
    val l_ = cbrt(l)
    val m_ = cbrt(m)
    val s_ = cbrt(s)
    return Triple(
        0.2104542553f * l_ + 0.7936177850f * m_ - 0.0040720468f * s_,
        1.9779984951f * l_ - 2.4285922050f * m_ + 0.4505937099f * s_,
        0.0259040371f * l_ + 0.7827717662f * m_ - 0.8086757660f * s_,
    )
}

/** OKLab 转线性 sRGB（未夹取，可能越界）。 */
private fun oklabToLinear(l: Float, a: Float, b: Float): Triple<Float, Float, Float> {
    val l_ = l + 0.3963377774f * a + 0.2158037573f * b
    val m_ = l - 0.1055613458f * a - 0.0638541728f * b
    val s_ = l - 0.0894841775f * a - 1.2914855480f * b
    val lc = l_ * l_ * l_
    val mc = m_ * m_ * m_
    val sc = s_ * s_ * s_
    return Triple(
        4.0767416621f * lc - 3.3077115913f * mc + 0.2309699292f * sc,
        -1.2684380046f * lc + 2.6097574011f * mc - 0.3413193965f * sc,
        -0.0041960863f * lc - 0.7034186147f * mc + 1.7076147010f * sc,
    )
}

/** 颜色转 OKLCh。 */
internal fun colorToOklch(color: Color): Oklch {
    val (l, a, b) = srgbToOklab(color.red, color.green, color.blue)
    val c = sqrt(a * a + b * b)
    val h = Math.toDegrees(atan2(b.toDouble(), a.toDouble())).toFloat()
    return Oklch(l, c, if (h < 0f) h + 360f else h)
}

/**
 * OKLCh 转颜色。
 *
 * 超出 sRGB 色域时先按比例削彩度再夹取，这样色相不会被夹歪。
 */
internal fun oklchToColor(l: Float, c: Float, h: Float): Color {
    val rad = Math.toRadians(h.toDouble())
    val ca = cos(rad).toFloat()
    val sa = sin(rad).toFloat()
    var chroma = c
    var rgb = oklabToLinear(l, ca * chroma, sa * chroma)
    var guard = 0
    while ((rgb.first < -0.002f || rgb.first > 1.002f ||
            rgb.second < -0.002f || rgb.second > 1.002f ||
            rgb.third < -0.002f || rgb.third > 1.002f) && guard < 40) {
        chroma *= 0.92f
        rgb = oklabToLinear(l, ca * chroma, sa * chroma)
        guard++
    }
    return Color(
        red = linearToSrgb(rgb.first.coerceIn(0f, 1f)),
        green = linearToSrgb(rgb.second.coerceIn(0f, 1f)),
        blue = linearToSrgb(rgb.third.coerceIn(0f, 1f)),
    )
}

/**
 * OKLab 转颜色。
 *
 * 内部换算走 OKLCh，好让越界时的削彩度逻辑复用同一套代码。
 */
internal fun oklabToColor(l: Float, a: Float, b: Float): Color {
    val chroma = sqrt(a * a + b * b)
    val hue = Math.toDegrees(atan2(b.toDouble(), a.toDouble())).toFloat()
    return oklchToColor(l, chroma, if (hue < 0f) hue + 360f else hue)
}

// ---------------------------------------------------------------- 取色

/**
 * 从一堆像素里挑出代表色。
 *
 * 做法：先按色相分箱统计（权重取彩度的平方，鲜艳的颜色更有话语权），
 * 找出占比最高的色相区间，再在该区间里挑最鲜艳的一批像素求平均。
 */
internal fun accentFromPixels(pixels: IntArray): Color? {
    if (pixels.isEmpty()) return null
    val bins = DoubleArray(HUE_BINS)
    val candidates = ArrayList<Oklch>(pixels.size)
    for (pixel in pixels) {
        val ok = colorToOklch(Color(pixel))
        if (ok.l < ACCENT_MIN_L || ok.l > ACCENT_MAX_L) continue
        if (ok.c < ACCENT_MIN_C) continue
        val bin = (((ok.h + 360f) % 360f) / (360f / HUE_BINS)).toInt().coerceIn(0, HUE_BINS - 1)
        bins[bin] += (ok.c * ok.c).toDouble()
        candidates.add(ok)
    }
    if (candidates.isEmpty()) return null
    var bestBin = 0
    for (i in bins.indices) {
        if (bins[i] > bins[bestBin]) bestBin = i
    }
    if (bins[bestBin] <= 0.0) return null
    val center = bestBin * (360f / HUE_BINS) + (360f / HUE_BINS) / 2f
    val inBin = candidates.filter { hueDistance(it.h, center) <= 360f / HUE_BINS / 2f + 0.01f }
    if (inBin.isEmpty()) return null
    val maxC = inBin.maxOf { it.c }
    val picked = inBin.filter { it.c >= maxC * 0.7f }
    if (picked.isEmpty()) return null
    // 色相按圆周求平均，避免 359 度和 1 度被平均成 180 度。
    var sinSum = 0.0
    var cosSum = 0.0
    var lSum = 0.0
    var cSum = 0.0
    for (ok in picked) {
        val rad = Math.toRadians(ok.h.toDouble())
        sinSum += sin(rad)
        cosSum += cos(rad)
        lSum += ok.l
        cSum += ok.c
    }
    val hue = ((Math.toDegrees(atan2(sinSum, cosSum)) + 360.0) % 360.0).toFloat()
    return oklchToColor(
        (lSum / picked.size).toFloat(),
        (cSum / picked.size).toFloat(),
        hue,
    )
}

/** 从位图取代表色：缩到 64×64 再按色相统计。 */
internal fun accentFromBitmap(bitmap: Bitmap): Color? {
    val scaled = runCatching {
        Bitmap.createScaledBitmap(bitmap, ACCENT_SAMPLE, ACCENT_SAMPLE, true)
    }.getOrNull() ?: return null
    return try {
        val pixels = IntArray(ACCENT_SAMPLE * ACCENT_SAMPLE)
        scaled.getPixels(pixels, 0, ACCENT_SAMPLE, 0, 0, ACCENT_SAMPLE, ACCENT_SAMPLE)
        accentFromPixels(pixels)
    } finally {
        if (scaled !== bitmap) runCatching { scaled.recycle() }
    }
}

/**
 * 从图片文件取代表色（聊天背景图）。
 *
 * 原图可能很大（手机拍的动辄几千万像素），先按 inSampleSize 降采样再取色，
 * 避免解码时把内存吃满。
 */
internal fun accentFromFile(path: String): Color? {
    val file = File(path)
    if (!file.isFile) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val options = BitmapFactory.Options().apply {
        inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, 128)
    }
    val bitmap = runCatching { BitmapFactory.decodeFile(path, options) }.getOrNull() ?: return null
    return try {
        accentFromBitmap(bitmap)
    } finally {
        runCatching { bitmap.recycle() }
    }
}

/** 按目标边长算降采样倍数，保证解码后的图不会太大。 */
private fun sampleSize(width: Int, height: Int, target: Int): Int {
    var sample = 1
    while (width / (sample * 2) >= target && height / (sample * 2) >= target) sample *= 2
    return sample
}

/**
 * 读系统壁纸取代表色。
 *
 * 壁纸没有统一的「主色」，这里取画面里最鲜艳的那一类颜色的平均。
 * 读壁纸要 IO，必须在后台线程调用。
 */
@SuppressLint("MissingPermission")
internal fun wallpaperAccent(context: Context): Color? {
    val manager = context.getSystemService(Context.WALLPAPER_SERVICE) as? WallpaperManager ?: return null
    // READ_WALLPAPER_INTERNAL 是系统签名权限，普通应用拿不到；这里不为此申请 MANAGE_EXTERNAL_STORAGE。
    // 高版本或 ROM 拒绝时 getDrawable() 会抛 SecurityException，runCatching 接住后回退到系统取色/内置配色。
    val drawable = runCatching { manager.getDrawable() }.getOrNull() ?: return null
    val bitmap = runCatching {
        Bitmap.createBitmap(ACCENT_SAMPLE, ACCENT_SAMPLE, Bitmap.Config.ARGB_8888)
    }.getOrNull() ?: return null
    return try {
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, ACCENT_SAMPLE, ACCENT_SAMPLE)
        drawable.draw(canvas)
        val pixels = IntArray(ACCENT_SAMPLE * ACCENT_SAMPLE)
        bitmap.getPixels(pixels, 0, ACCENT_SAMPLE, 0, 0, ACCENT_SAMPLE, ACCENT_SAMPLE)
        accentFromPixels(pixels)
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { bitmap.recycle() }
    }
}

/**
 * 系统 Material You 强调色（Android 12+）。
 *
 * 拿它是为了判断系统到底有没有在跟壁纸取色：系统给的是壁纸的颜色，
 * 就用系统的；给的是一套和壁纸无关的固定色（比如国产 ROM 的基础蓝），
 * 那就由应用自己取色。
 */
internal fun systemAccentColor(context: Context): Color? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    return runCatching {
        Color(ContextCompat.getColor(context, android.R.color.system_accent1_500))
    }.getOrNull()
}

// ---------------------------------------------------------------- 调色板

/**
 * 用代表色生成一整套 Material 风格配色。
 *
 * 照 Material 的色调表定每个角色的明度与彩度，只把色相换成图片的色相：
 * 明度（OKLCh 的 L）大致对应 Material 的 tone，彩度按角色档位给固定值，
 * 表面层只留极少的彩度，保证文字对比度。
 */
internal fun accentScheme(accent: Color, dark: Boolean): ColorScheme {
    val base = colorToOklch(accent)
    val hue = base.h
    val tertiaryHue = (hue + 60f) % 360f
    // 主色的彩度跟着图片走，但夹在 Material 的常见区间里。
    val primaryChroma = (base.c * 1.5f).coerceIn(0.09f, 0.16f)

    fun c(l: Float, chroma: Float, h: Float = hue) = oklchToColor(l, chroma, h)
    fun surface(l: Float) = oklchToColor(l, 0.008f, hue)

    return if (dark) {
        darkColorScheme(
            primary = c(0.78f, primaryChroma),
            onPrimary = c(0.28f, 0.04f),
            primaryContainer = c(0.36f, primaryChroma * 0.75f),
            onPrimaryContainer = c(0.90f, 0.05f),
            inversePrimary = c(0.45f, primaryChroma),
            secondary = c(0.80f, 0.035f),
            onSecondary = c(0.28f, 0.02f),
            secondaryContainer = c(0.38f, 0.035f),
            onSecondaryContainer = c(0.90f, 0.02f),
            tertiary = c(0.80f, primaryChroma * 0.85f, tertiaryHue),
            onTertiary = c(0.28f, 0.03f, tertiaryHue),
            tertiaryContainer = c(0.38f, primaryChroma * 0.6f, tertiaryHue),
            onTertiaryContainer = c(0.90f, 0.05f, tertiaryHue),
            background = surface(0.16f),
            onBackground = surface(0.92f),
            surface = surface(0.16f),
            onSurface = surface(0.92f),
            surfaceVariant = surface(0.26f),
            onSurfaceVariant = surface(0.78f),
            surfaceTint = c(0.78f, primaryChroma),
            inverseSurface = surface(0.92f),
            inverseOnSurface = surface(0.22f),
            error = oklchToColor(0.65f, 0.17f, 25f),
            onError = oklchToColor(0.20f, 0.04f, 25f),
            errorContainer = oklchToColor(0.36f, 0.12f, 25f),
            onErrorContainer = oklchToColor(0.90f, 0.06f, 25f),
            outline = surface(0.58f),
            outlineVariant = surface(0.38f),
            scrim = Color.Black,
            surfaceBright = surface(0.28f),
            surfaceDim = surface(0.13f),
            surfaceContainerLowest = surface(0.12f),
            surfaceContainerLow = surface(0.18f),
            surfaceContainer = surface(0.22f),
            surfaceContainerHigh = surface(0.27f),
            surfaceContainerHighest = surface(0.33f),
        )
    } else {
        lightColorScheme(
            primary = c(0.55f, primaryChroma),
            onPrimary = c(0.99f, 0.01f),
            primaryContainer = c(0.90f, primaryChroma * 0.55f),
            onPrimaryContainer = c(0.30f, 0.06f),
            inversePrimary = c(0.78f, primaryChroma),
            secondary = c(0.55f, 0.035f),
            onSecondary = c(0.99f, 0.01f),
            secondaryContainer = c(0.90f, 0.025f),
            onSecondaryContainer = c(0.30f, 0.02f),
            tertiary = c(0.55f, primaryChroma * 0.85f, tertiaryHue),
            onTertiary = c(0.99f, 0.01f, tertiaryHue),
            tertiaryContainer = c(0.90f, primaryChroma * 0.45f, tertiaryHue),
            onTertiaryContainer = c(0.30f, 0.05f, tertiaryHue),
            background = surface(0.98f),
            onBackground = surface(0.22f),
            surface = surface(0.98f),
            onSurface = surface(0.22f),
            surfaceVariant = surface(0.90f),
            onSurfaceVariant = surface(0.45f),
            surfaceTint = c(0.55f, primaryChroma),
            inverseSurface = surface(0.30f),
            inverseOnSurface = surface(0.95f),
            error = oklchToColor(0.55f, 0.19f, 25f),
            onError = oklchToColor(0.99f, 0.01f, 25f),
            errorContainer = oklchToColor(0.90f, 0.09f, 25f),
            onErrorContainer = oklchToColor(0.30f, 0.07f, 25f),
            outline = surface(0.60f),
            outlineVariant = surface(0.87f),
            scrim = Color.Black,
            surfaceBright = surface(0.99f),
            surfaceDim = surface(0.93f),
            surfaceContainerLowest = surface(1.0f),
            surfaceContainerLow = surface(0.965f),
            surfaceContainer = surface(0.945f),
            surfaceContainerHigh = surface(0.91f),
            surfaceContainerHighest = surface(0.87f),
        )
    }
}
