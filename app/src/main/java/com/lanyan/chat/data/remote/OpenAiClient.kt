package com.lanyan.chat.data.remote

import android.util.Base64
import com.lanyan.chat.data.model.ApiSettings
import com.lanyan.chat.data.model.PromptMessage
import com.lanyan.chat.data.model.ReasoningParams
import com.lanyan.chat.data.model.TokenUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

interface ModelGateway {
    suspend fun streamChat(
        settings: ApiSettings,
        messages: List<PromptMessage>,
        onDelta: (String) -> Unit,
        /** 思考过程增量。模型不支持或未开启时不会调用。 */
        onReasoning: (String) -> Unit = {},
        /** 输出因 max_tokens 用尽被截断时回调一次。 */
        onTruncatedNotice: () -> Unit = {},
        /** 服务端返回 usage 时回调一次（本轮 token 用量）。 */
        onUsage: (TokenUsage) -> Unit = {},
    ): String

    suspend fun complete(settings: ApiSettings, messages: List<PromptMessage>, maxTokens: Int = 600): String
}

class OpenAiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        // 多张原图会以 base64 放进请求体（3×8MB ≈ 32MB），上行慢时 30 秒写不完。
        .writeTimeout(120, TimeUnit.SECONDS)
        // 这是「两次读之间的最长间隔」，不是请求总时长。
        // 推理模型在思考阶段可能长时间不吐字，长文本生成中途也可能停顿，
        // 原来的 120 秒在长文本上会中途掐断连接，表现为输出被拦腰截断。
        .readTimeout(300, TimeUnit.SECONDS)
        .build(),
    private val json: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    },
) : ModelGateway {

    override suspend fun streamChat(
        settings: ApiSettings,
        messages: List<PromptMessage>,
        onDelta: (String) -> Unit,
        onReasoning: (String) -> Unit,
        onTruncatedNotice: () -> Unit,
        onUsage: (TokenUsage) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        try {
        val requestBody = ChatRequest(
            model = settings.model,
            messages = messages.toRequestMessages(),
            temperature = settings.temperature,
            maxTokens = settings.maxTokens,
            stream = true,
            // 只有官方 DeepSeek 端点才请求流式 usage：部分第三方兼容网关遇到未知字段
            // 会直接返回 400，而 usage 只是「锦上添花」的统计信息，
            // 不能为了看缓存命中率把正常对话搞挂。
            streamOptions = if (requestsStreamUsage(settings)) StreamOptionsDto() else null,
        )
        val reasoning = settings.reasoningPlan()
        val call = client.newCall(newRequest(settings, requestBody, reasoning))
        coroutineContext.job.invokeOnCompletion { call.cancel() }
        call.execute().use { response ->
            if (!response.isSuccessful) throw apiError(response.code, response.body?.string())
            val body = response.body ?: throw IOException("模型服务返回了空响应")
            if (body.contentType()?.subtype?.contains("json", ignoreCase = true) == true) {
                val raw = body.string()
                val parsed = runCatching { json.decodeFromString<CompletionResponse>(raw) }.getOrElse {
                    throw IOException("无法解析模型响应：${it.message ?: "格式错误"}")
                }
                parsed.error?.let { throw IOException(it.message) }
                parsed.usage?.let { onUsage(it.toTokenUsage()) }
                val text = parsed.choices.firstOrNull()?.message?.text().orEmpty()
                if (text.isNotEmpty()) onDelta(text)
                return@withContext text
            }
            val result = StringBuilder()
            val reasoningBuilder = StringBuilder()
            // 是否因 max_tokens 用尽被截断
            var truncated = false
            // 是否看到过正常结束信号（[DONE] 或任意非空 finish_reason）
            var sawDone = false
            var sawFinish = false
            // SSE 允许一个事件由多行 data: 组成，空行表示事件结束。
            // 逐行当独立 JSON 解析会在这种分帧方式下丢内容，因此先累积再解析。
            val pending = StringBuilder()
            val onTruncated: () -> Unit = { truncated = true }
            val onFinish: () -> Unit = { sawFinish = true }
            body.source().use { source ->
                while (true) {
                    coroutineContext.ensureActive()
                    val line = source.readUtf8Line() ?: break
                    if (line.isEmpty()) {
                        // 事件分隔：把累积的 data 作为一个完整负载处理
                        if (pending.isNotEmpty()) {
                            consumeSsePayload(pending.toString(), result, reasoningBuilder, onDelta, onReasoning, onTruncated, onFinish, onUsage)
                            pending.clear()
                        }
                        continue
                    }
                    // 注释行（以 : 开头）与 event:/id: 等字段与数据无关
                    if (line.startsWith(":")) continue
                    if (!line.startsWith("data:")) continue
                    val payload = line.removePrefix("data:").trim()
                    if (payload == "[DONE]") {
                        if (pending.isNotEmpty()) {
                            consumeSsePayload(pending.toString(), result, reasoningBuilder, onDelta, onReasoning, onTruncated, onFinish, onUsage)
                            pending.clear()
                        }
                        sawDone = true
                        break
                    }
                    if (payload.isBlank()) continue
                    // 有些网关用单个换行分隔事件、不发空行。收到下一条 data 前先尝试把
                    // 已累积的 pending 当完整负载消费掉，避免整段被拼成非法 JSON 全部丢弃。
                    if (pending.isNotEmpty()) {
                        val consumed = consumeSsePayload(pending.toString(), result, reasoningBuilder, onDelta, onReasoning, onTruncated, onFinish, onUsage)
                        if (consumed) pending.clear()
                    }
                    if (pending.isNotEmpty()) pending.append('\n')
                    pending.append(payload)
                    if (pending.length > MAX_SSE_PENDING_CHARS) throw IOException("流式响应帧过大")
                }
                // 流结束时可能还有未以空行收尾的负载
                if (pending.isNotEmpty()) {
                    consumeSsePayload(pending.toString(), result, reasoningBuilder, onDelta, onReasoning, onTruncated, onFinish, onUsage)
                }
            }
            if (truncated) onTruncatedNotice()
            // 既没有 [DONE] 也没有 finish_reason 就断流：半截内容不能悄悄当完整回复保存。
            if (!sawDone && !sawFinish && !truncated && result.isNotEmpty()) {
                throw IOException("连接提前中断，回复可能不完整，请重试")
            }
            result.toString()
        }
        } catch (error: IOException) {
            // 用户点「停止」时 OkHttp 的阻塞读会抛 IOException("Canceled")；
            // 若不转换成 CancellationException，消息会被错误地标成 ERROR 并弹提示。
            if (!isActive) throw CancellationException("已取消", error)
            throw error
        }
    }

    /**
     * 解析一个完整的 SSE 数据负载。
     *
     * 解析失败不再抛异常中断整条流 —— 长文本已经收到的部分远比一条坏帧重要。
     * 返回 true 表示这个负载已被成功解析（单换行分帧时据此清空 pending）。
     */
    private fun consumeSsePayload(
        payload: String,
        result: StringBuilder,
        reasoningBuilder: StringBuilder,
        onDelta: (String) -> Unit,
        onReasoning: (String) -> Unit,
        onTruncated: () -> Unit = {},
        onFinish: () -> Unit = {},
        onUsage: (TokenUsage) -> Unit = {},
    ): Boolean {
        // 多行 data 按 SSE 规范用 \n 连接；某些实现会直接给完整 JSON，两种情况都能处理
        val candidate = payload.trim()
        if (candidate.isEmpty()) return false
        val chunk = runCatching { json.decodeFromString<StreamResponse>(candidate) }.getOrNull()
            ?: runCatching {
                // 退一步：把内嵌的换行去掉再试一次（部分服务端不做转义）
                json.decodeFromString<StreamResponse>(candidate.replace("\n", ""))
            }.getOrNull()
            ?: return false

        chunk.error?.let { throw IOException(it.message) }
        chunk.usage?.let { onUsage(it.toTokenUsage()) }
        val choice = chunk.choices.firstOrNull()
        if (choice?.finishReason != null) onFinish()
        // finish_reason == "length" 表示输出被 max_tokens 截断，
        // 这不是网络问题，需要如实告诉用户，而不是悄悄少一段。
        if (choice?.finishReason == "length") {
            onTruncated()
        }
        val delta = choice?.delta
        val reasoning = delta?.thinking.orEmpty()
        if (reasoning.isNotEmpty()) {
            reasoningBuilder.append(reasoning)
            onReasoning(reasoning)
        }
        val content = delta?.contentText.orEmpty()
        if (content.isNotEmpty()) {
            result.append(content)
            onDelta(content)
        }
        return true
    }

    override suspend fun complete(
        settings: ApiSettings,
        messages: List<PromptMessage>,
        maxTokens: Int,
    ): String = withContext(Dispatchers.IO) {
        val requestBody = ChatRequest(
            model = settings.model,
            messages = messages.toRequestMessages(),
            temperature = 0.2,
            maxTokens = maxTokens,
            stream = false,
        )
        val reasoning = settings.reasoningPlan()
        val call = client.newCall(newRequest(settings, requestBody, reasoning))
        coroutineContext.job.invokeOnCompletion { call.cancel() }
        call.execute().use { response ->
            if (!response.isSuccessful) throw apiError(response.code, response.body?.string())
            val raw = response.body?.string() ?: throw IOException("模型服务返回了空响应")
            val parsed = runCatching { json.decodeFromString<CompletionResponse>(raw) }.getOrElse {
                throw IOException("无法解析模型响应：${it.message ?: "格式错误"}")
            }
            parsed.error?.let { throw IOException(it.message) }
            parsed.choices.firstOrNull()?.message?.text()?.trim().orEmpty().ifBlank {
                throw IOException("模型没有返回文本内容")
            }
        }
    }

    private fun newRequest(
        settings: ApiSettings,
        body: ChatRequest,
        reasoning: ReasoningParams.Plan = ReasoningParams.Plan.None,
    ): Request {
        require(settings.model.isNotBlank()) { "请先填写模型名称" }
        val payload = json.encodeToJsonElement(ChatRequest.serializer(), body)
        val withReasoning = injectReasoning(payload, clampReasoning(reasoning, body.maxTokens))
        val builder = Request.Builder()
            .url(ApiEndpoint.chatCompletions(settings.baseUrl))
            .header("Accept", "text/event-stream, application/json")
            .header("Content-Type", "application/json")
            .post(json.encodeToString(JsonElement.serializer(), withReasoning).toRequestBody(JSON_MEDIA_TYPE))
        if (settings.apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer ${settings.apiKey.trim()}")
        }
        return builder.build()
    }

    /**
     * Anthropic 的 thinking.budget_tokens 必须 >= 1024 且**小于** max_tokens，
     * 否则服务端直接返回 400。用户把「最大输出 Token」设小、思考强度选高时就会撞上。
     */
    private fun clampReasoning(
        plan: ReasoningParams.Plan,
        maxTokens: Int,
    ): ReasoningParams.Plan {
        if (plan !is ReasoningParams.Plan.ThinkingBudget) return plan
        val budget = minOf(plan.budgetTokens, maxTokens - 1)
        return if (budget >= 1024) ReasoningParams.Plan.ThinkingBudget(budget) else ReasoningParams.Plan.None
    }

    /**
     * 把思考强度参数并入请求体。
     *
     * 用 JsonObject 改写而不是往 ChatRequest 里加字段，原因是各家的字段结构差异太大
     * （`thinking` 是嵌套对象、`thinkingConfig` 也是），塞进一个 @Serializable DTO
     * 会让主请求模型被无关分支污染。
     */
    private fun injectReasoning(
        payload: JsonElement,
        plan: ReasoningParams.Plan,
    ): JsonElement {
        if (plan == ReasoningParams.Plan.None) return payload
        val obj = payload as? JsonObject ?: return payload
        return when (plan) {
            ReasoningParams.Plan.None -> payload
            is ReasoningParams.Plan.Effort -> JsonObject(
                obj + (ReasoningParams.FIELD_EFFORT to JsonPrimitive(plan.value)),
            )
            is ReasoningParams.Plan.ThinkingBudget -> JsonObject(
                obj + (
                    ReasoningParams.FIELD_THINKING to buildJsonObject {
                        put("type", "enabled")
                        put("budget_tokens", plan.budgetTokens)
                    }
                    ),
            )
            is ReasoningParams.Plan.GeminiBudget -> JsonObject(
                obj + (
                    ReasoningParams.FIELD_THINKING_CONFIG to buildJsonObject {
                        put("thinkingBudget", plan.budgetTokens)
                    }
                    ),
            )
        }
    }

    private fun apiError(code: Int, rawBody: String?): IOException {
        val message = rawBody?.let { raw ->
            runCatching { json.decodeFromString<ApiErrorResponse>(raw).error?.message }.getOrNull()
        }?.takeIf { it.isNotBlank() } ?: rawBody?.take(300)?.takeIf { it.isNotBlank() } ?: "请检查 API 地址、密钥和模型名称"
        return IOException("请求失败（HTTP $code）：$message")
    }

    /**
     * 是否向服务端请求流式 usage。
     *
     * 只对官方 DeepSeek 端点开启：第三方兼容网关对未知字段的处理并不统一，
     * 有的会直接返回 400，而 usage 只影响统计显示，不值得为此冒险。
     */
    private fun requestsStreamUsage(settings: ApiSettings): Boolean =
        settings.baseUrl.contains("api.deepseek.com", ignoreCase = true)

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        /** 单条 SSE 负载上限，防止异常/恶意代理无限拼接撑爆内存。 */
        const val MAX_SSE_PENDING_CHARS = 1_000_000
    }
}

