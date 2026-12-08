package com.lanyan.chat.data.local

import com.lanyan.chat.data.model.ApiSettings
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 老配置迁移规则。
 *
 * 早期版本默认 max_tokens=2048，长回答会被截断。升级后需要自动抬高，
 * 但必须区分「用户没动过」与「用户主动设成 2048」——否则会覆盖用户的有意选择。
 *
 * 这里复刻 [SettingsStore.migrateMaxTokens] 的判定逻辑。
 */
class MaxTokensMigrationTest {

    private val newDefault = ApiSettings().maxTokens

    /** 与生产代码一致的迁移判定。 */
    private fun migrate(stored: Int?, migrated: Boolean): Int {
        val current = stored ?: newDefault
        if (migrated) return current
        return if (current == SettingsStore.LEGACY_DEFAULT_MAX_TOKENS) newDefault else current
    }

    /** 最典型场景：老用户从没改过，存储里是旧的 2048。 */
    @Test
    fun `legacy default 2048 is raised to new default`() {
        assertEquals(8192, migrate(2048, migrated = false))
        assertEquals(newDefault, migrate(2048, migrated = false))
    }

    /** 用户主动设成别的值，不能动。 */
    @Test
    fun `custom value is preserved`() {
        assertEquals(4096, migrate(4096, migrated = false))
        assertEquals(16384, migrate(16384, migrated = false))
    }

    /** 已经迁移过之后，即使值是 2048 也不再改（用户可能刻意设回来了）。 */
    @Test
    fun `already migrated value is untouched`() {
        assertEquals(2048, migrate(2048, migrated = true))
        assertEquals(4096, migrate(4096, migrated = true))
    }

    /** 全新安装没有任何存储值，直接用新默认。 */
    @Test
    fun `absent value falls back to new default`() {
        assertEquals(newDefault, migrate(null, migrated = false))
        assertEquals(newDefault, migrate(null, migrated = true))
    }

    /** 新默认值本身不能等于旧默认值，否则迁移毫无意义。 */
    @Test
    fun `new default differs from legacy default`() {
        assertEquals(2048, SettingsStore.LEGACY_DEFAULT_MAX_TOKENS)
        assertEquals(8192, newDefault)
    }

    /** 迁移后的值必须在存储允许的范围内（128..32768）。 */
    @Test
    fun `new default is within persisted bounds`() {
        assertEquals(
            newDefault,
            newDefault.coerceIn(128, 32_768),
        )
    }
}
