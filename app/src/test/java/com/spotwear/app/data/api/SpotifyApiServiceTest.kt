package com.spotwear.app.data.api

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class SpotifyApiServiceTest {

    private lateinit var server: MockWebServer
    private lateinit var api: SpotifyApiService

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
        api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(SpotifyApiService::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `getPlaybackState decodes active track, device and progress`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "is_playing": true,
                      "progress_ms": 42000,
                      "shuffle_state": true,
                      "repeat_state": "context",
                      "device": {
                        "id": "watch_1",
                        "name": "Pixel Watch 3",
                        "type": "Watch",
                        "is_active": true,
                        "volume_percent": 80
                      },
                      "item": {
                        "id": "track_abc",
                        "uri": "spotify:track:track_abc",
                        "name": "Starlight",
                        "duration_ms": 210000,
                        "artists": [{"id": "a1", "name": "Muse"}],
                        "album": {"id": "alb1", "name": "Black Holes", "images": []}
                      }
                    }
                    """.trimIndent()
                )
        )

        val response = api.getPlaybackState("Bearer test_token")
        assertTrue(response.isSuccessful)
        val body = response.body()!!
        assertTrue(body.isPlaying)
        assertEquals(42000L, body.progressMs)
        assertEquals("Pixel Watch 3", body.device?.name)
        assertEquals("Starlight", body.item?.name)
        assertEquals("Muse", body.item?.artists?.first()?.name)
    }

    @Test
    fun `search returns matching tracks and playlists`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "tracks": {
                        "items": [
                          {
                            "id": "t1",
                            "uri": "spotify:track:t1",
                            "name": "Midnight Telemetry",
                            "duration_ms": 200000,
                            "artists": [{"id": "ar1", "name": "Neon Horizon"}],
                            "album": {"id": "al1", "name": "Afterglow", "images": []}
                          }
                        ],
                        "total": 1
                      },
                      "playlists": {
                        "items": [
                          {
                            "id": "p1",
                            "uri": "spotify:playlist:p1",
                            "name": "Midnight Synthwave",
                            "owner": {"id": "u1", "display_name": "SpotWear"},
                            "tracks": {"total": 12}
                          }
                        ],
                        "total": 1
                      }
                    }
                    """.trimIndent()
                )
        )

        val res = api.search("Bearer test_token", "Midnight")
        assertEquals(1, res.tracks?.items?.size)
        assertEquals("Midnight Telemetry", res.tracks?.items?.first()?.name)
        assertEquals("Midnight Synthwave", res.playlists?.items?.first()?.name)
    }
}
