package com.spotwear.app.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.spotwear.app.data.api.SpotifyApiService
import com.spotwear.app.data.auth.SpotifyPkceAuth
import com.spotwear.app.data.auth.TokenStore
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import retrofit2.Retrofit

@RunWith(RobolectricTestRunner::class)
class HybridSpotifyRepositoryDualTokenTest {

    private lateinit var server: MockWebServer
    private lateinit var tokenStore: TokenStore
    private lateinit var repository: HybridSpotifyRepository

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
        val context = ApplicationProvider.getApplicationContext<Context>()
        tokenStore = TokenStore(context)
        val pkceAuth = SpotifyPkceAuth(tokenEndpoint = server.url("/api/token").toString())
        val api = Retrofit.Builder()
            .baseUrl(server.url("/").toString())
            .build()
            .create(SpotifyApiService::class.java)
        repository = HybridSpotifyRepository(api = api, tokenStore = tokenStore, pkceAuth = pkceAuth)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `getValidAudioAccessToken returns dedicated audio token separately from web token`() = runTest {
        tokenStore.clearTokens()
        tokenStore.saveTokens(
            accessToken = "web_access_111",
            refreshToken = "web_refresh_111",
            expiresInSeconds = 3600L,
            clientId = "web_client_id"
        )
        tokenStore.saveAudioTokens(
            accessToken = "audio_access_222",
            refreshToken = "audio_refresh_222",
            expiresInSeconds = 3600L,
            clientId = "65b708073fc0480ea92a077233ca87bd"
        )

        assertEquals("web_access_111", repository.getValidAccessToken())
        assertEquals("audio_access_222", repository.getValidAudioAccessToken())
    }

    @Test
    fun `getValidAudioAccessToken refreshes expired audio token using audio_client_id`() = runTest {
        tokenStore.clearTokens()
        tokenStore.saveTokens(
            accessToken = "web_access_111",
            refreshToken = "web_refresh_111",
            expiresInSeconds = 3600L,
            clientId = "web_client_id"
        )
        tokenStore.saveAudioTokens(
            accessToken = "expired_audio",
            refreshToken = "audio_refresh_222",
            expiresInSeconds = 0L,
            clientId = "65b708073fc0480ea92a077233ca87bd"
        )

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "access_token": "fresh_audio_333",
                      "token_type": "Bearer",
                      "expires_in": 3600,
                      "refresh_token": "audio_refresh_new"
                    }
                    """.trimIndent()
                )
        )

        val resolved = repository.getValidAudioAccessToken()
        assertEquals("fresh_audio_333", resolved)

        val request = server.takeRequest()
        val body = request.body.readUtf8()
        assertTrue(body.contains("client_id=65b708073fc0480ea92a077233ca87bd"))
        assertTrue(body.contains("refresh_token=audio_refresh_222"))
        assertEquals("fresh_audio_333", tokenStore.getAudioTokens().accessToken)
    }

    @Test
    fun `getValidAudioAccessToken falls back to web token when audio tokens are absent and clearTokens clears both`() = runTest {
        tokenStore.clearTokens()
        tokenStore.saveTokens(
            accessToken = "web_access_111",
            refreshToken = "web_refresh_111",
            expiresInSeconds = 3600L,
            clientId = "web_client_id"
        )

        assertEquals("web_access_111", repository.getValidAudioAccessToken())

        tokenStore.saveAudioTokens(
            accessToken = "audio_access_222",
            refreshToken = "audio_refresh_222",
            expiresInSeconds = 3600L,
            clientId = "65b708073fc0480ea92a077233ca87bd"
        )
        tokenStore.clearTokens()

        assertNull(repository.getValidAccessToken())
        assertNull(repository.getValidAudioAccessToken())
    }
}
