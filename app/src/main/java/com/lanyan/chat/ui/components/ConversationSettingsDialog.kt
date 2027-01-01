package com.lanyan.chat.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lanyan.chat.data.local.LongMessageText

/**
 * 对话的专属设置：AI 头像、用户头像与系统提示词。
 * 既用于已有会话（侧栏「对话设置」），也用于新对话开始前的草稿设置。
 * 头像只在该对话生效；提示词留空表示跟随全局设置。
 */
@Composable
fun ConversationSettingsDialog(
    aiAvatarPath: String?,
    userAvatarPath: String?,
    prompt: String,
    onDismiss: () -> Unit,
    onSetAvatar: (Bitmap, Boolean) -> Unit,
    onClearAvatar: (Boolean) -> Unit,
    onSavePrompt: (String) -> Unit,
    /** 注入的历史提示词；null 表示草稿态（会话还没建），不显示这一段。 */
    historyPrompt: String? = null,
    /** 历史提示词当前是否由用户手改。 */
    historyPromptCustom: Boolean = false,
    onSaveHistoryPrompt: ((String) -> Unit)? = null,
) {
    var text by remember { mutableStateOf(prompt) }
    var history by remember { mutableStateOf(historyPrompt.orEmpty()) }
    var cropUri by remember { mutableStateOf<Uri?>(null) }
    var pendingTarget by remember { mutableStateOf(AvatarTarget.AI) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) cropUri = uri
    }

    LanYanAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("提示词与头像") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AvatarSettingRow(
                    label = "AI 头像",
                    note = "只在这个对话里生效",
                    path = aiAvatarPath,
                    isUser = false,
                    showClear = aiAvatarPath != null,
                    onPick = {
                        pendingTarget = AvatarTarget.AI
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onClear = { onClearAvatar(false) },
                )
                AvatarSettingRow(
                    label = "用户头像",
                    note = "你在这段对话里的头像",
                    path = userAvatarPath,
                    isUser = true,
                    showClear = userAvatarPath != null,
                    onPick = {
                        pendingTarget = AvatarTarget.USER
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onClear = { onClearAvatar(true) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                // 提示词都在同一个框里，分成「人设」和「历史提示词」两段，都可以直接改。
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("提示词", style = MaterialTheme.typography.labelLarge)
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it.take(4000) },
                            label = { Text("人设（本对话系统提示词）") },
                            placeholder = { Text("例如：你是一位严格的写作教练，回答要简短。") },
                            supportingText = { Text("留空则使用全局提示词，只影响本对话") },
                            minLines = 3,
                            maxLines = 6,
                            shape = RoundedCornerShape(16.dp),
                            colors = promptFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (historyPrompt != null && onSaveHistoryPrompt != null) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                            )
                            OutlinedTextField(
                                value = history,
                                onValueChange = { history = it.take(LongMessageText.MAX_OUTLINE_PROMPT_CHARS) },
                                label = { Text("历史提示词（自动注入的摘要/大纲）") },
                                placeholder = { Text("留空则由系统自动生成") },
                                supportingText = {
                                    Text(
                                        if (historyPromptCustom) {
                                            "当前内容由你手动修改；下次自动重新生成大纲时会被覆盖"
                                        } else {
                                            "这段内容会附在每轮请求末尾；改过之后以你写的为准，" +
                                                "下次自动重新生成大纲时会被覆盖"
                                        },
                                    )
                                },
                                minLines = 4,
                                maxLines = 10,
                                shape = RoundedCornerShape(16.dp),
                                colors = promptFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSavePrompt(text)
                    if (historyPrompt != null && onSaveHistoryPrompt != null) onSaveHistoryPrompt(history)
                    onDismiss()
                },
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )

    cropUri?.let { uri ->
        AvatarCropDialog(
            uri = uri,
            onDismiss = { cropUri = null },
            onConfirm = { bitmap ->
                cropUri = null
                onSetAvatar(bitmap, pendingTarget == AvatarTarget.USER)
            },
        )
    }
}

private enum class AvatarTarget { AI, USER }

/** 输入框默认边框在深色下偏白、发硬；这里调柔和，聚焦时再亮起主色。 */
@Composable
private fun promptFieldColors() = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
    focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
    focusedContainerColor = MaterialTheme.colorScheme.surface,
)

@Composable
private fun ColumnScope.AvatarSettingRow(
    label: String,
    note: String,
    path: String?,
    isUser: Boolean,
    showClear: Boolean,
    onPick: () -> Unit,
    onClear: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ChatAvatar(path, isUser = isUser, size = 52.dp)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.Medium)
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onPick) { Text("更换") }
    }
    if (showClear) {
        TextButton(onClick = onClear, modifier = Modifier.align(Alignment.End)) { Text("恢复全局头像") }
    }
}
