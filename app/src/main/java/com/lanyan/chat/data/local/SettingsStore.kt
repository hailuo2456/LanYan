package com.lanyan.chat.data.local

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.lanyan.chat.data.model.ApiSettings
import com.lanyan.chat.data.model.AvatarSettings
import com.lanyan.chat.data.model.ColorSourceOption
import com.lanyan.chat.data.model.ModelProfile
import com.lanyan.chat.data.model.ReasoningEffort
import com.lanyan.chat.data.model.ReasoningStyle
import com.lanyan.chat.data.model.ThemeMode
import com.lanyan.chat.data.model.ThemeStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val Context.settingsDataStore by preferencesDataStore(name = "app_settings")

@Serializable
private data class StoredModelProfile(
    val id: String,
    val slot: Int,
    val baseUrl: String,
    val modelName: String,
    /** 旧版本没有这两个字段，缺省即可兼容，不需要迁移。 */
    val reasoningEffort: String? = null,
    val reasoningStyle: String? = null,
)

private val settingsJson = Json { ignoreUnknownKeys = true }

data class SuggestionCache(
    val items: List<String>,
    val generatedAt: Long,
    val messageCount: Int,
)

class SettingsStore(private val context: Context) {

    companion object {
        /** 早期版本的默认 max_tokens，用于识别「用户没动过」。 */
        const val LEGACY_DEFAULT_MAX_TOKENS = 2048
    }
    private val securePreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "secure_api_settings",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    val settings: Flow<ApiSettings> = context.settingsDataStore.data.map { values ->
        val storedProfiles = values[Keys.MODEL_PROFILES]?.let { raw ->
            runCatching {
                settingsJson.decodeFromString(ListSerializer(StoredModelProfile.serializer()), raw)
            }.getOrNull()
        }.orEmpty()
        val profiles = storedProfiles.map { stored ->
            ModelProfile(
                id = stored.id,
                slot = stored.slot,
                baseUrl = stored.baseUrl,
                apiKey = secureString(profileKey(stored.id)),
                modelName = stored.modelName,
                reasoningEffort = stored.reasoningEffort
                    ?.let { raw -> ReasoningEffort.entries.firstOrNull { it.name == raw } }
                    ?: ReasoningEffort.DEFAULT,
                reasoningStyle = stored.reasoningStyle
                    ?.let { raw -> ReasoningStyle.entries.firstOrNull { it.name == raw } }
                    ?: ReasoningStyle.AUTO,
            )
        }
        ApiSettings(
            baseUrl = values[Keys.BASE_URL] ?: ApiSettings().baseUrl,
            apiKey = secureString(Keys.API_KEY_SECURE),
            model = values[Keys.MODEL] ?: ApiSettings().model,
            systemPrompt = values[Keys.SYSTEM_PROMPT] ?: ApiSettings().systemPrompt,
            temperature = values[Keys.TEMPERATURE] ?: ApiSettings().temperature,
            // 老配置迁移：早期默认 2048 太小会让长回答被截断。
            // 用「迁移标记」区分「用户没动过」和「用户主动设成 2048」——
            // 只在前者情况下抬到新默认值，避免改动用户的有意选择。
            maxTokens = migrateMaxTokens(values[Keys.MAX_TOKENS], values[Keys.MAX_TOKENS_MIGRATED] ?: false),
            contextMessages = values[Keys.CONTEXT_MESSAGES] ?: ApiSettings().contextMessages,
            memoryEnabled = values[Keys.MEMORY_ENABLED] ?: true,
            autoOrganizeMemory = values[Keys.AUTO_MEMORY] ?: true,
            themeMode = values[Keys.THEME_MODE]?.let { stored ->
                ThemeMode.entries.firstOrNull { it.name == stored }
            } ?: ThemeMode.SYSTEM,
            themeStyle = values[Keys.THEME_STYLE]?.let { stored ->
                ThemeStyle.entries.firstOrNull { it.name == stored }
            } ?: ThemeStyle.LANYAN,
            customThemeJson = values[Keys.CUSTOM_THEME] ?: "",
            colorSource = readColorSource(values),
            profiles = profiles,
            activeProfileId = values[Keys.ACTIVE_PROFILE],
            groupModeEnabled = values[Keys.GROUP_MODE] ?: false,
            suggestionsEnabled = values[Keys.SUGGESTIONS_ENABLED] ?: true,
        )
    }.flowOn(Dispatchers.IO)

    /**
     * EncryptedSharedPreferences 首次访问要做磁盘 IO + AES 解密，不能在主线程做；
     * 另外 keystore 损坏（OTA、密钥库异常）时降级成空 key，而不是让设置 Flow 直接崩溃。
     */
    private fun secureString(key: String): String =
        runCatching { securePreferences.getString(key, "").orEmpty() }.getOrDefault("")

