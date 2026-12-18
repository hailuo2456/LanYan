package com.lanyan.chat.data.remote

import com.lanyan.chat.data.model.ApiSettings
import com.lanyan.chat.data.model.PromptMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException

/**
 * 后台任务（摘要、大纲）用的模型调用。
 *
 * 为什么不直接 `complete`：
 * - `complete` 是非流式请求。长对话的大纲要等模型全部生成完才返回，
 *   中间的静默时间可能被移动网络/代理掐断（真机报错：Software caused connection abort）。
 * - 改为流式后服务端持续吐字，连接不容易被判定空闲。
 * - 偶发的连接中断再自动重试，避免整份大纲因为一次抖动而失败。
 */
suspend fun ModelGateway.completeResilient(
    settings: ApiSettings,
    messages: List<PromptMessage>,
    maxTokens: Int,
    attempts: Int = 4,
): String {
    val requestSettings = settings.copy(maxTokens = maxTokens, temperature = 0.2)
    var lastError: Exception? = null
    repeat(attempts) { attempt ->
        try {
            val text = streamChat(
                settings = requestSettings,
                messages = messages,
                onDelta = {},
                onReasoning = {},
                onTruncatedNotice = {},
            )
            if (text.isNotBlank()) return text
            lastError = IOException("模型没有返回文本内容")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            lastError = error
            if (!error.isRetryableNetworkError()) throw error
        }
        if (attempt < attempts - 1) {
            delay(RETRY_DELAY_MS * (attempt + 1))
        }
    }
    throw lastError ?: IOException("模型请求失败")
}

/**
 * 4xx 基本是请求本身的问题（401/403/404/400），重试没有意义；
 * 429 限流、5xx 与连接中断则值得再试。
 */
private fun Throwable.isRetryableNetworkError(): Boolean {
    val message = this.message.orEmpty()
    if (message.contains("模型没有返回文本内容")) return true
    val code = Regex("HTTP (\\d{3})").find(message)?.groupValues?.get(1)?.toIntOrNull()
    if (code != null && code in 400..499 && code != 429) return false
    return true
}

private const val RETRY_DELAY_MS = 1_200L
