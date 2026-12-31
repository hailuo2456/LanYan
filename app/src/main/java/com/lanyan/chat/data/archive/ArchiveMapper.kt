package com.lanyan.chat.data.archive

import com.lanyan.chat.data.local.ConversationEntity
import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.model.DeliveryStatus
import com.lanyan.chat.data.model.MessageRole

/**
 * 实体与归档 DTO 之间的转换（纯函数，便于单测）。
 *
 * 文件路径不在这里改写成本机路径 —— 转换只做数据映射，
 * 路径改写由导出/导入流程各自处理，避免把 IO 混进可测逻辑。
 */
object ArchiveMapper {

    fun toArchive(
        conversation: ConversationEntity,
        messages: List<MessageEntity>,
        imageEntries: Map<String, String>,
        attachmentEntries: Map<String, String>,
    ): ArchiveConversation = ArchiveConversation(
        id = conversation.id,
        title = conversation.title,
        createdAt = conversation.createdAt,
        updatedAt = conversation.updatedAt,
        summary = conversation.summary,
        summarizedMessageCount = conversation.summarizedMessageCount,
        transcript = conversation.transcript,
        outlinePrompt = conversation.outlinePrompt,
        outlinePromptCustom = conversation.outlinePromptCustom,
        autoTitled = conversation.autoTitled,
        aiAvatar = conversation.aiAvatarPath?.let { imageEntries[it] ?: it },
        userAvatar = conversation.userAvatarPath?.let { imageEntries[it] ?: it },
        systemPrompt = conversation.systemPrompt,
        isGroup = conversation.isGroup,
        memberIds = conversation.memberIds,
        modelProfileId = conversation.modelProfileId,
        reasoningEffort = conversation.reasoningEffort,
        messages = messages.map { message ->
            ArchiveMessage(
                id = message.id,
                role = message.role.name,
                content = message.content,
                createdAt = message.createdAt,
                status = message.status.name,
                errorText = message.errorText,
                usedMemoryIds = message.usedMemoryIds,
                usedSummary = message.usedSummary,
                images = message.imagePaths
                    .split('\n')
                    .filter { it.isNotBlank() }
                    .map { imageEntries[it] ?: it },
                attachments = message.attachmentPaths
                    .split('\n')
                    .filter { it.isNotBlank() }
                    .map { attachmentEntries[it] ?: it },
                senderConversationId = message.senderConversationId,
                senderName = message.senderName,
                reasoning = message.reasoning,
                reasoningMillis = message.reasoningMillis,
                promptTokens = message.promptTokens,
                completionTokens = message.completionTokens,
                cacheHitTokens = message.cacheHitTokens,
            )
        },
    )

    /**
     * 还原成实体。
     *
     * [resolveFile] 负责把归档内相对路径换成本机绝对路径；
     * [newConversationId] 用于「作为新会话导入」，避免覆盖已有记录。
     */
    fun toEntities(
        archive: ArchiveConversation,
        resolveFile: (String) -> String?,
        newConversationId: String? = null,
        newMessageIds: Boolean = true,
        clearModelProfile: Boolean = true,
    ): Pair<ConversationEntity, List<MessageEntity>> {
        val conversationId = newConversationId ?: archive.id
        val conversation = ConversationEntity(
            id = conversationId,
            title = archive.title,
            createdAt = archive.createdAt,
            updatedAt = archive.updatedAt,
            summary = archive.summary,
            summarizedMessageCount = archive.summarizedMessageCount,
            transcript = archive.transcript,
            outlinePrompt = archive.outlinePrompt,
            outlinePromptCustom = archive.outlinePromptCustom,
            autoTitled = archive.autoTitled,
            aiAvatarPath = archive.aiAvatar?.let(resolveFile),
            userAvatarPath = archive.userAvatar?.let(resolveFile),
            systemPrompt = archive.systemPrompt,
            isGroup = archive.isGroup,
            memberIds = archive.memberIds,
            modelProfileId = if (clearModelProfile) null else archive.modelProfileId,
            reasoningEffort = archive.reasoningEffort,
        )
        val messages = archive.messages.mapIndexed { index, message ->
            MessageEntity(
                // 群组消息靠 senderConversationId 关联成员，导入后成员 id 已变，这里保留原值：
                // 找不到对应会话时 UI 会退化为显示 senderName，不会崩。
                id = if (newMessageIds) "$conversationId-m$index" else message.id,
                conversationId = conversationId,
                role = parseRole(message.role),
                content = message.content,
                createdAt = message.createdAt,
                status = parseStatus(message.status),
                errorText = message.errorText,
                usedMemoryIds = message.usedMemoryIds,
                usedSummary = message.usedSummary,
                imagePaths = message.images.mapNotNull(resolveFile).joinToString("\n"),
                attachmentPaths = message.attachments.mapNotNull(resolveFile).joinToString("\n"),
                senderConversationId = message.senderConversationId,
                senderName = message.senderName,
                reasoning = message.reasoning,
                reasoningMillis = message.reasoningMillis,
                promptTokens = message.promptTokens,
                completionTokens = message.completionTokens,
                cacheHitTokens = message.cacheHitTokens,
            )
        }
        return conversation to messages
    }

    /** 未知枚举值退化到安全默认，避免老归档或手改文件导致导入崩溃。 */
    private fun parseRole(raw: String): MessageRole =
        MessageRole.entries.firstOrNull { it.name == raw.uppercase() } ?: MessageRole.USER

    private fun parseStatus(raw: String): DeliveryStatus =
        DeliveryStatus.entries.firstOrNull { it.name == raw.uppercase() } ?: DeliveryStatus.COMPLETE

    /** 从归档里收集所有需要打包的文件引用。 */
    fun collectFiles(
        conversation: ConversationEntity,
        messages: List<MessageEntity>,
    ): List<ArchiveFileRef> {
        val result = mutableListOf<ArchiveFileRef>()
        fun add(path: String?, prefix: String) {
            if (path.isNullOrBlank()) return
            if (result.any { it.absolutePath == path }) return
            val name = java.io.File(path).name
            // 不同目录下可能有同名文件；只按 basename 命名会产生重复 ZIP 条目，
            // ZipOutputStream 会直接抛 duplicate entry 让整次导出失败。加序号保证唯一。
            result += ArchiveFileRef(path, "$prefix/${result.size}_$name")
        }
        add(conversation.aiAvatarPath, "files")
        add(conversation.userAvatarPath, "files")
        messages.forEach { message ->
            message.imagePaths.split('\n').filter { it.isNotBlank() }.forEach { add(it, "files") }
            message.attachmentPaths.split('\n').filter { it.isNotBlank() }.forEach { add(it, "files") }
        }
        return result
    }
}
