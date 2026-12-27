package com.lanyan.chat.data.repository

import com.lanyan.chat.domain.FakeConversationDao
import com.lanyan.chat.domain.FakeMessageDao
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 会话与模型的绑定：创建时落库，老会话一次性补齐。
 */
class ConversationModelBindingRepositoryTest {
    private val conversationDao = FakeConversationDao()
    private val messageDao = FakeMessageDao()
    private val repository = ChatRepository(conversationDao, messageDao)

    @Test
    fun `new conversation stores the model binding at creation`() = runTest {
        val conversation = repository.createConversation("第一条消息", "p2")

        assertEquals("p2", conversation.modelProfileId)
        assertEquals("p2", conversationDao.get(conversation.id)?.modelProfileId)
    }

    @Test
    fun `backfill only binds conversations without a model`() = runTest {
        repository.createConversation("旧会话", null)
        repository.createConversation("已绑定会话", "p2")

        repository.bindUnboundConversations("p1")

        assertEquals("p1", conversationDao.rows.first { it.title == "旧会话" }.modelProfileId)
        assertEquals("p2", conversationDao.rows.first { it.title == "已绑定会话" }.modelProfileId)
    }
}
