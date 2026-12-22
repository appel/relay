package com.example.data.settings

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.ntfySettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ntfy_relay_settings"
)

enum class ServerAuthType {
    NONE,
    TOKEN,
    BASIC
}

enum class AppIconStyle {
    AUTO,
    DARK_FILL,
    WHITE_FILL
}

data class ServerSettings(
    val baseUrl: String = DEFAULT_BASE_URL,
    val authType: ServerAuthType = ServerAuthType.NONE,
    val accessToken: String = "",
    val username: String = "",
    val password: String = "",
    val backgroundDeliveryEnabled: Boolean = true,
    val confirmBeforeDirectShare: Boolean = true,
    val showPriorityInShareSheet: Boolean = false,
    val appIconStyle: AppIconStyle = AppIconStyle.AUTO,
    val lastPollTimestamp: Long = 0L
) {
    fun normalizedBaseUrl(): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    fun authorizationHeader(): String? {
        return when (authType) {
            ServerAuthType.NONE -> null
            ServerAuthType.TOKEN -> accessToken.trim().takeIf { it.isNotEmpty() }?.let { "Bearer $it" }
            ServerAuthType.BASIC -> {
                val user = username.trim()
                if (user.isEmpty() && password.isEmpty()) {
                    null
                } else {
                    val encoded = Base64.encodeToString(
                        "$user:$password".toByteArray(Charsets.UTF_8),
                        Base64.NO_WRAP
                    )
                    "Basic $encoded"
                }
            }
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://ntfy.sh"
    }
}

class SettingsStore(private val context: Context) {

    private object Keys {
        val BASE_URL = stringPreferencesKey("base_url")
        val AUTH_TYPE = stringPreferencesKey("auth_type")
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val USERNAME = stringPreferencesKey("username")
        val PASSWORD = stringPreferencesKey("password")
        val BACKGROUND_DELIVERY = booleanPreferencesKey("background_delivery_enabled")
        val CONFIRM_BEFORE_DIRECT_SHARE = booleanPreferencesKey("confirm_before_direct_share")
        val SHOW_PRIORITY_IN_SHARE_SHEET = booleanPreferencesKey("show_priority_in_share_sheet")
        val APP_ICON_STYLE = stringPreferencesKey("app_icon_style")
        val LAST_POLL_TIMESTAMP = longPreferencesKey("last_poll_timestamp")
    }

    val settingsFlow: Flow<ServerSettings> = context.ntfySettingsDataStore.data.map { prefs ->
        val authName = prefs[Keys.AUTH_TYPE] ?: ServerAuthType.NONE.name
        val authType = runCatching { ServerAuthType.valueOf(authName) }
            .getOrDefault(ServerAuthType.NONE)
        val iconName = prefs[Keys.APP_ICON_STYLE] ?: AppIconStyle.AUTO.name
        val iconStyle = runCatching { AppIconStyle.valueOf(iconName) }
            .getOrDefault(AppIconStyle.AUTO)
        ServerSettings(
            baseUrl = prefs[Keys.BASE_URL] ?: ServerSettings.DEFAULT_BASE_URL,
            authType = authType,
            accessToken = prefs[Keys.ACCESS_TOKEN] ?: "",
            username = prefs[Keys.USERNAME] ?: "",
            password = prefs[Keys.PASSWORD] ?: "",
            backgroundDeliveryEnabled = prefs[Keys.BACKGROUND_DELIVERY] ?: true,
            confirmBeforeDirectShare = prefs[Keys.CONFIRM_BEFORE_DIRECT_SHARE] ?: true,
            showPriorityInShareSheet = prefs[Keys.SHOW_PRIORITY_IN_SHARE_SHEET] ?: false,
            appIconStyle = iconStyle,
            lastPollTimestamp = prefs[Keys.LAST_POLL_TIMESTAMP] ?: 0L
        )
    }

    suspend fun getSettings(): ServerSettings = settingsFlow.first()

    suspend fun saveServerConfig(
        baseUrl: String,
        authType: ServerAuthType,
        accessToken: String,
        username: String,
        password: String
    ) {
        context.ntfySettingsDataStore.edit { prefs ->
            prefs[Keys.BASE_URL] = baseUrl.trim().trimEnd('/')
            prefs[Keys.AUTH_TYPE] = authType.name
            prefs[Keys.ACCESS_TOKEN] = accessToken.trim()
            prefs[Keys.USERNAME] = username.trim()
            prefs[Keys.PASSWORD] = password
        }
    }

    suspend fun setBackgroundDeliveryEnabled(enabled: Boolean) {
        context.ntfySettingsDataStore.edit { prefs ->
            prefs[Keys.BACKGROUND_DELIVERY] = enabled
        }
    }

    suspend fun setConfirmBeforeDirectShare(enabled: Boolean) {
        context.ntfySettingsDataStore.edit { prefs ->
            prefs[Keys.CONFIRM_BEFORE_DIRECT_SHARE] = enabled
        }
    }

    suspend fun setShowPriorityInShareSheet(enabled: Boolean) {
        context.ntfySettingsDataStore.edit { prefs ->
            prefs[Keys.SHOW_PRIORITY_IN_SHARE_SHEET] = enabled
        }
    }

    suspend fun setAppIconStyle(style: AppIconStyle) {
        context.ntfySettingsDataStore.edit { prefs ->
            prefs[Keys.APP_ICON_STYLE] = style.name
        }
    }

    suspend fun updateLastPollTimestamp(timestampSeconds: Long) {
        context.ntfySettingsDataStore.edit { prefs ->
            val current = prefs[Keys.LAST_POLL_TIMESTAMP] ?: 0L
            if (timestampSeconds > current) {
                prefs[Keys.LAST_POLL_TIMESTAMP] = timestampSeconds
            }
        }
    }
}
