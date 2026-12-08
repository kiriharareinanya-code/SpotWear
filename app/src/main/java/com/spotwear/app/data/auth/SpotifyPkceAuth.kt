package com.spotwear.app.data.auth

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

@Serializable
data class SpotifyTokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("token_type") val tokenType: String = "Bearer",
    @SerialName("scope") val scope: String = "",
    @SerialName("expires_in") val expiresIn: Long = 3600L,
    @SerialName("refresh_token") val refreshToken: String? = null
)

data class PendingAuthSession(
    val clientId: String,
    val codeVerifier: String,
    val state: String,
    val redirectUri: String
)

class SpotifyPkceAuth(
    private val okHttpClient: OkHttpClient = OkHttpClient(),
    private val tokenEndpoint: String = "https://accounts.spotify.com/api/token",
    private val json: Json = Json { ignoreUnknownKeys = true }
) {
    companion object {
        const val DEFAULT_REDIRECT_URI = "spotwear://callback"
        const val AUTHORIZE_ENDPOINT = "https://accounts.spotify.com/authorize"

        val REQUIRED_SCOPES = listOf(
            "streaming",
            "user-read-playback-state",
            "user-modify-playback-state",
            "user-read-currently-playing",
            "user-library-read",
            "user-library-modify",
            "playlist-read-private",
            "playlist-read-collaborative",
            "user-read-recently-played",
            "user-top-read",
            "user-read-private"
        )
    }

    fun generateCodeVerifier(byteLength: Int = 64): String {
        val bytes = ByteArray(byteLength)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun generateState(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun generateCodeChallenge(codeVerifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun buildAuthorizationUrl(
        clientId: String,
        codeChallenge: String,
        state: String,
        redirectUri: String = DEFAULT_REDIRECT_URI
    ): String {
        return Uri.parse(AUTHORIZE_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", clientId.trim())
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", codeChallenge)
            .appendQueryParameter("state", state)
            .appendQueryParameter("scope", REQUIRED_SCOPES.joinToString(" "))
            .build()
            .toString()
    }

    suspend fun exchangeCodeForToken(
        clientId: String,
        code: String,
        codeVerifier: String,
        redirectUri: String = DEFAULT_REDIRECT_URI
    ): Result<SpotifyTokenResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val body = FormBody.Builder()
                .add("client_id", clientId.trim())
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", redirectUri)
                .add("code_verifier", codeVerifier)
                .build()

            val request = Request.Builder()
                .url(tokenEndpoint)
                .post(body)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("Spotify token exchange failed (${response.code}): $raw")
                }
                json.decodeFromString(SpotifyTokenResponse.serializer(), raw)
            }
        }
    }

    suspend fun refreshAccessToken(
        clientId: String,
        refreshToken: String
    ): Result<SpotifyTokenResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val body = FormBody.Builder()
                .add("client_id", clientId.trim())
                .add("grant_type", "refresh_token")
                .add("refresh_token", refreshToken)
                .build()

            val request = Request.Builder()
                .url(tokenEndpoint)
                .post(body)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("Spotify token refresh failed (${response.code}): $raw")
                }
                json.decodeFromString(SpotifyTokenResponse.serializer(), raw)
            }
        }
    }
}
