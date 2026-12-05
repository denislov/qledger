package com.qmgrjx.ledger.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.qmgrjx.ledger.core.model.AiConfig
import com.qmgrjx.ledger.core.model.SecuritySettings
import com.qmgrjx.ledger.core.model.ThemeMode
import com.qmgrjx.ledger.core.model.ThemePalette
import com.qmgrjx.ledger.core.model.UserPreferences
import com.qmgrjx.ledger.core.model.WebDavConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "qledger_preferences",
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val ACTIVE_LEDGER_ID = longPreferencesKey("active_ledger_id")
        val BASE_CURRENCY = stringPreferencesKey("base_currency")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val THEME_PALETTE = stringPreferencesKey("theme_palette")
        val HIDE_AMOUNTS = booleanPreferencesKey("hide_amounts")
        // Security / App Lock
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        // AI BYOK
        val AI_BASE_URL = stringPreferencesKey("ai_base_url")
        val AI_API_KEY = stringPreferencesKey("ai_api_key")
        val AI_MODEL = stringPreferencesKey("ai_model")
        // WebDAV E2EE Backup
        val WEBDAV_URL = stringPreferencesKey("webdav_url")
        val WEBDAV_USER = stringPreferencesKey("webdav_user")
        val WEBDAV_PASS = stringPreferencesKey("webdav_pass")
        val WEBDAV_PASSPHRASE = stringPreferencesKey("webdav_passphrase")
        val WEBDAV_FOLDER = stringPreferencesKey("webdav_folder")
        // Auto-capture
        val AUTO_CAPTURE_SILENT = booleanPreferencesKey("auto_capture_silent")
        // Privileged Capture (Shizuku / Root)
        val PRIVILEGED_MODE = stringPreferencesKey("privileged_mode")
        val PRIVILEGED_ENABLED = booleanPreferencesKey("privileged_enabled")
    }

    val preferences: Flow<UserPreferences> = context.userPreferencesDataStore.data.map { prefs ->
        UserPreferences(
            activeLedgerId = prefs[Keys.ACTIVE_LEDGER_ID] ?: 1L,
            baseCurrency = prefs[Keys.BASE_CURRENCY] ?: "CNY",
            themeMode = prefs[Keys.THEME_MODE]
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
            themePalette = prefs[Keys.THEME_PALETTE]
                ?.let { runCatching { ThemePalette.valueOf(it) }.getOrNull() }
                ?: ThemePalette.EMERALD,
            hideAmounts = prefs[Keys.HIDE_AMOUNTS] ?: false,
        )
    }

    suspend fun setActiveLedgerId(ledgerId: Long) {
        context.userPreferencesDataStore.edit { it[Keys.ACTIVE_LEDGER_ID] = ledgerId }
    }

    suspend fun setBaseCurrency(currencyCode: String) {
        context.userPreferencesDataStore.edit { it[Keys.BASE_CURRENCY] = currencyCode.uppercase() }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.userPreferencesDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.userPreferencesDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setThemePalette(palette: ThemePalette) {
        context.userPreferencesDataStore.edit { it[Keys.THEME_PALETTE] = palette.name }
    }

    suspend fun setHideAmounts(hidden: Boolean) {
        context.userPreferencesDataStore.edit { it[Keys.HIDE_AMOUNTS] = hidden }
    }

    suspend fun toggleHideAmounts() {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[Keys.HIDE_AMOUNTS] = !(prefs[Keys.HIDE_AMOUNTS] ?: false)
        }
    }

    val securitySettings: Flow<SecuritySettings> = context.userPreferencesDataStore.data.map { prefs ->
        SecuritySettings(
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: true,
            pinHash = prefs[Keys.PIN_HASH].orEmpty(),
            pinSalt = prefs[Keys.PIN_SALT].orEmpty(),
        )
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.userPreferencesDataStore.edit { it[Keys.APP_LOCK_ENABLED] = enabled }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.userPreferencesDataStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun setPinHash(hash: String, salt: String) {
        context.userPreferencesDataStore.edit {
            it[Keys.PIN_HASH] = hash
            it[Keys.PIN_SALT] = salt
        }
    }

    val aiConfig: Flow<AiConfig> = context.userPreferencesDataStore.data.map { prefs ->
        AiConfig(
            baseUrl = prefs[Keys.AI_BASE_URL] ?: "https://api.openai.com/v1",
            apiKey = prefs[Keys.AI_API_KEY].orEmpty(),
            model = prefs[Keys.AI_MODEL] ?: "gpt-4o-mini",
        )
    }

    suspend fun saveAiConfig(config: AiConfig) {
        context.userPreferencesDataStore.edit {
            it[Keys.AI_BASE_URL] = config.baseUrl.trim()
            it[Keys.AI_API_KEY] = config.apiKey.trim()
            it[Keys.AI_MODEL] = config.model.trim()
        }
    }

    val webDavConfig: Flow<WebDavConfig> = context.userPreferencesDataStore.data.map { prefs ->
        WebDavConfig(
            serverUrl = prefs[Keys.WEBDAV_URL].orEmpty(),
            username = prefs[Keys.WEBDAV_USER].orEmpty(),
            password = prefs[Keys.WEBDAV_PASS].orEmpty(),
            encryptionPassphrase = prefs[Keys.WEBDAV_PASSPHRASE].orEmpty(),
            remoteFolder = prefs[Keys.WEBDAV_FOLDER] ?: "QLedger",
        )
    }

    suspend fun saveWebDavConfig(config: WebDavConfig) {
        context.userPreferencesDataStore.edit {
            it[Keys.WEBDAV_URL] = config.serverUrl.trim()
            it[Keys.WEBDAV_USER] = config.username.trim()
            it[Keys.WEBDAV_PASS] = config.password
            it[Keys.WEBDAV_PASSPHRASE] = config.encryptionPassphrase
            it[Keys.WEBDAV_FOLDER] = config.remoteFolder.trim().ifBlank { "QLedger" }
        }
    }

    val autoCaptureSilent: Flow<Boolean> = context.userPreferencesDataStore.data.map {
        it[Keys.AUTO_CAPTURE_SILENT] ?: false
    }

    suspend fun setAutoCaptureSilent(silent: Boolean) {
        context.userPreferencesDataStore.edit { it[Keys.AUTO_CAPTURE_SILENT] = silent }
    }

    val privilegedMode: Flow<String> = context.userPreferencesDataStore.data.map {
        it[Keys.PRIVILEGED_MODE] ?: "AUTO"
    }

    val privilegedCaptureEnabled: Flow<Boolean> = context.userPreferencesDataStore.data.map {
        it[Keys.PRIVILEGED_ENABLED] ?: false
    }

    suspend fun setPrivilegedMode(mode: String) {
        context.userPreferencesDataStore.edit { it[Keys.PRIVILEGED_MODE] = mode }
    }

    suspend fun setPrivilegedCaptureEnabled(enabled: Boolean) {
        context.userPreferencesDataStore.edit { it[Keys.PRIVILEGED_ENABLED] = enabled }
    }
}
