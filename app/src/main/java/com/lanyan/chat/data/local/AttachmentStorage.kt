package com.lanyan.chat.data.local

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.random.Random

/** 一个已导入的附件。 */
data class StoredAttachment(
    val path: String,
    val displayName: String,
    val sizeBytes: Long,
    val kind: AttachmentKind,
)

enum class AttachmentKind { TEXT, IMAGE, UNSUPPORTED }

/**
 * 附件存储与文本提取。
 *
 * 文本类文件（代码、日志、CSV、Markdown 等）会被复制到应用私有目录，
 * 发送时把内容按行截取注入 prompt。二进制文件（PDF/Office/压缩包）
 * 不在本机解析 —— 与其粗粒度猜格式，不如明确告诉用户不支持，
 * 避免把乱码塞进上下文浪费 Token。
 */
class AttachmentStorage(private val context: Context) {

    suspend fun import(uri: Uri): StoredAttachment = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val name = queryDisplayName(uri) ?: "未命名文件"
        val mime = resolver.getType(uri)?.lowercase(Locale.ROOT)
        val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

        val kind = classify(name, mime)
        if (kind == AttachmentKind.UNSUPPORTED) {
            error("暂不支持「$name」这类文件，可上传文本、代码或 CSV")
        }

        val declaredSize = runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull() ?: -1L
        val limit = if (kind == AttachmentKind.IMAGE) MAX_IMAGE_BYTES else MAX_TEXT_BYTES
        require(declaredSize <= limit) { "文件过大，上限 ${limit / 1024 / 1024} MB" }

        val directory = File(context.filesDir, "attachments").apply { mkdirs() }
        val safeExtension = extension.takeIf { it in TEXT_EXTENSIONS || it in IMAGE_EXTENSIONS }
        val base = "att_${System.currentTimeMillis()}_${Random.nextInt(1000)}"
        val destination = File(directory, if (safeExtension != null) "$base.$safeExtension" else base)

        var total = 0L
        try {
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destination).use { output ->
                    total = copyCapped(input, output, limit)
                }
            } ?: error("无法读取所选文件")
        } catch (error: Exception) {
            destination.delete()
            throw error
        }
        if (total == 0L) {
            destination.delete()
            error("文件是空的")
        }

        StoredAttachment(
            path = destination.absolutePath,
            displayName = name,
            sizeBytes = total,
            kind = kind,
        )
    }

    /**
     * 把一段过长的消息正文直接保存成附件文件（不经过系统文件选择器）。
     */
    suspend fun saveGeneratedText(displayName: String, text: String): StoredAttachment = withContext(Dispatchers.IO) {
        val directory = File(context.filesDir, "attachments").apply { mkdirs() }
        val safeName = displayName.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "长文本.txt" }
        val destination = File(directory, safeName)
        destination.writeText(text, Charsets.UTF_8)
        StoredAttachment(
            path = destination.absolutePath,
            displayName = destination.name,
            sizeBytes = destination.length(),
            kind = AttachmentKind.TEXT,
        )
    }

    fun remove(path: String?) {
        if (path.isNullOrBlank()) return
        val directory = File(context.filesDir, "attachments")
        val candidate = File(path)
        if (candidate.parentFile?.canonicalPath == directory.canonicalPath) {
            candidate.delete()
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()

    private fun copyCapped(input: InputStream, output: FileOutputStream, limit: Long): Long {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) error("文件过大，上限 ${limit / 1024 / 1024} MB")
            output.write(buffer, 0, read)
        }
        return total
    }

    private companion object {
        const val MAX_TEXT_BYTES = 3L * 1024L * 1024L
        const val MAX_IMAGE_BYTES = 8L * 1024L * 1024L

        val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif")

        val TEXT_EXTENSIONS = setOf(
            "txt", "md", "markdown", "csv", "tsv", "json", "jsonl", "xml", "yaml", "yml",
            "ini", "conf", "cfg", "properties", "log", "sql", "sh", "bat", "ps1",
            "kt", "java", "py", "js", "ts", "jsx", "tsx", "c", "h", "cpp", "hpp", "cs",
            "go", "rs", "rb", "php", "swift", "dart", "lua", "r", "m", "scala", "vue",
            "html", "htm", "css", "scss", "less", "gradle", "kts", "toml", "dockerfile",
        )

        val TEXT_MIME_PREFIXES = listOf("text/")
        val TEXT_MIME_SUFFIXES = listOf(
            "/json", "/xml", "/yaml", "/x-yaml", "/javascript", "/x-sh", "/x-python",
            "/x-java-source", "/x-c", "/x-c++src", "/csv", "/x-httpd-php", "/sql",
        )

        fun classify(name: String, mime: String?): AttachmentKind {
            val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            if (extension in IMAGE_EXTENSIONS || mime?.startsWith("image/") == true) {
                return AttachmentKind.IMAGE
            }
            if (extension in TEXT_EXTENSIONS) return AttachmentKind.TEXT
            if (mime != null) {
                if (TEXT_MIME_PREFIXES.any { mime.startsWith(it) }) return AttachmentKind.TEXT
                if (TEXT_MIME_SUFFIXES.any { mime.endsWith(it) }) return AttachmentKind.TEXT
            }
            // 没有扩展名但内容像文本（例如 Dockerfile、Makefile）时按文本处理
            if (extension.isEmpty() && name.isNotBlank()) {
                return if (name.lowercase(Locale.ROOT) in TEXT_FILENAMES) AttachmentKind.TEXT else AttachmentKind.UNSUPPORTED
            }
            return AttachmentKind.UNSUPPORTED
        }

        val TEXT_FILENAMES = setOf(
            "dockerfile", "makefile", "readme", "license", "changelog", "gemfile", "procfile",
        )
    }
}

/**
 * 把文件字节解码成文本，尽力而为地识别编码。
 *
 * 顺序：BOM → 严格 UTF-8 → GB18030（覆盖简体中文旧文件）→ 宽松 UTF-8。
 * 中文环境里 GBK/GB18030 编码的 txt、csv 很常见，直接按 UTF-8 读会全是乱码。
 */
fun decodeText(bytes: ByteArray): String {
    if (bytes.isEmpty()) return ""
    // UTF-8 BOM
    if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
        return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
    }
    // UTF-16 BOM
    if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
        return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
    }
    if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
        return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
    }
    // 严格 UTF-8：有非法序列就说明不是 UTF-8
    val strictUtf8 = runCatching {
        StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    }.getOrNull()
    if (strictUtf8 != null) {
        // 严格 UTF-8 通过时也可能是纯 ASCII，那就直接用它
        if (strictUtf8.any { it.code > 0x7F }) return strictUtf8
        return strictUtf8
    }
    // 退到 GB18030（GBK 的超集），中文旧文件常见
    val gb = runCatching { String(bytes, charset("GB18030")) }.getOrNull()
    if (gb != null && gb.none { it == '\uFFFD' }) return gb
    // 最后兜底：宽松 UTF-8，非法字节替换成 �
    return String(bytes, StandardCharsets.UTF_8)
}

/** 判断字节里是否含有明显是二进制的控制字符，用来拒绝伪装成 txt 的二进制文件。 */
fun looksBinary(bytes: ByteArray): Boolean {
    if (bytes.isEmpty()) return false
    val sample = bytes.take(4096)
    if (sample.contains(0.toByte())) return true
    var suspicious = 0
    for (byte in sample) {
        val value = byte.toInt() and 0xFF
        // 允许常见的空白控制符
        if (value < 0x09 || (value in 0x0E..0x1F) || value == 0x7F) suspicious++
    }
    return suspicious > sample.size / 20
}
