package com.lanyan.chat.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarDefaults

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import com.lanyan.chat.ui.components.DashLinearProgressIndicator
import com.lanyan.chat.ui.components.LanYanAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import com.lanyan.chat.ui.components.LanYanSnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lanyan.chat.data.archive.DeepseekShareParser
import com.lanyan.chat.data.local.ConversationEntity
import com.lanyan.chat.data.local.CrashLogger
import com.lanyan.chat.data.model.ApiSettings
import com.lanyan.chat.data.model.ModelProfile
import com.lanyan.chat.data.model.ReasoningEffort
import com.lanyan.chat.data.model.ReasoningParams
import com.lanyan.chat.data.model.ReasoningStyle
import com.lanyan.chat.BuildConfig
import com.lanyan.chat.data.model.ColorSourceOption
import com.lanyan.chat.data.model.ThemeMode
import com.lanyan.chat.data.model.ThemeStyle
import com.lanyan.chat.ui.theme.LocalAppStyle
import com.lanyan.chat.ui.theme.accentSourceDescription
import com.lanyan.chat.ui.theme.customThemeTemplate
import com.lanyan.chat.ui.theme.parseCustomTheme
import com.lanyan.chat.ui.MainUiState
import com.lanyan.chat.ui.components.AvatarCropDialog
import com.lanyan.chat.ui.components.ChatAvatar
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onSave: (ApiSettings) -> Unit,
    onTest: (ApiSettings) -> Unit,
    onSaveAvatar: (android.graphics.Bitmap, Boolean) -> Unit,
    onRemoveAvatar: (Boolean) -> Unit,
    onImportBackground: (android.net.Uri) -> Unit,
    onRemoveBackground: () -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onThemeStyleChange: (ThemeStyle) -> Unit,
    onCustomThemeChange: (String) -> Unit,
    onColorSourceChange: (ColorSourceOption) -> Unit,
    onRefreshAccents: () -> Unit,
    onOpenMemories: () -> Unit,
    onGroupModeChange: (Boolean) -> Unit,
    onExportConversation: (String) -> Unit,
    onImportChat: (android.net.Uri) -> Unit,
    onImportDeepseekShare: (String) -> Unit,
    onSuggestionsChange: (Boolean) -> Unit,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onDismissUpdate: () -> Unit,
    onDismissNotice: () -> Unit,
) {
    val appStyle = LocalAppStyle.current
    val context = LocalContext.current
    val loadedSettings = state.settings
    var form by remember {
        mutableStateOf(
            if (loadedSettings.profiles.isEmpty() && loadedSettings.model.isNotBlank()) {
                loadedSettings.copy(
                    profiles = listOf(
                        ModelProfile(
                            id = "model-1",
                            slot = 1,
                            baseUrl = loadedSettings.baseUrl,
                            apiKey = loadedSettings.apiKey,
                            modelName = loadedSettings.model,
                        ),
                    ),
                )
            } else {
                loadedSettings
            },
        )
    }
    var showKey by remember { mutableStateOf(false) }
    var syncedFromStore by remember { mutableStateOf(false) }
    LaunchedEffect(state.settings.profiles) {
        val stored = state.settings.profiles
        val untouchedSeed = form.profiles.size <= 1 && form.profiles.firstOrNull()?.id == "model-1"
        if (stored.isNotEmpty() && !syncedFromStore && untouchedSeed) {
            form = form.copy(profiles = stored, activeProfileId = state.settings.activeProfileId)
        }
        if (stored.isNotEmpty()) syncedFromStore = true
    }
    var pendingCrop by remember { mutableStateOf<Pair<android.net.Uri, Boolean>?>(null) }
    var showExportPicker by remember { mutableStateOf(false) }
    var showDeepseekImport by remember { mutableStateOf(false) }
    var showCustomThemeEditor by remember { mutableStateOf(false) }
    var customThemeDraft by remember { mutableStateOf("") }
    var showCrashLog by remember { mutableStateOf(false) }
    var crashLogText by remember { mutableStateOf("") }
    var pendingExportId by remember { mutableStateOf<String?>(null) }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportChat(uri)
    }
    val backgroundPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onImportBackground(uri)
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    // 更新下载交给系统浏览器：应用内静默安装需要额外权限且各厂商拦截策略不同
    val openUrl: (String) -> Unit = { url ->
        runCatching { uriHandler.openUri(url) }
            .onFailure { scope.launch { snackbarHostState.showSnackbar("无法打开链接") } }
    }
    // Android 9 及以下写公共下载目录需要存储权限；10+ 走 MediaStore 不需要。
    val storagePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val id = pendingExportId
        pendingExportId = null
        if (granted && id != null) {
            onExportConversation(id)
        } else if (!granted) {
            scope.launch { snackbarHostState.showSnackbar("没有存储权限，无法写入下载目录") }
        }
    }
    fun startExport(id: String) {
        if (android.os.Build.VERSION.SDK_INT <= android.os.Build.VERSION_CODES.P) {
            pendingExportId = id
            storagePermission.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            onExportConversation(id)
        }
    }
    LaunchedEffect(state.notice) {
        state.notice?.let {
            snackbarHostState.showSnackbar(it)
            onDismissNotice()
        }
    }

    val pageBg = MaterialTheme.colorScheme.surfaceContainerLow
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<SettingsCategory?>(null) }
    BackHandler(enabled = selectedCategory != null) { selectedCategory = null }

    fun cleanedProfiles(): List<ModelProfile>? {
        val cleaned = form.profiles
            .map {
                it.copy(
                    baseUrl = it.baseUrl.trim(),
                    apiKey = it.apiKey.trim(),
                    modelName = it.modelName.trim(),
                )
            }
            .filter { it.modelName.isNotBlank() || it.baseUrl.isNotBlank() }
        if (cleaned.any { it.baseUrl.isBlank() || it.modelName.isBlank() }) {
            scope.launch { snackbarHostState.showSnackbar("请把每个模型的地址和名称填写完整") }
            return null
        }
        val names = cleaned.map { it.modelName.lowercase() }
        if (names.size != names.toSet().size) {
            scope.launch { snackbarHostState.showSnackbar("模型名称不能重复") }
            return null
        }
        return cleaned
    }

    fun summaryFor(cat: SettingsCategory): String = when (cat) {
        SettingsCategory.MODEL -> {
            val valid = form.profiles.filter { it.modelName.isNotBlank() }
            val names = valid.map { it.modelName }.distinct().joinToString("、")
            if (names.isBlank()) "API 地址、密钥、思考强度与全局提示词" else "${valid.size} 个模型 · ${names.take(16)}"
        }
        SettingsCategory.APPEARANCE -> "${form.themeMode.label} · ${form.themeStyle.label} · ${form.colorSource.label}"
        SettingsCategory.AVATAR -> {
            val u = if (state.avatars.userAvatar != null) "已自定义" else "默认头像"
            val a = if (state.avatars.aiAvatar != null) "已自定义" else "默认头像"
            "我的：$u · AI：$a"
        }
        SettingsCategory.MEMORY ->
            (if (form.memoryEnabled) "长期记忆已开启" else "长期记忆已关闭") +
                (if (form.autoOrganizeMemory) " · 自动整理摘要" else " · 手动整理摘要")
        SettingsCategory.GENERATION ->
            "温度 ${form.temperature} · 输出上限 ${form.maxTokens} · 原文缓冲 ${form.contextMessages} 条"
        SettingsCategory.DATA -> "导出 / 导入 ZIP 备份 · DeepSeek 分享链接导入"
        SettingsCategory.HOME ->
            "推荐提问${if (form.suggestionsEnabled) "已开启" else "已关闭"} · 群组模式${if (form.groupModeEnabled) "已开启" else "已关闭"}"
        SettingsCategory.ABOUT -> "当前版本 v${BuildConfig.VERSION_NAME} · 更新与崩溃日志"
    }

    fun entryFor(cat: SettingsCategory): SettingsEntryRow =
        SettingsEntryRow(category = cat, summary = summaryFor(cat), onClick = { selectedCategory = cat })

    val avatarSection: @Composable () -> Unit = {
        SettingsSection(title = "个性化头像", description = "分别设置你与 AI 的头像，图片会复制到应用私有目录并长期保存。") {
            AvatarSettingRow(
                title = "我的头像",
                path = state.avatars.userAvatar,
                isUser = true,
                onImport = { uri, isUser -> pendingCrop = uri to isUser },
                onRemove = onRemoveAvatar,
            )
            Spacer(Modifier.height(18.dp))
            AvatarSettingRow(
                title = "AI 头像",
                path = state.avatars.aiAvatar,
                isUser = false,
                onImport = { uri, isUser -> pendingCrop = uri to isUser },
                onRemove = onRemoveAvatar,
            )
        }
    }
    val appearanceSection: @Composable () -> Unit = {
        SettingsSection(title = "外观", description = "手动切换深色与浅色模式，也可以跟随系统设置，选择后立即生效并长期保存。") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = form.themeMode == mode,
                        onClick = {
                            form = form.copy(themeMode = mode)
                            onThemeChange(mode)
                        },
                        label = { Text(mode.label) },
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "主题风格",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ThemeStyle.entries.forEach { style ->
                    FilterChip(
                        selected = form.themeStyle == style,
                        onClick = {
                            form = form.copy(themeStyle = style)
                            onThemeStyleChange(style)
                            if (style == ThemeStyle.CUSTOM) {
                                customThemeDraft = form.customThemeJson.ifBlank { customThemeTemplate() }
                                showCustomThemeEditor = true
                            }
                        },
                        label = { Text(style.label) },
                    )
                }
            }
            if (form.themeStyle == ThemeStyle.CUSTOM) {
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        customThemeDraft = form.customThemeJson.ifBlank { customThemeTemplate() }
                        showCustomThemeEditor = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("编辑自定义主题") }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "配色来源",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            // 四个选项分两排显示，窄屏下不会被挤出屏幕
            ColorSourceOption.entries.chunked(2).forEach { rowOptions ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    rowOptions.forEach { option ->
                        FilterChip(
                            selected = form.colorSource == option,
                            onClick = {
                                form = form.copy(colorSource = option)
                                onColorSourceChange(option)
                            },
                            label = { Text(option.label) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                accentSourceDescription(
                    form.colorSource,
                    state.chatBackgroundAccent,
                    state.wallpaperAccent,
                    state.systemAccent,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "当前配色",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            PalettePreviewRow()
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = onRefreshAccents,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("重新取色") }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val backgroundPath = state.avatars.chatBackground
                if (backgroundPath != null) {
                    AsyncImage(
                        model = File(backgroundPath),
                        contentDescription = "聊天背景",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(appStyle.radiusSmall)),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(appStyle.radiusSmall))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Image,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("聊天背景", fontWeight = FontWeight.Medium)
                    Text(
                        if (backgroundPath == null) "使用纯色背景" else "已使用自定义图片",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = {
                        backgroundPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                ) { Text("更换") }
                if (backgroundPath != null) {
                    TextButton(onClick = onRemoveBackground) { Text("恢复默认") }
                }
            }
        }
    }
    val modelSection: @Composable () -> Unit = {
        SettingsSection(
            title = "模型服务",
            description = "最多添加 4 个模型，名称不能重复。配置 2 个以上后，新对话可以切换模型。API 密钥由 Android Keystore 加密，仅保存在本机。",
        ) {
            form.profiles.forEachIndexed { index, profile ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    profile.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = profile.baseUrl,
                    onValueChange = { value ->
                        form = form.copy(
                            profiles = form.profiles.replaceAt(index, profile.copy(baseUrl = value)),
                        )
                    },
                    label = { Text("API 地址") },
                    supportingText = { Text("例如 https://api.deepseek.com/v1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = profile.apiKey,
                    onValueChange = { value ->
                        form = form.copy(
                            profiles = form.profiles.replaceAt(index, profile.copy(apiKey = value)),
                        )
                    },
                    label = { Text("API 密钥") },
                    placeholder = { Text("本地无鉴权服务可留空") },
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "显示或隐藏密钥")
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = profile.modelName,
                    onValueChange = { value ->
                        form = form.copy(
                            profiles = form.profiles.replaceAt(index, profile.copy(modelName = value)),
                        )
                    },
                    label = { Text("模型名称") },
                    placeholder = { Text("deepseek-chat") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                ReasoningEffortRow(
                    profile = profile,
                    onChange = { effort, style ->
                        form = form.copy(
                            profiles = form.profiles.replaceAt(
                                index,
                                profile.copy(reasoningEffort = effort, reasoningStyle = style),
                            ),
                        )
                    },
                )
                if (form.profiles.size > 1) {
                    TextButton(
                        onClick = {
                            val removed = profile
                            val remaining = form.profiles.filterIndexed { i, _ -> i != index }
                            form = form.copy(
                                profiles = remaining,
                                activeProfileId = if (form.activeProfileId == removed.id) {
                                    remaining.firstOrNull()?.id
                                } else {
                                    form.activeProfileId
                                },
                            )
                        },
                        modifier = Modifier.align(Alignment.End),
                    ) { Text("移除这个模型") }
                }
            }
            if (form.profiles.size < ModelProfile.MAX_PROFILES) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        val usedSlots = form.profiles.map { it.slot }.toSet()
                        val slot = (1..ModelProfile.MAX_PROFILES).first { it !in usedSlots }
                        form = form.copy(
                            profiles = form.profiles + ModelProfile(
                                id = "model-${System.currentTimeMillis()}",
                                slot = slot,
                                baseUrl = form.profiles.lastOrNull()?.baseUrl.orEmpty(),
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("添加模型")
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = form.systemPrompt,
                onValueChange = { form = form.copy(systemPrompt = it) },
                label = { Text("全局系统提示词") },
                supportingText = { Text("单个对话可在「提示词与头像」里单独覆盖") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    val memorySection: @Composable () -> Unit = {
        SettingsSection(title = "Agent 长期记忆", description = "分层保存近期上下文、长期用户记忆和会话摘要，重启后仍然有效。") {
            SettingSwitch(
                title = "启用长期记忆",
                subtitle = "新对话中按需检索相关记忆",
                checked = form.memoryEnabled,
                onChange = { form = form.copy(memoryEnabled = it) },
            )
            SettingSwitch(
                title = "自动整理记忆与摘要",
                subtitle = "每 12 条新消息合并一次摘要；关掉后长对话不再有摘要，缓存命中会明显下降",
                checked = form.autoOrganizeMemory,
                onChange = { form = form.copy(autoOrganizeMemory = it) },
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onOpenMemories,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("进入记忆中心") }
        }
    }
    val generationSection: @Composable () -> Unit = {
        SettingsSection(
                title = "生成参数",
                description = "按模型服务能力调整，较大的上下文会消耗更多 Token。「最大输出 Token」太小会导致长回答被截断。",
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("随机性 Temperature", modifier = Modifier.weight(1f))
                    Text(String.format(java.util.Locale.ROOT, "%.1f", form.temperature), color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = form.temperature.toFloat(),
                    onValueChange = { form = form.copy(temperature = it.toDouble()) },
                    valueRange = 0f..2f,
                    steps = 19,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = form.maxTokens.toString(),
                        onValueChange = { value -> value.filter(Char::isDigit).toIntOrNull()?.let { form = form.copy(maxTokens = it) } },
                        label = { Text("最大输出 Token") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = form.contextMessages.toString(),
                        onValueChange = { value -> value.filter(Char::isDigit).toIntOrNull()?.let { form = form.copy(contextMessages = it) } },
                        label = { Text("摘要外原文条数") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    "摘要/大纲之外额外保留多少条原文。生成摘要后，每轮会带上摘要之后的全部原文，" +
                        "窗口起点固定不动，请求前缀逐字一致，前缀缓存才能持续命中。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
    }
    val dataSection: @Composable () -> Unit = {
        SettingsSection(
                title = "聊天记录",
                description = "把单个对话连同图片、附件打包成一个 zip 存到系统下载目录；也可以从 zip 导入，导入的对话会作为新会话出现，不会覆盖原有记录。",
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { showExportPicker = true },
                        enabled = !state.archiving && state.conversations.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    ) { Text("导出对话") }
                    OutlinedButton(
                        onClick = { importPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                        enabled = !state.archiving,
                        modifier = Modifier.weight(1f),
                    ) { Text("导入聊天记录") }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showDeepseekImport = true },
                    enabled = !state.archiving,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("从 DeepSeek 分享链接导入")
                }
                if (state.archiving) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    state.importStage?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
    }
    val homeSection: @Composable () -> Unit = {
        SettingsSection(
                title = "首页",
                description = "控制开启新对话时首页显示的内容。关闭推荐后不会再消耗 Token 生成开场问题。",
            ) {
                SettingSwitch(
                    title = "显示推荐提问",
                    subtitle = "首页的三个 AI 推荐问题与「换一批」按钮",
                    checked = form.suggestionsEnabled,
                    onChange = {
                        form = form.copy(suggestionsEnabled = it)
                        onSuggestionsChange(it)
                    },
                )
            }

        SettingsSection(
                title = "实验性功能（Beta）",
                description = "仍在测试的能力，行为和界面可能调整，建议先在小范围对话里试用。",
            ) {
                SettingSwitch(
                    title = "群组模式（Beta）",
                    subtitle = "把多个对话的智能体拉进同一个群聊，每条消息由所有成员依次回复",
                    checked = form.groupModeEnabled,
                    onChange = {
                        form = form.copy(groupModeEnabled = it)
                        onGroupModeChange(it)
                    },
                )
            }
    }
    val aboutSection: @Composable () -> Unit = {
        SettingsSection(
            title = "关于",
            description = "当前版本 v${BuildConfig.VERSION_NAME} · 开源地址 github.com/hailuo2456/LanYan",
        ) {
            OutlinedButton(
                onClick = onCheckUpdate,
                enabled = !state.checkingUpdate,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.checkingUpdate) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(if (state.checkingUpdate) "正在检查…" else "检查更新")
            }
            state.updateInfo?.let { info ->
                Spacer(Modifier.height(12.dp))
                if (info.hasUpdate) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                "发现新版本 v${info.latestVersion}",
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (info.releaseNotes.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    info.releaseNotes,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 6,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            when {
                                state.downloadedApkPath != null -> {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(
                                            onClick = onInstallUpdate,
                                            modifier = Modifier.weight(1f),
                                        ) { Text("立即安装") }
                                        OutlinedButton(onClick = onDismissUpdate) { Text("稍后") }
                                    }
                                }
                                state.downloadProgress != null -> {
                                    val progress = state.downloadProgress
                                    Text(
                                        "正在下载… ${(progress * 100).toInt()}%",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    DashLinearProgressIndicator(
                                        progress = { progress },
                                        height = 10.dp,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                else -> {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        if (info.hasApkAsset) {
                                            Button(
                                                onClick = onDownloadUpdate,
                                                modifier = Modifier.weight(1f),
                                            ) { Text("下载更新") }
                                        }
                                        OutlinedButton(onClick = { openUrl(info.releasePageUrl) }) {
                                            Text(if (info.hasApkAsset) "网页查看" else "打开下载页")
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        "已是最新版本（v${info.latestVersion}）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (CrashLogger.hasLog(context)) {
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = {
                        crashLogText = CrashLogger.read(context).orEmpty()
                        showCrashLog = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("查看上次崩溃日志") }
            }
        }
    }

    val sectionContent: @Composable (SettingsCategory) -> Unit = { cat ->
        when (cat) {
            SettingsCategory.MODEL -> modelSection()
            SettingsCategory.APPEARANCE -> appearanceSection()
            SettingsCategory.AVATAR -> avatarSection()
            SettingsCategory.MEMORY -> memorySection()
            SettingsCategory.GENERATION -> generationSection()
            SettingsCategory.DATA -> dataSection()
            SettingsCategory.HOME -> homeSection()
            SettingsCategory.ABOUT -> aboutSection()
        }
    }

    val saveActions: @Composable () -> Unit = {
        val resolvedProfile = form.resolveProfile()
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = test@{
                    val cleaned = cleanedProfiles() ?: return@test
                    val base = form.copy(profiles = cleaned)
                    onTest(base.withProfile(base.resolveProfile()))
                },
                enabled = !state.testingConnection &&
                    resolvedProfile?.baseUrl?.isNotBlank() == true &&
                    resolvedProfile.modelName.isNotBlank(),
                modifier = Modifier.weight(1f),
            ) { Text(if (state.testingConnection) "正在连接…" else "测试连接") }
            Button(
                onClick = save@{
                    val cleaned = cleanedProfiles() ?: return@save
                    val active = form.activeProfileId
                        ?.takeIf { id -> cleaned.any { it.id == id } }
                        ?: cleaned.firstOrNull()?.id
                    onSave(
                        form.copy(
                            profiles = cleaned,
                            activeProfileId = active,
                            baseUrl = cleaned.firstOrNull()?.baseUrl ?: form.baseUrl,
                            model = cleaned.firstOrNull()?.modelName ?: form.model,
                        ),
                    )
                },
                modifier = Modifier.weight(1f),
            ) { Text("保存设置") }
        }
    }

    Scaffold(
        containerColor = pageBg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        selectedCategory?.title ?: "设置",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Medium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { if (selectedCategory != null) selectedCategory = null else onBack() }) {
                        Icon(Icons.Rounded.ArrowBack, "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = pageBg),
            )
        },
        snackbarHost = { LanYanSnackbarHost(snackbarHostState) },
    ) { padding ->
        AnimatedContent(
            targetState = selectedCategory,
            transitionSpec = {
                val forward = targetState != null
                val enterOffset: (Int) -> Int = if (forward) ({ it / 4 }) else ({ -it / 4 })
                val exitOffset: (Int) -> Int = if (forward) ({ -it / 8 }) else ({ it / 8 })
                (fadeIn(tween(220)) + slideInHorizontally(tween(260), initialOffsetX = enterOffset)) togetherWith
                    (fadeOut(tween(160)) + slideOutHorizontally(tween(220), targetOffsetX = exitOffset))
            },
            label = "settingsCategorySwitch",
            modifier = Modifier.fillMaxSize().padding(padding),
        ) { cat ->
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (cat == null) {
                        SettingsSearchBar(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (state.testingConnection) DashLinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        val q = searchQuery.trim()
                        if (q.isEmpty()) {
                            SETTINGS_HOME_GROUPS.forEach { group ->
                                SettingsGroupCard(entries = group.map { entryFor(it) })
                            }
                        } else {
                            val matches = SettingsCategory.entries.filter { entry ->
                                matchesSettingsQuery(q, entry.title, summaryFor(entry), entry.keywords)
                            }
                            Text(
                                if (matches.isEmpty()) "没有找到与「$q」相关的设置，换个关键词试试" else "找到 ${matches.size} 项相关设置",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 2.dp),
                            )
                            if (matches.isNotEmpty()) {
                                SettingsGroupCard(entries = matches.map { entryFor(it) })
                            }
                        }
                        saveActions()
                        Spacer(Modifier.height(10.dp))
                    } else {
                        sectionContent(cat)
                        saveActions()
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
        }
    }

    pendingCrop?.let { (uri, isUser) ->
        AvatarCropDialog(
            uri = uri,
            onDismiss = { pendingCrop = null },
            onConfirm = { bitmap ->
                pendingCrop = null
                onSaveAvatar(bitmap, isUser)
            },
        )
    }

    if (showExportPicker) {
        ExportConversationDialog(
            conversations = state.conversations,
            onDismiss = { showExportPicker = false },
            onPick = { id ->
                showExportPicker = false
                startExport(id)
            },
        )
    }

    if (showDeepseekImport) {
        DeepseekImportDialog(
            onDismiss = { showDeepseekImport = false },
            onConfirm = { link ->
                showDeepseekImport = false
                onImportDeepseekShare(link)
            },
        )
    }

    if (showCustomThemeEditor) {
        LanYanAlertDialog(
            onDismissRequest = { showCustomThemeEditor = false },
            title = { Text("自定义主题") },
            text = {
                Column {
                    Text(
                        "粘贴主题 JSON（字段见使用手册）。可改配色、cornerRadius 圆角、sidebarStyle 侧边栏、settingsStyle 设置页风格；颜色用 #RRGGBB 或 #AARRGGBB。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customThemeDraft,
                        onValueChange = { customThemeDraft = it },
                        minLines = 8,
                        maxLines = 14,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (parseCustomTheme(customThemeDraft) != null) {
                            onCustomThemeChange(customThemeDraft)
                            form = form.copy(customThemeJson = customThemeDraft)
                            showCustomThemeEditor = false
                        } else {
                            scope.launch {
                                snackbarHostState.showSnackbar("主题 JSON 格式不对，请检查后再保存")
                            }
                        }
                    },
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showCustomThemeEditor = false }) { Text("取消") } },
        )
    }

    if (showCrashLog) {
        LanYanAlertDialog(
            onDismissRequest = { showCrashLog = false },
            title = { Text("上次崩溃日志") },
            text = {
                SelectionContainer {
                    Text(
                        text = crashLogText.ifBlank { "暂无内容" },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    )
                }
            },
            confirmButton = {
                val clipboard = LocalClipboardManager.current
                TextButton(onClick = { clipboard.setText(AnnotatedString(crashLogText)) }) { Text("复制") }
            },
            dismissButton = { TextButton(onClick = { showCrashLog = false }) { Text("关闭") } },
        )
    }
}

/**
 * DeepSeek 分享链接导入。
 *
 * 粘贴完整链接或只填 share id 都能用；确认后拉取该分享的全部消息，
 * 作为新对话写入本地。
 */
@Composable
private fun DeepseekImportDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var link by remember { mutableStateOf("") }
    val valid = remember(link) { DeepseekShareParser.extractShareId(link) != null }
    LanYanAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("从 DeepSeek 导入") },
        text = {
            Column {
                Text(
                    "把 DeepSeek 分享链接粘贴到这里，导入后会成为一个新的对话，原有记录不受影响。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it.trim() },
                    label = { Text("分享链接") },
                    placeholder = { Text("https://chat.deepseek.com/share/…") },
                    singleLine = false,
                    maxLines = 3,
                    isError = link.isNotBlank() && !valid,
                    supportingText = {
                        if (link.isNotBlank() && !valid) {
                            Text("链接格式不对，应形如 …/share/xxxxxxxx")
                        } else {
                            Text("也可以只填 share id")
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(link) }, enabled = valid) { Text("导入") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun ExportConversationDialog(
    conversations: List<ConversationEntity>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var selectedId by remember { mutableStateOf<String?>(conversations.firstOrNull()?.id) }
    LanYanAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择要导出的对话") },
        text = {
            if (conversations.isEmpty()) {
                Text("还没有对话可以导出")
            } else {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    conversations.forEach { conversation ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedId = conversation.id }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selectedId == conversation.id,
                                onClick = { selectedId = conversation.id },
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    conversation.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    if (conversation.isGroup) "群组对话" else "单聊",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selectedId != null,
                onClick = { selectedId?.let(onPick) },
            ) { Text("导出") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun SettingsSection(
    title: String,
    description: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val isDark = MaterialTheme.colorScheme.surface.red < 0.5f
    val cardColor = if (isDark) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val (badgeIcon, badgeHue) = sectionBadgeFor(title)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = cardColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (badgeIcon != null) {
                    SettingsIconBadge(icon = badgeIcon, hue = badgeHue, size = 36.dp)
                    Spacer(Modifier.width(12.dp))
                }
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            if (description.isNotBlank()) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, bottom = 14.dp),
                )
            } else {
                Spacer(Modifier.height(12.dp))
            }
            content()
        }
    }
}

private fun sectionBadgeFor(title: String): Pair<androidx.compose.ui.graphics.vector.ImageVector?, Float> = when (title) {
    "个性化头像" -> SettingsCategory.AVATAR.icon to SettingsCategory.AVATAR.hue
    "外观" -> SettingsCategory.APPEARANCE.icon to SettingsCategory.APPEARANCE.hue
    "模型服务" -> SettingsCategory.MODEL.icon to SettingsCategory.MODEL.hue
    "Agent 长期记忆" -> SettingsCategory.MEMORY.icon to SettingsCategory.MEMORY.hue
    "生成参数" -> SettingsCategory.GENERATION.icon to SettingsCategory.GENERATION.hue
    "聊天记录" -> SettingsCategory.DATA.icon to SettingsCategory.DATA.hue
    "首页" -> SettingsCategory.HOME.icon to SettingsCategory.HOME.hue
    "实验性功能（Beta）" -> SettingsCategory.HOME.icon to SettingsCategory.HOME.hue
    "关于" -> SettingsCategory.ABOUT.icon to SettingsCategory.ABOUT.hue
    else -> null to 220f
}

@Composable
private fun AvatarSettingRow(
    title: String,
    path: String?,
    isUser: Boolean,
    onImport: (android.net.Uri, Boolean) -> Unit,
    onRemove: (Boolean) -> Unit,
) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { onImport(it, isUser) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        ChatAvatar(path = path, isUser = isUser, size = 58.dp)
        Spacer(Modifier.width(16.dp))
        Text(title, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
        TextButton(onClick = { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
            Text("更换")
        }
        if (path != null) TextButton(onClick = { onRemove(isUser) }) { Text("恢复默认") }
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

private fun List<ModelProfile>.replaceAt(index: Int, value: ModelProfile): List<ModelProfile> =
    toMutableList().also { it[index] = value }

/**
 * 思考强度选择。
 *
 * 只有支持推理的模型才认这个参数，所以同时提供「发送方式」下拉：
 * 自动识别失败时用户可以手动指定，或直接关掉。
 * 界面会实时提示当前配置到底会不会真的发送，避免「设了但没生效」的困惑。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReasoningEffortRow(
    profile: ModelProfile,
    onChange: (ReasoningEffort, ReasoningStyle) -> Unit,
) {
    var styleExpanded by remember { mutableStateOf(false) }
    val willSend = ReasoningParams.willSend(
        modelName = profile.modelName,
        effort = profile.reasoningEffort,
        style = profile.reasoningStyle,
    )

    Column {
        Text(
            "思考强度",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReasoningEffort.entries.forEach { effort ->
                FilterChip(
                    selected = profile.reasoningEffort == effort,
                    onClick = { onChange(effort, profile.reasoningStyle) },
                    label = { Text(effort.label) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        ExposedDropdownMenuBox(
            expanded = styleExpanded,
            onExpandedChange = { styleExpanded = it },
        ) {
            OutlinedTextField(
                value = profile.reasoningStyle.label,
                onValueChange = {},
                readOnly = true,
                label = { Text("参数格式") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(styleExpanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth(),
            )
            ExposedDropdownMenu(
                expanded = styleExpanded,
                onDismissRequest = { styleExpanded = false },
            ) {
                ReasoningStyle.entries.forEach { style ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(style.label)
                                Text(
                                    style.hint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        onClick = {
                            onChange(profile.reasoningEffort, style)
                            styleExpanded = false
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            when {
                profile.reasoningEffort == ReasoningEffort.DEFAULT -> "「默认」不发送任何参数，由服务端自行决定"
                willSend -> "将以「${profile.reasoningStyle.label}」方式发送 ${profile.reasoningEffort.label} 强度"
                else -> "当前模型认不出推理参数，已自动跳过；如需强制发送请在上方指定格式"
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (willSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 当前配色的色板预览。
 *
 * 直接读 MaterialTheme 里正在用的色槽，所以显示的就是屏幕上真实生效的颜色，
 * 换配色来源时能一眼看出变化。
 */
@Composable
private fun PalettePreviewRow() {
    val appStyle = LocalAppStyle.current
    val scheme = MaterialTheme.colorScheme
    val swatches = listOf(
        "主色" to scheme.primary,
        "主色容器" to scheme.primaryContainer,
        "辅色" to scheme.tertiary,
        "表面" to scheme.surfaceContainer,
        "描边" to scheme.outline,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        swatches.forEach { (label, color) ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .clip(RoundedCornerShape(appStyle.radiusSmall))
                        .background(color),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