@Serializable
private data class ChatRequest(
    val model: String,
    val messages: List<ChatMessageDto>,
    val temperature: Double,
    @SerialName("max_tokens") val maxTokens: Int,
    val stream: Boolean,
    @SerialName("stream_options") val streamOptions: StreamOptionsDto? = null,
)

/** 让服务端在流式响应的最后一帧带上 usage。 */
@Serializable
private data class StreamOptionsDto(
    @SerialName("include_usage") val includeUsage: Boolean = true,
)

@Serializable
private data class ChatMessageDto(val role: String, val content: JsonElement) {
    fun text(): String = content.messageText()
}

/**
 * 从 OpenAI 兼容响应里提取文本。
 *
 * 大多数实现是 `content: "..."`，但也有实现返回数组（多模态格式）：
 * `[{type:"text", text:"..."}]`。同样一个字段在流式 delta 里也可能出现，
 * 只用 JsonPrimitive 判断会把这类响应当成空内容，误报「模型没有返回文本内容」。
 */
private fun JsonElement?.messageText(): String = when (this) {
    is JsonPrimitive -> contentOrNull.orEmpty()
    is JsonArray -> joinToString("") { it.messageText() }
    is JsonObject -> {
        val text = this["text"]?.messageText().orEmpty()
        if (text.isNotEmpty()) text else this["content"]?.messageText().orEmpty()
    }
    else -> ""
}

