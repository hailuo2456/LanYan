package com.lanyan.chat.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lanyan.chat.AppContainer
import com.lanyan.chat.data.local.ConversationEntity
import com.lanyan.chat.data.local.LongMessageText
import com.lanyan.chat.data.local.MemoryEntity
import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.local.MessageTextPacker
import com.lanyan.chat.data.model.ApiSettings
import com.lanyan.chat.data.model.AvatarSettings
import com.lanyan.chat.data.model.ColorSourceOption
import com.lanyan.chat.data.model.DeliveryStatus
import com.lanyan.chat.data.model.MemoryCategory
import com.lanyan.chat.data.model.MessageRole
import com.lanyan.chat.data.model.PromptMessage
import com.lanyan.chat.data.model.ReasoningEffort
import com.lanyan.chat.data.model.parseReasoningEffort
import com.lanyan.chat.data.model.ThemeMode
import com.lanyan.chat.data.model.TokenUsage
import com.lanyan.chat.data.model.ThemeStyle
import com.lanyan.chat.data.remote.completeResilient
import com.lanyan.chat.data.repository.ChatRepository
import com.lanyan.chat.data.update.UpdateChecker
import com.lanyan.chat.domain.SuggestionEngine
import com.lanyan.chat.domain.SummaryGenerationProgress
import com.lanyan.chat.domain.AttachmentReader
import com.lanyan.chat.ui.theme.accentFromFile
import com.lanyan.chat.ui.theme.systemAccentColor
import com.lanyan.chat.ui.theme.wallpaperAccent as readWallpaperAccent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class MainUiState(
    val conversations: List<ConversationEntity> = emptyList(),
    val messages: List<MessageEntity> = emptyList(),
    /** 当前会话的消息总数；大于 messages.size 时说明还有更早的消息可以加载。 */
    val totalMessageCount: Int = 0,
    val currentConversationId: String? = null,
    /**
     * 切换会话后、第一批消息到达之前的加载态。
     *
     * 切换时会先把 messages 清空（否则会短暂显示上一个会话的内容），
     * 但清空后的空窗期不能渲染主页 —— 那会表现为「闪一下主页、过一会才跳回对话」。
     */
    val messagesLoading: Boolean = false,
    val sending: Boolean = false,
    val testingConnection: Boolean = false,
    val settings: ApiSettings = ApiSettings(),
    val avatars: AvatarSettings = AvatarSettings(),
    /** 聊天背景图取到的主色；应用内取色用。 */
    val chatBackgroundAccent: Color? = null,
    /** 系统壁纸取到的主色。 */
    val wallpaperAccent: Color? = null,
    /** 系统 Material You 强调色（Android 12+）。 */
    val systemAccent: Color? = null,
    val memories: List<MemoryEntity> = emptyList(),
    val suggestions: List<String> = emptyList(),
    val suggestionsLoading: Boolean = false,
    val showIntro: Boolean = true,
    val draftAiAvatar: String? = null,
    val draftUserAvatar: String? = null,
    val draftSystemPrompt: String? = null,
    val draftModelProfileId: String? = null,
    /** 草稿（首页新建对话）选的思考强度；null 表示沿用模型配置的默认。 */
    val draftReasoningEffort: ReasoningEffort? = null,
    val memoryOverride: Boolean? = null,
    val notice: String? = null,
    val archiving: Boolean = false,
    /** 导入过程中的阶段提示（拉取内容 / 整理历史）。 */
    val importStage: String? = null,
    val checkingUpdate: Boolean = false,
    val updateInfo: UpdateChecker.UpdateResult? = null,
    /** 更新包下载进度 0..1；null 表示未在下载。 */
    val downloadProgress: Float? = null,
    /** 下载完成、等待用户点击安装的本地路径。 */
    val downloadedApkPath: String? = null,
    /** 手动重新生成摘要/大纲时的全屏进度界面；null 表示不显示。 */
    val summaryGeneration: SummaryGenerationUiState? = null,
    /** 导入后后台整理历史时的进度；null 表示当前没有在整理。 */
    val organizing: OrganizingUiState? = null,
)

/** 手动重新生成摘要/大纲时显示在进度界面上的状态。 */
data class SummaryGenerationUiState(
    val title: String,
    val stage: String,
    val completed: Int = 0,
    val total: Int = 0,
    val running: Boolean = true,
    val error: String? = null,
    val warning: String? = null,
)

