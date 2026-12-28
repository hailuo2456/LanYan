package com.lanyan.chat.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelProfileSettingsTest {
    /** 会话绑定别的模型时，思考参数必须来自那个模型，而不是设置页当前激活的模型。 */
    @Test
    fun `withProfile switches reasoning plan to the selected profile`() {
        val active = ModelProfile(
            id = "p1",
            slot = 1,
            baseUrl = "https://a.example/v1",
            apiKey = "k1",
            modelName = "gpt-5",
            reasoningEffort = ReasoningEffort.HIGH,
            reasoningStyle = ReasoningStyle.OPENAI,
        )
        val other = ModelProfile(
            id = "p2",
            slot = 2,
            baseUrl = "https://b.example/v1",
            apiKey = "k2",
            modelName = "gpt-5-mini",
            reasoningEffort = ReasoningEffort.LOW,
            reasoningStyle = ReasoningStyle.OPENAI,
        )
        val settings = ApiSettings(profiles = listOf(active, other), activeProfileId = active.id)

        val selected = settings.withProfile(other)

        assertEquals("https://b.example/v1", selected.baseUrl)
        assertEquals("k2", selected.apiKey)
        assertEquals("gpt-5-mini", selected.model)
        assertEquals(ReasoningParams.Plan.Effort("low"), selected.reasoningPlan())
        // 原始设置不应被改动
        assertEquals(ReasoningParams.Plan.Effort("high"), settings.reasoningPlan())
    }

    /**
     * 顶栏改思考强度后，已经在聊的会话下一轮就该用新档位。
     *
     * 模型在对话开始后是锁定的，但思考强度不是 —— 「想让这条多想一会儿」
     * 不该要求换模型或重建对话。
     */
    @Test
    fun `changing a profile effort takes effect on a bound conversation right away`() {
        val profile = ModelProfile(
            id = "p1",
            slot = 1,
            modelName = "gpt-5-mini",
            reasoningEffort = ReasoningEffort.LOW,
            reasoningStyle = ReasoningStyle.OPENAI,
        )
        val settings = ApiSettings(profiles = listOf(profile), activeProfileId = profile.id)
        val bound = settings.withProfile(settings.resolveConversationProfile("p1"))

        assertEquals(ReasoningParams.Plan.Effort("low"), bound.reasoningPlan())

        // 顶栏把这一档调高
        val updated = settings.copy(
            profiles = listOf(profile.copy(reasoningEffort = ReasoningEffort.HIGH)),
        )
        val rebound = updated.withProfile(updated.resolveConversationProfile("p1"))

        assertEquals(
            "顶栏改完强度后，已绑定的会话下一轮必须用新档位",
            ReasoningParams.Plan.Effort("high"),
            rebound.reasoningPlan(),
        )
    }
}