    val avatars: Flow<AvatarSettings> = context.settingsDataStore.data.map { values ->
        AvatarSettings(
            userAvatar = values[Keys.USER_AVATAR]?.takeIf { it.isNotBlank() },
            aiAvatar = values[Keys.AI_AVATAR]?.takeIf { it.isNotBlank() },
            chatBackground = values[Keys.CHAT_BACKGROUND]?.takeIf { it.isNotBlank() },
        )
    }

    val suggestionCache: Flow<SuggestionCache?> = context.settingsDataStore.data.map { values ->
        val items = values[Keys.SUGGESTIONS]
            ?.split('\n')
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            .orEmpty()
        if (items.isEmpty()) {
            null
        } else {
            SuggestionCache(
                items = items,
                generatedAt = values[Keys.SUGGESTIONS_AT] ?: 0L,
                messageCount = values[Keys.SUGGESTIONS_MESSAGES] ?: 0,
            )
        }
    }

    suspend fun saveSettings(settings: ApiSettings) {
        securePreferences.edit().putString(Keys.API_KEY_SECURE, settings.apiKey.trim()).apply()
        settings.profiles.forEach { profile ->
            securePreferences.edit()
                .putString(profileKey(profile.id), profile.apiKey.trim())
                .apply()
        }
        context.settingsDataStore.edit { values ->
            values[Keys.BASE_URL] = settings.baseUrl.trim()
            values[Keys.MODEL] = settings.model.trim()
            values[Keys.SYSTEM_PROMPT] = settings.systemPrompt.trim()
            values[Keys.TEMPERATURE] = settings.temperature.coerceIn(0.0, 2.0)
            values[Keys.MAX_TOKENS] = settings.maxTokens.coerceIn(128, 32_768)
            // 用户手动保存过设置，说明该值已经是他的选择，不再参与迁移
            values[Keys.MAX_TOKENS_MIGRATED] = true
            values[Keys.CONTEXT_MESSAGES] = settings.contextMessages.coerceIn(2, 50)
            values[Keys.MEMORY_ENABLED] = settings.memoryEnabled
            values[Keys.AUTO_MEMORY] = settings.autoOrganizeMemory
            values[Keys.THEME_MODE] = settings.themeMode.name
            values[Keys.THEME_STYLE] = settings.themeStyle.name
            values[Keys.CUSTOM_THEME] = settings.customThemeJson
            values[Keys.COLOR_SOURCE] = settings.colorSource.name
            values[Keys.GROUP_MODE] = settings.groupModeEnabled
            values[Keys.SUGGESTIONS_ENABLED] = settings.suggestionsEnabled
            values[Keys.MODEL_PROFILES] = settingsJson.encodeToString(
                ListSerializer(StoredModelProfile.serializer()),
                settings.profiles.map {
                    StoredModelProfile(
                        id = it.id,
                        slot = it.slot,
                        baseUrl = it.baseUrl.trim(),
                        modelName = it.modelName.trim(),
                        reasoningEffort = it.reasoningEffort.name,
                        reasoningStyle = it.reasoningStyle.name,
                    )
                },
            )
            val active = settings.activeProfileId ?: settings.profiles.firstOrNull()?.id
            if (active == null) {
                values.remove(Keys.ACTIVE_PROFILE)
            } else {
                values[Keys.ACTIVE_PROFILE] = active
            }
        }
    }

    suspend fun setActiveProfile(id: String?) {
        context.settingsDataStore.edit { values ->
            if (id == null) values.remove(Keys.ACTIVE_PROFILE) else values[Keys.ACTIVE_PROFILE] = id
        }
    }

