package com.lanyan.chat.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lanyan.chat.ui.theme.oklchToColor

/** 设置页一级分类：Android 17 风格的「图标徽章 + 标题 + 状态副标题」入口。 */
internal enum class SettingsCategory(
    val title: String,
    val icon: ImageVector,
    val hue: Float,
    val keywords: String,
) {
    MODEL(
        "模型服务",
        Icons.Rounded.SmartToy,
        218f,
        "API 地址 密钥 key 模型名称 思考强度 推理 参数格式 全局系统提示词 人设 添加模型 测试连接",
    ),
    APPEARANCE(
        "外观",
        Icons.Rounded.Palette,
        275f,
        "深色 浅色 跟随系统 主题风格 DeepSeek 自定义主题 配色来源 动态取色 Material You 应用内取色 聊天背景 字体",
    ),
    AVATAR(
        "头像与形象",
        Icons.Rounded.AccountCircle,
        340f,
        "我的头像 用户头像 AI 头像 更换头像 恢复默认 形象",
    ),
    MEMORY(
        "记忆与摘要",
        Icons.Rounded.Psychology,
        160f,
        "长期记忆 自动整理 记忆与摘要 记忆中心 大纲 遗忘 Agent",
    ),
    GENERATION(
        "生成参数",
        Icons.Rounded.Tune,
        40f,
        "随机性 Temperature 温度 最大输出 Token max_tokens 摘要外原文条数 上下文 缓存 高级选项",
    ),
    DATA(
        "聊天记录与导入",
        Icons.Rounded.SwapHoriz,
        195f,
        "导出对话 导入聊天记录 ZIP 下载目录 DeepSeek 分享链接 解析 备份 恢复 文件",
    ),
    HOME(
        "首页与实验功能",
        Icons.Rounded.AutoAwesome,
        315f,
        "推荐提问 换一批 首页问题 群组模式 群聊 Beta 多模型 高级选项",
    ),
    ABOUT(
        "关于澜言",
        Icons.Rounded.Info,
        212f,
        "版本 检查更新 下载更新 安装 开源地址 崩溃日志 关于本机 关于",
    ),
}

/** 非搜索状态下分组卡片里的分类排布（2 / 5 / 1 张卡片的节奏，接近 Android 17 设置首页）。 */
internal val SETTINGS_HOME_GROUPS: List<List<SettingsCategory>> = listOf(
    listOf(SettingsCategory.MODEL, SettingsCategory.APPEARANCE),
    listOf(
        SettingsCategory.AVATAR,
        SettingsCategory.MEMORY,
        SettingsCategory.GENERATION,
        SettingsCategory.DATA,
        SettingsCategory.HOME,
    ),
    listOf(SettingsCategory.ABOUT),
)

/**
 * 设置搜索匹配：支持空格分隔多个关键词，每个词都能在「标题 + 当前状态 + 功能关键词」里找到即算命中。
 * 大小写不敏感（如 `api`、`API` 都能搜到模型服务）。
 */
internal fun matchesSettingsQuery(
    query: String,
    title: String,
    summary: String,
    keywords: String,
): Boolean {
    val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return true
    val haystack = "$title $summary $keywords".lowercase()
    return tokens.all { it in haystack }
}

/** 彩色圆角图标徽章：浅色模式是淡彩底 + 饱和色图标，深色模式自动加深底色提亮图标。 */
@Composable
internal fun SettingsIconBadge(
    icon: ImageVector,
    hue: Float,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    val isDark = MaterialTheme.colorScheme.surface.red < 0.5f
    val badgeBg = oklchToColor(if (isDark) 0.33f else 0.89f, 0.085f, hue)
    val iconTint = oklchToColor(if (isDark) 0.81f else 0.50f, 0.135f, hue)
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(badgeBg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(size * 0.55f),
        )
    }
}

/** Android 17 风格的大胶囊搜索栏。 */
@Composable
internal fun SettingsSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = MaterialTheme.colorScheme.surface.red < 0.5f
    val barColor = if (isDark) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
    }
    TextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text("搜索设置", color = MaterialTheme.colorScheme.onSurfaceVariant) },
        leadingIcon = {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "清空搜索",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(30.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = barColor,
            unfocusedContainerColor = barColor,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            cursorColor = MaterialTheme.colorScheme.primary,
        ),
        modifier = modifier.heightIn(min = 54.dp),
    )
}

internal data class SettingsEntryRow(
    val category: SettingsCategory,
    val summary: String,
    val onClick: () -> Unit,
)

/** 无硬边框的大圆角分组卡片，条目间用缩进细线分隔。 */
@Composable
internal fun SettingsGroupCard(entries: List<SettingsEntryRow>, modifier: Modifier = Modifier) {
    if (entries.isEmpty()) return
    val isDark = MaterialTheme.colorScheme.surface.red < 0.5f
    val cardColor = if (isDark) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = cardColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            entries.forEachIndexed { index, entry ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 76.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = entry.onClick)
                        .padding(horizontal = 16.dp, vertical = 15.dp),
                ) {
                    SettingsIconBadge(icon = entry.category.icon, hue = entry.category.hue, size = 44.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.category.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = entry.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
