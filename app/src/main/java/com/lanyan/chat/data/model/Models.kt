package com.lanyan.chat.data.model

data class ApiSettings(
    val baseUrl: String = "https://api.deepseek.com/v1",
    val apiKey: String = "",
    val model: String = "deepseek-chat",
    val systemPrompt: String = "你是澜言，一位真诚、严谨、乐于助人的 AI 助手。请使用清晰简洁的语言回答。",
    val temperature: Double = 0.7,
    /**
     * 单次回复的最大输出 token 数。
     *
     * 2048 对长文回答明显不够（英文约 1500 词），会表现为「输出到一半被截断」。
     * 8192 覆盖绝大多数场景，个别模型上限更低时由服务端自行截断并返回
     * finish_reason=length，届时应用会提示用户。
     */
    val maxTokens: Int = 8192,
    val contextMessages: Int = 12,
    val memoryEnabled: Boolean = true,
    val autoOrganizeMemory: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** 主题风格：澜言默认 / DeepSeek 风格 / 用户自定义。 */
    val themeStyle: ThemeStyle = ThemeStyle.LANYAN,
    /** 自定义主题的 JSON（格式见设置页与使用手册）。 */
    val customThemeJson: String = "",
    /**
     * 配色来源。
     *
     * [ColorSourceOption.AUTO] 会优先用聊天背景图取色；没有背景图时，
     * 如果系统取色确实在跟壁纸走就用系统的，否则由应用自己读壁纸。
     * 自定义主题里写死的配色始终优先，这项不生效。
     */
    val colorSource: ColorSourceOption = ColorSourceOption.AUTO,
    val profiles: List<ModelProfile> = emptyList(),
    val activeProfileId: String? = null,
    /**
     * 会话级思考强度覆盖。
     *
     * 思考强度本来挂在 [ModelProfile] 上（每个模型槽一份），但顶栏改的是
     * 「这条对话多想一点」，不该把同模型的其他对话一起改掉。
     * null 表示沿用模型配置的默认；这个值只随请求传递，不落设置。
     */
    val reasoningEffortOverride: ReasoningEffort? = null,
    val groupModeEnabled: Boolean = false,
    /** 首页是否显示 AI 推荐的提问与「换一批」按钮。 */
    val suggestionsEnabled: Boolean = true,
) {
    /** 按 id 取模型配置；都未命中时回退到默认/第一个。 */
    fun resolveProfile(id: String? = null): ModelProfile? {
        val byId = id?.let { wanted -> profiles.firstOrNull { it.id == wanted } }
        return byId
            ?: profiles.firstOrNull { it.id == activeProfileId }
            ?: profiles.firstOrNull()
    }

    /**
     * 解析「会话绑定的模型」。
     *
     * 和 [resolveProfile] 的关键区别：这里绝不回退到 activeProfileId（当前选中的模型）。
     * activeProfileId 会被首页的模型切换改写，回退过去等于让已经聊过的会话
     * 跟着用户换模型而变。会话绑定失效（模型被删）时退回 slot 1 这条稳定默认。
     */
    fun resolveConversationProfile(modelProfileId: String?): ModelProfile? {
        val byId = modelProfileId?.let { wanted -> profiles.firstOrNull { it.id == wanted } }
        return byId
            ?: profiles.firstOrNull { it.slot == 1 }
            ?: profiles.firstOrNull()
    }

    /**
     * 生成真正用于请求的设置副本。
     *
     * [reasoningEffort] 是会话级的思考强度覆盖：请求时用它盖住 profile 上的值，
     * 这样顶栏改强度只影响当前这条对话。
     */
    fun withProfile(profile: ModelProfile?, reasoningEffort: ReasoningEffort? = null): ApiSettings {
        if (profile == null) return copy(reasoningEffortOverride = reasoningEffort)
        return copy(
            baseUrl = profile.baseUrl.ifBlank { baseUrl },
            apiKey = profile.apiKey,
            model = profile.modelName.ifBlank { model },
            // reasoningPlan() 通过 resolveProfile() 取思考强度/风格；如果不把
            // activeProfileId 指向本次使用的 profile，它会永远拿「当前激活」的那个，
            // 会话绑定别的模型或群组逐成员切换时，会把 A 家的思考参数发给 B 家。
            activeProfileId = profile.id,
            reasoningEffortOverride = reasoningEffort,
        )
    }

    /**
     * 当前生效模型应当发送的思考强度参数。
     *
     * 强度与风格都挂在 [ModelProfile] 上，但请求时只有 baseUrl/apiKey/model
     * 会被 withProfile 覆盖，因此这里要按 modelProfileId 反查一次。
     */
    fun reasoningPlan(): ReasoningParams.Plan {
        val profile = resolveProfile()
        val modelName = profile?.modelName?.ifBlank { model } ?: model
        // 会话级覆盖优先于模型配置的默认值。
        val effort = reasoningEffortOverride ?: profile?.reasoningEffort ?: ReasoningEffort.DEFAULT
        val style = profile?.reasoningStyle ?: ReasoningStyle.AUTO
        return ReasoningParams.plan(modelName, effort, style)
    }
}

