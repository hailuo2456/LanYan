package com.lanyan.chat.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 会话绑定的模型必须固定。
 *
 * 首页切换模型会改写「当前选中的模型」（activeProfileId），会话解析绝不能回退到它，
 * 否则已经聊过的会话会跟着用户换模型而变。
 */
class ConversationModelBindingTest {
    private val first = ModelProfile(
        id = "p1",
        slot = 1,
        baseUrl = "https://a.example/v1",
        apiKey = "k1",
        modelName = "deepseek-chat",
    )
    private val second = ModelProfile(
        id = "p2",
        slot = 2,
        baseUrl = "https://b.example/v1",
        apiKey = "k2",
        modelName = "MiniMax-M3.1-Flash",
    )

    @Test
    fun `conversation keeps its own model when the active one changes`() {
        val settings = ApiSettings(profiles = listOf(first, second), activeProfileId = first.id)

        // 首页把当前选中的模型切到了第二个
        val switched = settings.copy(activeProfileId = second.id)

        assertEquals("p1", switched.resolveConversationProfile("p1")?.id)
    }

    @Test
    fun `unbound conversation does not follow the active model`() {
        val settings = ApiSettings(profiles = listOf(first, second), activeProfileId = second.id)

        // 老会话没有绑定：应落到 slot 1 那条稳定默认，而不是当前选中的模型
        assertEquals("p1", settings.resolveConversationProfile(null)?.id)
    }

    @Test
    fun `stale binding falls back to the first profile instead of the active one`() {
        val settings = ApiSettings(profiles = listOf(first, second), activeProfileId = second.id)

        assertEquals("p1", settings.resolveConversationProfile("deleted-profile")?.id)
    }

    @Test
    fun `draft selection still follows the active model`() {
        val settings = ApiSettings(profiles = listOf(first, second), activeProfileId = second.id)

        // 首页新建对话仍然用「当前选中的模型」
        assertEquals("p2", settings.resolveProfile(null)?.id)
        assertEquals("p2", settings.resolveProfile("p2")?.id)
    }
}