/** 把带图片的消息转换成 OpenAI 兼容的多模态 content 数组。 */
private fun List<PromptMessage>.toRequestMessages(): List<ChatMessageDto> = map { message ->
    val imageUrls = message.images.mapNotNull { encodeImage(it) }
    if (imageUrls.isEmpty()) {
        ChatMessageDto(message.role.wireValue, JsonPrimitive(message.content))
    } else {
        ChatMessageDto(
            role = message.role.wireValue,
            content = buildJsonArray {
                addJsonObject {
                    put("type", "text")
                    put("text", message.content.ifBlank { "请描述这些图片。" })
                }
                imageUrls.forEach { dataUrl ->
                    addJsonObject {
                        put("type", "image_url")
                        putJsonObject("image_url") { put("url", dataUrl) }
                    }
                }
            },
        )
    }
}

private fun encodeImage(path: String): String? {
    val file = File(path)
    if (!file.isFile) return null
    val mime = when (file.extension.lowercase()) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        else -> "image/jpeg"
    }
    return runCatching {
        "data:$mime;base64," + Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
    }.getOrNull()
}

@Serializable
private data class StreamResponse(
    val choices: List<StreamChoice> = emptyList(),
    val usage: UsageDto? = null,
    val error: ApiError? = null,
)

/**
 * 服务端返回的 token 用量。
 *
 * DeepSeek 用 prompt_cache_hit_tokens / prompt_cache_miss_tokens 表示缓存命中情况，
 * OpenAI 兼容实现则把命中数放在 prompt_tokens_details.cached_tokens 里，两种都接住。
 */
