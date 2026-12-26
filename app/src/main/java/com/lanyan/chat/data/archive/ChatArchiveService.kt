package com.lanyan.chat.data.archive

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.room.Room
import androidx.room.withTransaction
import com.lanyan.chat.data.local.AttachmentStorage
import com.lanyan.chat.data.local.ConversationEntity
import com.lanyan.chat.data.local.LanYanDatabase
import com.lanyan.chat.data.local.MessageEntity
import com.lanyan.chat.data.local.MessageTextPacker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 聊天记录导出。
 *
 * 目标位置是系统「下载」目录。Android 10+ 用 MediaStore 写入（无需权限），
 * 9 及以下直接写公共目录（需要 READ/WRITE_EXTERNAL_STORAGE，
 * 已在调用方按版本请求）。
 */
class ChatExportService(
    private val context: Context,
    private val database: LanYanDatabase,
    private val appVersion: String,
) {

    suspend fun exportConversation(conversationId: String): String = withContext(Dispatchers.IO) {
        val conversation = database.conversationDao().get(conversationId)
            ?: error("找不到这个对话")
        // 分页读取：长会话一次性 SELECT * 会把全部正文物化进内存，导出反而最容易 OOM。
        val messages = loadAllMessages(conversationId)

        val refs = ArchiveMapper.collectFiles(conversation, messages)
        val imageEntries = refs.associate { it.absolutePath to it.archiveEntry }
        val archive = ArchiveMapper.toArchive(conversation, messages, imageEntries, imageEntries)
        val manifest = ArchiveManifest(
            exportedAt = System.currentTimeMillis(),
            appVersion = appVersion,
            conversationCount = 1,
            messageCount = messages.size,
            fileCount = refs.count { File(it.absolutePath).isFile },
        )

        val safeTitle = sanitize(conversation.title).ifBlank { "对话" }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val fileName = "澜言-$safeTitle-$stamp.zip"

        // 先写到缓存，再交给 MediaStore/文件系统落下，
        // 避免打包失败时在下载目录留下半截文件。
        val temp = File(context.cacheDir, "export-$stamp.zip")
        try {
            ArchivePackage.write(temp, manifest, archive, refs)
            publishToDownloads(fileName, temp)
        } finally {
            temp.delete()
        }
    }

    private fun publishToDownloads(fileName: String, source: File): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("无法在下载目录创建文件")
            resolver.openOutputStream(uri)?.use { output ->
                source.inputStream().use { it.copyTo(output) }
            } ?: error("无法写入下载目录")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return "下载/$fileName"
        }
        @Suppress("DEPRECATION")
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        dir.mkdirs()
        val target = File(dir, fileName)
        source.inputStream().use { input -> target.outputStream().use { input.copyTo(it) } }
        return target.absolutePath
    }

    /** 文件名里不能出现路径分隔符等字符，否则部分设备会创建失败。 */
    private fun sanitize(title: String): String = title
        .replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]"), "_")
        .trim()
        .take(40)

    private suspend fun loadAllMessages(conversationId: String): List<MessageEntity> {
        val dao = database.messageDao()
        val all = ArrayList<MessageEntity>()
        var cursor: MessageEntity? = null
        while (true) {
            val page = if (cursor == null) {
                dao.getRecentForConversation(conversationId, PAGE_SIZE)
            } else {
                dao.getBefore(conversationId, cursor.createdAt, cursor.id, PAGE_SIZE)
            }
            if (page.isEmpty()) break
            all.addAll(page)
            cursor = page.last()
            if (page.size < PAGE_SIZE) break
        }
        all.reverse()
        return all
    }

    private companion object {
        const val PAGE_SIZE = 80
    }
}

/**
 * 聊天记录导入。
 *
 * 默认作为「新会话」导入：换一个新的 conversationId，消息 id 也重建，
 * 这样同一份归档可以反复导入而不覆盖或撞主键。
 */
class ChatImportService(
    private val context: Context,
    private val database: LanYanDatabase,
) {

    data class ImportResult(
        val conversationId: String,
        val title: String,
        val messageCount: Int,
        val missingFiles: Int = 0,
    )

    suspend fun importArchive(uri: android.net.Uri): ImportResult = withContext(Dispatchers.IO) {
        val workDir = File(context.cacheDir, "import-${System.currentTimeMillis()}").apply { mkdirs() }
        // 附件的落点是应用私有目录，导入后要长期可读，因此单独存放
        val attachmentDir = File(context.filesDir, "attachments").apply { mkdirs() }
        try {
            val localZip = File(workDir, "archive.zip")
            context.contentResolver.openInputStream(uri)?.use { input ->
                localZip.outputStream().use { input.copyTo(it) }
            } ?: error("无法读取所选文件")

            val unpacked = ArchivePackage.unpack(localZip, File(workDir, "content"))

            val newId = java.util.UUID.randomUUID().toString()
            val failedCopies = java.util.Collections.synchronizedList(mutableListOf<String>())
            val (conversation, messages) = ArchiveMapper.toEntities(
                archive = unpacked.conversation,
                resolveFile = { entry ->
                    val source = unpacked.files[entry] ?: return@toEntities null
                    // 用随机 id 命名：同一毫秒内导入多个同名文件时不会互相覆盖，
                    // 复制失败时也不会留下半截文件。
                    val target = File(attachmentDir, "imp_${java.util.UUID.randomUUID()}_${source.name}")
                    runCatching {
                        source.copyTo(target, overwrite = false)
                        target.absolutePath
                    }.getOrElse {
                        runCatching { target.delete() }
                        failedCopies += source.name
                        null
                    }
                },
                newConversationId = newId,
            )

            val attachmentStorage = AttachmentStorage(context)
            val storedMessages = messages.map { message ->
                MessageTextPacker.packMessage(
                    message = message,
                    attachmentStorage = attachmentStorage,
                    replaceAutoAttachments = false,
                )
            }
            // 整个导入在一个事务里：中途失败不会留下半截会话。
            database.withTransaction {
                database.conversationDao().upsert(conversation)
                storedMessages.forEach { database.messageDao().upsert(it) }
            }
            ImportResult(newId, conversation.title, storedMessages.size, failedCopies.size)
        } finally {
            workDir.deleteRecursively()
        }
    }
}
