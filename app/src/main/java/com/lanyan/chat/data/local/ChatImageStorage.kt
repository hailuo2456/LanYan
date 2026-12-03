package com.lanyan.chat.data.local

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import kotlin.random.Random

/**
 * 聊天图片存储：尽量保留原图字节，不做裁剪。
 * 只有 HEIC 等兼容性差的格式才转成高质量 JPEG。
 */
class ChatImageStorage(private val context: Context) {
    suspend fun importImage(uri: Uri): String = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri)?.lowercase(Locale.ROOT)
        val size = runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull() ?: -1L
        // 拿不到文件长度时（部分内容提供者如此）不能直接放行，否则 copyTo 无上限，
        // 超大文件会一次性撑爆内存。这里退化为「边写边数」，超过上限立即中止。
        require(size <= MAX_BYTES) { "图片不能超过 8 MB" }

        val directory = File(context.filesDir, "chat_images").apply { mkdirs() }
        val baseName = "img_${System.currentTimeMillis()}_${Random.nextInt(1000)}"
        val directExtension = when (mime) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "image/jpeg", "image/jpg" -> "jpg"
            else -> null
        }

        if (directExtension != null) {
            val destination = File(directory, "$baseName.$directExtension")
            try {
                resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destination).use { output ->
                        copyCapped(input, output, size >= 0)
                    }
                } ?: error("无法读取所选图片")
            } catch (error: Exception) {
                destination.delete()
                throw error
            }
            destination.absolutePath
        } else {
            // HEIC / HEIF / 未知格式：解码后转成高质量 JPEG，保证各模型服务都能识别
            val bitmap = loadSampledBitmap(context, uri, FALLBACK_MAX_SIZE)
                ?: error("无法读取所选图片，请重新选择")
            val destination = File(directory, "$baseName.jpg")
            try {
                FileOutputStream(destination).use { output ->
                    require(bitmap.compress(Bitmap.CompressFormat.JPEG, FALLBACK_QUALITY, output)) {
                        "图片保存失败"
                    }
                }
            } finally {
                bitmap.recycle()
            }
            destination.absolutePath
        }
    }

    fun remove(path: String?) {
        if (path.isNullOrBlank()) return
        val directory = File(context.filesDir, "chat_images")
        val candidate = File(path)
        if (candidate.parentFile?.canonicalPath == directory.canonicalPath) {
            candidate.delete()
        }
    }

    /**
     * 复制输入流并强制 8 MB 上限。
     * [sizeKnown] 为 false 表示前面没拿到可靠长度，此时必须逐块累计校验。
     */
    private fun copyCapped(input: InputStream, output: FileOutputStream, sizeKnown: Boolean) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_BYTES) error("图片不能超过 8 MB")
            output.write(buffer, 0, read)
        }
        if (!sizeKnown && total == 0L) error("无法读取所选图片")
    }

    private companion object {
        const val MAX_BYTES = 8L * 1024L * 1024L
        const val FALLBACK_MAX_SIZE = 2048
        const val FALLBACK_QUALITY = 92
    }
}
