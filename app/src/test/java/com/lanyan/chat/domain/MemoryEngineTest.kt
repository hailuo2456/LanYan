package com.lanyan.chat.domain

import com.lanyan.chat.data.local.ConversationEntity
import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.model.ApiSettings
import com.lanyan.chat.data.model.DeliveryStatus
import com.lanyan.chat.data.model.MessageRole
import com.lanyan.chat.data.repository.MemoryRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryEngineTest {
    @Test
    fun `outline is injected on demand as compact context without old transcript excerpt`() = runTest {
        val engine = MemoryEngine(MemoryRepository(FakeMemoryDao()))
        val conversation = ConversationEntity(
            id = "c1",
            title = "长对话",
            summary = "# 主题\n- 关键结论",
            outlinePrompt = "旧版提示词：20k 原文节选",
            summarizedMessageCount = 40,
        )
        val messages = listOf(
            MessageEntity(
                id = "m1",
                conversationId = "c1",
                role = MessageRole.USER,
                content = "刚才的结论是什么？",
                status = DeliveryStatus.COMPLETE,
                createdAt = 1,
            ),
        )

        val prepared = engine.prepare(conversation, messages, ApiSettings(memoryEnabled = false))
        val system = prepared.messages.first().content

        assertTrue(system.contains("按需参考"))
        assertTrue(system.contains("# 主题"))
        assertFalse(system.contains("旧版提示词"))
        assertFalse(system.contains("【原文转录（节选）】"))
    }
}