    suspend fun setGroupMode(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.GROUP_MODE] = enabled }
    }

    suspend fun setSuggestionsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SUGGESTIONS_ENABLED] = enabled }
    }

    suspend fun setThemeStyle(style: ThemeStyle) {
        context.settingsDataStore.edit { it[Keys.THEME_STYLE] = style.name }
    }

    suspend fun setCustomThemeJson(json: String) {
        context.settingsDataStore.edit { it[Keys.CUSTOM_THEME] = json }
    }

    suspend fun setColorSource(source: ColorSourceOption) {
        context.settingsDataStore.edit { it[Keys.COLOR_SOURCE] = source.name }
    }

    /**
     * 读配色来源。
     *
     * 1.23.0 用的是「动态取色」开关，1.23.1 换成来源选择器：
     * 老配置里把开关关掉的，迁移成「固定配色」，尊重用户当时的选择；
     * 开着的老配置迁移成「自动」。
     */
    private fun readColorSource(values: Preferences): ColorSourceOption {
        val stored = values[Keys.COLOR_SOURCE]?.let { name ->
            ColorSourceOption.entries.firstOrNull { it.name == name }
        }
        if (stored != null) return stored
        val legacy = values[Keys.DYNAMIC_COLOR]
        return when (legacy) {
            null -> ColorSourceOption.AUTO
            false -> ColorSourceOption.FIXED
            else -> ColorSourceOption.AUTO
        }
    }

    private fun profileKey(id: String) = "api_key_$id"

    /**
     * 把旧版本遗留的 2048 抬到当前默认值。
     *
     * 早期版本默认 max_tokens=2048，长回答会被截断。升级后需要自动抬高，
     * 但直接改会覆盖用户主动设置的值。因此加一个迁移标记：
     * - 未迁移过 且 当前值仍是旧默认 2048 → 抬到新默认
     * - 已迁移过，或用户设成了其他值 → 保持原样
     */
    private fun migrateMaxTokens(stored: Int?, migrated: Boolean): Int {
        val current = stored ?: ApiSettings().maxTokens
        if (migrated) return current
        return if (current == LEGACY_DEFAULT_MAX_TOKENS) ApiSettings().maxTokens else current
    }

    /** 记录迁移已完成，避免用户后来刻意设回 2048 又被改掉。 */
    suspend fun markMaxTokensMigrated() {
        context.settingsDataStore.edit { it[Keys.MAX_TOKENS_MIGRATED] = true }
    }

    /**
     * 执行一次老配置迁移：把遗留的 2048 写成新默认值并打标记。
     * 应用启动时调用一次即可，重复调用是安全的。
     */
    suspend fun migrateLegacyDefaultsIfNeeded() {
        context.settingsDataStore.edit { values ->
            if (values[Keys.MAX_TOKENS_MIGRATED] == true) return@edit
            val current = values[Keys.MAX_TOKENS]
            if (current != null && current == LEGACY_DEFAULT_MAX_TOKENS) {
                values[Keys.MAX_TOKENS] = ApiSettings().maxTokens
            }
            // 无论是否命中都打标记，迁移只做一次
            values[Keys.MAX_TOKENS_MIGRATED] = true
        }
    }

    suspend fun saveAvatar(isUser: Boolean, path: String?) {
        context.settingsDataStore.edit { values ->
            val key = if (isUser) Keys.USER_AVATAR else Keys.AI_AVATAR
            if (path == null) values.remove(key) else values[key] = path
        }
    }

    suspend fun saveChatBackground(path: String?) {
        context.settingsDataStore.edit { values ->
            if (path == null) values.remove(Keys.CHAT_BACKGROUND) else values[Keys.CHAT_BACKGROUND] = path
        }
    }

    suspend fun setMemoryEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.MEMORY_ENABLED] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun saveSuggestions(items: List<String>, messageCount: Int) {
        context.settingsDataStore.edit { values ->
            values[Keys.SUGGESTIONS] = items.joinToString("\n")
            values[Keys.SUGGESTIONS_AT] = System.currentTimeMillis()
            values[Keys.SUGGESTIONS_MESSAGES] = messageCount
        }
    }

    private object Keys {
        val BASE_URL = stringPreferencesKey("base_url")
        val MODEL = stringPreferencesKey("model")
        val SYSTEM_PROMPT = stringPreferencesKey("system_prompt")
        val TEMPERATURE = doublePreferencesKey("temperature")
        val MAX_TOKENS = intPreferencesKey("max_tokens")
        /** 内部标记：2048 → 8192 的迁移是否已执行。 */
        val MAX_TOKENS_MIGRATED = booleanPreferencesKey("max_tokens_migrated")
        val CONTEXT_MESSAGES = intPreferencesKey("context_messages")
        val MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
        val AUTO_MEMORY = booleanPreferencesKey("auto_memory")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_STYLE = stringPreferencesKey("theme_style")
        val CUSTOM_THEME = stringPreferencesKey("custom_theme")
        /** 1.23.0 的「动态取色」开关，只用于迁移到 1.23.1 的配色来源选择器。 */
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val COLOR_SOURCE = stringPreferencesKey("color_source")
        val USER_AVATAR = stringPreferencesKey("user_avatar")
        val AI_AVATAR = stringPreferencesKey("ai_avatar")
        val CHAT_BACKGROUND = stringPreferencesKey("chat_background")
        val SUGGESTIONS = stringPreferencesKey("home_suggestions")
        val SUGGESTIONS_AT = longPreferencesKey("home_suggestions_at")
        val SUGGESTIONS_MESSAGES = intPreferencesKey("home_suggestions_messages")
        val MODEL_PROFILES = stringPreferencesKey("model_profiles")
        val ACTIVE_PROFILE = stringPreferencesKey("active_profile")
        val GROUP_MODE = booleanPreferencesKey("group_mode_enabled")
        val SUGGESTIONS_ENABLED = booleanPreferencesKey("home_suggestions_enabled")
        const val API_KEY_SECURE = "api_key"
    }
}
