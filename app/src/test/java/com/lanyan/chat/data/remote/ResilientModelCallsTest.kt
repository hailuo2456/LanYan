package com.lanyan.chat.data.remote

import com.lanyan.chat.data.model.ApiSettings
import com.lanyan.chat.data.model.MessageRole
import com.lanyan.chat.data.model.PromptMessage
import com.lanyan.chat.domain.FakeModelGateway
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ResilientModelCallsTest {
    @Test
    fun `blank text retries with doubled max tokens`() = runTest {
        val gateway = FakeModelGateway(reply = "连接成功")
        gateway.blankResponsesRemaining = 1

        val result = gateway.completeResilient(
            settings = ApiSettings(maxTokens = 8192),
            messages = listOf(PromptMessage(MessageRole.USER, "请仅回复：连接成功")),
            maxTokens = 512,
        )

        assertEquals("连接成功", result)
        assertEquals(listOf(512, 1024), gateway.requestMaxTokens)
    }
}
