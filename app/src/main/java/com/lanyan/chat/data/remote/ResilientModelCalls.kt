package com.lanyan.chat.data.remote

import com.lanyan.chat.data.model.ApiSettings
import com.lanyan.chat.data.model.PromptMessage
import com.lanyan.chat.data.model.ReasoningEffort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.io.IOException

/**
 * 后台任务（摘要、大纲、标题、推荐问题、测试连接）用的模型调用。
 *
 * 为什么不直接 `complete`：
 * - `complete` 是非流式请求。长对话的大纲要等模型全部生成完才返回，
 *   中间的静默时间可能被移动网络/代理掐断（真机报错：Software caused connection abort）。
 * - 改为流式后服务端持续吐字，连接不容易被判定空闲。
 * - 偶发的连接中断再自动重试，避免整份大纲因为一次抖动而失败。
 *
 * 另一个真机问题是「模型没有返回文本内容」：如果模型开启了思考，思考内容会先占用
 * 输出额度，max_tokens 太小时只返回 reasoning_content、不返回正文。这里做两件事：
 * 1. 后台任务不沿用用户的思考强度设置，尽量不让思考吃掉输出；
 * 2. 如果正文仍为空，下一次尝试把 max_tokens 翻倍（最多到用户设置的上限）。
 *
 * ### 为什么每次尝试都要有总时限
 *
 * OkHttp 的 readTimeout(300 秒) 是「两次读之间的最长间隔」，不是整个请求的时长：
 * 服务端只要一直有数据在流（推理模型的思考、网关的心跳），连接就不会被判超时，
 * 请求就能无限期挂着 —— 界面表现就是永远停在「正在合并…」。
 * 所以单次尝试必须有独立的总时限；超时按失败处理，由调用方决定怎么降级。
 */
suspend fun ModelGateway.completeResilient(
    settings: ApiSettings,
    messages: List<PromptMessage>,
    maxTokens: Int,
    attempts: Int = 4,
    /** 单次尝试的总时限。 */
    attemptTimeoutMs: Long = ATTEMPT_TIMEOUT_MS,
): String {
    // 后台摘要/大纲不需要深度思考；把 profile 里的思考强度在副本里归零。
    val baseSettings = settings.copy(
        temperature = 0.2,
        // 会话级覆盖也要清掉：后台任务不沿用思考强度，
        // 否则思考内容会先吃掉输出额度，摘要/大纲就只剩思考没有正文。
        reasoningEffortOverride = null,
        profiles = settings.profiles.map { it.copy(reasoningEffort = ReasoningEffort.DEFAULT) },
    )
    val ceiling = settings.maxTokens.coerceAtLeast(maxTokens).coerceAtLeast(1)
    var budget = maxTokens.coerceAtLeast(1)
    var doublings = 0
    var lastError: Exception? = null
    repeat(attempts) { attempt ->
        var sawReasoning = false
        try {
            val text = withTimeout(attemptTimeoutMs) {
                streamChat(
                    settings = baseSettings.copy(maxTokens = budget),
                    messages = messages,
                    onDelta = {},
                    onReasoning = { sawReasoning = true },
                    onTruncatedNotice = {},
                )
            }
            if (text.isNotBlank()) return text
            lastError = IOException(
                if (sawReasoning) "模型只返回了思考内容，没有返回正文" else "模型没有返回文本内容",
            )
            // 空正文通常是输出额度被思考/中间过程消耗完了，下一次把输出上限翻倍。
            if (budget < ceiling && doublings < MAX_EMPTY_CONTENT_DOUBLINGS) {
                budget = (budget * 2).coerceAtMost(ceiling)
                doublings++
            } else {
                // 额度已经翻到上限、还是空正文：再试几次也是同样结果，直接失败。
                // 否则每次重试都要再等一遍模型，界面就会一直停在同一个阶段。
                return@repeat
            }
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
    if (message.contains("模型没有返回文本内容") || message.contains("模型只返回了思考内容")) return true
    val code = Regex("HTTP (\\d{3})").find(message)?.groupValues?.get(1)?.toIntOrNull()
    if (code != null && code in 400..499 && code != 429) return false
    return true
}

private const val RETRY_DELAY_MS = 1_200L

/**
 * 单次后台调用的总时限。
 *
 * 摘要/大纲/合并都是后台任务，宁可失败重来，也不能把界面永远卡在同一个阶段。
 */
private const val ATTEMPT_TIMEOUT_MS = 180_000L

/**
 * 「空正文」时最多把输出额度翻倍几次。
 *
 * 翻倍是给「思考内容把输出额度吃光」这种情况留的余地；
 * 但推理模型一旦开思考，给多少额度都先用来思考，翻倍只会让每次重试更慢。
 */
private const val MAX_EMPTY_CONTENT_DOUBLINGS = 1
