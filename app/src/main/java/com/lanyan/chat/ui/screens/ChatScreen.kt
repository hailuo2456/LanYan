package com.lanyan.chat.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import com.lanyan.chat.ui.components.DashLinearProgressIndicator
import com.lanyan.chat.ui.components.LanYanAlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import com.lanyan.chat.ui.components.LanYanSnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lanyan.chat.data.local.ConversationEntity
import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.model.DeliveryStatus
import com.lanyan.chat.data.model.MessageRole
import com.lanyan.chat.data.model.ReasoningEffort
import com.lanyan.chat.data.model.ReasoningStyle
import com.lanyan.chat.data.model.parseReasoningEffort
import com.lanyan.chat.domain.SuggestionEngine
import com.lanyan.chat.ui.MainUiState
import com.lanyan.chat.ui.theme.LocalAppStyle
import com.lanyan.chat.ui.components.ChatAvatar
import com.lanyan.chat.ui.components.ConversationDrawer
import com.lanyan.chat.ui.components.ConversationSettingsDialog
import com.lanyan.chat.ui.components.MessageContent
import com.lanyan.chat.ui.components.ModelBrand
import com.lanyan.chat.ui.components.ModelBrandBadge
import com.lanyan.chat.ui.components.ReasoningEffortChip
import com.lanyan.chat.ui.components.splitForDisplay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val MAX_ATTACHMENTS = 3

/** 把毫秒数写成「x 分 y 秒」：整理耗时显示出来，才看得出它是在跑还是卡住了。 */
private fun formatElapsed(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return if (minutes > 0) "$minutes 分 $seconds 秒" else "$seconds 秒"
}

