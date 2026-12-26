package com.lanyan.chat.data.update

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * 下载新版本 APK。
 *
 * 下载到应用外部私有目录（`getExternalFilesDir`）：FileProvider 能直接授权给
 * 系统安装器读取，也不需要存储权限。
 *
 * 用 GitHub 的下载直链，跟随重定向（assets 会 302 到 objects.githubusercontent.com）。
 */
class ApkDownloader(private val context: Context) {

    /** 下载进度回调：已下载字节数 / 总字节数（总长度未知时为 -1）。 */
    suspend fun download(
        url: String,
        fileName: String,
        onProgress: (downloaded: Long, total: Long) -> Unit = { _, _ -> },
    ): File = withContext(Dispatchers.IO) {
        val directory = apkDirectory(context)
        // 先写临时文件，成功后再改名，避免半截文件被当成完整包安装
        val target = File(directory, sanitize(fileName))
        val temp = File(directory, target.name + ".part")
        if (temp.exists()) temp.delete()

        val connection = openFollowingRedirects(url, 0)
        try {
            val status = connection.responseCode
            if (status !in 200..299) throw IOException("下载失败（HTTP $status）")
            val total = connection.contentLengthLong
            var downloaded = 0L
            val buffer = ByteArray(16 * 1024)
            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        downloaded += read
                        if (downloaded > MAX_BYTES) throw IOException("安装包异常大，已中止")
                        output.write(buffer, 0, read)
                        onProgress(downloaded, total)
                    }
                }
            }
            if (downloaded == 0L) throw IOException("下载内容为空")
            // APK 是 ZIP：检查魔数，避免把 release 网页（HTML）当安装包保存。
            val magic = ByteArray(4)
            val magicRead = temp.inputStream().use { it.read(magic) }
            if (magicRead < 4 || magic[0] != 0x50.toByte() || magic[1] != 0x4B.toByte() ||
                magic[2] != 0x03.toByte() || magic[3] != 0x04.toByte()
            ) {
                throw IOException("下载内容不是有效的 APK 安装包")
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            target
        } catch (error: Exception) {
            temp.delete()
            throw when (error) {
                is IOException -> error
                else -> IOException("下载失败：${error.message ?: "未知错误"}")
            }
        } finally {
            connection.disconnect()
        }
    }

    /**
     * GitHub 的 asset 下载会 302 到对象存储。
     * HttpURLConnection 默认不跨协议跟随，这里手动处理，避免拿到 302 的 HTML。
     */
    private fun openFollowingRedirects(url: String, depth: Int): HttpURLConnection {
        if (depth > MAX_REDIRECTS) throw IOException("重定向次数过多")
        requireSafeUrl(url)
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "LanYan-Android")
            setRequestProperty("Accept", "application/vnd.android.package-archive,*/*")
        }
        val status = connection.responseCode
        if (status in REDIRECT_CODES) {
            val location = connection.getHeaderField("Location")
            connection.disconnect()
            if (location.isNullOrBlank()) throw IOException("重定向地址缺失")
            // 相对 Location 也要能解析；并且每一跳都会重新校验是否 HTTPS + GitHub 域名。
            return openFollowingRedirects(URL(URL(url), location).toString(), depth + 1)
        }
        return connection
    }

    /** 只允许 HTTPS，且域名必须是 GitHub 或其下载用的 githubusercontent 子域。 */
    private fun requireSafeUrl(url: String) {
        val uri = runCatching { java.net.URI(url) }.getOrNull()
            ?: throw IOException("下载地址无效")
        if (!"https".equals(uri.scheme, ignoreCase = true)) {
            throw IOException("下载地址必须使用 HTTPS")
        }
        val host = uri.host?.lowercase() ?: throw IOException("下载地址无效")
        val allowed = host == "github.com" || host.endsWith(".githubusercontent.com")
        if (!allowed) throw IOException("下载地址不是 GitHub 域名，已拒绝")
    }

    /** 清理旧的安装包，避免长期占用空间。 */
    fun cleanup() {
        runCatching {
            apkDirectory(context).listFiles()?.forEach { it.delete() }
        }
    }

    private fun sanitize(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80)
            .ifBlank { "update.apk" }
            .let { if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk" }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 20_000
        const val READ_TIMEOUT_MS = 60_000
        const val MAX_REDIRECTS = 5
        /** 安装包上限，防止异常响应把存储写满。 */
        const val MAX_BYTES = 200L * 1024L * 1024L
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

        fun apkDirectory(context: Context): File {
            val base = context.getExternalFilesDir("updates")
                ?: File(context.filesDir, "updates")
            return base.apply { mkdirs() }
        }
    }
}
