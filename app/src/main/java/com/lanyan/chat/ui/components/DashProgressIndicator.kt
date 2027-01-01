package com.lanyan.chat.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme

/**
 * 计算一排等宽圆头短节（破折线）的位置与宽度。
 * 首尾与轨道两端对齐，中间缝隙严格等于 [gapPx]，不会出现被截断的半节。
 *
 * @return 每个短节的 (起点 x, 宽度)
 */
internal fun computeDashSlots(widthPx: Float, targetDashPx: Float, gapPx: Float): List<Pair<Float, Float>> {
    if (widthPx <= 0f || targetDashPx <= 0f) return emptyList()
    val safeGap = gapPx.coerceAtLeast(0f)
    val count = (((widthPx + safeGap) / (targetDashPx + safeGap)).toInt()).coerceAtLeast(1)
    val dashWidth = ((widthPx - safeGap * (count - 1)) / count).coerceAtLeast(0.5f)
    return List(count) { i ->
        val start = i * (dashWidth + safeGap)
        Pair(start, dashWidth)
    }
}

/** 把总进度 0..1 分摊到每一节上：前面的节填满，当前节按比例填，后面的节为 0。 */
internal fun dashFillFractions(progress: Float, dashCount: Int): List<Float> {
    if (dashCount <= 0) return emptyList()
    val scaled = progress.coerceIn(0f, 1f) * dashCount
    return List(dashCount) { i -> (scaled - i).coerceIn(0f, 1f) }
}

/**
 * 未知总长时的接力亮度：亮点从左往右跑，刚被点亮的短节最亮，随后拖着尾巴衰减。
 * [phase] 取 0..1 循环。
 */
internal fun dashChaseIntensity(phase: Float, index: Int, count: Int, tailRatio: Float = 0.4f): Float {
    if (count <= 0) return 0f
    val p = ((phase % 1f) + 1f) % 1f
    val pos = index.toFloat() / count
    val behind = ((p - pos) % 1f + 1f) % 1f
    val tail = tailRatio.coerceIn(0.05f, 1f)
    return (1f - behind / tail).coerceIn(0f, 1f)
}

/**
 * Android 16/17 风格的分段（破折线）线性进度条：
 * 圆头短节 + 均匀间隙，确定进度逐节平滑填充，不确定进度做接力流动。
 *
 * 不传 [progress]（或传 null）时表示不确定进度。
 */
@Composable
fun DashLinearProgressIndicator(
    modifier: Modifier = Modifier,
    progress: (() -> Float)? = null,
    height: Dp = 8.dp,
    targetDashWidth: Dp = 32.dp,
    gap: Dp = 4.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress?.invoke()?.coerceIn(0f, 1f) ?: 0f,
        animationSpec = tween(durationMillis = 220),
        label = "dashProgress",
    )
    val chaseTransition = rememberInfiniteTransition(label = "dashChase")
    val chasePhase by chaseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1300, easing = LinearEasing),
        ),
        label = "dashChasePhase",
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val slots = computeDashSlots(size.width, targetDashWidth.toPx(), gap.toPx())
        if (slots.isEmpty()) return@Canvas
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        if (progress != null) {
            val fractions = dashFillFractions(animatedProgress, slots.size)
            slots.forEachIndexed { i, (startX, w) ->
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(startX, 0f),
                    size = Size(w, size.height),
                    cornerRadius = radius,
                )
                val f = fractions.getOrElse(i) { 0f }
                if (f > 0f) {
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(startX, 0f),
                        size = Size((w * f).coerceAtLeast(size.height * f), size.height),
                        cornerRadius = radius,
                    )
                }
            }
        } else {
            val minAlpha = 0.14f
            slots.forEachIndexed { i, (startX, w) ->
                val intensity = dashChaseIntensity(chasePhase, i, slots.size)
                drawRoundRect(
                    color = color.copy(alpha = minAlpha + (1f - minAlpha) * intensity),
                    topLeft = Offset(startX, 0f),
                    size = Size(w, size.height),
                    cornerRadius = radius,
                )
            }
        }
    }
}