@Composable
fun ChatScreen(
    state: MainUiState,
    onSend: (String, List<Uri>, List<Uri>) -> Unit,
    onStop: () -> Unit,
    onNewChat: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onRenameConversation: (String, String) -> Unit,
    onDeleteConversation: (ConversationEntity) -> Unit,
    onSetConversationAvatar: (String, Bitmap, Boolean) -> Unit,
    onClearConversationAvatar: (String, Boolean) -> Unit,
    onSaveConversationPrompt: (String, String) -> Unit,
    onSetDraftAvatar: (Bitmap, Boolean) -> Unit,
    onClearDraftAvatar: (Boolean) -> Unit,
    onSaveDraftPrompt: (String) -> Unit,
    onSelectDraftModel: (String?) -> Unit,
    /** 顶栏改思考强度：null 表示跟随模型设置里的默认档位。 */
    onSelectReasoningEffort: (ReasoningEffort?) -> Unit,
    onCreateGroup: (List<String>) -> Unit,
    onEditMessage: (String, String) -> Unit,
    onToggleMemory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMemories: () -> Unit,
    onRegenerateOutline: (String) -> Unit,
    onEnsureSuggestions: () -> Unit,
    onRefreshSuggestions: () -> Unit,
    onDismissNotice: () -> Unit,
    onLoadOlder: () -> Unit,
    /** 用户在对话设置里手改注入的历史提示词（会话 id, 新内容）。 */
    onSaveConversationHistoryPrompt: (String, String) -> Unit,
    /** 跳过导入后的后台历史整理。 */
    onCancelOrganizing: () -> Unit,
) {
    val appStyle = LocalAppStyle.current
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val expanded = maxWidth >= 840.dp
        if (expanded) {
            Row(modifier = Modifier.fillMaxSize()) {
                ConversationDrawer(
                    conversations = state.conversations,
                    selectedId = state.currentConversationId,
                    onSelect = onSelectConversation,
                    onNewChat = onNewChat,
                    onRename = onRenameConversation,
                    onDelete = onDeleteConversation,
                    onSetAvatar = onSetConversationAvatar,
                    onClearAvatar = onClearConversationAvatar,
                    onSavePrompt = onSaveConversationPrompt,
                    onSaveHistoryPrompt = onSaveConversationHistoryPrompt,
                    onOpenSettings = onOpenSettings,
                    onOpenMemories = onOpenMemories,
                    onRegenerateOutline = onRegenerateOutline,
                    modifier = Modifier.width(appStyle.sidebarWidth.dp),
                )
                ChatContent(
                    state = state,
                    compact = false,
                    onSend = onSend,
                    onStop = onStop,
                    onNewChat = onNewChat,
                    onEnsureSuggestions = onEnsureSuggestions,
                    onRefreshSuggestions = onRefreshSuggestions,
                    onDismissNotice = onDismissNotice,
                    onSetDraftAvatar = onSetDraftAvatar,
                    onClearDraftAvatar = onClearDraftAvatar,
                    onSaveDraftPrompt = onSaveDraftPrompt,
                    onSelectDraftModel = onSelectDraftModel,
                    onSelectReasoningEffort = onSelectReasoningEffort,
                    onCreateGroup = onCreateGroup,
                    onEditMessage = onEditMessage,
                    onToggleMemory = onToggleMemory,
                    onOpenSettings = onOpenSettings,
                    onLoadOlder = onLoadOlder,
                    onCancelOrganizing = onCancelOrganizing,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        } else {
            val drawerState = rememberDrawerState(DrawerValue.Closed)
            val scope = rememberCoroutineScope()
            val focusManager = LocalFocusManager.current
            // 打开侧栏时收起键盘，避免输入框与输入法一直停留在前台
            LaunchedEffect(drawerState.isOpen) {
                if (drawerState.isOpen) focusManager.clearFocus()
            }
            fun closeDrawer() { scope.launch { drawerState.close() } }
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(modifier = Modifier.width(appStyle.sidebarWidth.dp)) {
                        ConversationDrawer(
                            conversations = state.conversations,
                            selectedId = state.currentConversationId,
                            onSelect = { closeDrawer(); onSelectConversation(it) },
                            onNewChat = { closeDrawer(); onNewChat() },
                            onRename = onRenameConversation,
                            onDelete = { closeDrawer(); onDeleteConversation(it) },
                            onSetAvatar = onSetConversationAvatar,
                            onClearAvatar = onClearConversationAvatar,
                            onSavePrompt = onSaveConversationPrompt,
                    onSaveHistoryPrompt = onSaveConversationHistoryPrompt,
                            onOpenSettings = { closeDrawer(); onOpenSettings() },
                            onOpenMemories = { closeDrawer(); onOpenMemories() },
                            onRegenerateOutline = onRegenerateOutline,
                        )
                    }
                },
            ) {
                ChatContent(
                    state = state,
                    compact = true,
                    onMenu = {
                        focusManager.clearFocus()
                        scope.launch { drawerState.open() }
                    },
                    onSend = onSend,
                    onStop = onStop,
                    onNewChat = onNewChat,
                    onEnsureSuggestions = onEnsureSuggestions,
                    onRefreshSuggestions = onRefreshSuggestions,
                    onDismissNotice = onDismissNotice,
                    onSetDraftAvatar = onSetDraftAvatar,
                    onClearDraftAvatar = onClearDraftAvatar,
                    onSaveDraftPrompt = onSaveDraftPrompt,
                    onSelectDraftModel = onSelectDraftModel,
                    onSelectReasoningEffort = onSelectReasoningEffort,
                    onCreateGroup = onCreateGroup,
                    onEditMessage = onEditMessage,
                    onToggleMemory = onToggleMemory,
                    onOpenSettings = onOpenSettings,
                    onLoadOlder = onLoadOlder,
                    onCancelOrganizing = onCancelOrganizing,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatContent(
    state: MainUiState,
    compact: Boolean,
    onSend: (String, List<Uri>, List<Uri>) -> Unit,
    onStop: () -> Unit,
    onNewChat: () -> Unit,
    onEnsureSuggestions: () -> Unit,
    onRefreshSuggestions: () -> Unit,
    onDismissNotice: () -> Unit,
    onSetDraftAvatar: (Bitmap, Boolean) -> Unit,
    onClearDraftAvatar: (Boolean) -> Unit,
    onSaveDraftPrompt: (String) -> Unit,
    onSelectDraftModel: (String?) -> Unit,
    /** 顶栏改思考强度：null 表示跟随模型设置里的默认档位。 */
    onSelectReasoningEffort: (ReasoningEffort?) -> Unit,
    onCreateGroup: (List<String>) -> Unit,
    onEditMessage: (String, String) -> Unit,
    onToggleMemory: () -> Unit,
    onOpenSettings: () -> Unit,
    onLoadOlder: () -> Unit,
    /** 跳过导入后的后台历史整理。 */
    onCancelOrganizing: () -> Unit,
    modifier: Modifier = Modifier,
    onMenu: () -> Unit = {},
) {
    var input by remember { mutableStateOf("") }
    var pendingImages by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var pendingFiles by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var showDraftSettings by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    var showModelLocked by remember { mutableStateOf(false) }
    var showGroupCreate by remember { mutableStateOf(false) }
    var editingMessage by remember { mutableStateOf<MessageEntity?>(null) }
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_ATTACHMENTS),
    ) { uris ->
        if (uris.isNotEmpty()) {
            pendingImages = (pendingImages + uris).distinct().take(MAX_ATTACHMENTS)
        }
    }
    // 文件选择：允许任意类型，由 AttachmentStorage 判定是否可解析
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            pendingFiles = (pendingFiles + uris).distinct().take(MAX_ATTACHMENTS)
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    // 长会话顶部可能多一个「加载更早」条目，列表最后一项的下标要跟着偏移。
    val hasOlderMessages = state.totalMessageCount > state.messages.size
    val lastItemIndex = state.messages.size - 1 + if (hasOlderMessages) 1 else 0
    val coroutineScope = rememberCoroutineScope()
    var autoFollow by remember { mutableStateOf(true) }
    // ↓ 回到底部时正在播放滚动动画，避免流式输出的瞬时滚动打断动画
    var smoothScrolling by remember { mutableStateOf(false) }
    // ↓ 用户刚展开/收起了某个折叠块。折叠会让条目高度突变，
    //   isAtBottom 随之抖动并触发 autoFollow，表现为内容「一直往上蹦」。
    //   在这段时间内暂停自动跟随，把滚动位置交给用户。
    var suppressAutoFollowUntil by remember { mutableLongStateOf(0L) }
    val isAtBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()
            if (lastVisible == null) {
                true
            } else {
                lastVisible.index >= info.totalItemsCount - 1 &&
                    lastVisible.offset + lastVisible.size <= info.viewportEndOffset + 8
            }
        }
    }
    LaunchedEffect(isAtBottom) {
        // 折叠块高度变化期间不更新 autoFollow，否则会把用户拽回底部
        if (System.currentTimeMillis() >= suppressAutoFollowUntil) {
            autoFollow = isAtBottom
        }
    }
    /** 展开/收起折叠内容前后调用，短暂冻结自动跟随。 */
    val pauseAutoFollow: () -> Unit = {
        suppressAutoFollowUntil = System.currentTimeMillis() + 350L
    }

    /**
     * 折叠块点击后的滚动补偿。
     *
     * LazyColumn 在条目高度突变时会让下方内容整体位移：展开时额外内容把
     * 后面的条目往下推，视觉上像被「顶上去」；收起时又猛地往下跳。
     *
     * 补偿思路：把「被点击的那条消息」当作锚点，记录它点击前相对视口顶部的
     * 偏移，高度变化后把同样的偏移找回来，用户视线盯住的内容原地不动。
     *
     * 另外要临时关闭 autoFollow：否则 isAtBottom 因高度变化而翻转时，
     * 会把列表拽回底部 —— 这就是「一直往上蹦」的直接原因。
     */
    val toggleReasoningAndKeepPosition: (String) -> Unit = { messageId ->
        // 用户在阅读历史内容，不再自动跟随新消息
        autoFollow = false
        pauseAutoFollow()

        // state.messages 的下标；列表顶部有「加载更早」条目时，LazyColumn 的下标要 +1。
        val messageIndex = state.messages.indexOfFirst { it.id == messageId }
        val anchorIndex = if (messageIndex >= 0) messageIndex + (if (hasOlderMessages) 1 else 0) else -1
        if (anchorIndex >= 0) {
            val anchorOffsetBefore = run {
                val info = listState.layoutInfo
                info.visibleItemsInfo.firstOrNull { it.index == anchorIndex }?.offset
                    ?: info.viewportStartOffset
            }
            coroutineScope.launch {
                // 等两帧：一帧应用展开状态，一帧完成测量
                kotlinx.coroutines.yield()
                kotlinx.coroutines.yield()
                val info = listState.layoutInfo
                val visible = info.visibleItemsInfo.firstOrNull { it.index == anchorIndex }
                if (visible != null) {
                    val delta = visible.offset - anchorOffsetBefore
                    if (delta != 0) listState.scrollBy(-delta.toFloat())
                }
            }
        }
    }
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val imeBottom = WindowInsets.ime.getBottom(density)
    var imeWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeBottom) {
        if (imeBottom > 0) {
            imeWasVisible = true
            // 键盘弹出时，如果用户正停留在底部，让最后一条内容贴在输入框上方
            if (autoFollow && state.messages.isNotEmpty()) {
                listState.scrollToItem(lastItemIndex, Int.MAX_VALUE)
            }
        } else if (imeWasVisible) {
            // 键盘收起时释放输入框焦点，避免蓝色聚焦描边一直亮着
            focusManager.clearFocus()
            imeWasVisible = false
        }
    }
    val currentConversation = state.conversations.firstOrNull { it.id == state.currentConversationId }
    val isGroup = currentConversation?.isGroup == true
    val groupSize = currentConversation?.memberIds?.split(',')?.count { it.isNotBlank() } ?: 0
    val title = currentConversation?.title ?: "新对话"
    val aiAvatar = currentConversation?.aiAvatarPath ?: state.avatars.aiAvatar
    val conversationUserAvatar = currentConversation?.userAvatarPath ?: state.avatars.userAvatar
    // 会话的模型只看它自己的绑定：首页切模型不应该让已经聊过的会话跟着换。
    // 草稿（首页新建对话）才用当前选中的模型。
    val activeProfile = if (currentConversation != null) {
        state.settings.resolveConversationProfile(currentConversation.modelProfileId)
    } else {
        state.settings.resolveProfile(state.draftModelProfileId)
    }
    val modelLabel = when {
        isGroup -> "群组 · $groupSize 位成员"
        activeProfile != null -> "${activeProfile.label} · ${activeProfile.modelName}"
        else -> state.settings.model.ifBlank { "未配置模型" }
    }
    val canSwitchModel = state.settings.profiles.size >= 2 && !isGroup
    val activeModelName = activeProfile?.modelName?.takeIf { it.isNotBlank() } ?: state.settings.model
    val modelBrand = if (isGroup) ModelBrand.GENERIC else ModelBrand.detect(activeModelName)
    // 思考强度是「这条对话」的配置：对话开始之后也能改，改完下一轮就生效。
    // 草稿阶段选的值会在会话创建那一刻写进去；已有对话直接改会话自己的那一份。
    val effortProfile = activeProfile
    val effortOverride = if (currentConversation != null) {
        parseReasoningEffort(currentConversation.reasoningEffort)
    } else {
        state.draftReasoningEffort
    }
    val effort = effortOverride ?: effortProfile?.reasoningEffort ?: ReasoningEffort.DEFAULT
    val effortModelName = effortProfile?.modelName?.takeIf { it.isNotBlank() } ?: state.settings.model
    val effortStyle = effortProfile?.reasoningStyle ?: ReasoningStyle.AUTO
    val showEffortChip = effortProfile != null && !isGroup
    // 会话索引：每条消息都要找发送方。逐条线性扫会话列表是 O(消息数 × 会话数)，
    // 会话一多就白烧 CPU，老设备上尤其明显。
    val conversationsById = remember(state.conversations) {
        state.conversations.associateBy { it.id }
    }
    val onModelClick: () -> Unit = {
        if (state.currentConversationId != null) {
            showModelLocked = true
        } else {
            showModelPicker = true
        }
    }
    LaunchedEffect(state.notice) {
        state.notice?.let {
            snackbarHostState.showSnackbar(it)
            onDismissNotice()
        }
    }
    // 记录上一帧的窗口末尾与条数，用来区分「新消息追加」和「加载更早的消息」。
    var previousLastId by remember { mutableStateOf<String?>(null) }
    var previousSize by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.messages.size, state.currentConversationId) {
        val lastId = state.messages.lastOrNull()?.id
        // 末尾没变而条数变多，说明是「加载更早」把历史顶了进来：
        // 这时必须保持用户正在看的位置，不能把视线拽回底部。
        val prependedOlder = lastId != null && lastId == previousLastId && state.messages.size > previousSize
        previousLastId = lastId
        previousSize = state.messages.size
        // 用户刚展开/收起折叠块时，消息数量没变但高度变了；
        // 这里若强行滚到底部，就会把用户正看的内容顶走。
        if (!prependedOlder && state.messages.isNotEmpty() &&
            System.currentTimeMillis() >= suppressAutoFollowUntil
        ) {
            autoFollow = true
            listState.scrollToItem(lastItemIndex, Int.MAX_VALUE)
        }
    }
    LaunchedEffect(state.messages.lastOrNull()?.content?.length) {
        if (autoFollow && !smoothScrolling && state.messages.isNotEmpty() &&
            System.currentTimeMillis() >= suppressAutoFollowUntil
        ) {
            listState.scrollToItem(lastItemIndex, Int.MAX_VALUE)
        }
    }

    val backgroundPath = state.avatars.chatBackground
    Box(modifier = modifier.fillMaxSize()) {
        if (!backgroundPath.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(File(backgroundPath)).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.45f,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f)),
            )
        }
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = if (!backgroundPath.isNullOrBlank()) {
                Color.Transparent
            } else {
                MaterialTheme.colorScheme.background
            },
        topBar = {
            // DeepSeek chat-demo 式顶栏：桌面端左侧标题 + 右侧模型选择；
            // 紧凑端是菜单 / 标题 / 新对话三件套。
            if (compact) {
                Box(
                    modifier = Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 4.dp),
                ) {
                    IconButton(
                        onClick = onMenu,
                        modifier = Modifier.align(Alignment.CenterStart).size(44.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Menu,
                            contentDescription = "历史会话",
                            modifier = Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 46.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        TopBarModelArea(
                            modelLabel = modelLabel,
                            modelBrand = modelBrand,
                            compact = true,
                            canSwitchModel = canSwitchModel,
                            onModelClick = onModelClick,
                        ) {
                            if (showEffortChip) {
                                ReasoningEffortChip(
                                    effort = effort,
                                    inheritsProfile = effortOverride == null,
                                    modelName = effortModelName,
                                    style = effortStyle,
                                    onSelect = { onSelectReasoningEffort(it) },
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onNewChat,
                        modifier = Modifier.align(Alignment.CenterEnd).size(44.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = "新对话",
                            modifier = Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(60.dp)
                        .padding(start = 18.dp, end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    )
                    TopBarModelArea(
                        modelLabel = modelLabel,
                        modelBrand = modelBrand,
                        compact = false,
                        canSwitchModel = canSwitchModel,
                        onModelClick = onModelClick,
                    ) {
                        if (showEffortChip) {
                            ReasoningEffortChip(
                                effort = effort,
                                inheritsProfile = effortOverride == null,
                                modelName = effortModelName,
                                style = effortStyle,
                                onSelect = { onSelectReasoningEffort(it) },
                            )
                        }
                    }
                }
            }
        },
        snackbarHost = { LanYanSnackbarHost(snackbarHostState) },
        bottomBar = {
            ChatInput(
                value = input,
                onValueChange = { input = it },
                sending = state.sending,
                model = state.settings.model,
                memoryEnabled = state.memoryOverride ?: state.settings.memoryEnabled,
                pendingImages = pendingImages,
                pendingFileCount = pendingFiles.size,
                onPickImage = {
                    imagePicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                onPickFile = {
                    filePicker.launch(arrayOf("*/*"))
                },
                onRemoveImage = { uri -> pendingImages = pendingImages - uri },
                editing = editingMessage != null,
                onCancelEdit = {
                    editingMessage = null
                    input = ""
                },
                onToggleMemory = onToggleMemory,
                transparentBackground = !backgroundPath.isNullOrBlank(),
                onSend = {
                    val editing = editingMessage
                    if (editing != null) {
                        if (input.isNotBlank() && !state.sending) {
                            onEditMessage(editing.id, input)
                            editingMessage = null
                            input = ""
                        }
                    } else if ((input.isNotBlank() || pendingImages.isNotEmpty() || pendingFiles.isNotEmpty()) && !state.sending) {
                        onSend(input, pendingImages, pendingFiles)
                        input = ""
                        pendingImages = emptyList()
                        pendingFiles = emptyList()
                    }
                },
                onStop = onStop,
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (state.messages.isEmpty() && state.messagesLoading) {
                // 切换会话后第一批消息还没到：这里绝不能渲染主页，
                // 否则会「闪一下主页、过一会才跳回对话」。
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (state.messages.isEmpty()) {
                EmptyChat(
                    modifier = Modifier.fillMaxSize(),
                    compact = compact,
                    modelBrand = modelBrand,
                    modelLabel = modelLabel,
                    onSwitchModel = onModelClick,
                    suggestions = state.suggestions,
                    suggestionsLoading = state.suggestionsLoading,
                    onSuggestion = { onSend(it, emptyList(), emptyList()) },
                    onEnsureSuggestions = {
                        // 只有草稿（首页新对话）才生成推荐提问；
                        // 已有会话不该因为打开空态就白烧一次 Token。
                        if (state.currentConversationId == null) onEnsureSuggestions()
                    },
                    onRefreshSuggestions = onRefreshSuggestions,
                    onOpenSettings = if (state.currentConversationId == null) {
                        { showDraftSettings = true }
                    } else {
                        null
                    },
                    groupModeEnabled = state.settings.groupModeEnabled && state.currentConversationId == null,
                    suggestionsEnabled = state.settings.suggestionsEnabled,
                    onCreateGroup = { showGroupCreate = true },
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 12.dp,
                        bottom = 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    // 长会话只加载最近一段窗口；更早的消息按页追加，避免一次性读出几千行。
                    if (state.totalMessageCount > state.messages.size) {
                        item(key = "load-older") {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                TextButton(onClick = onLoadOlder) {
                                    Text("加载更早的消息（还有 ${state.totalMessageCount - state.messages.size} 条）")
                                }
                            }
                        }
                    }
                    items(state.messages, key = { it.id }) { message ->
                        val sender = message.senderConversationId?.let { id -> conversationsById[id] }
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            MessageItem(
                                message = message,
                                userAvatar = conversationUserAvatar,
                                aiAvatar = sender?.aiAvatarPath ?: aiAvatar,
                                senderName = message.senderName ?: sender?.title,
                                showSender = isGroup,
                                onEdit = if (!isGroup && message.role == MessageRole.USER) {
                                    {
                                        editingMessage = message
                                        input = message.content
                                        pendingImages = emptyList()
                                    }
                                } else {
                                    null
                                },
                                onToggleReasoning = { toggleReasoningAndKeepPosition(message.id) },
                                modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            // 导入后的后台历史整理：显示真实进度与已用时长，可以随时跳过。
            state.organizing?.takeIf { it.conversationId == state.currentConversationId }?.let { organizing ->
                var now by remember(organizing.conversationId, organizing.startedAt) {
                    mutableLongStateOf(System.currentTimeMillis())
                }
                LaunchedEffect(organizing.conversationId) {
                    while (true) {
                        delay(1000)
                        now = System.currentTimeMillis()
                    }
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    DashLinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = buildString {
                                append(organizing.stage)
                                if (organizing.total > 0) {
                                    append(" ${organizing.completed}/${organizing.total}")
                                }
                                append(" · 已用 ")
                                append(formatElapsed(now - organizing.startedAt))
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onCancelOrganizing) { Text("跳过") }
                    }
                    Text(
                        "整理没完成时发消息会先等一会儿；也可以点「跳过」直接用最近的记录。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            AnimatedVisibility(
                visible = state.messages.isNotEmpty() && !isAtBottom,
                enter = fadeIn() + scaleIn(initialScale = 0.85f),
                exit = fadeOut() + scaleOut(targetScale = 0.85f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 18.dp, bottom = 12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shadowElevation = 3.dp,
                    modifier = Modifier
                        .size(40.dp)
                        .clickable {
                            coroutineScope.launch {
                                autoFollow = true
                                smoothScrolling = true
                                try {
                                    val lastIndex = lastItemIndex
                                    // 先平滑滚到最后一条，再把剩余距离补完，让整屏都是滚动动画
                                    listState.animateScrollToItem(lastIndex)
                                    val info = listState.layoutInfo
                                    val last = info.visibleItemsInfo.lastOrNull { it.index == lastIndex }
                                    if (last != null) {
                                        val remaining = last.offset + last.size -
                                            (info.viewportEndOffset - info.afterContentPadding)
                                        if (remaining > 0) {
                                            listState.animateScrollBy(remaining.toFloat())
                                        }
                                    }
                                } finally {
                                    smoothScrolling = false
                                }
                            }
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.ArrowDownward,
                            contentDescription = "回到底部",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
    }

    if (showDraftSettings) {
        ConversationSettingsDialog(
            aiAvatarPath = state.draftAiAvatar,
            userAvatarPath = state.draftUserAvatar,
            prompt = state.draftSystemPrompt.orEmpty(),
            onDismiss = { showDraftSettings = false },
            onSetAvatar = { bitmap, isUser -> onSetDraftAvatar(bitmap, isUser) },
            onClearAvatar = { isUser -> onClearDraftAvatar(isUser) },
            onSavePrompt = { prompt ->
                onSaveDraftPrompt(prompt)
                showDraftSettings = false
            },
        )
    }

    if (showModelPicker) {
        LanYanAlertDialog(
            onDismissRequest = { showModelPicker = false },
            title = { Text("切换模型") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (state.settings.profiles.isEmpty()) {
                        Text(
                            "还没有配置模型，请到 设置 → 模型配置 添加。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    state.settings.profiles.forEach { profile ->
                        val selected = activeProfile?.id == profile.id
                        val profileBrand = ModelBrand.detect(profile.modelName.ifBlank { state.settings.model })
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                    } else {
                                        Color.Transparent
                                    },
                                )
                                .clickable {
                                    onSelectDraftModel(profile.id)
                                    showModelPicker = false
                                }
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ModelBrandBadge(profileBrand, size = 34.dp, contentDescription = profileBrand.displayName)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(profile.label, fontWeight = FontWeight.Medium)
                                Text(
                                    profile.modelName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (selected) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "当前模型",
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showModelPicker = false; onOpenSettings() }) { Text("管理模型") }
            },
            dismissButton = { TextButton(onClick = { showModelPicker = false }) { Text("取消") } },
        )
    }

    if (showModelLocked) {
        LanYanAlertDialog(
            onDismissRequest = { showModelLocked = false },
            title = { Text("更换模型") },
            text = { Text("更换模型请到下一个对话") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showModelLocked = false
                        onNewChat()
                    },
                ) { Text("开启新对话") }
            },
            dismissButton = { TextButton(onClick = { showModelLocked = false }) { Text("取消") } },
        )
    }

    if (showGroupCreate) {
        GroupCreateDialog(
            conversations = state.conversations,
            onDismiss = { showGroupCreate = false },
            onCreate = { ids ->
                showGroupCreate = false
                onCreateGroup(ids)
            },
        )
    }
}

@Composable
private fun EmptyChat(
    compact: Boolean,
    modelBrand: ModelBrand,
    modelLabel: String,
    onSwitchModel: () -> Unit,
    suggestions: List<String>,
    suggestionsLoading: Boolean,
    onSuggestion: (String) -> Unit,
    onEnsureSuggestions: () -> Unit,
    onRefreshSuggestions: () -> Unit,
    onOpenSettings: (() -> Unit)?,
    groupModeEnabled: Boolean,
    suggestionsEnabled: Boolean,
    onCreateGroup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) { onEnsureSuggestions() }
    var showInfo by remember { mutableStateOf(false) }
    val appStyle = LocalAppStyle.current
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        // 首页大图标自动识别当前模型品牌；切换模型后随之更新。
        ModelBrandBadge(
            brand = modelBrand,
            size = if (compact) 64.dp else 76.dp,
            contentDescription = modelBrand.displayName,
        )
        Spacer(Modifier.height(18.dp))
        Text(
            appStyle.welcomeTitle,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = if (compact) 20.sp else 24.sp,
                lineHeight = if (compact) 28.sp else 32.sp,
                fontWeight = if (compact) FontWeight.Medium else FontWeight.SemiBold,
            ),
            textAlign = TextAlign.Center,
        )
        if (appStyle.welcomeSubtitle.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                appStyle.welcomeSubtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(18.dp))
        if (onOpenSettings != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.height(36.dp),
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("提示词与头像", style = MaterialTheme.typography.labelMedium)
                }
                IconButton(onClick = { showInfo = true }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = "说明",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)),
            modifier = Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .clickable(onClick = onSwitchModel),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ModelBrandBadge(modelBrand, size = 36.dp, contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "当前模型 · ${modelBrand.displayName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        modelLabel.ifBlank { "未配置模型" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    "切换",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (showInfo) {
            LanYanAlertDialog(
                onDismissRequest = { showInfo = false },
                title = { Text("说明") },
                text = { Text("如无需修改则使用系统提示词和头像") },
                confirmButton = { TextButton(onClick = { showInfo = false }) { Text("知道了") } },
            )
        }
        if (groupModeEnabled) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onCreateGroup,
                shape = RoundedCornerShape(18.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.height(36.dp),
            ) {
                Icon(Icons.Rounded.Groups, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("群组模式（Beta）", style = MaterialTheme.typography.labelMedium)
            }
        }
        // 推荐问题可在设置里关闭：关闭后连同「换一批」一起隐藏，
        // 不再占用首页空间，也不会再消耗 Token 生成。
        if (suggestionsEnabled) {
            Spacer(Modifier.height(22.dp))
            (suggestions.ifEmpty { SuggestionEngine.FALLBACK }).forEach { suggestion ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onSuggestion(suggestion) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(suggestion, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            TextButton(
                onClick = onRefreshSuggestions,
                enabled = !suggestionsLoading,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
            ) {
                if (suggestionsLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text("换一批", style = MaterialTheme.typography.labelMedium)
            }
        }
        }
    }
}

@Composable
private fun MessageItem(
    message: MessageEntity,
    userAvatar: String?,
    aiAvatar: String?,
    senderName: String? = null,
    showSender: Boolean = false,
    onEdit: (() -> Unit)? = null,
    /** 折叠块展开/收起时的回调，用于暂停自动滚动。 */
    onToggleReasoning: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val isUser = message.role == MessageRole.USER
    val appStyle = LocalAppStyle.current
    var actionsVisible by remember(message.id) { mutableStateOf(false) }
    val imageFiles = remember(message.imagePaths) {
        message.imagePaths.split('\n').filter { it.isNotBlank() }.map { File(it) }
    }
    val attachmentFiles = remember(message.attachmentPaths) {
        message.attachmentPaths.split('\n').filter { it.isNotBlank() }.map { File(it) }
    }
    var viewingImage by remember { mutableStateOf<File?>(null) }
    var viewingAttachment by remember { mutableStateOf<File?>(null) }
    if (isUser) {
        // 限制气泡最大宽度：左边不越过 AI 头像所在的列，长消息自动换行
        BoxWithConstraints(modifier = modifier) {
            val bubbleMaxWidth = (maxWidth - 90.dp).coerceAtLeast(120.dp)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.Top) {
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.weight(1f)) {
                    Surface(
                        color = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
                            MaterialTheme.colorScheme.surfaceContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.widthIn(max = bubbleMaxWidth).clickable { actionsVisible = !actionsVisible },
                    ) {
                    Column(
                        modifier = Modifier.padding(
                            horizontal = if (imageFiles.isEmpty()) 16.dp else 12.dp,
                            vertical = 10.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (imageFiles.isNotEmpty()) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                imageFiles.forEach { file ->
                                    AsyncImage(
                                        model = ImageRequest.Builder(LocalContext.current)
                                            .data(file)
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = "图片",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(150.dp)
                                            .clip(RoundedCornerShape(appStyle.radiusMedium))
                                            .clickable { viewingImage = file },
                                    )
                                }
                            }
                        }
                        MessageAttachmentChips(
                            files = attachmentFiles,
                            onOpen = { viewingAttachment = it },
                        )
                        if (message.content.isNotBlank()) {
                            MessageContent(message.content)
                        }
                    }
                }
                if (actionsVisible && message.content.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        MessageAction("复制", Icons.Rounded.ContentCopy) {
                            clipboard.setText(AnnotatedString(message.content))
                        }
                        if (onEdit != null) {
                            MessageAction("修改", Icons.Rounded.Edit, onClick = onEdit)
                        }
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            ChatAvatar(userAvatar, isUser = true, size = 34.dp)
        }
        }
    } else {
        Row(modifier = modifier, verticalAlignment = Alignment.Top) {
            ChatAvatar(aiAvatar, isUser = false, size = 34.dp)
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f).clickable { actionsVisible = !actionsVisible },
            ) {
                if (showSender && !senderName.isNullOrBlank()) {
                    Text(
                        senderName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
                // 思考过程：有内容时在正文之前显示可折叠区块
                if (message.reasoning.isNotBlank() || message.status == DeliveryStatus.STREAMING) {
                    if (message.reasoning.isNotBlank()) {
                        ReasoningBlock(
                            reasoning = message.reasoning,
                            elapsedMillis = message.reasoningMillis,
                            streaming = message.status == DeliveryStatus.STREAMING,
                            onToggle = onToggleReasoning,
                        )
                    }
                }
                MessageAttachmentChips(
                    files = attachmentFiles,
                    onOpen = { viewingAttachment = it },
                )
                if (message.content.isBlank() && message.status == DeliveryStatus.STREAMING) {
                    if (message.reasoning.isBlank()) {
                        Text(
                            "正在思考…",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                } else if (message.content.isNotBlank()) {
                    if (message.status == DeliveryStatus.STREAMING) {
                        // 流式过程中先按纯文本渲染：Markdown 解析与排版很重，
                        // 每个 token 都重新解析整段内容会让界面先卡住、再把内容一起吐出来。
                        // 生成结束后再切换成完整的 Markdown 渲染。
                        SelectionContainer {
                            Text(
                                text = message.content,
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 16.sp,
                                lineHeight = 28.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    } else {
                        MessageContent(message.content)
                    }
                }
                if (message.status == DeliveryStatus.STREAMING && message.content.isNotBlank()) {
                    Text("▍", color = MaterialTheme.colorScheme.primary)
                }
                message.errorText?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (message.promptTokens > 0 || message.completionTokens > 0) {
                        Text(
                            buildString {
                                if (message.promptTokens > 0) append("输入 ${message.promptTokens}")
                                if (message.cacheHitTokens > 0) {
                                    if (isNotEmpty()) append(" · ")
                                    append("缓存命中 ${message.cacheHitTokens}")
                                    if (message.promptTokens > 0) {
                                        append("(${message.cacheHitTokens * 100 / message.promptTokens}%)")
                                    }
                                }
                                if (message.completionTokens > 0) {
                                    if (isNotEmpty()) append(" · ")
                                    append("输出 ${message.completionTokens}")
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                    val memoryCount = message.usedMemoryIds.split(',').count { it.isNotBlank() }
                    if (memoryCount > 0 || message.usedSummary) {
                        Icon(Icons.Rounded.Memory, null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(
                            buildString {
                                if (memoryCount > 0) append("已关联 $memoryCount 条记忆")
                                if (message.usedSummary) append(if (memoryCount > 0) " · 已调用摘要" else "已调用会话摘要")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                    if (message.content.isNotBlank() && message.status != DeliveryStatus.STREAMING) {
                        // 复制按钮改为点击消息后在下方出现，平时保持界面干净
                    }
                }
                if (actionsVisible && message.content.isNotBlank() && message.status != DeliveryStatus.STREAMING) {
                    Row(horizontalArrangement = Arrangement.Start) {
                        MessageAction("复制", Icons.Rounded.ContentCopy) {
                            clipboard.setText(AnnotatedString(message.content))
                        }
                    }
                }
            }
        }
    }

    viewingImage?.let { file ->
        ImageViewerDialog(file = file, onDismiss = { viewingImage = null })
    }
    viewingAttachment?.let { file ->
        TextAttachmentDialog(file = file, onDismiss = { viewingAttachment = null })
    }
}


/**
 * 顶栏的「模型框 + 思考强度」。
 *
 * 两个控件挨在一起但各管各的：模型框点了换模型（对话开始后模型是锁定的），
 * 思考强度点了改档位（随时都能改，下一轮就生效）。
 *
 * 紧凑端（手机竖屏）与宽屏端（平板/横屏）长得不一样，但结构一样，
 * 所以只在这里写一份，两个顶栏都调它。
 */
@Composable
private fun TopBarModelArea(
    modelLabel: String,
    modelBrand: ModelBrand,
    compact: Boolean,
    canSwitchModel: Boolean,
    onModelClick: () -> Unit,
    modifier: Modifier = Modifier,
    effortChip: @Composable () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .then(if (!compact) Modifier.clip(RoundedCornerShape(100)) else Modifier)
                .then(if (canSwitchModel) Modifier.clickable { onModelClick() } else Modifier)
                .padding(
                    horizontal = if (compact) 4.dp else 10.dp,
                    vertical = if (compact) 0.dp else 6.dp,
                ),
        ) {
            ModelBrandBadge(modelBrand, size = if (compact) 15.dp else 18.dp, contentDescription = null)
            Spacer(Modifier.width(if (compact) 4.dp else 6.dp))
            Text(
                modelLabel,
                style = if (compact) {
                    MaterialTheme.typography.labelSmall
                } else {
                    MaterialTheme.typography.labelMedium
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (canSwitchModel) {
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = "切换模型",
                    modifier = Modifier.size(if (compact) 12.dp else 14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        effortChip()
    }
}

/** 消息上的附件卡片，点开可查看文本内容。 */
@Composable
private fun MessageAttachmentChips(files: List<File>, onOpen: (File) -> Unit) {
    if (files.isEmpty()) return
    val appStyle = LocalAppStyle.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        files.forEach { file ->
            Surface(
                shape = RoundedCornerShape(appStyle.radiusSmall),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                modifier = Modifier.clickable { onOpen(file) },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Description,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        file.name,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** 文本附件查看器：点消息上的附件卡片打开，长文本自动分块渲染。 */
@Composable
private fun TextAttachmentDialog(file: File, onDismiss: () -> Unit) {
    var text by remember(file.path) { mutableStateOf<String?>(null) }
    var truncated by remember(file.path) { mutableStateOf(false) }
    var loading by remember(file.path) { mutableStateOf(true) }
    LaunchedEffect(file.path) {
        val loaded = withContext(Dispatchers.IO) { readTextCapped(file) }
        text = loaded?.first
        truncated = loaded?.second ?: false
        loading = false
    }
    LanYanAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(file.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                if (loading) {
                    Text(
                        "正在读取…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (text.isNullOrEmpty()) {
                    Text(
                        "无法读取这个附件（可能不是文本文件）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    if (truncated) {
                        Text(
                            "附件较长，这里只显示前面一部分；完整文件仍保存在手机上。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    if ((text?.length ?: 0) > 100_000) {
                        Text(
                            "内容较长，复制只包含前 10 万字。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    val chunks = remember(text) { splitForDisplay(text.orEmpty()) }
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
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
            val clipboard = LocalClipboardManager.current
            val copyText = text?.take(100_000)
            TextButton(
                onClick = { copyText?.let { clipboard.setText(AnnotatedString(it)) } },
                enabled = !copyText.isNullOrEmpty(),
            ) { Text("复制") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

/** 读取文本附件，最多读 200 万字符，避免超大文件直接把界面撑爆。 */
private fun readTextCapped(file: File, maxChars: Int = 2_000_000): Pair<String, Boolean>? = runCatching {
    file.inputStream().bufferedReader(Charsets.UTF_8).use { reader ->
        val builder = StringBuilder()
        val buffer = CharArray(8192)
        while (builder.length < maxChars) {
            val wanted = minOf(buffer.size, maxChars - builder.length)
            val read = reader.read(buffer, 0, wanted)
            if (read <= 0) break
            builder.append(buffer, 0, read)
        }
        builder.toString() to (builder.length >= maxChars)
    }
}.getOrNull()

/**
 * 思考过程折叠块。
 *
 * 平时只显示一行「已思考（用时 N 秒）」，点击展开推理内容，再点收起。
 * 流式生成过程中默认展开，让用户看到模型正在推理；正文出现后自动收起，
 * 避免占据屏幕。
 */
@Composable
private fun ReasoningBlock(
    reasoning: String,
    elapsedMillis: Long,
    streaming: Boolean,
    onToggle: () -> Unit = {},
) {
    // 是否展开：流式时默认展开；结束后自动收起，但用户手动切换后不再被覆盖
    var expanded by remember(reasoning.length == 0) { mutableStateOf(streaming) }
    var userToggled by remember { mutableStateOf(false) }
    LaunchedEffect(streaming) {
        if (!userToggled) expanded = streaming
    }
    val seconds = (elapsedMillis / 1000.0)
    val label = when {
        streaming -> "正在思考"
        seconds >= 1.0 -> "已思考（用时 ${"%.0f".format(seconds)} 秒）"
        else -> "已思考"
    }
    val accent = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
    val appStyle = LocalAppStyle.current

    Column(modifier = Modifier.padding(bottom = 4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(appStyle.radiusSmall))
                .clickable {
                    userToggled = true
                    expanded = !expanded
                    // 先通知外层冻结自动跟随，再让高度变化生效，
                    // 否则高度一突变就会触发回调把列表拽到底部
                    onToggle()
                }
                .padding(vertical = 4.dp, horizontal = 2.dp),
        ) {
            Icon(
                Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = accent,
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ChevronRight,
                contentDescription = if (expanded) "收起思考过程" else "展开思考过程",
                tint = accent,
                modifier = Modifier.size(15.dp),
            )
        }
        AnimatedVisibility(visible = expanded, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Surface(
                shape = RoundedCornerShape(appStyle.radiusSmall),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            ) {
                SelectionContainer {
                    Text(
                        text = reasoning.trim(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 22.sp,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageAction(label: String, icon: ImageVector, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ImageViewerDialog(file: File, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color.Black).clickable { onDismiss() },
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(file).build(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun GroupCreateDialog(
    conversations: List<ConversationEntity>,
    onDismiss: () -> Unit,
    onCreate: (List<String>) -> Unit,
) {
    val candidates = conversations.filter { !it.isGroup }
    var selected by remember { mutableStateOf<List<String>>(emptyList()) }
    LanYanAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("创建群组（Beta）") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
            ) {
                Text(
                    "选择 2-4 个对话作为成员。每个成员会用自己的头像、提示词和模型依次回复。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                candidates.forEach { conversation ->
                    val checked = conversation.id in selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selected = when {
                                    checked -> selected - conversation.id
                                    selected.size >= 4 -> selected
                                    else -> selected + conversation.id
                                }
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(conversation.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                conversation.systemPrompt?.takeIf { it.isNotBlank() }?.take(36)
                                    ?: "使用全局提示词",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (candidates.isEmpty()) {
                    Text("还没有可用的对话，先单独聊几句再来建群。")
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected.size in 2..4,
                onClick = { onCreate(selected) },
            ) { Text("创建群组") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun ChatInput(
    value: String,
    onValueChange: (String) -> Unit,
    sending: Boolean,
    model: String,
    memoryEnabled: Boolean,
    pendingImages: List<Uri>,
    pendingFileCount: Int,
    onPickImage: () -> Unit,
    onPickFile: () -> Unit,
    onRemoveImage: (Uri) -> Unit,
    editing: Boolean,
    onCancelEdit: () -> Unit,
    onToggleMemory: () -> Unit,
    transparentBackground: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val appStyle = LocalAppStyle.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            color = if (transparentBackground) Color.Transparent else MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
            AnimatedVisibility(
                visible = editing,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "修改输入",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = onCancelEdit, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "取消修改", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
            if (pendingImages.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 780.dp)
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pendingImages.forEach { uri ->
                        Box {
                            AsyncImage(
                                model = uri,
                                contentDescription = "待发送图片",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(appStyle.radiusSmall)),
                            )
                            IconButton(
                                onClick = { onRemoveImage(uri) },
                                modifier = Modifier.align(Alignment.TopEnd).size(22.dp),
                            ) {
                                Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.55f)) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        "移除图片",
                                        tint = Color.White,
                                        modifier = Modifier.padding(3.dp).size(12.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            val canSend = sending || value.isNotBlank() || pendingImages.isNotEmpty() || pendingFileCount > 0
            // 输入框卡片：文字在上，长期记忆与发送等操作放在卡片内部下方
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = if (transparentBackground) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                shadowElevation = if (transparentBackground) 0.dp else 1.dp,
                modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)) {
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        enabled = !sending,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        maxLines = 6,
                        decorationBox = { innerTextField ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 36.dp)
                                    .padding(horizontal = 4.dp),
                            ) {
                                if (value.isEmpty()) {
                                    Text(
                                        when {
                                            editing -> "修改这条消息…"
                                            pendingImages.isEmpty() -> "给澜言发送消息…"
                                            else -> "补充图片说明（可选）…"
                                        },
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                innerTextField()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onPickImage,
                            enabled = !sending && !editing && pendingImages.size < MAX_ATTACHMENTS,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Image,
                                contentDescription = "添加图片",
                                modifier = Modifier.size(19.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = onPickFile,
                            enabled = !sending && !editing && pendingFileCount < MAX_ATTACHMENTS,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                Icons.Rounded.AttachFile,
                                contentDescription = "添加文件",
                                modifier = Modifier.size(19.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AnimatedVisibility(
                            visible = !editing,
                            enter = fadeIn() + scaleIn(initialScale = 0.9f),
                            exit = fadeOut() + scaleOut(targetScale = 0.9f),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = if (memoryEnabled) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    Color.Transparent
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (memoryEnabled) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                ),
                                modifier = Modifier
                                    .padding(start = 4.dp)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { onToggleMemory() },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        Icons.Rounded.Memory,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                        tint = if (memoryEnabled) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        "长期记忆",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (memoryEnabled) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(
                            onClick = if (sending) onStop else onSend,
                            enabled = canSend,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Box(modifier = Modifier.padding(7.dp)) {
                                    Icon(
                                        if (sending) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                                        if (sending) "停止生成" else "发送",
                                        tint = if (canSend) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Text(
                "内容由 AI 生成，请仔细甄别",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.padding(top = 6.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            }
        }
    }
}
