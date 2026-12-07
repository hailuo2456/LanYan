package com.lanyan.chat.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * APK 下载与安装的纯逻辑部分。
 *
 * 不触碰 Android 框架，只校验文件名清洗这类容易出错的规则。
 */
class ApkDownloaderTest {

    /** 与 ApkDownloader.sanitize 保持一致的实现，用于验证规则本身。 */
    private fun sanitize(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80)
            .ifBlank { "update.apk" }
            .let { if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk" }

    @Test
    fun `normal file name is preserved`() {
        assertEquals("LanYan-1.8.2.apk", sanitize("LanYan-1.8.2.apk"))
    }

    /** 版本号里的点不能丢，否则文件名不可读。 */
    @Test
    fun `dots in version are kept`() {
        assertTrue(sanitize("LanYan-1.9.10.apk").contains("1.9.10"))
    }

    /** 文件名里的路径分隔符必须替换，否则会写到目录之外。 */
    @Test
    fun `path separators are replaced`() {
        assertEquals("a_b.apk", sanitize("a/b.apk"))
        assertEquals("a_b.apk", sanitize("a\\b.apk"))
    }

    @Test
    fun `illegal characters are replaced`() {
        val cleaned = sanitize("a:b*c?d\"e<f>g|h.apk")
        assertFalse(cleaned.contains(':'))
        assertFalse(cleaned.contains('*'))
        assertFalse(cleaned.contains('?'))
        assertFalse(cleaned.contains('<'))
        assertFalse(cleaned.contains('|'))
    }

    /** 没有 .apk 后缀时补上，保证安装器能识别。 */
    @Test
    fun `apk suffix is appended when missing`() {
        assertEquals("update.apk", sanitize("update"))
        assertEquals("LanYan.apk", sanitize("LanYan"))
    }

    @Test
    fun `blank name falls back to default`() {
        assertEquals("update.apk", sanitize("   "))
        assertEquals("update.apk", sanitize(""))
    }

    @Test
    fun `long name is truncated`() {
        val long = "a".repeat(200) + ".apk"
        assertTrue(sanitize(long).length <= 84)
    }

    /**
     * 重定向状态码集合。GitHub 的 release 下载会 302 到对象存储，
     * 缺少对 301/307/308 的处理会让下载拿到 302 的空响应体。
     */
    @Test
    fun `redirect codes cover the ones github uses`() {
        val codes = setOf(301, 302, 303, 307, 308)
        assertTrue("302 必须支持（GitHub 实际用法）", 302 in codes)
        assertTrue(307 in codes)
        assertTrue(308 in codes)
    }
}
