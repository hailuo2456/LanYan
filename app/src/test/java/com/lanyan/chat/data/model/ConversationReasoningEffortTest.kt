package com.lanyan.chat.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 会话级思考强度。
 *
 * 模型在对话开始后是锁定的，但思考强度不是：顶栏可以在对话中途改档位，
 * 改完下一轮就生效，而且只影响这一条对话（同模型的其他对话不受影响）。
 */
class ConversationReasoningEffortTest {
    private val profile = ModelProfile(
        id = "p1",
        slot = 1,
        modelName = "gpt-5-mini",
        reasoningEffort = ReasoningEffort.LOW,
        reasoningStyle = ReasoningStyle.OPENAI,
    )
    private val settings = ApiSettings(profiles = listOf(profile), activeProfileId = profile.id)

    @Test
    fun `conversation effort overrides the profile default`() {
        val bound = settings.withProfile(
            settings.resolveConversationProfile("p1"),
            ReasoningEffort.HIGH,
        )

        assertEquals(ReasoningParams.Plan.Effort("high"), bound.reasoningPlan())
    }

    @Test
    fun `null effort follows the profile default`() {
        val bound = settings.withProfile(settings.resolveConversationProfile("p1"), null)

        assertEquals(ReasoningParams.Plan.Effort("low"), bound.reasoningPlan())
    }

    @Test
    fun `unknown stored effort falls back to the profile default`() {
        assertNull(parseReasoningEffort("NOT_A_LEVEL"))
        assertNull(parseReasoningEffort(null))
        assertEquals(ReasoningEffort.HIGH, parseReasoningEffort("HIGH"))

        val bound = settings.withProfile(
            settings.resolveConversationProfile("p1"),
            parseReasoningEffort("NOT_A_LEVEL"),
        )
        assertEquals(ReasoningParams.Plan.Effort("low"), bound.reasoningPlan())
    }

    @Test
    fun `one conversation effort does not leak into another`() {
        val high = settings.withProfile(settings.resolveConversationProfile("p1"), ReasoningEffort.HIGH)
        val low = settings.withProfile(settings.resolveConversationProfile("p1"), ReasoningEffort.LOW)

        assertEquals(ReasoningParams.Plan.Effort("high"), high.reasoningPlan())
        assertEquals(ReasoningParams.Plan.Effort("low"), low.reasoningPlan())
    }
}
