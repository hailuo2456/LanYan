package com.lanyan.chat.data.archive

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 聊天记录归档格式。
 *
 * 设计目标：
 * - 自描述：manifest 里带版本号与统计，导入时先校验再落库
 * - 不依赖数据库 schema：用独立 DTO 映射，将来 Room 改字段不会直接破坏老归档
 * - 路径可移植：所有文件引用改写成归档内相对路径，导入时再还原成本机绝对路径
 */
@Serializable
data class ArchiveManifest(
    @SerialName("format") val format: String = FORMAT_NAME,
    @SerialName("version") val version: Int = FORMAT_VERSION,
    @SerialName("exportedAt") val exportedAt: Long,
    @SerialName("appVersion") val appVersion: String,
    @SerialName("conversationCount") val conversationCount: Int,
    @SerialName("messageCount") val messageCount: Int,
    @SerialName("fileCount") val fileCount: Int,
) {
    companion object {
        const val FORMAT_NAME = "lanyan-chat-archive"
        const val FORMAT_VERSION = 1
    }
}

@Serializable
data class ArchiveMessage(
    @SerialName("id") val id: String,
    @SerialName("role") val role: String,
    @SerialName("content") val content: String,
    @SerialName("createdAt") val createdAt: Long,
    @SerialName("status") val status: String,
    @SerialName("errorText") val errorText: String? = null,
    @SerialName("usedMemoryIds") val usedMemoryIds: String = "",
    @SerialName("usedSummary") val usedSummary: Boolean = false,
    /** 归档内相对路径，形如 files/xxx.jpg；导出时由绝对路径改写而来。 */
    @SerialName("images") val images: List<String> = emptyList(),
    @SerialName("attachments") val attachments: List<String> = emptyList(),
    @SerialName("senderConversationId") val senderConversationId: String? = null,
    @SerialName("senderName") val senderName: String? = null,
    /** 思考过程（仅展示，不计入上下文）；旧归档缺省为空。 */
    @SerialName("reasoning") val reasoning: String = "",
    @SerialName("reasoningMillis") val reasoningMillis: Long = 0,
    /** 本轮请求的 token 用量；旧归档缺省为 0。 */
    @SerialName("promptTokens") val promptTokens: Int = 0,
    @SerialName("completionTokens") val completionTokens: Int = 0,
    /** 输入里命中硬盘缓存的 token 数。 */
    @SerialName("cacheHitTokens") val cacheHitTokens: Int = 0,
)

@Serializable
data class ArchiveConversation(
    @SerialName("id") val id: String,
    @SerialName("title") val title: String,
    @SerialName("createdAt") val createdAt: Long,
    @SerialName("updatedAt") val updatedAt: Long,
    @SerialName("summary") val summary: String = "",
    @SerialName("summarizedMessageCount") val summarizedMessageCount: Int = 0,
    /** 完整原文转录（旧版本只存文件；这里为空则导入后由文件/原文重建）。 */
    @SerialName("transcript") val transcript: String = "",
    /** 注入系统提示词的大纲上下文；旧归档缺省为空。 */
    @SerialName("outlinePrompt") val outlinePrompt: String = "",
    /** 历史提示词是否由用户手动改过；旧归档缺省为 false（自动生成）。 */
    @SerialName("outlinePromptCustom") val outlinePromptCustom: Boolean = false,
    @SerialName("autoTitled") val autoTitled: Boolean = false,
    @SerialName("aiAvatar") val aiAvatar: String? = null,
    @SerialName("userAvatar") val userAvatar: String? = null,
    @SerialName("systemPrompt") val systemPrompt: String? = null,
    @SerialName("isGroup") val isGroup: Boolean = false,
    @SerialName("memberIds") val memberIds: String = "",
    /** 模型配置 id 属于本机设置，跨设备没有意义，导入时一律清空。 */
    @SerialName("modelProfileId") val modelProfileId: String? = null,
    /** 会话级思考强度；旧归档缺省为空（沿用模型配置默认）。 */
    @SerialName("reasoningEffort") val reasoningEffort: String? = null,
    @SerialName("messages") val messages: List<ArchiveMessage> = emptyList(),
)

@Serializable
data class ArchiveDocument(
    @SerialName("conversations") val conversations: List<ArchiveConversation> = emptyList(),
)

/** 归档里出现过的文件，导出时由存储层负责真正拷贝。 */
data class ArchiveFileRef(
    val absolutePath: String,
    val archiveEntry: String,
)
