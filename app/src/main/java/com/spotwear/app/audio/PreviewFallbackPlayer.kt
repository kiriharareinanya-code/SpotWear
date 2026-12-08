package com.spotwear.app.audio

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

interface FallbackAudioPlayer {
    val isPlaying: Boolean
    suspend fun playTrack(title: String, artist: String, spotifyPreviewUrl: String?): Boolean
    fun resume()
    fun pause()
    fun seekTo(positionMs: Long)
    fun stop()
    fun release()
    var onCompletion: (() -> Unit)?
}

@Serializable
private data class ItunesSearchResponse(
    val results: List<ItunesTrackResult> = emptyList()
)

@Serializable
private data class ItunesTrackResult(
    val previewUrl: String? = null
)

class PreviewFallbackPlayer(
    private val okHttpClient: OkHttpClient = OkHttpClient()
) : FallbackAudioPlayer {

    private val json = Json { ignoreUnknownKeys = true }
    private val playerLock = Any()

    @Volatile
    private var mediaPlayer: MediaPlayer? = null

    @Volatile
    private var playGeneration: Long = 0L

    @Volatile
    override var isPlaying: Boolean = false
        private set

    override var onCompletion: (() -> Unit)? = null

    override suspend fun playTrack(
        title: String,
        artist: String,
        spotifyPreviewUrl: String?
    ): Boolean = withContext(Dispatchers.IO) {
        val generation = synchronized(playerLock) {
            releasePlayerLocked()
            ++playGeneration
        }

        val resolvedUrl = spotifyPreviewUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: resolveItunesPreviewUrl(title, artist)
        if (resolvedUrl.isNullOrBlank()) {
            Log.w(TAG, "Fallback preview unavailable for: $title - $artist")
            return@withContext false
        }

        val preparedPlayer = run {
            val player = MediaPlayer()
            try {
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                player.setDataSource(resolvedUrl)
                player.prepare()
                player.setOnCompletionListener {
                    this@PreviewFallbackPlayer.isPlaying = false
                    Log.i(TAG, "Fallback preview completed: $title")
                    onCompletion?.invoke()
                }
                player.setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "Fallback MediaPlayer error: what=$what extra=$extra")
                    this@PreviewFallbackPlayer.isPlaying = false
                    true
                }
                player
            } catch (err: Exception) {
                Log.e(TAG, "Fallback MediaPlayer prepare failed for $title: ${err.message}")
                runCatching { player.release() }
                null
            }
        } ?: return@withContext false

        val started = synchronized(playerLock) {
            if (generation != playGeneration) {
                runCatching { preparedPlayer.release() }
                false
            } else {
                releasePlayerLocked()
                mediaPlayer = preparedPlayer
                runCatching {
                    preparedPlayer.start()
                    isPlaying = true
                    true
                }.onFailure { err ->
                    Log.e(TAG, "Fallback MediaPlayer start failed for $title: ${err.message}")
                    releasePlayerLocked()
                }.getOrDefault(false)
            }
        }

        if (started) {
            val host = runCatching { Uri.parse(resolvedUrl).host }.getOrNull() ?: "unknown"
            Log.i(TAG, "Fallback preview playing: $title ($host)")
        }
        started
    }

    override fun resume() {
        synchronized(playerLock) {
            val player = mediaPlayer ?: return
            runCatching {
                if (!player.isPlaying) {
                    player.start()
                }
                isPlaying = true
                Log.i(TAG, "Fallback preview resumed")
            }.onFailure { err ->
                Log.w(TAG, "Fallback preview resume failed: ${err.message}")
                isPlaying = false
            }
        }
    }

    override fun pause() {
        synchronized(playerLock) {
            ++playGeneration
            val player = mediaPlayer
            if (player != null) {
                runCatching {
                    if (player.isPlaying) {
                        player.pause()
                    }
                }.onFailure { err ->
                    Log.w(TAG, "Fallback preview pause failed: ${err.message}")
                }
            }
            isPlaying = false
            Log.i(TAG, "Fallback preview paused")
        }
    }

    override fun seekTo(positionMs: Long) {
        synchronized(playerLock) {
            val player = mediaPlayer ?: return
            val clamped = positionMs.coerceAtLeast(0L)
            val targetMs = runCatching {
                val duration = player.duration
                if (duration > 0) clamped.coerceAtMost(duration.toLong()).toInt() else clamped.toInt()
            }.getOrDefault(clamped.toInt())
            runCatching {
                player.seekTo(targetMs)
            }.onFailure { err ->
                Log.w(TAG, "Fallback preview seek failed: ${err.message}")
            }
        }
    }

    override fun stop() {
        synchronized(playerLock) {
            ++playGeneration
            releasePlayerLocked()
        }
    }

    override fun release() {
        onCompletion = null
        stop()
    }

    private fun releasePlayerLocked() {
        val player = mediaPlayer
        mediaPlayer = null
        isPlaying = false
        if (player != null) {
            runCatching {
                if (player.isPlaying) {
                    player.stop()
                }
            }
            runCatching { player.release() }
        }
    }

    private fun resolveItunesPreviewUrl(title: String, artist: String): String? {
        val primaryQuery = "$title $artist".trim()
        queryItunesPreviewUrl(primaryQuery)?.let { return it }

        val cleanedTitle = title
            .replace(PARENTHETICAL_REGEX, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleanedTitle.isNotBlank() && cleanedTitle != title.trim()) {
            queryItunesPreviewUrl("$cleanedTitle $artist".trim())?.let { return it }
            queryItunesPreviewUrl(cleanedTitle)?.let { return it }
        }
        return null
    }

    private fun queryItunesPreviewUrl(term: String): String? {
        if (term.isBlank()) return null
        return runCatching {
            val encoded = URLEncoder.encode(term, "UTF-8")
            val url = "https://itunes.apple.com/search?term=$encoded&entity=song&limit=3"
            val request = Request.Builder().url(url).get().build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "iTunes search failed (${response.code}) for term=$term")
                    return null
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return null
                val parsed = json.decodeFromString(ItunesSearchResponse.serializer(), body)
                parsed.results.firstOrNull { !it.previewUrl.isNullOrBlank() }?.previewUrl
            }
        }.onFailure { err ->
            Log.w(TAG, "iTunes search error for term=$term: ${err.message}")
        }.getOrNull()
    }

    companion object {
        private const val TAG = "SpotWearAudio"
        private val PARENTHETICAL_REGEX = Regex("\\s*[(\\[（【《][^)\\]）】》]*[)\\]）】》]")
    }
}
