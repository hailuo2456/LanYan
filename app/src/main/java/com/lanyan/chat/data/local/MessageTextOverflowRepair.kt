package com.lanyan.chat.data.local

/**
 * 把 message_overflow 里的超长正文转成附件文件。
 *
 * 数据库迁移只负责把超大 content 挪出 messages 表，避免 CursorWindow 崩溃；
 * 真正的文件写入放在这里，启动时后台执行，失败下次还会重试。
 */
class MessageTextOverflowRepair(
    private val messageDao: MessageDao,
    private val writeAttachment: suspend (fileName: String, text: String) -> String,
    private val removeAttachment: suspend (path: String) -> Unit = {},
) {
    suspend fun convertPending() {
        messageDao.overflowMessageIds().forEach { id ->
            runCatching { convert(id) }
        }
    }

    private suspend fun convert(id: String) {
        val length = messageDao.overflowLength(id)
        if (length == null) {
            messageDao.deleteOverflow(id)
            return
        }
        val preview = messageDao.overflowSlice(id, 1, PREVIEW_CHARS).orEmpty()
        val current = messageDao.contentOf(id)
        if (current == null) {
            // 消息已经不存在了
            messageDao.deleteOverflow(id)
            return
        }
        val expected = preview + LongMessageText.NOTE_TRANSFERRING
        if (current != expected) {
            // 期间被编辑过，旧的溢出内容作废
            messageDao.deleteOverflow(id)
            return
        }

        val full = readAll(id, length)
        val fileName = "${LongMessageText.AUTO_ATTACHMENT_PREFIX}${id.take(12)}.txt"
        val path = writeAttachment(fileName, full)
        val existing = messageDao.attachmentPathsOf(id).orEmpty()
        val paths = existing.split('\n').filter { it.isNotBlank() }.toMutableList()
        val added = path !in paths
        if (added) paths += path

        val updated = messageDao.replaceMessageTextIfUnchanged(
            id = id,
            expectedContent = expected,
            content = preview + LongMessageText.NOTE_SAVED,
            attachmentPaths = paths.joinToString("\n"),
        )
        if (updated == 0 && added) {
            // 写入期间被编辑了，清理刚生成的附件
            runCatching { removeAttachment(path) }
        }
        messageDao.deleteOverflow(id)
    }

    private suspend fun readAll(id: String, length: Int): String {
        val builder = StringBuilder()
        var start = 1
        while (start <= length) {
            val chunk = messageDao.overflowSlice(id, start, CHUNK_CHARS) ?: break
            if (chunk.isEmpty()) break
            builder.append(chunk)
            start += CHUNK_CHARS
        }
        return builder.toString()
    }

    private companion object {
        const val CHUNK_CHARS = 50_000
        const val PREVIEW_CHARS = 500
    }
}
