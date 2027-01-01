package com.lanyan.chat.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.lanyan.chat.R
import com.lanyan.chat.data.local.ConversationEntity
import com.lanyan.chat.data.local.FileOutlineTranscriptStore
import com.lanyan.chat.domain.buildOutlineContextPrompt
import com.lanyan.chat.ui.theme.AppStyle
import com.lanyan.chat.ui.theme.LocalAppStyle
import com.lanyan.chat.ui.theme.SidebarStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
    /** 用户手改注入的历史提示词（会话 id, 新内容）。 */
    onSaveHistoryPrompt: (String, String) -> Unit,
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
        color = if (deepSeekSidebar) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = if (deepSeekSidebar) 12.dp else 14.dp,
                vertical = if (deepSeekSidebar) 6.dp else 18.dp,
            ),
        ) {
            if (!deepSeekSidebar) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
                    LanYanLogo()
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
                // DeepSeek chat-demo 侧栏：品牌 logo、白色胶囊新对话、细分隔线和日期分组。
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 12.dp, bottom = 12.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LanYanLogo()
                }
                Surface(
                    shape = RoundedCornerShape(100),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                    ),
                    shadowElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(100))
                        .clickable(onClick = onNewChat),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("开启新对话", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(100),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth().height(36.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(5.dp))
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (query.isEmpty()) {
                                    Text(
                                        "搜索历史会话",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                inner()
                            },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (deepSeekSidebar) {
                    grouped.forEach { (label, list) ->
                        item(key = "header-$label") {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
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
            if (deepSeekSidebar) {
                Column(modifier = Modifier.navigationBarsPadding()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                    Spacer(Modifier.height(4.dp))
                    SidebarBottomAction(Icons.Rounded.Memory, "记忆中心", onOpenMemories)
                    SidebarBottomAction(Icons.Rounded.Settings, "设置", onOpenSettings)
                    Spacer(Modifier.height(4.dp))
                }
            } else {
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
    }

    renaming?.let { conversation ->
        var title by remember(conversation.id) { mutableStateOf(conversation.title) }
        LanYanAlertDialog(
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
                historyPrompt = conversation.outlinePrompt,
                historyPromptCustom = conversation.outlinePromptCustom,
                onDismiss = { configuringId = null },
                onSetAvatar = { bitmap, isUser -> onSetAvatar(id, bitmap, isUser) },
                onClearAvatar = { isUser -> onClearAvatar(id, isUser) },
                onSavePrompt = { prompt -> onSavePrompt(id, prompt) },
                onSaveHistoryPrompt = { text -> onSaveHistoryPrompt(id, text) },
            )
        }
    }

    deleting?.let { conversation ->
        LanYanAlertDialog(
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
 * 澜言品牌 logo：圆环 + 水波（与桌面图标同形，但去掉了那层蓝色渐变底）。
 *
 * 描边走当前主题的中性色，深浅主题都清晰，也不会再是蓝底蓝字的一团。
 */
@Composable
private fun LanYanLogo(modifier: Modifier = Modifier, size: Dp = 30.dp) {
    Image(
        painter = painterResource(R.drawable.ic_lanyan_mark),
        contentDescription = "澜言",
        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface),
        modifier = modifier.size(size),
    )
}

/**
 * 会话大纲查看器：大纲 / 原文转录 / 提示词 三个页签。
 *
 * 普通浏览看「大纲」即可；记不清细节时切到「原文转录」查原文；
 * 「提示词」是注入系统提示词的那段上下文，供用户检查。
 */
private data class OutlineTranscriptPage(
    val text: String,
    val hasMore: Boolean,
    val fromFile: Boolean,
)

@Composable
private fun ConversationOutlineDialog(
    conversation: ConversationEntity,
    onDismiss: () -> Unit,
    onRegenerate: () -> Unit,
) {
    val context = LocalContext.current
    val outlineMode = conversation.outlinePrompt.isNotBlank()
    var tab by remember(conversation.id) { mutableIntStateOf(0) }
    val tabs = listOf("大纲", "原文转录", "提示词")
    val pageChars = 20_000
    var transcriptOffset by remember(conversation.id) { mutableIntStateOf(0) }
    var transcriptPage by remember(conversation.id) { mutableStateOf<OutlineTranscriptPage?>(null) }
    var transcriptLoading by remember(conversation.id) { mutableStateOf(false) }

    // 以前一打开弹窗就把整个转录文件读进内存；现在只有切到「原文转录」才分页按需读取。
    LaunchedEffect(tab, transcriptOffset, conversation.id, conversation.summary.length) {
        if (tab != 1) return@LaunchedEffect
        transcriptLoading = true
        transcriptPage = withContext(Dispatchers.IO) {
            val store = FileOutlineTranscriptStore(context)
            val hasFile = runCatching { store.exists(conversation.id) }.getOrDefault(false)
            val raw = if (hasFile) {
                store.readRange(conversation.id, transcriptOffset, pageChars + 1)
            } else {
                conversation.transcript.drop(transcriptOffset.coerceAtLeast(0)).take(pageChars + 1)
            }
            raw?.let {
                OutlineTranscriptPage(
                    text = it.take(pageChars),
                    hasMore = it.length > pageChars,
                    fromFile = hasFile,
                )
            }
        }
        transcriptLoading = false
    }

    // 用户手改过就显示他写的内容；否则显示系统实际会注入的那段（带过期措辞）。
    val promptContent = when {
        conversation.outlinePromptCustom -> conversation.outlinePrompt
        outlineMode -> buildOutlineContextPrompt(conversation.summary)
        else -> conversation.outlinePrompt
    }
    LanYanAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("会话大纲") },
        text = {
            Column(modifier = Modifier.heightIn(max = 500.dp)) {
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
                when (tab) {
                    0 -> {
                        if (conversation.summary.isBlank()) {
                            Text(
                                "对话超过 30 轮后会自动生成大纲、原文转录和提示词；也可以点下方「重新生成」。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            OutlineTextBlocks(conversation.summary)
                        }
                    }
                    1 -> {
                        val page = transcriptPage
                        if (transcriptLoading) {
                            Text(
                                "正在读取原文转录…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else if (page == null || page.text.isEmpty()) {
                            if (transcriptOffset > 0) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("已到末尾", style = MaterialTheme.typography.bodySmall)
                                    TextButton(
                                        onClick = {
                                            transcriptOffset = (transcriptOffset - pageChars).coerceAtLeast(0)
                                        },
                                    ) { Text("上一段") }
                                }
                            } else {
                                Text(
                                    "暂无完整转录。点下方「重新生成」可补全。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "按需读取第 ${transcriptOffset + 1}–${transcriptOffset + page.text.length} 字",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    enabled = transcriptOffset > 0,
                                    onClick = {
                                        transcriptOffset = (transcriptOffset - pageChars).coerceAtLeast(0)
                                    },
                                ) { Text("上一段") }
                                TextButton(
                                    enabled = page.hasMore,
                                    onClick = { transcriptOffset += pageChars },
                                ) { Text("下一段") }
                            }
                            if (!page.fromFile && conversation.transcript.startsWith("（较早内容已省略）")) {
                                Text(
                                    "当前显示的是旧版保存的截断转录，点下方「重新生成」可补全完整转录。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 6.dp),
                                )
                            }
                            OutlineTextBlocks(page.text, maxHeight = 300)
                            Text(
                                "原文转录按需分页读取，每次最多加载 $pageChars 字，不会一次性读入整份文件。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                    else -> {
                        if (promptContent.isBlank()) {
                            Text(
                                "暂无内容。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Text(
                                if (conversation.outlinePromptCustom) {
                                    "这段历史提示词由你手动修改，可以在「对话设置」里继续改。"
                                } else {
                                    "系统自动生成的注入内容（已精简，不再包含 20k 原文节选）；" +
                                        "可以在「对话设置」里直接改。"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                            OutlineTextBlocks(promptContent)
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

@Composable
private fun OutlineTextBlocks(content: String, maxHeight: Int = 360) {
    // 分块渲染，避免把整段超长文本一次性交给单个 Text 布局
    val chunks = remember(content) { splitForDisplay(content) }
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = maxHeight.dp),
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(appStyle.radiusMedium))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            )
            .clickable { onSelect(conversation.id) }
            .padding(start = 12.dp, end = 2.dp)
            .height(38.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            conversation.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            modifier = Modifier.weight(1f),
        )
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(30.dp)) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = "会话操作",
                    modifier = Modifier.size(18.dp),
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
    }
}

@Composable
private fun SidebarBottomAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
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
        val days = today.toEpochDay() - date.toEpochDay()
        val label = when {
            days == 0L -> "今天"
            days == 1L -> "昨天"
            days in 2..6 -> "7 天内"
            days in 7..29 -> "30 天内"
            else -> "更早"
        }
        buckets.getOrPut(label) { mutableListOf() }.add(conversation)
    }
    return listOf("今天", "昨天", "7 天内", "30 天内", "更早").mapNotNull { label ->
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
    // 展开时从右上角柔和放大淡入；收起时先播完退场动画再移除 Popup 窗口。
    var popupShown by remember { mutableStateOf(expanded) }
    val alpha = remember { Animatable(if (expanded) 1f else 0f) }
    val scale = remember { Animatable(if (expanded) 1f else 0.92f) }
    LaunchedEffect(expanded) {
        if (expanded) {
            popupShown = true
            launch { alpha.animateTo(1f, tween(160)) }
            scale.animateTo(
                1f,
                spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
            )
        } else if (popupShown) {
            launch { alpha.animateTo(0f, tween(120)) }
            scale.animateTo(0.96f, tween(120))
            popupShown = false
        }
    }
    if (!popupShown) return
    val belowButton = with(LocalDensity.current) { IntOffset(0, 36.dp.roundToPx()) }
    Popup(
        alignment = Alignment.TopEnd,
        offset = belowButton,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            modifier = Modifier
                .width(168.dp)
                .graphicsLayer {
                    this.alpha = alpha.value
                    scaleX = scale.value
                    scaleY = scale.value
                    transformOrigin = TransformOrigin(1f, 0f)
                },
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 0.dp,
            shadowElevation = 8.dp,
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
