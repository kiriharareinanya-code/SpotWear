package com.spotwear.app

import android.app.Application
import com.spotwear.app.audio.PreviewFallbackPlayer
import com.spotwear.app.audio.WatchSpeakerAudioEngine
import com.spotwear.app.data.api.SpotifyApiService
import com.spotwear.app.data.auth.SpotifyPkceAuth
import com.spotwear.app.data.auth.TokenStore
import com.spotwear.app.data.repository.HybridSpotifyRepository
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

class SpotWearApplication : Application() {

    lateinit var tokenStore: TokenStore
        private set

    lateinit var pkceAuth: SpotifyPkceAuth
        private set

    lateinit var repository: HybridSpotifyRepository
        private set

    lateinit var watchAudioEngine: WatchSpeakerAudioEngine
        private set

    lateinit var fallbackAudioPlayer: PreviewFallbackPlayer
        private set

    override fun onCreate() {
        super.onCreate()

        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        val okHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()

        val retrofit = Retrofit.Builder()
            .baseUrl("https://api.spotify.com/")
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

        val apiService = retrofit.create(SpotifyApiService::class.java)

        tokenStore = TokenStore(applicationContext)
        pkceAuth = SpotifyPkceAuth(okHttpClient = okHttpClient, json = json)
        repository = HybridSpotifyRepository(
            api = apiService,
            tokenStore = tokenStore,
            pkceAuth = pkceAuth
        )
        watchAudioEngine = WatchSpeakerAudioEngine(applicationContext)
        fallbackAudioPlayer = PreviewFallbackPlayer(okHttpClient = okHttpClient)
    }
}
