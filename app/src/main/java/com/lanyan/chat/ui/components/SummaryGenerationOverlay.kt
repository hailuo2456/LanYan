package com.lanyan.chat.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lanyan.chat.ui.SummaryGenerationUiState

/**
 * 手动重新生成摘要/大纲时的全屏进度界面。
 *
 * 长对话会被切成多段准备，界面实时显示「第几段 / 共几段」。
 * 运行中可以取消；完成或失败后显示结果和关闭按钮。
 */
@Composable
fun SummaryGenerationOverlay(
    state: SummaryGenerationUiState,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = { if (!state.running) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !state.running,
            dismissOnClickOutside = false,
        ),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    state.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(28.dp))
                if (state.running) {
                    if (state.total > 0) {
                        DashLinearProgressIndicator(
                            progress = { (state.completed.toFloat() / state.total).coerceIn(0f, 1f) },
                            height = 10.dp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        DashLinearProgressIndicator(
                            height = 10.dp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    val succeeded = state.error == null && state.stage == "已完成" && state.warning == null
                    val failed = state.error != null
                    Icon(
                        imageVector = when {
                            failed -> Icons.Rounded.ErrorOutline
                            succeeded -> Icons.Rounded.CheckCircle
                            else -> Icons.Rounded.Info
                        },
                        contentDescription = null,
                        tint = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(52.dp),
                    )
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    state.stage,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    color = if (state.error == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                )
                if (state.total > 0) {
                    Text(
                        "${state.completed} / ${state.total}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                state.warning?.let { warning ->
                    Spacer(Modifier.height(14.dp))
                    Text(
                        warning,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                        textAlign = TextAlign.Center,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(28.dp))
                if (state.running) {
                    OutlinedButton(onClick = onCancel) { Text("取消") }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "生成期间请保持网络连接",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Button(onClick = onDismiss) { Text("关闭") }
                }
            }
        }
    }
}
