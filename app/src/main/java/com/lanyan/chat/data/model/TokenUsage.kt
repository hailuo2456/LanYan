package com.lanyan.chat.data.model

/**
 * 一轮请求的 token 用量。
 *
 * DeepSeek 的硬盘上下文缓存把命中部分按 0.02~0.04 元/百万 token 计费，
 * 未命中按 1~2 元/百万 —— 差约 50 倍。把这两个数字显示出来，
 * 才能分清「这次为什么贵」是缓存没命中，还是请求本身变长了。
 */
data class TokenUsage(
    /** 本次输入的 token 总数。 */
    val promptTokens: Int = 0,
    /** 本次输出的 token 数。 */
    val completionTokens: Int = 0,
    /** 输入里命中硬盘缓存的 token 数。 */
    val cacheHitTokens: Int = 0,
    /** 输入里没有命中缓存的 token 数。 */
    val cacheMissTokens: Int = 0,
) {
    /** 缓存命中率 0..1；服务端没给命中信息时为 null。 */
    val cacheHitRate: Float?
        get() {
            val total = cacheHitTokens + cacheMissTokens
            if (total <= 0) return null
            return cacheHitTokens.toFloat() / total
        }
}
