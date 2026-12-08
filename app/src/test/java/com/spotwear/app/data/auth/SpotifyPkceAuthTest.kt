package com.spotwear.app.data.auth

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SpotifyPkceAuthTest {

    private lateinit var server: MockWebServer
    private lateinit var pkceAuth: SpotifyPkceAuth

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
        pkceAuth = SpotifyPkceAuth(tokenEndpoint = server.url("/api/token").toString())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `code verifier and challenge follow PKCE S256 spec`() {
        val verifier = pkceAuth.generateCodeVerifier()
        assertTrue(verifier.length >= 43)
        assertFalse(verifier.contains("="))
        assertFalse(verifier.contains("+"))
        assertFalse(verifier.contains("/"))

        val challenge = pkceAuth.generateCodeChallenge(verifier)
        assertNotEquals(verifier, challenge)
        assertFalse(challenge.contains("="))
        assertEquals(43, challenge.length)
    }

    @Test
    fun `buildAuthorizationUrl includes clientId, S256 challenge and scopes`() {
        val url = pkceAuth.buildAuthorizationUrl(
            clientId = "demo_client_123",
            codeChallenge = "abc_challenge",
            state = "state_xyz"
        )
        assertTrue(url.contains("client_id=demo_client_123"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("code_challenge=abc_challenge"))
        assertTrue(url.contains("state=state_xyz"))
        assertTrue(url.contains("streaming"))
        assertTrue(url.contains("user-modify-playback-state"))
        assertTrue(url.contains("spotwear%3A%2F%2Fcallback"))
    }

    @Test
    fun `exchangeCodeForToken parses token response from Spotify endpoint`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "access_token": "BQD_access_123",
                      "token_type": "Bearer",
                      "scope": "user-read-playback-state",
                      "expires_in": 3600,
                      "refresh_token": "AQA_refresh_456"
                    }
                    """.trimIndent()
                )
        )

        val result = pkceAuth.exchangeCodeForToken(
            clientId = "client_1",
            code = "auth_code_9",
            codeVerifier = "verifier_abc"
        )

        assertTrue(result.isSuccess)
        val token = result.getOrThrow()
        assertEquals("BQD_access_123", token.accessToken)
        assertEquals("AQA_refresh_456", token.refreshToken)
        assertEquals(3600L, token.expiresIn)

        val recorded = server.takeRequest()
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("grant_type=authorization_code"))
        assertTrue(body.contains("code=auth_code_9"))
        assertTrue(body.contains("code_verifier=verifier_abc"))
    }

    @Test
    fun `refreshAccessToken returns new access token`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "access_token": "BQD_refreshed_999",
                      "token_type": "Bearer",
                      "expires_in": 3600
                    }
                    """.trimIndent()
                )
        )

        val result = pkceAuth.refreshAccessToken("client_1", "AQA_refresh_456")
        assertTrue(result.isSuccess)
        assertEquals("BQD_refreshed_999", result.getOrThrow().accessToken)
    }
}
