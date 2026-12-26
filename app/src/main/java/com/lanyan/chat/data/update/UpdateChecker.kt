package com.lanyan.chat.data.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * 检查更新。
 *
 * 走 GitHub 的公开 Releases API（无需 token）：
 * `GET https://api.github.com/repos/hailuo2456/LanYan/releases/latest`
 *
 * 只做「检查 + 跳转下载页」，不做应用内静默安装 —— 那需要在 Android 上申请
 * `REQUEST_INSTALL_PACKAGES` 并处理各厂商的安装拦截，风险与复杂度都不值得，
 * 交给系统浏览器下载 APK 由用户确认更稳妥。
 */
class UpdateChecker(
    private val currentVersionName: String,
    private val repoOwner: String = "hailuo2456",
    private val repoName: String = "LanYan",
) {
    companion object {
        private const val TIMEOUT_MS = 15_000
        private const val MAX_BYTES = 512 * 1024
    }

    @Serializable
    private data class ReleaseInfo(
        @SerialName("tag_name") val tagName: String = "",
        @SerialName("name") val name: String = "",
        @SerialName("body") val body: String = "",
        @SerialName("html_url") val htmlUrl: String = "",
        @SerialName("published_at") val publishedAt: String = "",
        @SerialName("assets") val assets: List<Asset> = emptyList(),
    )

    @Serializable
    private data class Asset(
        @SerialName("name") val name: String = "",
        @SerialName("browser_download_url") val downloadUrl: String = "",
    )

    data class UpdateResult(
        val latestVersion: String,
        val releaseName: String,
        val releaseNotes: String,
        val releasePageUrl: String,
        /** APK 直链；没有 APK 资产时为空（不再拿 release 网页冒充安装包）。 */
        val downloadUrl: String,
        val hasUpdate: Boolean,
        /** 该版本是否附带 .apk 资产。 */
        val hasApkAsset: Boolean = false,
    )

    /**
     * 查询最新版本并和 [currentVersionName] 比较。
     *
     * 网络失败抛 IOException，由调用方决定如何提示。
     */
    suspend fun check(): UpdateResult = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val url = URL("https://api.github.com/repos/$repoOwner/$repoName/releases/latest")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Accept", "application/vnd.github+json")
            // GitHub API 要求带 User-Agent，否则回 403
            setRequestProperty("User-Agent", "LanYan-Android/$currentVersionName")
        }
        try {
            val status = connection.responseCode
            if (status == 404) throw IOException("仓库还没有发布任何版本")
            if (status == 403) throw IOException("请求过于频繁，请稍后再试")
            if (status !in 200..299) throw IOException("GitHub 返回 HTTP $status")
            val bytes = connection.inputStream.use { readCapped(it) }
            val json = String(bytes, Charsets.UTF_8)
            val info = Json { ignoreUnknownKeys = true }
                .decodeFromString(ReleaseInfo.serializer(), json)

            val latest = info.tagName.removePrefix("v").trim()
            val apk = info.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true) && it.downloadUrl.startsWith("https://")
            }
            UpdateResult(
                latestVersion = latest.ifBlank { info.tagName },
                releaseName = info.name.ifBlank { "澜言 v$latest" },
                releaseNotes = info.body.trim(),
                releasePageUrl = info.htmlUrl,
                downloadUrl = apk?.downloadUrl.orEmpty(),
                hasUpdate = compareVersion(latest, currentVersionName) > 0,
                hasApkAsset = apk != null,
            )
        } catch (error: java.net.SocketTimeoutException) {
            throw IOException("连接超时，请检查网络")
        } catch (error: java.net.UnknownHostException) {
            throw IOException("无法连接 GitHub，请检查网络或代理")
        } finally {
            connection.disconnect()
        }
    }

    private fun readCapped(stream: java.io.InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            total += read
            require(total <= MAX_BYTES) { "响应过大" }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}

/**
 * 比较版本号，返回 >0 表示 [candidate] 更新。
 *
 * 只比较数字段（1.7.0 → [1,7,0]），忽略 `-beta` 之类的后缀：
 * 预发布标记的语义需要人工判断，机械比较容易误报。
 * 段数不同时短的一方补 0，因此 `1.7` 与 `1.7.0` 视为相等。
 */
fun compareVersion(candidate: String, current: String): Int {
    fun parts(value: String): List<Int> = value
        .removePrefix("v")
        .substringBefore('-')
        .substringBefore('+')
        .split('.')
        .map { segment -> segment.filter { it.isDigit() }.toIntOrNull() ?: 0 }

    val left = parts(candidate)
    val right = parts(current)
    val size = maxOf(left.size, right.size)
    for (index in 0 until size) {
        val a = left.getOrElse(index) { 0 }
        val b = right.getOrElse(index) { 0 }
        if (a != b) return a - b
    }
    return 0
}
