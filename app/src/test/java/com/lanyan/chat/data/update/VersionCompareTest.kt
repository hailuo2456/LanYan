package com.lanyan.chat.data.update

import org.junit.Assert.assertTrue
import org.junit.Test

class VersionCompareTest {

    @Test
    fun `newer patch version is detected`() {
        assertTrue(compareVersion("1.7.1", "1.7.0") > 0)
    }

    @Test
    fun `newer minor version is detected`() {
        assertTrue(compareVersion("1.8.0", "1.7.9") > 0)
    }

    @Test
    fun `newer major version is detected`() {
        assertTrue(compareVersion("2.0.0", "1.99.99") > 0)
    }

    @Test
    fun `same version is equal`() {
        assertTrue(compareVersion("1.7.0", "1.7.0") == 0)
    }

    @Test
    fun `older version is negative`() {
        assertTrue(compareVersion("1.6.9", "1.7.0") < 0)
    }

    /** `v` 前缀来自 GitHub tag，比较时应忽略。 */
    @Test
    fun `v prefix is ignored`() {
        assertTrue(compareVersion("v1.7.0", "1.7.0") == 0)
        assertTrue(compareVersion("v1.8.0", "v1.7.0") > 0)
    }

    /** 段数不同时短的补 0，`1.7` 与 `1.7.0` 视为同一版本。 */
    @Test
    fun `different segment counts are padded`() {
        assertTrue(compareVersion("1.7", "1.7.0") == 0)
        assertTrue(compareVersion("1.8", "1.7.0") > 0)
    }

    /** 预发布后缀不参与比较，避免把 1.8.0-beta 误判成比 1.8.0 新。 */
    @Test
    fun `prerelease suffix is ignored`() {
        assertTrue(compareVersion("1.8.0-beta", "1.8.0") == 0)
        assertTrue(compareVersion("1.8.0-beta", "1.7.0") > 0)
    }

    @Test
    fun `malformed segments fall back to zero`() {
        assertTrue(compareVersion("1.x.0", "1.0.0") == 0)
        assertTrue(compareVersion("", "1.0.0") < 0)
    }

    /** 数字比较不能按字符串比较：9 应小于 10。 */
    @Test
    fun `double digit segments compare numerically`() {
        assertTrue(compareVersion("1.10.0", "1.9.0") > 0)
    }
}
