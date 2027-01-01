package com.lanyan.chat.ui.components

import android.graphics.drawable.ColorDrawable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.lanyan.chat.R
import kotlinx.coroutines.launch

/**
 * 在 Compose Dialog 内容槽里挂上窗口退场动画。
 *
 * 注意必须放在 Dialog 的 content/title/confirmButton 槽内部调用：
 * 在 Dialog 外部拿 LocalView 拿到的是主 Activity 的 View，碰不到弹窗窗口。
 */
@Composable
internal fun ApplyDialogWindowAnimation() {
    val view = LocalView.current
    SideEffect {
        val provider = (view as? DialogWindowProvider) ?: (view.parent as? DialogWindowProvider)
        provider?.window?.let { window ->
            window.setWindowAnimations(R.style.LanYanDialogWindowAnim)
            window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        }
    }
}

/**
 * 全局统一的 Material3 弹窗外观：
 * - 28dp 大圆角，去掉老安卓方框感；
 * - 容器色统一取主题 surfaceContainerHigh，深浅色和动态取色下都不会冒出突兀的纯白框；
 * - 内容 Surface 进场缩放淡入（240ms），窗口退场走系统窗口动画（150ms），不会生硬一蹦。
 *
 * 参数与 material3 的 AlertDialog 保持一致，直接替换即可。
 */
@Composable
fun LanYanAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(28.dp),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    tonalElevation: Dp = 0.dp,
    properties: DialogProperties = DialogProperties(),
) {
    // 进场由内容 Surface 动画承担（窗口创建后立即播放，不受系统 show() 时机限制）；
    // 退场由 Dialog Window 的 windowExitAnimation 承担（窗口关闭后系统播完再移除）。
    val enterScale = remember { Animatable(0.94f) }
    val enterAlpha = remember { Animatable(0.2f) }
    LaunchedEffect(Unit) {
        launch { enterAlpha.animateTo(1f, tween(180)) }
        enterScale.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
    }
    val dialogModifier = modifier.graphicsLayer {
        val s = enterScale.value
        scaleX = s
        scaleY = s
        alpha = enterAlpha.value
    }

    @Composable
    fun SlotWithWindowAnim(content: (@Composable () -> Unit)?): @Composable (() -> Unit)? {
        if (content == null) return null
        return {
            ApplyDialogWindowAnimation()
            content()
        }
    }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            ApplyDialogWindowAnimation()
            confirmButton()
        },
        modifier = dialogModifier,
        dismissButton = dismissButton,
        icon = icon,
        title = SlotWithWindowAnim(title),
        text = text,
        shape = shape,
        containerColor = containerColor,
        tonalElevation = tonalElevation,
        properties = properties,
    )
}

/**
 * 统一的通知提示条：不用默认 inverseSurface（深色下是亮白色大条，很像老安卓弹框），
 * 改用与主题一致的 surfaceContainerHighest + 20dp 圆角。
 */
@Composable
fun LanYanSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        Snackbar(
            snackbarData = data,
            shape = RoundedCornerShape(20.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface,
            actionColor = MaterialTheme.colorScheme.primary,
        )
    }
}
