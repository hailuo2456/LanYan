package com.lanyan.chat.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.lanyan.chat.data.local.ConversationEntity
import com.lanyan.chat.data.local.FileOutlineTranscriptStore
import com.lanyan.chat.ui.theme.AppStyle
import com.lanyan.chat.ui.theme.LocalAppStyle
import com.lanyan.chat.ui.theme.SidebarStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun ConversationDrawer(
    conversations: List<ConversationEntity>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onNewChat: () -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (ConversationEntity) -> Unit,
    onSetAvatar: (String, Bitmap, Boolean) -> Unit,
    onClearAvatar: (String, Boolean) -> Unit,
    onSavePrompt: (String, String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMemories: () -> Unit,
    onRegenerateOutline: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<ConversationEntity?>(null) }
    var deleting by remember { mutableStateOf<ConversationEntity?>(null) }
    var configuringId by remember { mutableStateOf<String?>(null) }
    var viewingOutline by remember { mutableStateOf<ConversationEntity?>(null) }
    val filtered = conversations.filter { it.title.contains(query, ignoreCase = true) }
    val appStyle = LocalAppStyle.current
    val deepSeekSidebar = appStyle.sidebarStyle == SidebarStyle.DEEPSEEK
    val grouped = if (deepSeekSidebar) groupByDate(filtered) else emptyList()

    Surface(
        modifier = modifier.fillMaxHeight(),
        color = if (deepSeekSidebar) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.surface,
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 18.dp)) {
            if (!deepSeekSidebar) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text("澜言", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(22.dp))
                Button(
                    onClick = onNewChat,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(appStyle.radiusMedium),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("开启新对话")
                }
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索历史会话") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(appStyle.radiusMedium),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    "最近对话",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("搜索对话内容") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(appStyle.radiusLarge),
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onNewChat) {
                        Icon(Icons.Rounded.Add, contentDescription = "开启新对话")
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (deepSeekSidebar) {
                    grouped.forEach { (label, list) ->
                        item(key = "header-$label") {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                        items(list, key = { it.id }) { conversation ->
                            ConversationRow(
                                conversation = conversation,
                                selected = selectedId == conversation.id,
                                appStyle = appStyle,
                                onSelect = onSelect,
                                onConfigure = { configuringId = it },
                                onOutline = { viewingOutline = it },
                                onRename = { renaming = it },
                                onDelete = { deleting = it },
                            )
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { conversation ->
                        ConversationRow(
                            conversation = conversation,
                            selected = selectedId == conversation.id,
                            appStyle = appStyle,
                            onSelect = onSelect,
                            onConfigure = { configuringId = it },
                            onOutline = { viewingOutline = it },
                            onRename = { renaming = it },
                            onDelete = { deleting = it },
                        )
                    }
                }
                if (filtered.isEmpty()) {
                    item {
                        Text(
                            if (query.isBlank()) "还没有历史会话" else "没有匹配的会话",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenSettings).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Settings, contentDescription = null)
                Spacer(Modifier.width(14.dp))
                Text("设置", modifier = Modifier.weight(1f))
            }
        }
    }

    renaming?.let { conversation ->
        var title by remember(conversation.id) { mutableStateOf(conversation.title) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("重命名会话") },
            text = { OutlinedTextField(value = title, onValueChange = { title = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = { onRename(conversation.id, title); renaming = null }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("取消") } },
        )
    }
    configuringId?.let { id ->
        conversations.firstOrNull { it.id == id }?.let { conversation ->
            ConversationSettingsDialog(
                aiAvatarPath = conversation.aiAvatarPath,
                userAvatarPath = conversation.userAvatarPath,
                prompt = conversation.systemPrompt.orEmpty(),
                onDismiss = { configuringId = null },
                onSetAvatar = { bitmap, isUser -> onSetAvatar(id, bitmap, isUser) },
                onClearAvatar = { isUser -> onClearAvatar(id, isUser) },
                onSavePrompt = { prompt -> onSavePrompt(id, prompt) },
            )
        }
    }

    deleting?.let { conversation ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除这段对话？") },
            text = { Text("「${conversation.title}」及其全部消息将被永久删除，相关长期记忆会保留。") },
            confirmButton = {
                TextButton(onClick = { onDelete(conversation); deleting = null }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } },
        )
    }

    viewingOutline?.let { snapshot ->
        // 从最新的 conversations 里取，保证重新生成后内容能实时刷新
        val conversation = conversations.firstOrNull { it.id == snapshot.id } ?: snapshot
        ConversationOutlineDialog(
            conversation = conversation,
            onDismiss = { viewingOutline = null },
            onRegenerate = {
                viewingOutline = null
                onRegenerateOutline(conversation.id)
            },
        )
    }
}

/**
 * 会话大纲查看器：大纲 / 原文转录 / 提示词 三个页签。
 *
 * 普通浏览看「大纲」即可；记不清细节时切到「原文转录」查原文；
 * 「提示词」是注入系统提示词的那段上下文，供用户检查。
 */