@Serializable
private data class UsageDto(
    @SerialName("prompt_tokens") val promptTokens: Int? = null,
    @SerialName("completion_tokens") val completionTokens: Int? = null,
    @SerialName("prompt_cache_hit_tokens") val cacheHitTokens: Int? = null,
    @SerialName("prompt_cache_miss_tokens") val cacheMissTokens: Int? = null,
    @SerialName("prompt_tokens_details") val promptTokensDetails: PromptTokensDetailsDto? = null,
) {
    fun toTokenUsage(): TokenUsage {
        val hit = cacheHitTokens ?: promptTokensDetails?.cachedTokens ?: 0
        val total = promptTokens ?: 0
        val miss = cacheMissTokens ?: (total - hit).coerceAtLeast(0)
        return TokenUsage(
            promptTokens = if (total > 0) total else hit + miss,
            completionTokens = completionTokens ?: 0,
            cacheHitTokens = hit,
            cacheMissTokens = miss,
        )
    }
}

@Serializable
private data class PromptTokensDetailsDto(
    @SerialName("cached_tokens") val cachedTokens: Int? = null,
)

@Serializable
private data class StreamChoice(
    val delta: Delta = Delta(),
    /** "stop" 正常结束；"length" 表示达到 max_tokens 被截断。 */
    @SerialName("finish_reason") val finishReason: String? = null,
)

@Serializable
private data class Delta(
    val content: JsonElement? = null,
    /**
     * DeepSeek 推理模型把思考过程放在这里（`reasoning_content`）。
     * 部分兼容实现用 `reasoning` 字段，一并接住。
     */
    @SerialName("reasoning_content") val reasoningContent: String? = null,
    val reasoning: String? = null,
) {
    /** content 可能是字符串，也可能是 [{type:"text", text:"..."}] 数组。 */
    val contentText: String
        get() = content.messageText()

    /** 两种字段名统一取值。 */
    val thinking: String?
        get() = reasoningContent?.takeIf { it.isNotEmpty() } ?: reasoning
}

@Serializable
private data class CompletionResponse(
    val choices: List<CompletionChoice> = emptyList(),
    val usage: UsageDto? = null,
    val error: ApiError? = null,
)

@Serializable
private data class CompletionChoice(val message: ChatMessageDto)

@Serializable
private data class ApiErrorResponse(val error: ApiError? = null)

@Serializable
private data class ApiError(val message: String)
