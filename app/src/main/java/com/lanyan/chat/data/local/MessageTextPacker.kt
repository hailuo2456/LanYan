package com.lanyan.chat.data.local

import java.util.UUID

/**
 * 把超长的消息正文打包成附件。
 *
 * 发送、编辑、导入都先走这里，保证写入 messages 表的 content 不会撑爆 CursorWindow。
 * 返回（数据库里保存的短内容, 附件路径列表）。
 */
object MessageTextPacker {
    suspend fun pack(
        rawText: String,
        existingAttachmentPaths: String,
        attachmentStorage: AttachmentStorage,
        replaceAutoAttachments: Boolean,
    ): Pair<String, String> {
        val existing = existingAttachmentPaths.split('\n').filter { it.isNotBlank() }
        val auto = if (replaceAutoAttachments) {
            existing.filter { LongMessageText.isAutoAttachment(it) }
        } else {
            emptyList()
        }
        auto.forEach { attachmentStorage.remove(it) }
        val kept = existing.filterNot { it in auto }
        if (rawText.length <= LongMessageText.MAX_INLINE_CHARS) {
            return rawText to kept.joinToString("\n")
        }
        val fileName = "${LongMessageText.AUTO_ATTACHMENT_PREFIX}" +
            "${UUID.randomUUID().toString().take(8)}.txt"
        val saved = attachmentStorage.saveGeneratedText(fileName, rawText)
        return LongMessageText.preview(rawText) to (kept + saved.path).joinToString("\n")
    }

    suspend fun packMessage(
        message: MessageEntity,
        attachmentStorage: AttachmentStorage,
        replaceAutoAttachments: Boolean,
    ): MessageEntity {
        val (content, paths) = pack(
            rawText = message.content,
            existingAttachmentPaths = message.attachmentPaths,
            attachmentStorage = attachmentStorage,
            replaceAutoAttachments = replaceAutoAttachments,
        )
        // 思考过程只用于展示，同样要截断，避免导入的超长思考把 CursorWindow 撑爆。
        val reasoning = LongMessageText.clampReasoning(message.reasoning)
        if (content == message.content && paths == message.attachmentPaths && reasoning == message.reasoning) {
            return message
        }
        return message.copy(content = content, attachmentPaths = paths, reasoning = reasoning)
    }
}
