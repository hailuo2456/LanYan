package com.lanyan.chat.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lanyan.chat.data.local.MemoryEntity
import com.lanyan.chat.data.local.MessageEntity
import java.util.Locale

internal data class UsageBreakdown(
    val prompt: Int,
    val completion: Int,
    val cacheHit: Int,
    val cacheMiss: Int,
    val total: Int,
    /** 0..100 的整数百分比；输入为 0 时为 null。 */
    val hitRatePercent: Int?,
)

internal fun buildUsageBreakdown(promptTokens: Int, cacheHitTokens: Int, completionTokens: Int): UsageBreakdown {
    val prompt = promptTokens.coerceAtLeast(0)
    val completion = completionTokens.coerceAtLeast(0)
    val hit = cacheHitTokens.coerceAtLeast(0)
    return UsageBreakdown(
        prompt = prompt,
        completion = completion,
        cacheHit = hit,
        cacheMiss = (prompt - hit).coerceAtLeast(0),
        total = prompt + completion,
        hitRatePercent = if (prompt > 0) (hit.toLong() * 100L / prompt).toInt().coerceIn(0, 100) else null,
    )
}

/** 把逗号分隔的 usedMemoryIds 解析成去重、去空白的列表，顺序保持首次出现顺序。 */
internal fun parseUsedMemoryIds(raw: String): List<String> =
    raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

internal fun formatTokenCount(value: Int): String =
    String.format(Locale.ROOT, "%,d", value.coerceAtLeast(0))

/**
 * 小屏友好的紧凑入口：26dp 高的小胶囊按钮，替代原来消息底部一长串 token 与记忆文字。
 */
@Composable
fun MessageUsageChip(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(26.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "数据详情",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * 点击「数据详情」后弹出的用量与记忆详情：
 * - Token 用量：输入、输出、缓存命中（含命中率）、未命中输入、合计；
 * - 上下文调用：是否调用会话摘要/大纲、调用几条长期记忆，并列出仍在记忆库中的原文。
 */
@Composable
fun MessageUsageDialog(
    message: MessageEntity,
    memoriesById: Map<String, MemoryEntity>,
    onDismiss: () -> Unit,
) {
    val usage = buildUsageBreakdown(message.promptTokens, message.cacheHitTokens, message.completionTokens)
    val memoryIds = parseUsedMemoryIds(message.usedMemoryIds)
    val hasUsage = usage.prompt > 0 || usage.completion > 0 || usage.cacheHit > 0
    val hasContext = message.usedSummary || memoryIds.isNotEmpty()

    LanYanAlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
        title = { Text("本轮数据详情", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!hasUsage && !hasContext) {
                    Text(
                        "本条消息暂无用量或上下文调用记录。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (hasUsage) {
                    DetailSectionLabel("Token 用量")
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                            UsageLine("输入 Token", formatTokenCount(usage.prompt))
                            UsageLine("输出 Token", formatTokenCount(usage.completion))
                            HorizontalDivider(modifier = Modifier.padding(vertical = 5.dp))
                            UsageLine(
                                label = "缓存命中",
                                value = if (usage.hitRatePercent != null) {
                                    "${formatTokenCount(usage.cacheHit)}（${usage.hitRatePercent}%）"
                                } else {
                                    formatTokenCount(usage.cacheHit)
                                },
                                highlight = usage.cacheHit > 0,
                            )
                            UsageLine("未命中输入", formatTokenCount(usage.cacheMiss))
                            HorizontalDivider(modifier = Modifier.padding(vertical = 5.dp))
                            UsageLine("合计 Token", formatTokenCount(usage.total), bold = true)
                        }
                    }
                }
                if (hasContext) {
                    DetailSectionLabel("上下文调用")
                    ContextFlagRow(
                        icon = Icons.Rounded.Description,
                        title = "会话摘要 / 大纲",
                        value = if (message.usedSummary) "已调用" else "未调用",
                        active = message.usedSummary,
                    )
                    ContextFlagRow(
                        icon = Icons.Rounded.Memory,
                        title = "长期记忆",
                        value = if (memoryIds.isNotEmpty()) "已调用 ${memoryIds.size} 条" else "未调用",
                        active = memoryIds.isNotEmpty(),
                    )
                    val found = memoryIds.mapNotNull { memoriesById[it] }
                    val missing = memoryIds.size - found.size
                    found.forEach { memory ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(
                                    memory.category.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    memory.content,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 6,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 3.dp),
                                )
                            }
                        }
                    }
                    if (missing > 0) {
                        Text(
                            "另有 $missing 条记忆后来被删除，已无法显示原文。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun DetailSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun UsageLine(
    label: String,
    value: String,
    highlight: Boolean = false,
    bold: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (bold || highlight) FontWeight.SemiBold else FontWeight.Medium,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ContextFlagRow(
    icon: ImageVector,
    title: String,
    value: String,
    active: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            title,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
