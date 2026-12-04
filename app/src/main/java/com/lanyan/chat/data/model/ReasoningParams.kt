package com.lanyan.chat.data.model

/**
 * 把「思考强度」翻译成各家服务端真正认识的请求字段。
 *
 * 这里是纯逻辑，不涉及网络，方便单测覆盖各种厂商与模型名的组合。
 *
 * 设计原则：**宁可少发参数，也不要发错参数**。
 * 各家的推理参数互不兼容，发错通常会直接返回 400，
 * 用户看到的是「请求失败」而不是「这个开关没用」，体验更差。
 * 因此在拿不准的时候一律不发送。
 */
object ReasoningParams {

    /** OpenAI 风格：`reasoning_effort` 取 low / medium / high。 */
    const val FIELD_EFFORT = "reasoning_effort"

    /** Anthropic 风格：`thinking = { type: "enabled", budget_tokens: N }`。 */
    const val FIELD_THINKING = "thinking"

    /** Gemini 风格：`thinkingConfig.thinkingBudget`。 */
    const val FIELD_THINKING_CONFIG = "thinkingConfig"

    /** 解析出的发送策略。 */
    sealed interface Plan {
        /** 什么都不发。 */
        data object None : Plan

        /** 发 `reasoning_effort: <值>`。 */
        data class Effort(val value: String) : Plan

        /** Claude 的 thinking 预算。 */
        data class ThinkingBudget(val budgetTokens: Int) : Plan

        /** Gemini 的 thinkingBudget。 */
        data class GeminiBudget(val budgetTokens: Int) : Plan
    }

    /**
     * 计算该发什么。
     *
     * [style] 为 AUTO 时按模型名推断；推断不出来就不发。
     * [effort] 为 DEFAULT 时同样不发 —— 「默认」意味着不干预服务端行为。
     */
    fun plan(
        modelName: String,
        effort: ReasoningEffort,
        style: ReasoningStyle,
    ): Plan {
        if (effort == ReasoningEffort.DEFAULT) return Plan.None
        val resolved = if (style == ReasoningStyle.AUTO) detectStyle(modelName) else style
        return when (resolved) {
            ReasoningStyle.NONE -> Plan.None
            ReasoningStyle.OPENAI -> Plan.Effort(effort.wireValue())
            ReasoningStyle.ANTHROPIC -> Plan.ThinkingBudget(effort.anthropicBudget())
            ReasoningStyle.GEMINI -> Plan.GeminiBudget(effort.geminiBudget())
            ReasoningStyle.AUTO -> Plan.None
        }
    }

    /**
     * 按模型名猜测应当使用哪种参数风格。
     *
     * 只匹配有把握的系列名：猜错会让请求 400，比不发送更糟。
     */
    fun detectStyle(modelName: String): ReasoningStyle {
        val name = modelName.lowercase().trim()
        if (name.isEmpty()) return ReasoningStyle.AUTO

        val anthropic = listOf("claude-3-7", "claude-sonnet-4", "claude-opus-4", "claude-haiku-4")
        if (anthropic.any { name.startsWith(it) } || name.contains("claude") && name.contains("thinking")) {
            return ReasoningStyle.ANTHROPIC
        }

        val gemini = listOf("gemini-2.5", "gemini-3")
        if (gemini.any { name.startsWith(it) }) return ReasoningStyle.GEMINI

        // OpenAI 的推理系列与 GPT-5 系列都接受 reasoning_effort
        val openAi = listOf("o1", "o3", "o4", "gpt-5")
        if (openAi.any { name == it || name.startsWith("${it}-") || name.startsWith("${it}_") }) {
            return ReasoningStyle.OPENAI
        }

        // DeepSeek 的推理模型靠模型名切换（deepseek-reasoner），没有独立强度参数
        if (name.startsWith("deepseek")) return ReasoningStyle.NONE

        return ReasoningStyle.AUTO
    }

    /** 供 UI 与测试复用：该配置最终会不会真的发出参数。 */
    fun willSend(modelName: String, effort: ReasoningEffort, style: ReasoningStyle): Boolean =
        plan(modelName, effort, style) != Plan.None

    private fun ReasoningEffort.wireValue(): String = when (this) {
        ReasoningEffort.LOW -> "low"
        ReasoningEffort.MEDIUM -> "medium"
        ReasoningEffort.HIGH -> "high"
        ReasoningEffort.DEFAULT -> "medium"
    }

    /** Anthropic 要求预算至少 1024 且小于 max_tokens。 */
    private fun ReasoningEffort.anthropicBudget(): Int = when (this) {
        ReasoningEffort.LOW -> 1_024
        ReasoningEffort.MEDIUM -> 4_096
        ReasoningEffort.HIGH -> 16_384
        ReasoningEffort.DEFAULT -> 4_096
    }

    /** Gemini 用 0 表示关闭思考，正数表示预算上限。 */
    private fun ReasoningEffort.geminiBudget(): Int = when (this) {
        ReasoningEffort.LOW -> 1_024
        ReasoningEffort.MEDIUM -> 8_192
        ReasoningEffort.HIGH -> 24_576
        ReasoningEffort.DEFAULT -> 8_192
    }
}
