package com.lanyan.chat.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReasoningParamsTest {

    // ---------- 模型名识别 ----------

    @Test
    fun `openai reasoning models are detected`() {
        listOf("o1", "o1-mini", "o3", "o3-mini", "o4-mini", "gpt-5", "gpt-5-mini").forEach { name ->
            assertEquals("$name 应为 OpenAI 风格", ReasoningStyle.OPENAI, ReasoningParams.detectStyle(name))
        }
    }

    @Test
    fun `anthropic models are detected`() {
        listOf("claude-3-7-sonnet-20250219", "claude-sonnet-4-20250514", "claude-opus-4").forEach { name ->
            assertEquals("$name 应为 Anthropic 风格", ReasoningStyle.ANTHROPIC, ReasoningParams.detectStyle(name))
        }
    }

    @Test
    fun `gemini 2_5 and 3 are detected`() {
        listOf("gemini-2.5-pro", "gemini-2.5-flash", "gemini-3-pro").forEach { name ->
            assertEquals("$name 应为 Gemini 风格", ReasoningStyle.GEMINI, ReasoningParams.detectStyle(name))
        }
    }

    /**
     * DeepSeek 的推理能力靠模型名切换（deepseek-reasoner），没有强度参数。
     * 给它发 reasoning_effort 会被服务端拒绝。
     */
    @Test
    fun `deepseek never receives effort parameter`() {
        listOf("deepseek-chat", "deepseek-reasoner").forEach { name ->
            assertEquals(ReasoningStyle.NONE, ReasoningParams.detectStyle(name))
            assertEquals(
                ReasoningParams.Plan.None,
                ReasoningParams.plan(name, ReasoningEffort.HIGH, ReasoningStyle.AUTO),
            )
        }
    }

    @Test
    fun `unknown model yields no plan`() {
        assertEquals(ReasoningStyle.AUTO, ReasoningParams.detectStyle("some-local-llama"))
        assertEquals(
            ReasoningParams.Plan.None,
            ReasoningParams.plan("some-local-llama", ReasoningEffort.HIGH, ReasoningStyle.AUTO),
        )
    }

    @Test
    fun `empty model name is safe`() {
        assertEquals(ReasoningStyle.AUTO, ReasoningParams.detectStyle("   "))
        assertEquals(
            ReasoningParams.Plan.None,
            ReasoningParams.plan("", ReasoningEffort.HIGH, ReasoningStyle.AUTO),
        )
    }

    // ---------- 参数映射 ----------

    @Test
    fun `default effort sends nothing`() {
        ReasoningEffort.entries.filter { it == ReasoningEffort.DEFAULT }.forEach { effort ->
            assertEquals(
                ReasoningParams.Plan.None,
                ReasoningParams.plan("gpt-5", effort, ReasoningStyle.OPENAI),
            )
        }
    }

    @Test
    fun `openai style maps to wire values`() {
        assertEquals(
            ReasoningParams.Plan.Effort("low"),
            ReasoningParams.plan("gpt-5", ReasoningEffort.LOW, ReasoningStyle.OPENAI),
        )
        assertEquals(
            ReasoningParams.Plan.Effort("medium"),
            ReasoningParams.plan("gpt-5", ReasoningEffort.MEDIUM, ReasoningStyle.OPENAI),
        )
        assertEquals(
            ReasoningParams.Plan.Effort("high"),
            ReasoningParams.plan("gpt-5", ReasoningEffort.HIGH, ReasoningStyle.OPENAI),
        )
    }

    /**
     * Anthropic 要求 thinking 预算至少 1024，且必须小于 max_tokens，
     * 否则直接 400。这里确认低档不会低于下限。
     */
    @Test
    fun `anthropic budgets respect minimum`() {
        ReasoningEffort.entries.filter { it != ReasoningEffort.DEFAULT }.forEach { effort ->
            val plan = ReasoningParams.plan("claude-sonnet-4", effort, ReasoningStyle.ANTHROPIC)
            assertTrue("$effort 应为预算型", plan is ReasoningParams.Plan.ThinkingBudget)
            val budget = (plan as ReasoningParams.Plan.ThinkingBudget).budgetTokens
            assertTrue("预算 $budget 不能小于 1024", budget >= 1024)
        }
    }

    @Test
    fun `gemini budget increases with effort`() {
        fun budget(effort: ReasoningEffort) =
            (ReasoningParams.plan("gemini-2.5-pro", effort, ReasoningStyle.GEMINI)
                as ReasoningParams.Plan.GeminiBudget).budgetTokens
        assertTrue(budget(ReasoningEffort.LOW) < budget(ReasoningEffort.MEDIUM))
        assertTrue(budget(ReasoningEffort.MEDIUM) < budget(ReasoningEffort.HIGH))
    }

    @Test
    fun `explicit none style overrides detection`() {
        assertEquals(
            ReasoningParams.Plan.None,
            ReasoningParams.plan("gpt-5", ReasoningEffort.HIGH, ReasoningStyle.NONE),
        )
    }

    /** 用户手动指定格式时，即使模型名认不出也要按指定格式发送。 */
    @Test
    fun `explicit style wins over model detection`() {
        assertEquals(
            ReasoningParams.Plan.Effort("high"),
            ReasoningParams.plan("my-local-model", ReasoningEffort.HIGH, ReasoningStyle.OPENAI),
        )
    }

    @Test
    fun `willSend matches plan result`() {
        assertTrue(ReasoningParams.willSend("gpt-5", ReasoningEffort.HIGH, ReasoningStyle.AUTO))
        assertFalse(ReasoningParams.willSend("deepseek-chat", ReasoningEffort.HIGH, ReasoningStyle.AUTO))
        assertFalse(ReasoningParams.willSend("gpt-5", ReasoningEffort.DEFAULT, ReasoningStyle.OPENAI))
    }

    // ---------- ApiSettings 集成 ----------

    @Test
    fun `settings resolves plan from active profile`() {
        val settings = ApiSettings(
            profiles = listOf(
                ModelProfile(
                    id = "p1",
                    slot = 1,
                    baseUrl = "https://api.openai.com/v1",
                    modelName = "gpt-5",
                    reasoningEffort = ReasoningEffort.HIGH,
                    reasoningStyle = ReasoningStyle.OPENAI,
                ),
            ),
        )
        assertEquals(
            ReasoningParams.Plan.Effort("high"),
            settings.reasoningPlan(),
        )
    }

    @Test
    fun `settings without profiles sends nothing`() {
        assertEquals(ReasoningParams.Plan.None, ApiSettings().reasoningPlan())
    }
}