data class ModelProfile(
    val id: String,
    val slot: Int,
    val baseUrl: String = "",
    val apiKey: String = "",
    val modelName: String = "",
    /** 思考强度（仅对支持推理的模型生效）。 */
    val reasoningEffort: ReasoningEffort = ReasoningEffort.DEFAULT,
    /** 思考强度用哪种方式传给服务端；选错会被服务端拒绝，因此由用户显式指定。 */
    val reasoningStyle: ReasoningStyle = ReasoningStyle.AUTO,
) {
    val label: String
        get() = MODEL_SLOT_LABELS.getOrElse(slot - 1) { "模型$slot" }

    companion object {
        val MODEL_SLOT_LABELS = listOf("模型一", "模型二", "模型三", "模型四")
        const val MAX_PROFILES = 4
    }
}

/**
 * 思考强度。
 *
 * 各家实现差异很大，这里只做语义统一，真正的取值由 [ReasoningStyle] 决定：
 * - OpenAI GPT-5 系列：`reasoning_effort` → low / medium / high
 * - Anthropic：`thinking.budget_tokens` → 1k / 4k / 16k
 * - Gemini：`thinkingConfig.thinkingBudget` → 0 / 大数值
 * - DeepSeek 推理模型：靠模型名区分，无独立参数
 * - 其他兼容实现：可能用 `reasoning_effort`，也可能完全不支持
 */
enum class ReasoningEffort(val label: String) {
    DEFAULT("默认"),
    LOW("低"),
    MEDIUM("中"),
    HIGH("高"),
}

/**
 * 解析会话表里存的思考强度枚举名。
 *
 * 认不出来（老数据、手改过的文件）就返回 null —— 退回「沿用模型配置的默认」，
 * 而不是让整条对话发不出请求。
 */
fun parseReasoningEffort(raw: String?): ReasoningEffort? =
    raw?.let { name -> ReasoningEffort.entries.firstOrNull { it.name == name } }


/**
 * 思考强度的传输方式。
 *
 * AUTO 只在模型名能明确判断时启用（如 gpt-5、o3、claude-3-7-sonnet），
 * 其余情况一律不发送参数 —— 宁可少一个开关，也不要让用户看到 400 报错。
 */
enum class ReasoningStyle(val label: String, val hint: String) {
    AUTO("自动识别", "根据模型名猜测，认不出就不发送"),
    OPENAI("reasoning_effort", "OpenAI 风格：low / medium / high"),
    ANTHROPIC("thinking 预算", "Claude 风格：按 token 预算"),
    GEMINI("thinkingBudget", "Gemini 风格：按 token 预算"),
    NONE("不发送", "模型不支持时选这个"),
}

enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色"),
}

/** 主题风格。CUSTOM 使用用户粘贴的 JSON 配色。 */
enum class ThemeStyle(val label: String) {
    LANYAN("澜言"),
    DEEPSEEK("DeepSeek"),
    CUSTOM("自定义"),
}

/**
 * 配色来源。
 *
 * - [AUTO]：有聊天背景图就跟着它走；没有就看系统取色是否真的在跟壁纸走，
 *   跟得上就用系统的，跟不上就由应用自己读壁纸。
 * - [SYSTEM]：系统 Material You 取色（Android 12+）。
 * - [APP]：应用自己从图片取色（聊天背景图优先，没有就用系统壁纸）。
 * - [FIXED]：不用动态取色，保持内置配色。
 */
enum class ColorSourceOption(val label: String) {
    AUTO("自动"),
    SYSTEM("系统取色"),
    APP("应用内取色"),
    FIXED("固定配色"),
}

enum class MessageRole(val wireValue: String) {
    SYSTEM("system"),
    USER("user"),
    ASSISTANT("assistant"),
}

enum class DeliveryStatus {
    COMPLETE,
    STREAMING,
    ERROR,
}

enum class MemoryCategory(val label: String) {
    PROFILE("用户画像"),
    PREFERENCE("偏好习惯"),
    PROJECT("项目进展"),
    FACT("长期事实"),
}

data class PromptMessage(
    val role: MessageRole,
    val content: String,
    val images: List<String> = emptyList(),
    /** 附件在本轮已展开成文本，附在 content 后面；此字段用于标记来源文件名。 */
    val attachmentNames: List<String> = emptyList(),
)

data class MemoryContext(
    val prompt: String,
    val memoryIds: List<String>,
    val usedSummary: Boolean,
)

data class PreparedPrompt(
    val messages: List<PromptMessage>,
    val memoryIds: List<String>,
    val usedSummary: Boolean,
)

data class AvatarSettings(
    val userAvatar: String? = null,
    val aiAvatar: String? = null,
    val chatBackground: String? = null,
)
