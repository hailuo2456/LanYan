package com.lanyan.chat.data.local

import android.content.Context
import java.io.File

/**
 * 会话原文转录的存储。
 *
 * 转录可能很长，直接存在 conversations 表里会撑爆 SQLite CursorWindow
 * （会话列表查询是 SELECT *），导致应用启动闪退。因此完整转录放到应用
 * 私有目录的文件里；数据库只保存大纲和注入系统提示词的节选。
 */
interface OutlineTranscriptStore {
    fun write(conversationId: String, text: String)
    fun read(conversationId: String): String?
    fun delete(conversationId: String)
    fun exists(conversationId: String): Boolean = read(conversationId) != null
}

class FileOutlineTranscriptStore(context: Context) : OutlineTranscriptStore {
    private val directory = File(context.applicationContext.filesDir, "outline_transcripts")

    private fun fileFor(conversationId: String): File {
        val safeId = conversationId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
            .ifBlank { "conversation" }
        return File(directory, "$safeId.txt")
    }

    override fun write(conversationId: String, text: String) {
        directory.mkdirs()
        fileFor(conversationId).writeText(text, Charsets.UTF_8)
    }

    override fun read(conversationId: String): String? {
        val file = fileFor(conversationId)
        if (!file.exists()) return null
        return runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
    }

    override fun exists(conversationId: String): Boolean = fileFor(conversationId).exists()

    override fun delete(conversationId: String) {
        fileFor(conversationId).delete()
    }
}
