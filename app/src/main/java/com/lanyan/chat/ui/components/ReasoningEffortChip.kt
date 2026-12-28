package com.lanyan.chat.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lanyan.chat.data.model.ReasoningEffort
import com.lanyan.chat.data.model.ReasoningParams
import com.lanyan.chat.data.model.ReasoningStyle

/**
 * 思考强度快捷选择，放在顶栏的模型框旁边。
 *
 * 思考强度是「这条对话」的配置：模型在对话开始后是锁定的，但强度不是 ——
 * 「想让这条多想一会儿」不用换模型、也不用重建对话，改完下一轮就生效。
 *
 * 档位语义与设置页一致：
 * - 默认：不发送任何思考参数，交给服务端自己决定；
 * - 低 / 中 / 高：按对应强度发送；
 * - 跟随模型设置：撤销本对话的覆盖，回到模型配置里的值。
 *
 * 这个模型到底认不认「思考强度」取决于模型名和发送方式：认不出来时控件会置灰，
 * 并在菜单里说明原因 —— 与其让用户以为「设了就一定生效」，不如把话说清楚。
 */
@Composable
fun ReasoningEffortChip(
    effort: ReasoningEffort,
    inheritsProfile: Boolean,
    modelName: String,
    style: ReasoningStyle,
    onSelect: (ReasoningEffort?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    // 「默认」档本身不发送参数，用中档试探这个配置到底会不会真的发出去。
    val willSend = ReasoningParams.willSend(
        modelName = modelName,
        effort = if (effort == ReasoningEffort.DEFAULT) ReasoningEffort.MEDIUM else effort,
        style = style,
    )
    val tint = if (willSend) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clickable { expanded = true }
                .padding(horizontal = 4.dp),
        ) {
            Icon(
                Icons.Rounded.Psychology,
                contentDescription = "思考强度",
                modifier = Modifier.size(14.dp),
                tint = tint,
            )
            Spacer(Modifier.width(3.dp))
            Text(
                "思考·${effort.label}",
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                maxLines = 1,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            ReasoningEffort.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                    trailingIcon = {
                        if (option == effort && !inheritsProfile) {
                            Icon(Icons.Rounded.Check, contentDescription = null)
                        }
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("跟随模型设置") },
                onClick = {
                    expanded = false
                    onSelect(null)
                },
                trailingIcon = {
                    if (inheritsProfile) {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                    }
                },
            )
            DropdownMenuItem(
                text = {
                    Text(
                        if (willSend) {
                            "当前配置会发送思考参数"
                        } else {
                            "当前模型不会接收思考参数，可在 设置 → 生成参数 换发送方式"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                onClick = { expanded = false },
            )
        }
    }
}