@Composable
private fun ConversationOutlineDialog(
    conversation: ConversationEntity,
    onDismiss: () -> Unit,
    onRegenerate: () -> Unit,
) {
    val context = LocalContext.current
    var fullTranscript by remember(conversation.id) { mutableStateOf<String?>(null) }
    var transcriptLoaded by remember(conversation.id) { mutableStateOf(false) }
    LaunchedEffect(conversation.id) {
        fullTranscript = withContext(Dispatchers.IO) {
            runCatching { FileOutlineTranscriptStore(context).read(conversation.id) }.getOrNull()
        }
        transcriptLoaded = true
    }
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("大纲", "原文转录", "提示词")
    val content = when (tab) {
        0 -> conversation.summary
        1 -> fullTranscript ?: conversation.transcript
        else -> conversation.outlinePrompt
    }
    val transcriptLoading = tab == 1 && !transcriptLoaded
    val transcriptTruncated = tab == 1 && transcriptLoaded && fullTranscript == null &&
        conversation.transcript.startsWith("（较早内容已省略）")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("会话大纲") },
        text = {
            Column(modifier = Modifier.heightIn(max = 460.dp)) {
                TabRow(selectedTabIndex = tab) {
                    tabs.forEachIndexed { index, label ->
                        Tab(
                            selected = tab == index,
                            onClick = { tab = index },
                            text = { Text(label) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (transcriptLoading) {
                    Text(
                        "正在读取原文转录…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (content.isBlank()) {
                    Text(
                        when {
                            tab == 0 -> "对话超过 30 轮后会自动生成大纲、原文转录和提示词；也可以点下方「重新生成」。"
                            tab == 1 -> "暂无完整转录。点下方「重新生成」可补全。"
                            else -> "暂无内容。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    if (transcriptTruncated) {
                        Text(
                            "当前显示的是旧版保存的截断转录，点下方「重新生成」可补全完整转录。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                    // 分块渲染，避免把整段超长原文一次性交给单个 Text 布局
                    val chunks = remember(content) { splitForDisplay(content) }
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    ) {
                        items(chunks) { part ->
                            SelectionContainer {
                                Text(
                                    text = part,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onRegenerate) { Text("重新生成") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

/**
 * 把超长文本切成若干块用于 LazyColumn 渲染。
 * 单个 Text 布局几万字符会明显卡顿甚至崩溃，分块后滚动更稳。
 */
private fun splitForDisplay(text: String, chunkSize: Int = 3000): List<String> {
    if (text.length <= chunkSize) return listOf(text)
    val result = ArrayList<String>()
    var start = 0
    while (start < text.length) {
        var end = minOf(start + chunkSize, text.length)
        if (end < text.length) {
            val newline = text.lastIndexOf('\n', end - 1)
            if (newline > start + chunkSize / 2) end = newline
        }
        result += text.substring(start, end)
        start = end
        if (start < text.length && text[start] == '\n') start++
    }
    return result
}

@Composable
private fun ConversationRow(
    conversation: ConversationEntity,
    selected: Boolean,
    appStyle: AppStyle,
    onSelect: (String) -> Unit,
    onConfigure: (String) -> Unit,
    onOutline: (ConversationEntity) -> Unit,
    onRename: (ConversationEntity) -> Unit,
    onDelete: (ConversationEntity) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    NavigationDrawerItem(
        label = { Text(conversation.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        selected = selected,
        onClick = { onSelect(conversation.id) },
        icon = null,
        badge = {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "会话操作")
                }
                ConversationItemMenu(
                    expanded = menuOpen,
                    showConfigure = !conversation.isGroup,
                    onDismiss = { menuOpen = false },
                    onConfigure = { menuOpen = false; onConfigure(conversation.id) },
                    onOutline = { menuOpen = false; onOutline(conversation) },
                    onRename = { menuOpen = false; onRename(conversation) },
                    onDelete = { menuOpen = false; onDelete(conversation) },
                )
            }
        },
        shape = RoundedCornerShape(appStyle.radiusSmall),
    )
}

/** DeepSeek 风格侧边栏的日期分组。 */
private fun groupByDate(
    conversations: List<ConversationEntity>,
): List<Pair<String, List<ConversationEntity>>> {
    val today = LocalDate.now()
    val buckets = LinkedHashMap<String, MutableList<ConversationEntity>>()
    for (conversation in conversations) {
        val date = Instant.ofEpochMilli(conversation.updatedAt)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
        val label = when (today.toEpochDay() - date.toEpochDay()) {
            0L -> "今天"
            1L -> "昨天"
            else -> "更早"
        }
        buckets.getOrPut(label) { mutableListOf() }.add(conversation)
    }
    return listOf("今天", "昨天", "更早").mapNotNull { label ->
        buckets[label]?.let { label to it }
    }
}

@Composable
private fun ConversationItemMenu(
    expanded: Boolean,
    showConfigure: Boolean,
    onDismiss: () -> Unit,
    onConfigure: () -> Unit,
    onOutline: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    if (!expanded) return
    val appStyle = LocalAppStyle.current
    val belowButton = with(LocalDensity.current) { IntOffset(0, 48.dp.roundToPx()) }
    Popup(
        alignment = Alignment.TopEnd,
        offset = belowButton,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            modifier = Modifier.width(164.dp),
            shape = RoundedCornerShape(appStyle.radiusMedium),
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                if (showConfigure) {
                    DropdownMenuItem(
                        text = { Text("对话设置") },
                        leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                        onClick = onConfigure,
                    )
                }
                DropdownMenuItem(
                    text = { Text("会话大纲") },
                    leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null) },
                    onClick = onOutline,
                )
                DropdownMenuItem(
                    text = { Text("重命名") },
                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                    onClick = onRename,
                )
                DropdownMenuItem(
                    text = { Text("删除会话") },
                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                    onClick = onDelete,
                )
            }
        }
    }
}
