package com.spotwear.app.data.auth

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.spotwear.app.model.AppSettings
import com.spotwear.app.model.AudioQuality
import com.spotwear.app.model.BackgroundStyle
import com.spotwear.app.model.DEFAULT_SPOTIFY_CLIENT_ID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.spotWearDataStore: DataStore<Preferences> by preferencesDataStore(name = "spotwear_prefs")

data class StoredTokens(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val expiresAtMs: Long = 0L,
    val clientId: String = ""
) {
    val hasValidRefreshOrAccess: Boolean
        get() = !accessToken.isNullOrBlank() || !refreshToken.isNullOrBlank()

    fun isAccessTokenExpired(nowMs: Long = System.currentTimeMillis()): Boolean {
        return accessToken.isNullOrBlank() || nowMs >= (expiresAtMs - 60_000L)
    }
}

class TokenStore(private val context: Context) {

    private object Keys {
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val EXPIRES_AT_MS = longPreferencesKey("expires_at_ms")
        val CLIENT_ID = stringPreferencesKey("spotify_client_id")
        val AUDIO_ACCESS_TOKEN = stringPreferencesKey("audio_access_token")
        val AUDIO_REFRESH_TOKEN = stringPreferencesKey("audio_refresh_token")
        val AUDIO_EXPIRES_AT_MS = longPreferencesKey("audio_expires_at_ms")
        val AUDIO_CLIENT_ID = stringPreferencesKey("audio_client_id")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_album_color")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        val OFFLINE_MODE = booleanPreferencesKey("offline_mode")
        val AUDIO_QUALITY = stringPreferencesKey("audio_quality")
        val BACKGROUND_STYLE = stringPreferencesKey("background_style")
    }

    val tokensFlow: Flow<StoredTokens> = context.spotWearDataStore.data.map { prefs ->
        StoredTokens(
            accessToken = prefs[Keys.ACCESS_TOKEN],
            refreshToken = prefs[Keys.REFRESH_TOKEN],
            expiresAtMs = prefs[Keys.EXPIRES_AT_MS] ?: 0L,
            clientId = prefs[Keys.CLIENT_ID]?.ifBlank { null } ?: DEFAULT_SPOTIFY_CLIENT_ID
        )
    }

    val audioTokensFlow: Flow<StoredTokens> = context.spotWearDataStore.data.map { prefs ->
        StoredTokens(
            accessToken = prefs[Keys.AUDIO_ACCESS_TOKEN],
            refreshToken = prefs[Keys.AUDIO_REFRESH_TOKEN],
            expiresAtMs = prefs[Keys.AUDIO_EXPIRES_AT_MS] ?: 0L,
            clientId = prefs[Keys.AUDIO_CLIENT_ID]?.ifBlank { null } ?: ""
        )
    }

    val settingsFlow: Flow<AppSettings> = context.spotWearDataStore.data.map { prefs ->
        val qualityName = prefs[Keys.AUDIO_QUALITY] ?: AudioQuality.VERY_HIGH.name
        val quality = AudioQuality.entries.firstOrNull { it.name == qualityName } ?: AudioQuality.VERY_HIGH
        val bgName = prefs[Keys.BACKGROUND_STYLE] ?: BackgroundStyle.AMBIENT_COLOR.name
        val bgStyle = BackgroundStyle.entries.firstOrNull { it.name == bgName } ?: BackgroundStyle.AMBIENT_COLOR
        AppSettings(
            dynamicAlbumColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
            hapticFeedback = prefs[Keys.HAPTIC_FEEDBACK] ?: true,
            audioQuality = quality,
            offlineMode = prefs[Keys.OFFLINE_MODE] ?: false,
            spotifyClientId = prefs[Keys.CLIENT_ID]?.ifBlank { null } ?: DEFAULT_SPOTIFY_CLIENT_ID,
            backgroundStyle = bgStyle
        )
    }

    suspend fun getTokens(): StoredTokens = tokensFlow.first()

    suspend fun getAudioTokens(): StoredTokens = audioTokensFlow.first()

    suspend fun saveTokens(
        accessToken: String,
        refreshToken: String?,
        expiresInSeconds: Long,
        clientId: String
    ) {
        val expiresAt = System.currentTimeMillis() + expiresInSeconds * 1000L
        context.spotWearDataStore.edit { prefs ->
            prefs[Keys.ACCESS_TOKEN] = accessToken
            if (!refreshToken.isNullOrBlank()) {
                prefs[Keys.REFRESH_TOKEN] = refreshToken
            }
            prefs[Keys.EXPIRES_AT_MS] = expiresAt
            if (clientId.isNotBlank()) {
                prefs[Keys.CLIENT_ID] = clientId.trim()
            }
        }
    }

    suspend fun saveAudioTokens(
        accessToken: String,
        refreshToken: String?,
        expiresInSeconds: Long,
        clientId: String?
    ) {
        val expiresAt = System.currentTimeMillis() + expiresInSeconds * 1000L
        context.spotWearDataStore.edit { prefs ->
            prefs[Keys.AUDIO_ACCESS_TOKEN] = accessToken
            if (!refreshToken.isNullOrBlank()) {
                prefs[Keys.AUDIO_REFRESH_TOKEN] = refreshToken
            }
            prefs[Keys.AUDIO_EXPIRES_AT_MS] = expiresAt
            if (!clientId.isNullOrBlank()) {
                prefs[Keys.AUDIO_CLIENT_ID] = clientId.trim()
            }
        }
    }

    suspend fun clearTokens() {
        context.spotWearDataStore.edit { prefs ->
            prefs.remove(Keys.ACCESS_TOKEN)
            prefs.remove(Keys.REFRESH_TOKEN)
            prefs.remove(Keys.EXPIRES_AT_MS)
            prefs.remove(Keys.AUDIO_ACCESS_TOKEN)
            prefs.remove(Keys.AUDIO_REFRESH_TOKEN)
            prefs.remove(Keys.AUDIO_EXPIRES_AT_MS)
            prefs.remove(Keys.AUDIO_CLIENT_ID)
        }
    }

    suspend fun saveClientId(clientId: String) {
        context.spotWearDataStore.edit { prefs ->
            prefs[Keys.CLIENT_ID] = clientId.trim()
        }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val current = settingsFlow.first()
        val updated = transform(current)
        context.spotWearDataStore.edit { prefs ->
            prefs[Keys.DYNAMIC_COLOR] = updated.dynamicAlbumColor
            prefs[Keys.HAPTIC_FEEDBACK] = updated.hapticFeedback
            prefs[Keys.OFFLINE_MODE] = updated.offlineMode
            prefs[Keys.AUDIO_QUALITY] = updated.audioQuality.name
            prefs[Keys.CLIENT_ID] = updated.spotifyClientId
            prefs[Keys.BACKGROUND_STYLE] = updated.backgroundStyle.name
        }
    }
}