/** 导入后后台整理历史（摘要/大纲）的进度。 */
data class OrganizingUiState(
    val conversationId: String,
    val stage: String,
    val completed: Int = 0,
    val total: Int = 0,
    /** 开始时间：界面用它显示「已经用了多久」，免得看着像卡死。 */
    val startedAt: Long = System.currentTimeMillis(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(private val container: AppContainer) : ViewModel() {
    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()
    private val currentConversationId = MutableStateFlow<String?>(null)
    private var generationJob: Job? = null
    /** 自动标题/摘要/记忆提取任务按会话隔离：切换会话或快速连发不能取消别的会话。 */
    private val maintenanceJobs = java.util.concurrent.ConcurrentHashMap<String, Job>()
    private var summaryGenerationJob: Job? = null
    /** 已经取过色的聊天背景图路径；变了才需要重新取色。 */
    private var loadedBackgroundPath: String? = null
    private var initialAccentsLoaded = false
    private var accentJob: Job? = null
    /** 自动大纲生成任务，按会话隔离；不会被下一条消息取消，长对话才有机会真正跑完。 */
    private val outlineJobs = java.util.concurrent.ConcurrentHashMap<String, Job>()
    /** 导入后的历史整理任务：先打开对话、整理在后台跑，发消息时要等它跑完。 */
    private val organizingJobs = java.util.concurrent.ConcurrentHashMap<String, Job>()
    private var suggestionsJob: Job? = null
    private var launchSuggestionRefreshDone = false
    /** 老会话补绑定模型只做一次。 */
    private var unboundModelBindDone = false

    /**
     * 界面消息窗口大小：只订阅最近这么多条，更早的由用户点「加载更早」按页追加。
     * 长会话一次性加载几千条消息既会撑爆 CursorWindow，也会让列表滚动与重组变慢。
     */
    private val messageWindow = MutableStateFlow(ChatRepository.DEFAULT_WINDOW)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            // 老版本遗留的 max_tokens=2048 会导致长回答被截断，启动时迁移一次
            runCatching { container.settingsStore.migrateLegacyDefaultsIfNeeded() }
        }
        // 两个存量修复任务串行跑，并延后到首帧之后：
        // 它们都要大量读库写盘，在老设备（慢闪存、小内存）上同时开工会互相抢 IO，
        // 把启动拖垮；延后一点让界面先能用上。
        viewModelScope.launch(Dispatchers.IO) {
            delay(STARTUP_REPAIR_DELAY_MS)
            // 旧版超长消息正文已被 v10 迁移挪进 message_overflow，这里转成附件文件
            runCatching { container.messageTextOverflowRepair.convertPending() }
            // 旧版的原文转录存在数据库里且可能被截断；启动时从消息表重建完整文件
            runCatching { container.memoryConsolidator.repairTranscriptsIfMissing() }
        }
        viewModelScope.launch {
            container.chatRepository.conversations.collect { conversations ->
                _uiState.update { state ->
                    val selected = state.currentConversationId
                    state.copy(
                        conversations = conversations,
                        currentConversationId = selected?.takeIf { id -> conversations.any { it.id == id } },
                    )
                }
            }
        }
        viewModelScope.launch {
            combine(currentConversationId, messageWindow) { id, window -> id to window }
                .flatMapLatest { (id, window) ->
                    if (id == null) {
                        flowOf(null to emptyList<MessageEntity>())
                    } else {
                        container.chatRepository.messages(id, window).map { id to it }
                    }
                }
                .collect { (id, messages) ->
                    _uiState.update { state ->
                        // 快速连续切换时，旧会话的最后一次发射可能在新会话选中之后才落地。
                        // 不校验 id 就会把旧会话的消息写进新会话的界面里。
                        if (id != currentConversationId.value) return@update state
                        state.copy(
                            messages = messages,
                            currentConversationId = id,
                            // 第一批消息到了才结束加载态：在这之前界面不能渲染主页。
                            messagesLoading = false,
                        )
                    }
                }
        }
        viewModelScope.launch {
            currentConversationId.flatMapLatest { id ->
                if (id == null) flowOf(0) else container.chatRepository.messageCount(id)
            }.collect { messages ->
                _uiState.update { it.copy(totalMessageCount = messages) }
            }
        }
        viewModelScope.launch {
            container.settingsStore.settings.collect { settings ->
                _uiState.update { it.copy(settings = settings) }
                // 老会话补绑定模型（只做一次）。早期版本只有一个模型，modelProfileId 是空的；
                // 不补的话这些会话会跟着「当前选中的模型」跑——首页切模型，老会话也跟着换。
                // 绑定到 slot 1：那正是早期单一模型对应的配置。
                if (!unboundModelBindDone && settings.profiles.isNotEmpty()) {
                    unboundModelBindDone = true
                    val fallback = settings.profiles.firstOrNull { it.slot == 1 }
                        ?: settings.profiles.first()
                    viewModelScope.launch(Dispatchers.IO) {
                        runCatching { container.chatRepository.bindUnboundConversations(fallback.id) }
                    }
                }
                // 每次启动应用刷新一次首页开场问题
                if (!launchSuggestionRefreshDone) {
                    launchSuggestionRefreshDone = true
                    if (!settings.suggestionsEnabled) return@collect
                    val configured = settings.resolveProfile()
                        ?.let { it.baseUrl.isNotBlank() && it.modelName.isNotBlank() }
                        ?: (settings.baseUrl.isNotBlank() && settings.model.isNotBlank())
                    if (configured) generateSuggestions()
                }
            }
        }
        viewModelScope.launch {
            container.settingsStore.avatars.collect { avatars ->
                _uiState.update { it.copy(avatars = avatars) }
                // 首次启动或背景图换了就重新取一次主色（没设背景图时也要读系统壁纸和系统强调色）
                if (!initialAccentsLoaded || avatars.chatBackground != loadedBackgroundPath) {
                    initialAccentsLoaded = true
                    loadedBackgroundPath = avatars.chatBackground
                    refreshAccents()
                }
            }
        }
        viewModelScope.launch {
            container.memoryRepository.memories.collect { memories -> _uiState.update { it.copy(memories = memories) } }
        }
        viewModelScope.launch {
            container.settingsStore.suggestionCache.collect { cache ->
                _uiState.update { it.copy(suggestions = cache?.items.orEmpty()) }
            }
        }
    }

    fun sendMessage(
        rawText: String,
        imageUris: List<Uri> = emptyList(),
        attachmentUris: List<Uri> = emptyList(),
    ) {
        val text = rawText.trim()
        if ((text.isBlank() && imageUris.isEmpty() && attachmentUris.isEmpty()) || _uiState.value.sending) return
        if (text.length > LongMessageText.MAX_INPUT_CHARS) {
            showNotice("单条消息最多 ${LongMessageText.MAX_INPUT_CHARS} 字符，更长内容请拆分后发送")
            return
        }
        val settings = _uiState.value.settings
        val configured = settings.resolveProfile()
            ?.let { it.baseUrl.isNotBlank() && it.modelName.isNotBlank() }
            ?: (settings.baseUrl.isNotBlank() && settings.model.isNotBlank())
        if (!configured) {
            showNotice("请先在设置中填写 API 地址和模型名称")
            return
        }
        _uiState.update { it.copy(sending = true, notice = null) }
        generationJob = viewModelScope.launch {
            // 导入后的历史整理还没跑完：先给它一点时间跑完，否则这一轮模型只看得见最后 12 条原文。
            // 但不能无限等：整理卡住时用户还要能说话，所以最多等 ORGANIZE_WAIT_MS。
            currentConversationId.value?.let { id ->
                organizingJobs[id]?.let { job ->
                    val finished = withTimeoutOrNull(ORGANIZE_WAIT_MS) { job.join() } != null
                    if (!finished) {
                        showNotice("历史还在整理，这次先按最近的记录回答")
                    }
                }
            }
            var pending: MessageEntity? = null
            val partial = StringBuilder()
            try {
                val importedImages = imageUris
                    .take(MAX_IMAGES_PER_MESSAGE)
                    .mapNotNull { uri -> runCatching { container.chatImageStorage.importImage(uri) }.getOrNull() }
                val importedAttachments = attachmentUris
                    .take(MAX_ATTACHMENTS_PER_MESSAGE)
                    .mapNotNull { uri ->
                        runCatching { container.attachmentStorage.import(uri) }
                            .onFailure { showNotice(it.message ?: "附件读取失败") }
                            .getOrNull()
                    }
                if (text.isBlank() && importedImages.isEmpty() && importedAttachments.isEmpty()) {
                    showNotice("图片与文件读取失败，请重新选择")
                    return@launch
                }
                // 超长正文转成附件，避免写入 messages 表后撑爆 CursorWindow
                val (messageText, attachmentPaths) = packLongMessageText(
                    rawText = text,
                    existingAttachmentPaths = importedAttachments.joinToString("\n") { it.path },
                )
                val draft = _uiState.value
                // 新会话在创建的那一刻就绑定具体模型：绑定一旦落库，首页之后怎么切模型都不影响它。
                val chosenModel = draft.draftModelProfileId
                    ?: settings.activeProfileId
                    ?: settings.resolveProfile()?.id
                val conversation = currentConversationId.value
                    ?.let { container.chatRepository.getConversation(it) }
                    ?: container.chatRepository.createConversation(
                        messageText.ifBlank { "图片对话" },
                        chosenModel,
                        draft.draftReasoningEffort?.name,
                    ).also { created ->
                        if (draft.draftAiAvatar != null) {
                            container.chatRepository.setConversationAiAvatar(created.id, draft.draftAiAvatar)
                        }
                        if (draft.draftUserAvatar != null) {
                            container.chatRepository.setConversationUserAvatar(created.id, draft.draftUserAvatar)
                        }
                        if (draft.draftSystemPrompt != null) {
                            container.chatRepository.setConversationPrompt(created.id, draft.draftSystemPrompt)
                        }
                        currentConversationId.value = created.id
                        _uiState.update {
                            it.copy(
                                // 会话刚建、第一条消息还没入库：别让主页闪一下。
                                messagesLoading = true,
                                draftAiAvatar = null,
                                draftUserAvatar = null,
                                draftSystemPrompt = null,
                                draftModelProfileId = null,
                                draftReasoningEffort = null,
                            )
                        }
                    }
                container.chatRepository.saveMessage(
                    ChatRepository.userMessage(
                        conversationId = conversation.id,
                        content = messageText,
                        imagePaths = importedImages,
                        attachmentPaths = attachmentPaths.split('\n').filter { it.isNotBlank() },
                    ),
                )
                container.chatRepository.touchConversation(conversation.id)
                // 只取消同一个会话的旧维护任务；别的会话的标题/摘要/记忆提取继续跑。
                maintenanceJobs.remove(conversation.id)?.cancel()
                val refreshedConversation = container.chatRepository.getConversation(conversation.id) ?: conversation
                if (refreshedConversation.isGroup) {
                    runGroupReplies(refreshedConversation, settings)
                    return@launch
                }
                val effectiveSettings = settings.withProfile(
                    settings.resolveConversationProfile(refreshedConversation.modelProfileId),
                    parseReasoningEffort(refreshedConversation.reasoningEffort),
                ).copy(memoryEnabled = _uiState.value.memoryOverride ?: settings.memoryEnabled)
                // 记忆检索与附件读取是 CPU / IO 工作，不要占用主线程
                val prompt = withContext(Dispatchers.IO) {
                    container.memoryEngine.prepare(
                        conversation = refreshedConversation,
                        // 锚定窗口：起点固定在摘要边界，之后只增不减。
                        // 每轮请求的前缀与上一轮逐字一致，DeepSeek 的前缀缓存才能命中；
                        // 滑动窗口（每轮丢掉最前面几条）会让缓存几乎全部落空。
                        messages = container.chatRepository.contextWindow(
                            conversationId = conversation.id,
                            coveredCount = refreshedConversation.summarizedMessageCount,
                            buffer = effectiveSettings.contextMessages,
                        ),
                        settings = effectiveSettings,
                    )
                }
                val assistant = ChatRepository.pendingAssistant(conversation.id).copy(
                    usedMemoryIds = prompt.memoryIds.joinToString(","),
                    usedSummary = prompt.usedSummary,
                )
                pending = assistant
                container.chatRepository.saveMessage(assistant)
                val reasoningBuffer = StringBuilder()
                var reasoningStartedAt = 0L
                var reasoningMillis = 0L
                var truncationWarning: String? = null
                var lastUiPushAt = 0L
                val pushStreaming: () -> Unit = {
                    val now = System.currentTimeMillis()
                    if (now - lastUiPushAt >= STREAM_UI_INTERVAL_MS) {
                        lastUiPushAt = now
                        val snapshot = assistant.copy(
                            content = partial.toString(),
                            reasoning = reasoningBuffer.toString(),
                            reasoningMillis = if (reasoningStartedAt == 0L) 0L else now - reasoningStartedAt,
                        )
                        _uiState.update { state -> state.copy(messages = state.messages.replaceById(snapshot)) }
                    }
                }
                var usage = TokenUsage()
                val answer = container.modelGateway.streamChat(
                    effectiveSettings,
                    prompt.messages,
                    onDelta = { delta ->
                        partial.append(delta)
                        pushStreaming()
                    },
                    onReasoning = { delta ->
                        if (reasoningStartedAt == 0L) reasoningStartedAt = System.currentTimeMillis()
                        reasoningBuffer.append(delta)
                        pushStreaming()
                    },
                    onTruncatedNotice = {
                        truncationWarning = TRUNCATION_HINT
                    },
                    onUsage = { reported ->
                        usage = reported
                    },
                )
                if (reasoningStartedAt > 0L) {
                    reasoningMillis = System.currentTimeMillis() - reasoningStartedAt
                }
                container.chatRepository.updateMessage(
                    assistant.copy(
                        content = answer.ifBlank { "模型返回了空内容，请稍后重试。" },
                        status = DeliveryStatus.COMPLETE,
                        reasoning = reasoningBuffer.toString(),
                        reasoningMillis = reasoningMillis,
                        errorText = truncationWarning,
                        promptTokens = usage.promptTokens,
                        completionTokens = usage.completionTokens,
                        cacheHitTokens = usage.cacheHitTokens,
                    ),
                )
                if (truncationWarning != null) showNotice(truncationWarning!!)
                container.chatRepository.touchConversation(conversation.id)
                scheduleMaintenance(conversation.id, messageText, effectiveSettings)
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) {
                    pending?.let { message ->
                        if (partial.isBlank()) {
                            container.chatRepository.deleteMessage(message)
                        } else {
                            container.chatRepository.updateMessage(
                                message.copy(content = partial.toString(), status = DeliveryStatus.COMPLETE),
                            )
                        }
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                pending?.let { message ->
                    container.chatRepository.updateMessage(
                        message.copy(
                            content = partial.toString(),
                            status = DeliveryStatus.ERROR,
                            errorText = error.message ?: "网络请求失败，请稍后重试",
                        ),
                    )
                }
                showNotice(error.message ?: "网络请求失败，请稍后重试")
            } finally {
                _uiState.update { it.copy(sending = false) }
            }
        }
    }

    fun stopGeneration() {
        generationJob?.cancel()
        generationJob = null
        _uiState.update { it.copy(sending = false) }
    }

    /** 输入框下方的「长期记忆」开关：只影响后续发送，不修改全局设置。 */
    fun toggleMemoryOverride() {
        _uiState.update { state ->
            val current = state.memoryOverride ?: state.settings.memoryEnabled
            state.copy(memoryOverride = !current)
        }
    }

    /**
     * 修改一条已发送的用户消息：更新内容、删除其后的消息并重新生成回复。
     */
    fun editUserMessage(messageId: String, newText: String) {
        val text = newText.trim()
        if (text.isBlank() || _uiState.value.sending) return
        if (text.length > LongMessageText.MAX_INPUT_CHARS) {
            showNotice("单条消息最多 ${LongMessageText.MAX_INPUT_CHARS} 字符，更长内容请拆分后发送")
            return
        }
        val conversationId = currentConversationId.value ?: return
        val baseSettings = _uiState.value.settings
        maintenanceJobs.remove(conversationId)?.cancel()
        outlineJobs.remove(conversationId)?.cancel()
        _uiState.update { it.copy(sending = true, notice = null) }
        generationJob = viewModelScope.launch {
            var pending: MessageEntity? = null
            val partial = StringBuilder()
            try {
                val conversation = container.chatRepository.getConversation(conversationId) ?: return@launch
                if (conversation.isGroup) {
                    showNotice("群组对话暂不支持修改单条消息")
                    return@launch
                }
                // 界面只加载了最近一段窗口，编辑更早的消息时必须读全量（分页读取，不会撑爆 CursorWindow）。
                val all = container.chatRepository.currentMessages(conversationId)
                val index = all.indexOfFirst { it.id == messageId }
                if (index < 0) return@launch
                val target = all[index]
                // 先把新正文落盘成附件（超长时）。必须放在删除旧溢出/旧附件之前：
                // 否则存储空间不足等 IO 异常会让原始长正文永久丢失。
                val (messageText, attachmentPaths) = packLongMessageText(text, target.attachmentPaths)
                // 新附件写成功后再清理旧的溢出内容和后续消息的溢出数据
                container.chatRepository.deleteMessageOverflow(messageId)
                container.chatRepository.deleteMessageOverflowAfter(conversationId, target.createdAt, target.id)
                val edited = target.copy(
                    content = messageText,
                    errorText = null,
                    attachmentPaths = attachmentPaths,
                )
                container.chatRepository.updateMessage(edited)
                // 一次 SQL 删除后续消息。逐条删除会让 messages 的 Flow 每删一条就全量重查刷新一次，
                // 超长对话会变成几千次全量刷新，直接卡死甚至 OOM 闪退。
                container.chatRepository.deleteMessagesAfter(conversationId, target.createdAt, target.id)
                // 不清空摘要/大纲：旧内容继续显示，等后台重建成功后再替换。
                // 只把已折叠条数归零，保证后续上下文仍然包含修改后的消息。
                container.chatRepository.markSummaryStale(conversationId)

                val memoryEnabled = _uiState.value.memoryOverride ?: baseSettings.memoryEnabled
                val effective = baseSettings.withProfile(
                    baseSettings.resolveConversationProfile(conversation.modelProfileId),
                    parseReasoningEffort(conversation.reasoningEffort),
                ).copy(memoryEnabled = memoryEnabled)
                // 删除后的消息就是“原消息之前的内容 + 编辑后的这条”，不必再全量读一遍数据库
                val remaining = all.subList(0, index) + edited
                // 记忆检索与附件读取是 CPU / IO 工作，不要占用主线程
                val prompt = withContext(Dispatchers.IO) {
                    // 转录文件里还包含刚被删除的消息，先用剩余消息重写，避免旧转录继续展示。
                    if (conversation.outlinePrompt.isNotBlank()) {
                        runCatching {
                            container.outlineTranscriptStore.write(
                                conversationId,
                                container.memoryConsolidator.buildTranscript(remaining),
                            )
                        }
                    }
                    container.memoryEngine.prepare(
                        // 重新生成的第一条回复必须带上旧摘要/大纲：之前这里把它们清空，
                        // 结果模型完全看不到较早的上下文，用户反馈「重新生成后第一句就忘事」。
                        // 旧内容会一直保留到后台重建成功后再整体替换。
                        conversation = conversation,
                        // 编辑后摘要被标记为过期（已折叠条数归零），此时没有锚点可用：
                        // 按「最近 N 条」组装，等后台重建完成后再回到锚定窗口。
                        messages = remaining.takeLast(effective.contextMessages.coerceAtLeast(1)),
                        settings = effective,
                    )
                }
                val assistant = ChatRepository.pendingAssistant(conversationId).copy(
                    usedMemoryIds = prompt.memoryIds.joinToString(","),
                    usedSummary = prompt.usedSummary,
                )
                pending = assistant
                container.chatRepository.saveMessage(assistant)
                val reasoningBuffer = StringBuilder()
                var reasoningStartedAt = 0L
                var reasoningMillis = 0L
                var truncationWarning: String? = null
                var lastUiPushAt = 0L
                val pushStreaming: () -> Unit = {
                    val now = System.currentTimeMillis()
                    if (now - lastUiPushAt >= STREAM_UI_INTERVAL_MS) {
                        lastUiPushAt = now
                        val snapshot = assistant.copy(
                            content = partial.toString(),
                            reasoning = reasoningBuffer.toString(),
                            reasoningMillis = if (reasoningStartedAt == 0L) 0L else now - reasoningStartedAt,
                        )
                        _uiState.update { state -> state.copy(messages = state.messages.replaceById(snapshot)) }
                    }
                }
                var usage = TokenUsage()
                val answer = container.modelGateway.streamChat(
                    effective,
                    prompt.messages,
                    onDelta = { delta ->
                        partial.append(delta)
                        pushStreaming()
                    },
                    onReasoning = { delta ->
                        if (reasoningStartedAt == 0L) reasoningStartedAt = System.currentTimeMillis()
                        reasoningBuffer.append(delta)
                        pushStreaming()
                    },
                    onTruncatedNotice = {
                        truncationWarning = TRUNCATION_HINT
                    },
                    onUsage = { reported ->
                        usage = reported
                    },
                )
                if (reasoningStartedAt > 0L) {
                    reasoningMillis = System.currentTimeMillis() - reasoningStartedAt
                }
                container.chatRepository.updateMessage(
                    assistant.copy(
                        content = answer.ifBlank { "模型返回了空内容，请稍后重试。" },
                        status = DeliveryStatus.COMPLETE,
                        reasoning = reasoningBuffer.toString(),
                        reasoningMillis = reasoningMillis,
                        errorText = truncationWarning,
                        promptTokens = usage.promptTokens,
                        completionTokens = usage.completionTokens,
                        cacheHitTokens = usage.cacheHitTokens,
                    ),
                )
                if (truncationWarning != null) showNotice(truncationWarning!!)
                container.chatRepository.touchConversation(conversationId)
                // 编辑后强制重建，但旧摘要/大纲会一直保留到新内容生成成功。
                scheduleMaintenance(
                    conversationId = conversationId,
                    userText = messageText,
                    settings = effective,
                    forceSummary = true,
                )
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) {
                    pending?.let { message ->
                        if (partial.isBlank()) {
                            container.chatRepository.deleteMessage(message)
                        } else {
                            container.chatRepository.updateMessage(
                                message.copy(content = partial.toString(), status = DeliveryStatus.COMPLETE),
                            )
                        }
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                pending?.let { message ->
                    container.chatRepository.updateMessage(
                        message.copy(
                            content = partial.toString(),
                            status = DeliveryStatus.ERROR,
                            errorText = error.message ?: "网络请求失败，请稍后重试",
                        ),
                    )
                }
                showNotice(error.message ?: "网络请求失败，请稍后重试")
            } finally {
                _uiState.update { it.copy(sending = false) }
            }
        }
    }

    fun newConversation() {
        stopGeneration()
        messageWindow.value = ChatRepository.DEFAULT_WINDOW
        val drafts = listOfNotNull(_uiState.value.draftAiAvatar, _uiState.value.draftUserAvatar)
        currentConversationId.value = null
        _uiState.update {
            it.copy(
                currentConversationId = null,
                messages = emptyList(),
                messagesLoading = false,
                draftAiAvatar = null,
                draftUserAvatar = null,
                draftSystemPrompt = null,
            )
        }
        drafts.forEach { path ->
            viewModelScope.launch(Dispatchers.IO) { container.avatarStorage.removeStoredAvatar(path) }
        }
    }

    fun ensureSuggestions() {
        if (suggestionsJob?.isActive == true) return
        // 用户关掉推荐后不必再浪费 Token 生成
        if (!_uiState.value.settings.suggestionsEnabled) return
        viewModelScope.launch {
            val settings = _uiState.value.settings
            val configured = settings.resolveProfile()
                ?.let { it.baseUrl.isNotBlank() && it.modelName.isNotBlank() }
                ?: (settings.baseUrl.isNotBlank() && settings.model.isNotBlank())
            if (!configured) return@launch
            val cache = container.settingsStore.suggestionCache.first()
            val stale = if (cache == null) {
                true
            } else {
                System.currentTimeMillis() - cache.generatedAt >= SUGGESTION_TTL_MS &&
                    container.chatRepository.countMessages() > cache.messageCount
            }
            if (!stale) return@launch
            if (cache == null && container.chatRepository.recentChatDigest().isBlank()) return@launch
            generateSuggestions()
        }
    }

    fun refreshSuggestions() {
        val settings = _uiState.value.settings
        val configured = settings.resolveProfile()
            ?.let { it.baseUrl.isNotBlank() && it.modelName.isNotBlank() }
            ?: (settings.baseUrl.isNotBlank() && settings.model.isNotBlank())
        if (!configured) {
            showNotice("请先在设置中填写 API 地址和模型名称")
            return
        }
        if (suggestionsJob?.isActive == true) return
        generateSuggestions(notifyOnFailure = true)
    }

    private fun generateSuggestions(notifyOnFailure: Boolean = false) {
        suggestionsJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(suggestionsLoading = true) }
            try {
                val digest = container.chatRepository.recentChatDigest()
                val baseSettings = _uiState.value.settings
                val suggestions = container.suggestionEngine.generate(
                    baseSettings.withProfile(baseSettings.resolveProfile()),
                    digest,
                )
                if (suggestions.isNotEmpty()) {
                    container.settingsStore.saveSuggestions(suggestions, container.chatRepository.countMessages())
                } else if (notifyOnFailure) {
                    showNotice("模型没有返回可用的开场问题")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // 自动生成失败时静默保留当前建议；手动刷新则给出提示
                if (notifyOnFailure) showNotice(error.message ?: "开场问题生成失败")
            } finally {
                _uiState.update { it.copy(suggestionsLoading = false) }
            }
        }
    }

    /**
     * 单条消息正文过长时转成自动附件，返回（数据库里保存的内容, 附件路径列表）。
     *
     * 编辑消息时会顺带删除旧的自动附件，避免旧长文本残留。
     */
    private suspend fun packLongMessageText(
        rawText: String,
        existingAttachmentPaths: String,
    ): Pair<String, String> = MessageTextPacker.pack(
        rawText = rawText,
        existingAttachmentPaths = existingAttachmentPaths,
        attachmentStorage = container.attachmentStorage,
        replaceAutoAttachments = true,
    )

    /**
     * 一次回复结束后运行的后台维护：自动标题、摘要与长期记忆提取。
     * 大纲生成走独立的 [outlineJobs]，不会被下一条消息取消。
     *
     * 修改消息后也走这里；[forceSummary] 为 true 时强制重建摘要/大纲，
     * 旧内容会一直保留到新内容生成成功。
     */
    private fun scheduleMaintenance(
        conversationId: String,
        userText: String,
        settings: ApiSettings,
        forceSummary: Boolean = false,
    ) {
        maintenanceJobs.remove(conversationId)?.cancel()
        if (settings.autoOrganizeMemory) {
            scheduleOutlineJob(conversationId, settings, force = forceSummary)
        }
        val job = viewModelScope.launch(Dispatchers.IO) {
            try {
                runCatching { generateTitleIfNeeded(conversationId, settings) }
                if (settings.autoOrganizeMemory) {
                    // 长期记忆的提取只跟「启用长期记忆」有关；
                    // 会话摘要不是 —— 它同时是前缀缓存的锚点，
                    // 跟着记忆开关一起停掉的话，长对话的缓存命中会直接归零。
                    if (settings.memoryEnabled) {
                        runCatching { container.memoryConsolidator.learnFromTurn(userText, conversationId) }
                    }
                    runCatching {
                        container.memoryConsolidator.summarizeIfNeeded(
                            conversationId = conversationId,
                            settings = settings,
                            force = forceSummary,
                            fromScratch = forceSummary,
                        )
                    }
                }
            } finally {
                maintenanceJobs.remove(conversationId, coroutineContext[Job])
            }
        }
        maintenanceJobs[conversationId] = job
    }

    /**
     * 调度一次自动大纲生成。
     *
     * - 同一会话同时只允许一个自动任务；普通刷新时如果已有任务在跑就跳过，不取消它。
     * - [force] 用于编辑后重建：取消旧任务，强制重建长会话大纲（短会话由普通摘要接手）。
     */
    private fun scheduleOutlineJob(
        conversationId: String,
        settings: ApiSettings,
        force: Boolean = false,
    ) {
        val existing = outlineJobs[conversationId]
        if (existing?.isActive == true) {
            if (!force) return
            existing.cancel()
        }
        val job = viewModelScope.launch(Dispatchers.IO) {
            try {
                runCatching {
                    container.memoryConsolidator.generateOutlineIfNeeded(
                        conversationId = conversationId,
                        settings = settings,
                        force = force,
                        onlyIfLong = true,
                    )
                }
            } finally {
                outlineJobs.remove(conversationId, coroutineContext[Job])
            }
        }
        outlineJobs[conversationId] = job
    }

    private suspend fun generateTitleIfNeeded(conversationId: String, settings: ApiSettings) {
        val conversation = container.chatRepository.getConversation(conversationId)?.takeIf { !it.autoTitled } ?: return
        val early = container.chatRepository.firstMessages(conversationId)
        val firstUser = early.firstOrNull { it.role == MessageRole.USER } ?: return
        val firstAssistant = early
            .firstOrNull { it.role == MessageRole.ASSISTANT && it.createdAt >= firstUser.createdAt }
            ?: return
        val raw = container.modelGateway.completeResilient(
            settings = settings,
            messages = listOf(
                PromptMessage(
                    MessageRole.SYSTEM,
                    "你为 AI 聊天会话起简短标题。根据用户的第一条提问概括主题，输出不超过 12 个字的中文标题。" +
                        "只输出标题本身，不要引号、结尾标点、“标题：”前缀、编号或任何解释。",
                ),
                PromptMessage(
                    MessageRole.USER,
                    "用户的第一条提问：${firstUser.content.ifBlank { "（用户发送了图片）" }.take(500)}\n\n" +
                        "助手的首次回复（截取）：${firstAssistant.content.take(300)}\n\n请输出标题。",
                ),
            ),
            maxTokens = 256,
        )
        val title = SuggestionEngine.cleanTitle(raw) ?: return
        val latest = container.chatRepository.getConversation(conversationId) ?: return
        if (latest.autoTitled) return
        container.chatRepository.renameConversation(conversationId, title)
    }

    fun selectConversation(id: String) {
        if (id == currentConversationId.value) return
        stopGeneration()
        messageWindow.value = ChatRepository.DEFAULT_WINDOW
        currentConversationId.value = id
        _uiState.update { it.copy(currentConversationId = id, messages = emptyList(), messagesLoading = true) }
        // 旧版导入的长会话没有触发过大纲维护；打开时补一次（短会话会自动跳过）。
        maybeGenerateOutlineOnOpen(id)
    }

    /**
     * 加载更早的一页消息。
     *
     * 界面只订阅最近 [ChatRepository.DEFAULT_WINDOW] 条；长会话往上翻时按页扩大窗口，
     * 这样既不会一次性读出几千行（CursorWindow 崩溃、内存翻倍），滚动也保持流畅。
     */
    fun loadOlderMessages() {
        val id = currentConversationId.value ?: return
        val state = _uiState.value
        if (state.messages.size >= state.totalMessageCount) return
        if (id != state.currentConversationId) return
        // 防止一直点「加载更早」把几千行塞进同一个窗口（内存与重组开销都会失控）。
        if (state.messages.size >= MAX_LOADED_MESSAGES) return
        messageWindow.update { it + ChatRepository.PAGE_SIZE }
    }

    private fun maybeGenerateOutlineOnOpen(conversationId: String) {
        val settings = _uiState.value.settings
        if (!settings.autoOrganizeMemory) return
        val conversation = _uiState.value.conversations.firstOrNull { it.id == conversationId } ?: return
        if (conversation.summary.isNotBlank() || conversation.outlinePrompt.isNotBlank()) return
        // 大纲必须和这个会话自己的模型一致，不能沿用设置页里当前选中的模型。
        val effective = settings.withProfile(settings.resolveConversationProfile(conversation.modelProfileId))
        scheduleOutlineJob(conversationId, effective, force = false)
    }

    fun renameConversation(id: String, title: String) {
        if (title.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) { container.chatRepository.renameConversation(id, title) }
    }

    fun deleteConversation(conversation: ConversationEntity) {
        stopGeneration()
        viewModelScope.launch(Dispatchers.IO) {
            val images = container.chatRepository.currentMessages(conversation.id)
                .flatMap { it.imagePaths.split('\n') }
                .filter { it.isNotBlank() }
            val attachments = container.chatRepository.currentMessages(conversation.id)
                .flatMap { it.attachmentPaths.split('\n') }
                .filter { it.isNotBlank() }
            container.chatRepository.deleteMessageOverflowForConversation(conversation.id)
            container.chatRepository.deleteConversation(conversation)
            container.outlineTranscriptStore.delete(conversation.id)
            container.avatarStorage.removeStoredAvatar(conversation.aiAvatarPath)
            container.avatarStorage.removeStoredAvatar(conversation.userAvatarPath)
            images.forEach { container.chatImageStorage.remove(it) }
            attachments.forEach { container.attachmentStorage.remove(it) }
            if (currentConversationId.value == conversation.id) newConversation()
        }
    }

    fun saveConversationAvatar(conversationId: String, bitmap: Bitmap, isUser: Boolean) {
        viewModelScope.launch {
            try {
                val old = container.chatRepository.getConversation(conversationId)
                    ?.let { if (isUser) it.userAvatarPath else it.aiAvatarPath }
                val prefix = (if (isUser) "convu_" else "conv_") + conversationId.take(8)
                val path = container.avatarStorage.saveAvatarBitmap(bitmap, prefix)
                container.avatarStorage.removeStoredAvatar(old)
                if (isUser) {
                    container.chatRepository.setConversationUserAvatar(conversationId, path)
                } else {
                    container.chatRepository.setConversationAiAvatar(conversationId, path)
                }
                showNotice(if (isUser) "用户头像已更新（本对话）" else "AI 头像已更新（本对话）")
            } catch (error: Exception) {
                showNotice(error.message ?: "头像保存失败")
            }
        }
    }

    fun clearConversationAvatar(conversationId: String, isUser: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val old = container.chatRepository.getConversation(conversationId)
                ?.let { if (isUser) it.userAvatarPath else it.aiAvatarPath }
            if (isUser) {
                container.chatRepository.setConversationUserAvatar(conversationId, null)
            } else {
                container.chatRepository.setConversationAiAvatar(conversationId, null)
            }
            container.avatarStorage.removeStoredAvatar(old)
            showNotice("已恢复全局头像")
        }
    }

    /**
     * 用户在对话设置里手改「历史提示词」（自动注入的摘要/大纲）。
     *
     * 内容没变就不写库：否则只是打开弹窗点一下保存，就会把自动生成的内容误标成
     * 「用户改过」，注入措辞会从带过期提示的版本变成原样文本。
     */
    fun updateConversationOutlinePrompt(conversationId: String, prompt: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val conversation = container.chatRepository.getConversation(conversationId) ?: return@launch
            if (conversation.outlinePrompt == prompt.trim()) return@launch
            container.chatRepository.setCustomOutlinePrompt(conversationId, prompt)
            showNotice(
                if (prompt.isBlank()) {
                    "已恢复自动生成历史提示词"
                } else {
                    "历史提示词已保存，下次自动重新生成大纲时会被覆盖"
                },
            )
        }
    }

    /**
     * 导入后立刻打开对话，历史整理丢到后台跑并显示进度。
     *
     * 以前是「整理完才打开」：长会话要按 24,000 字符分块、3 路并发逐块调模型再合并，
     * 导入界面会一直停在进度条上，看起来像卡死。
     * 现在先打开对话；整理期间发消息会等它跑完，保证第一轮不会只看得见最后 12 条原文。
     */
    private fun organizeImportedConversation(conversationId: String, settings: ApiSettings) {
        if (organizingJobs[conversationId]?.isActive == true) return
        val job = viewModelScope.launch(Dispatchers.IO) {
            try {
                _uiState.update { it.copy(organizing = OrganizingUiState(conversationId, "正在整理历史…")) }
                val onProgress: (SummaryGenerationProgress) -> Unit = { progress ->
                    _uiState.update { state ->
                        val current = state.organizing
                        if (current == null || current.conversationId != conversationId) {
                            state
                        } else {
                            state.copy(
                                organizing = current.copy(
                                    stage = progress.stage,
                                    completed = progress.completed,
                                    total = progress.total,
                                ),
                            )
                        }
                    }
                }
                // 超时按失败处理（继续走下一步），用户主动跳过则原样抛出去终止整个任务。
                try {
                    container.memoryConsolidator.summarizeIfNeeded(
                        conversationId = conversationId,
                        settings = settings,
                        onProgress = onProgress,
                    )
                } catch (timeout: TimeoutCancellationException) {
                    // 摘要超时：继续做大纲
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    // 摘要失败不影响大纲
                }
                val organized = try {
                    container.memoryConsolidator.generateOutlineIfNeeded(
                        conversationId = conversationId,
                        settings = settings,
                        onProgress = onProgress,
                    )
                } catch (timeout: TimeoutCancellationException) {
                    // 大纲超时：已经生成的部分由 consolidate 内部落库
                    false
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    false
                }
                if (organized) showNotice("历史整理完成")            } finally {
                _uiState.update { state ->
                    if (state.organizing?.conversationId == conversationId) {
                        state.copy(organizing = null)
                    } else {
                        state
                    }
                }
                organizingJobs.remove(conversationId, coroutineContext[Job])
                outlineJobs.remove(conversationId, coroutineContext[Job])
            }
        }
        organizingJobs[conversationId] = job
        // 占位：selectConversation 打开会话时想补一次大纲，发现已有任务在跑就不会重复起。
        outlineJobs[conversationId] = job
    }

    /** 跳过导入后的后台历史整理。 */
    fun cancelOrganizing() {
        val id = _uiState.value.organizing?.conversationId ?: return
        organizingJobs.remove(id)?.cancel()
        _uiState.update { it.copy(organizing = null) }
        showNotice("已跳过历史整理，模型只能看到最近的消息")
    }

    fun updateConversationPrompt(conversationId: String, prompt: String) {
        viewModelScope.launch(Dispatchers.IO) {
            container.chatRepository.setConversationPrompt(conversationId, prompt)
            showNotice(if (prompt.isBlank()) "已恢复全局提示词" else "提示词已保存")
        }
    }

    /** 新对话尚未创建时，先把头像与提示词存成草稿，发出第一条消息时再写入会话。 */
    fun setDraftAvatar(bitmap: Bitmap, isUser: Boolean) {
        viewModelScope.launch {
            try {
                val old = if (isUser) _uiState.value.draftUserAvatar else _uiState.value.draftAiAvatar
                val path = container.avatarStorage.saveAvatarBitmap(bitmap, if (isUser) "draft_user" else "draft_ai")
                container.avatarStorage.removeStoredAvatar(old)
                _uiState.update { state ->
                    if (isUser) state.copy(draftUserAvatar = path) else state.copy(draftAiAvatar = path)
                }
            } catch (error: Exception) {
                showNotice(error.message ?: "头像保存失败")
            }
        }
    }

    fun clearDraftAvatar(isUser: Boolean) {
        val old = if (isUser) _uiState.value.draftUserAvatar else _uiState.value.draftAiAvatar
        _uiState.update { state ->
            if (isUser) state.copy(draftUserAvatar = null) else state.copy(draftAiAvatar = null)
        }
        if (old != null) {
            viewModelScope.launch(Dispatchers.IO) { container.avatarStorage.removeStoredAvatar(old) }
        }
    }

    fun updateDraftPrompt(prompt: String) {
        _uiState.update { it.copy(draftSystemPrompt = prompt.trim().takeIf { text -> text.isNotBlank() }) }
    }

    fun selectDraftModel(profileId: String?) {
        _uiState.update { it.copy(draftModelProfileId = profileId) }
        viewModelScope.launch(Dispatchers.IO) { container.settingsStore.setActiveProfile(profileId) }
    }

    /**
     * 改「下一个新对话」的思考强度。
     *
     * 草稿阶段选的强度在会话创建的那一刻写进会话，之后就跟着这条对话走。
     */
    fun selectDraftReasoningEffort(effort: ReasoningEffort?) {
        _uiState.update { it.copy(draftReasoningEffort = effort) }
    }

    /**
     * 改当前这条对话的思考强度。
     *
     * 对话开始之后也能改：模型在开始后是锁定的，但强度不是 ——
     * 「想让这条多想一会儿」不用换模型、也不用重建对话，改完下一轮就生效。
     * null 表示沿用模型配置里的默认档位。
     */
    fun setConversationReasoningEffort(conversationId: String, effort: ReasoningEffort?) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { container.chatRepository.setConversationReasoningEffort(conversationId, effort?.name) }
                .onFailure { showNotice(it.message ?: "思考强度保存失败") }
        }
    }

    fun setGroupMode(enabled: Boolean) {
        viewModelScope.launch { container.settingsStore.setGroupMode(enabled) }
    }

    /** 首页推荐问题开关。关闭后不再生成，也不显示「换一批」。 */
    fun setSuggestionsEnabled(enabled: Boolean) {
        viewModelScope.launch { container.settingsStore.setSuggestionsEnabled(enabled) }
    }

    /** 检查 GitHub 上是否有新版本。 */
    fun checkForUpdate() {
        if (_uiState.value.checkingUpdate) return
        viewModelScope.launch {
            _uiState.update { it.copy(checkingUpdate = true) }
            try {
                val result = container.updateChecker.check()
                _uiState.update { it.copy(updateInfo = result) }
                showNotice(
                    if (result.hasUpdate) "发现新版本 v${result.latestVersion}"
                    else "已是最新版本（v${result.latestVersion}）",
                )
            } catch (error: Exception) {
                showNotice(error.message ?: "检查更新失败")
            } finally {
                _uiState.update { it.copy(checkingUpdate = false) }
            }
        }
    }

    /** 下载更新包，完成后进入「可安装」状态。 */
    fun downloadUpdate() {
        val info = _uiState.value.updateInfo ?: return
        if (_uiState.value.downloadProgress != null) return
        if (!info.hasApkAsset || info.downloadUrl.isBlank()) {
            showNotice("该版本没有附带 APK 安装包，请在网页里查看")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(downloadProgress = 0f, downloadedApkPath = null) }
            try {
                val file = container.apkDownloader.download(
                    url = info.downloadUrl,
                    fileName = "LanYan-${info.latestVersion}.apk",
                ) { downloaded, total ->
                    val ratio = if (total > 0) {
                        (downloaded.toFloat() / total).coerceIn(0f, 1f)
                    } else {
                        // 服务端未给长度时用已下载量做弱进度（最多停在 0.95，避免看起来卡住）
                        (downloaded / 20_000_000f).coerceIn(0f, 0.95f)
                    }
                    _uiState.update { it.copy(downloadProgress = ratio) }
                }
                _uiState.update {
                    it.copy(downloadProgress = null, downloadedApkPath = file.absolutePath)
                }
                showNotice("下载完成，点击「立即安装」")
            } catch (error: Exception) {
                _uiState.update { it.copy(downloadProgress = null) }
                showNotice(error.message ?: "下载失败")
            }
        }
    }

    /** 拉起系统安装器。没有「安装未知应用」权限时先引导授权。 */
    fun installUpdate() {
        val path = _uiState.value.downloadedApkPath ?: return
        if (!container.apkInstaller.canInstall()) {
            showNotice("请允许澜言安装应用，然后回来点「立即安装」")
            container.apkInstaller.openInstallPermissionSettings()
            return
        }
        container.apkInstaller.install(java.io.File(path))
            .onSuccess { showNotice("请按系统提示完成安装") }
            .onFailure { showNotice(it.message ?: "无法启动安装") }
    }

    /** 关闭更新提示并清理已下载的包。 */
    fun dismissUpdate() {
        _uiState.update { it.copy(updateInfo = null, downloadedApkPath = null, downloadProgress = null) }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { container.apkDownloader.cleanup() }
    }

    /** 用已有对话的智能体创建一个群组会话。 */
    fun createGroup(memberIds: List<String>) {
        if (memberIds.size < 2) {
            showNotice("至少选择两个对话作为成员")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val members = memberIds.distinct()
                .mapNotNull { container.chatRepository.getConversation(it) }
                .filter { !it.isGroup }
            if (members.size < 2) {
                showNotice("成员不足，无法创建群组")
                return@launch
            }
            val state = _uiState.value
            val group = container.chatRepository.createGroupConversation(
                members = members,
                modelProfileId = state.draftModelProfileId
                    ?: state.settings.activeProfileId
                    ?: state.settings.resolveProfile()?.id,
            )
            currentConversationId.value = group.id
            _uiState.update {
                it.copy(
                    currentConversationId = group.id,
                    messages = emptyList(),
                    messagesLoading = true,
                    draftModelProfileId = null,
                    draftAiAvatar = null,
                    draftUserAvatar = null,
                    draftSystemPrompt = null,
                )
            }
        }
    }

    private suspend fun runGroupReplies(group: ConversationEntity, settings: ApiSettings) {
        val members = group.memberIds.split(',')
            .filter { it.isNotBlank() }
            .mapNotNull { container.chatRepository.getConversation(it) }
        if (members.isEmpty()) {
            showNotice("群组成员已被删除")
            return
        }
        for (member in members) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val profile = settings.resolveConversationProfile(member.modelProfileId ?: group.modelProfileId)
            val effective = settings.withProfile(profile, parseReasoningEffort(group.reasoningEffort))
            val history = container.chatRepository.currentMessages(group.id)
            val prompt = buildGroupPrompt(group, member, history, effective)
            val assistant = MessageEntity(
                conversationId = group.id,
                role = MessageRole.ASSISTANT,
                content = "",
                status = DeliveryStatus.STREAMING,
                senderConversationId = member.id,
                senderName = member.title,
            )
            container.chatRepository.saveMessage(assistant)
            val partial = StringBuilder()
            val memberReasoning = StringBuilder()
            var memberReasoningStart = 0L
            var lastUiPushAt = 0L
            val pushStreaming: () -> Unit = {
                val now = System.currentTimeMillis()
                if (now - lastUiPushAt >= STREAM_UI_INTERVAL_MS) {
                    lastUiPushAt = now
                    val snapshot = assistant.copy(
                        content = partial.toString(),
                        reasoning = memberReasoning.toString(),
                        reasoningMillis = if (memberReasoningStart == 0L) 0L else now - memberReasoningStart,
                    )
                    _uiState.update { state -> state.copy(messages = state.messages.replaceById(snapshot)) }
                }
            }
            try {
                val answer = container.modelGateway.streamChat(
                    effective,
                    prompt,
                    onDelta = { delta ->
                        partial.append(delta)
                        pushStreaming()
                    },
                    onReasoning = { delta ->
                        if (memberReasoningStart == 0L) memberReasoningStart = System.currentTimeMillis()
                        memberReasoning.append(delta)
                        pushStreaming()
                    },
                )
                container.chatRepository.updateMessage(
                    assistant.copy(
                        content = answer.ifBlank { "（${member.title} 没有返回内容）" },
                        status = DeliveryStatus.COMPLETE,
                        reasoning = memberReasoning.toString(),
                        reasoningMillis = if (memberReasoningStart > 0L) {
                            System.currentTimeMillis() - memberReasoningStart
                        } else {
                            0L
                        },
                    ),
                )
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) {
                    if (partial.isBlank()) {
                        container.chatRepository.deleteMessage(assistant)
                    } else {
                        container.chatRepository.updateMessage(
                            assistant.copy(content = partial.toString(), status = DeliveryStatus.COMPLETE),
                        )
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                container.chatRepository.updateMessage(
                    assistant.copy(
                        content = partial.toString(),
                        status = DeliveryStatus.ERROR,
                        errorText = error.message ?: "请求失败，请稍后重试",
                    ),
                )
            }
        }
        container.chatRepository.touchConversation(group.id)
    }

    private suspend fun buildGroupPrompt(
        group: ConversationEntity,
        member: ConversationEntity,
        history: List<MessageEntity>,
        settings: ApiSettings,
    ): List<PromptMessage> {
        val names = group.memberIds.split(',')
            .filter { it.isNotBlank() }
            .mapNotNull { container.chatRepository.getConversation(it)?.title }
        val basePrompt = member.systemPrompt?.takeIf { it.isNotBlank() } ?: settings.systemPrompt
        val system = buildString {
            append(basePrompt.ifBlank { "你是一位乐于助人的 AI 助手。" })
            append("\n\n你正在参与多人对话「").append(group.title).append("」，成员包括：")
            append(names.joinToString("、").ifBlank { member.title })
            append("。请始终以「").append(member.title).append("」的身份发言，保持自己的风格，")
            append("不要替其他成员说话，也不要复述群聊规则。回答尽量简洁。")
        }
        val recent = history
            .filter {
                it.status == DeliveryStatus.COMPLETE &&
                    (it.content.isNotBlank() || it.imagePaths.isNotBlank() || it.attachmentPaths.isNotBlank())
            }
            .takeLast(settings.contextMessages)
        // 群组之前完全丢弃图片与附件：images 没传、附件消息又被 filter 剔掉。
        val reader = AttachmentReader()
        val expandedAttachments = arrayOfNulls<String>(recent.size)
        var attachmentBudget = GROUP_ATTACHMENT_BUDGET
        for (index in recent.indices.reversed()) {
            val message = recent[index]
            if (message.attachmentPaths.isBlank() || attachmentBudget <= 0) continue
            val text = reader.expand(message.attachmentPaths, attachmentBudget)
            if (text.isNotBlank()) {
                expandedAttachments[index] = text
                attachmentBudget -= text.length
            }
        }
        val turns = recent.mapIndexed { index, message ->
            val attachmentText = expandedAttachments[index].orEmpty()
            if (message.role == MessageRole.USER) {
                val base = message.content.ifBlank {
                    when {
                        message.imagePaths.isNotBlank() -> "（用户发送了图片）"
                        message.attachmentPaths.isNotBlank() -> "（用户发送了附件）"
                        else -> ""
                    }
                }
                PromptMessage(
                    MessageRole.USER,
                    content = if (attachmentText.isBlank()) base else base + "\n\n" + attachmentText,
                    images = message.imagePaths.split('\n').filter { it.isNotBlank() },
                    attachmentNames = message.attachmentPaths.split('\n')
                        .filter { it.isNotBlank() }
                        .map { java.io.File(it).name },
                )
            } else {
                val speaker = message.senderName?.takeIf { it.isNotBlank() } ?: "成员"
                PromptMessage(MessageRole.ASSISTANT, "【$speaker】${message.content}")
            }
        }
        return listOf(PromptMessage(MessageRole.SYSTEM, system)) + turns
    }

    fun saveSettings(settings: ApiSettings) {
        viewModelScope.launch {
            runCatching { container.settingsStore.saveSettings(settings) }
                .onSuccess { showNotice("设置已安全保存") }
                .onFailure { showNotice(it.message ?: "设置保存失败") }
        }
    }

    fun testConnection(settings: ApiSettings) {
        if (_uiState.value.testingConnection) return
        viewModelScope.launch {
            _uiState.update { it.copy(testingConnection = true) }
            try {
                container.modelGateway.completeResilient(
                    settings = settings.withProfile(settings.resolveProfile()),
                    messages = listOf(PromptMessage(MessageRole.USER, "请仅回复：连接成功")),
                    // 给思考型模型留出余量；普通模型仍会在短答案后立即停止。
                    maxTokens = 512,
                )
                showNotice("连接成功，模型响应正常")
            } catch (error: Exception) {
                showNotice(error.message ?: "连接失败")
            } finally {
                _uiState.update { it.copy(testingConnection = false) }
            }
        }
    }

    fun saveCroppedAvatar(bitmap: Bitmap, isUser: Boolean) {
        viewModelScope.launch {
            try {
                val oldPath = if (isUser) _uiState.value.avatars.userAvatar else _uiState.value.avatars.aiAvatar
                val path = container.avatarStorage.saveAvatarBitmap(bitmap, isUser)
                container.settingsStore.saveAvatar(isUser, path)
                container.avatarStorage.removeStoredAvatar(oldPath)
                showNotice(if (isUser) "我的头像已更新" else "AI 头像已更新")
            } catch (error: Exception) {
                showNotice(error.message ?: "头像保存失败")
            }
        }
    }

    fun removeAvatar(isUser: Boolean) {
        viewModelScope.launch {
            val oldPath = if (isUser) _uiState.value.avatars.userAvatar else _uiState.value.avatars.aiAvatar
            container.settingsStore.saveAvatar(isUser, null)
            container.avatarStorage.removeStoredAvatar(oldPath)
        }
    }

    fun importBackground(uri: Uri) {
        viewModelScope.launch {
            try {
                val old = _uiState.value.avatars.chatBackground
                val path = container.backgroundStorage.import(uri)
                container.settingsStore.saveChatBackground(path)
                container.backgroundStorage.remove(old)
                showNotice("聊天背景已更新")
            } catch (error: Exception) {
                showNotice(error.message ?: "背景设置失败")
            }
        }
    }

    fun removeBackground() {
        viewModelScope.launch {
            val old = _uiState.value.avatars.chatBackground
            container.settingsStore.saveChatBackground(null)
            container.backgroundStorage.remove(old)
            showNotice("已恢复默认背景")
        }
    }

    fun addMemory(content: String, category: MemoryCategory) {
        if (content.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            container.memoryRepository.save(
                MemoryEntity(
                    category = category,
                    content = content.trim(),
                    sourceConversationId = currentConversationId.value,
                ),
            )
        }
    }

    fun updateMemory(memory: MemoryEntity, content: String, category: MemoryCategory) {
        if (content.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            container.memoryRepository.save(
                memory.copy(content = content.trim(), category = category, updatedAt = System.currentTimeMillis()),
            )
        }
    }

    fun toggleMemory(memory: MemoryEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            container.memoryRepository.save(memory.copy(enabled = !memory.enabled))
        }
    }

    fun deleteMemory(memory: MemoryEntity) {
        viewModelScope.launch(Dispatchers.IO) { container.memoryRepository.delete(memory) }
    }

    fun clearMemories() {
        viewModelScope.launch(Dispatchers.IO) {
            container.memoryRepository.clear()
            showNotice("长期记忆已全部清除")
        }
    }

    fun setMemoryEnabled(enabled: Boolean) {
        viewModelScope.launch { container.settingsStore.setMemoryEnabled(enabled) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { container.settingsStore.setThemeMode(mode) }
    }

    fun setThemeStyle(style: ThemeStyle) {
        viewModelScope.launch { container.settingsStore.setThemeStyle(style) }
    }

    fun setCustomThemeJson(json: String) {
        viewModelScope.launch { container.settingsStore.setCustomThemeJson(json) }
    }

    /** 切换配色来源：自动 / 系统取色 / 应用内取色 / 固定配色。 */
    fun setColorSource(source: ColorSourceOption) {
        viewModelScope.launch { container.settingsStore.setColorSource(source) }
    }

    /**
     * 重新读一次取色信息。
     *
     * 聊天背景图、系统壁纸、系统强调色都要解码/读 IO，放后台线程；
     * 结果写进状态，主题层直接取，不用自己再去碰图片。
     */
    fun refreshAccents() {
        accentJob?.cancel()
        accentJob = viewModelScope.launch {
            val context = container.appContext
            val path = _uiState.value.avatars.chatBackground
            val chatAccent = if (path != null) {
                withContext(Dispatchers.IO) { accentFromFile(path) }
            } else {
                null
            }
            val wallpaper = withContext(Dispatchers.IO) { readWallpaperAccent(context) }
            val system = withContext(Dispatchers.IO) { systemAccentColor(context) }
            _uiState.update {
                it.copy(
                    chatBackgroundAccent = chatAccent,
                    wallpaperAccent = wallpaper,
                    systemAccent = system,
                )
            }
        }
    }

    fun clearSummary(conversationId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            container.chatRepository.clearSummary(conversationId)
            container.outlineTranscriptStore.delete(conversationId)
            showNotice("会话摘要已清除")
        }
    }

    /** 手动重新生成会话大纲（忽略轮数阈值）。 */
    fun regenerateOutline(conversationId: String) {
        startSummaryGeneration("重新生成大纲", conversationId) { settings, onProgress ->
            container.memoryConsolidator.generateOutlineIfNeeded(
                conversationId = conversationId,
                settings = settings,
                force = true,
                onProgress = onProgress,
            )
        }
    }

    /** 手动重新生成会话摘要（长会话重建大纲，短会话从头重写摘要）。 */
    fun regenerateSummary(conversationId: String) {
        startSummaryGeneration("重新生成摘要", conversationId) { settings, onProgress ->
            container.memoryConsolidator.regenerateSummary(conversationId, settings, onProgress)
        }
    }

    /** 启动一次手动重新生成，并把进度写进全屏进度界面。 */
    private fun startSummaryGeneration(
        title: String,
        conversationId: String,
        generate: suspend (ApiSettings, (SummaryGenerationProgress) -> Unit) -> Boolean,
    ) {
        if (_uiState.value.summaryGeneration?.running == true) return
        // 手动重新生成优先，取消这个会话正在跑的自动大纲任务，避免两份同时写。
        outlineJobs.remove(conversationId)?.cancel()
        _uiState.update {
            it.copy(summaryGeneration = SummaryGenerationUiState(title = title, stage = "正在准备…"))
        }
        summaryGenerationJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val settings = _uiState.value.settings
                val conversation = container.chatRepository.getConversation(conversationId)
                if (conversation == null) {
                    finishSummaryGeneration(stage = "对话不存在或已被删除", error = "对话不存在或已被删除")
                    return@launch
                }
                val effective = settings.withProfile(settings.resolveConversationProfile(conversation.modelProfileId))
                val generated = generate(effective) { progress ->
                    _uiState.update { state ->
                        val current = state.summaryGeneration ?: return@update state
                        state.copy(
                            summaryGeneration = current.copy(
                                stage = progress.stage,
                                completed = progress.completed,
                                total = progress.total,
                                warning = progress.warning ?: current.warning,
                            ),
                        )
                    }
                }
                if (generated) {
                    finishSummaryGeneration(stage = "已完成")
                } else {
                    finishSummaryGeneration(stage = "消息太少，暂时无法生成摘要")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val fallback = if (title.contains("大纲")) "生成大纲失败" else "生成摘要失败"
                val message = describeGenerationError(error, fallback)
                finishSummaryGeneration(stage = message, error = message)
            } finally {
                summaryGenerationJob = null
            }
        }
    }

    /** 结束进度界面：把 running 置为 false，保留结果供用户查看后关闭。 */
    private fun finishSummaryGeneration(stage: String, error: String? = null) {
        _uiState.update { state ->
            val current = state.summaryGeneration ?: return@update state
            state.copy(
                summaryGeneration = current.copy(
                    stage = stage,
                    running = false,
                    error = error,
                    completed = if (current.total > 0) current.total else current.completed,
                ),
            )
        }
    }

    /** 进度界面上的「取消」：中断当前模型请求并关闭界面。 */
    fun cancelSummaryGeneration() {
        summaryGenerationJob?.cancel()
        summaryGenerationJob = null
        _uiState.update { it.copy(summaryGeneration = null) }
        showNotice("已取消重新生成")
    }

    /** 进度界面完成/失败后的「关闭」。 */
    fun dismissSummaryGeneration() {
        if (_uiState.value.summaryGeneration?.running == true) return
        _uiState.update { it.copy(summaryGeneration = null) }
    }

    /** 把网络层的英文异常翻译成用户能看懂的提示。 */
    private fun describeGenerationError(error: Exception, fallback: String): String {
        val message = error.message.orEmpty()
        val networkError = listOf(
            "Software caused connection abort",
            "Connection reset",
            "Failed to connect",
            "Unable to resolve host",
            "timed out",
            "timeout",
            "Broken pipe",
            "Network is unreachable",
        ).any { message.contains(it, ignoreCase = true) }
        if (networkError) {
            return "网络连接中断，已自动重试仍失败，请检查网络或代理后再试"
        }
        return message.ifBlank { fallback }
    }

    fun dismissNotice() = _uiState.update { it.copy(notice = null) }

    /** 导出单个对话为 zip，落在系统下载目录。 */
    fun exportConversation(conversationId: String) {
        if (_uiState.value.archiving) return
        viewModelScope.launch {
            _uiState.update { it.copy(archiving = true) }
            try {
                val location = container.chatExportService.exportConversation(conversationId)
                showNotice("已导出到 $location")
            } catch (error: Exception) {
                showNotice(error.message ?: "导出失败")
            } finally {
                _uiState.update { it.copy(archiving = false) }
            }
        }
    }

    /** 导入聊天记录归档，作为新对话插入，不会覆盖已有数据。 */
    fun importChatArchive(uri: Uri) {
        if (_uiState.value.archiving) return
        viewModelScope.launch {
            _uiState.update { it.copy(archiving = true) }
            try {
                val result = container.chatImportService.importArchive(uri)
                val auto = _uiState.value.settings.autoOrganizeMemory
                val missing = if (result.missingFiles > 0) "；有 ${result.missingFiles} 个附件未能复制" else ""
                showNotice(
                    "已导入「${result.title}」，共 ${result.messageCount} 条消息$missing" +
                        if (auto) "，正在后台整理…" else "",
                )
                selectConversation(result.conversationId)
                // 导入的会话不会经历「发消息后的维护」；这里主动走一次同样的后台整理。
                // 用导入会话自己绑定的模型（归档里没有记录时才回退到当前活动模型）。
                val currentSettings = _uiState.value.settings
                var importedConversation = container.chatRepository.getConversation(result.conversationId)
                // 归档里没带模型绑定（或用户选择清除绑定）时，用当前模型补上，
                // 别让它落到 slot 1 那条固定默认上。
                if (importedConversation?.modelProfileId == null) {
                    val profileId = currentSettings.resolveProfile()?.id
                    if (profileId != null) {
                        container.chatRepository.setConversationModel(result.conversationId, profileId)
                        importedConversation = importedConversation?.copy(modelProfileId = profileId)
                    }
                }
                scheduleMaintenance(
                    result.conversationId,
                    "",
                    currentSettings.withProfile(currentSettings.resolveConversationProfile(importedConversation?.modelProfileId)),
                    forceSummary = false,
                )
            } catch (error: Exception) {
                showNotice(error.message ?: "导入失败")
            } finally {
                _uiState.update { it.copy(archiving = false) }
            }
        }
    }

    /** 从 DeepSeek 分享链接导入对话。 */
    fun importDeepseekShare(link: String) {
        if (_uiState.value.archiving) return
        viewModelScope.launch {
            _uiState.update { it.copy(archiving = true, importStage = "正在拉取分享内容…") }
            try {
                val result = container.deepseekShareClient.import(link)
                val auto = _uiState.value.settings.autoOrganizeMemory
                // 后台整理跟着这个会话绑定的模型走，而不是设置页当前选中的模型。
                val currentSettings = _uiState.value.settings
                var importedConversation = container.chatRepository.getConversation(result.conversationId)
                // 归档里没带模型绑定（或用户选择清除绑定）时，用当前模型补上，
                // 别让它落到 slot 1 那条固定默认上。
                if (importedConversation?.modelProfileId == null) {
                    val profileId = currentSettings.resolveProfile()?.id
                    if (profileId != null) {
                        container.chatRepository.setConversationModel(result.conversationId, profileId)
                        importedConversation = importedConversation?.copy(modelProfileId = profileId)
                    }
                }
                val effective = currentSettings.withProfile(
                    currentSettings.resolveConversationProfile(importedConversation?.modelProfileId),
                )
                // 先打开对话，历史整理丢到后台跑（带进度、可跳过）。
                // 以前是「整理完才打开」：长会话要按 24,000 字符分块、3 路并发逐块调模型再合并，
                // 导入界面会一直停在进度条上，看起来像卡死。
                // 整理期间发消息会等它跑完，保证第一轮不会只看得见最后 12 条原文。
                if (auto) organizeImportedConversation(result.conversationId, effective)
                showNotice(
                    "已从 DeepSeek 导入「${result.title}」，共 ${result.messageCount} 条消息" +
                        if (auto) "，正在后台整理历史" else "",
                )
                selectConversation(result.conversationId)
            } catch (error: Exception) {
                showNotice(error.message ?: "解析分享链接失败")
            } finally {
                _uiState.update { it.copy(archiving = false, importStage = null) }
            }
        }
    }
    fun onIntroFinished() = _uiState.update { it.copy(showIntro = false) }

    private fun showNotice(message: String) = _uiState.update { it.copy(notice = message) }

    private companion object {
        const val SUGGESTION_TTL_MS = 24 * 60 * 60 * 1000L
        const val MAX_IMAGES_PER_MESSAGE = 3
        const val MAX_ATTACHMENTS_PER_MESSAGE = 3

        /**
         * 流式输出推到界面的最小间隔。
         *
         * 之前每个 token 都整份复制消息列表并触发重组，长回复会堆出上百帧，
         * 表现为「先卡住、然后思考和回复一起蹦出来」。合并成约 15 帧/秒后
         * 界面跟手，生成速度不受影响（模型侧仍在流式接收）。
         */
        const val STREAM_UI_INTERVAL_MS = 64L

        /** 界面最多一次性保留的消息条数；更早的内容仍可通过导出查看。 */
        const val MAX_LOADED_MESSAGES = 600

        /** 启动后延迟多久才做存量修复：让首帧先出来，老设备别在启动瞬间抢 IO。 */
        const val STARTUP_REPAIR_DELAY_MS = 1200L

        /**
         * 导入后发消息时，最多等历史整理多久。
         *
         * 等是为了让第一轮就带上整理好的历史（否则只剩最近 12 条原文）；
         * 但整理本身可能很慢（长对话要分块调模型再合并），不能把用户卡在「发送中」。
         */
        const val ORGANIZE_WAIT_MS = 45_000L

        /** 群组发言时所有附件正文的总预算（字符）。 */
        const val GROUP_ATTACHMENT_BUDGET = 40_000

        /** 输出被 max_tokens 截断时给用户的提示。 */
        const val TRUNCATION_HINT =
            "输出已达「最大输出 Token」上限被截断，可在 设置 → 生成参数 调大后重新生成"
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = MainViewModel(container) as T
    }
}

/** 只替换一条消息：流式输出时避免每个 token 都整份复制列表。 */
private fun List<MessageEntity>.replaceById(target: MessageEntity): List<MessageEntity> {
    val index = indexOfFirst { it.id == target.id }
    if (index < 0) return this
    val copy = toMutableList()
    copy[index] = target
    return copy
}
