package com.spotwear.app.audio

import android.media.AudioAttributes
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

interface FallbackAudioPlayer {
    val isPlaying: Boolean
    val lastPlaybackIsFullTrack: Boolean get() = false
    suspend fun playTrack(
        title: String,
        artist: String,
        spotifyPreviewUrl: String?,
        expectedDurationMs: Long = 0L
    ): Boolean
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
    private val okHttpClient: OkHttpClient = OkHttpClient(),
    private val newPipeResolver: NewPipeAudioResolver = NewPipeAudioResolver(okHttpClient)
) : FallbackAudioPlayer {

    private val json = Json { ignoreUnknownKeys = true }
    private val playerLock = Any()
    private val streamClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    @Volatile
    private var mediaPlayer: MediaPlayer? = null

    @Volatile
    private var activeDataSource: OkHttpMediaDataSource? = null

    @Volatile
    private var playGeneration: Long = 0L

    @Volatile
    override var isPlaying: Boolean = false
        private set

    @Volatile
    override var lastPlaybackIsFullTrack: Boolean = false
        private set

    override var onCompletion: (() -> Unit)? = null

    override suspend fun playTrack(
        title: String,
        artist: String,
        spotifyPreviewUrl: String?,
        expectedDurationMs: Long
    ): Boolean = withContext(Dispatchers.IO) {
        val generation = synchronized(playerLock) {
            releasePlayerLocked()
            ++playGeneration
        }

        val fullTrackStream = newPipeResolver.resolveFullTrackStream(
            title = title,
            artist = artist,
            expectedDurationMs = expectedDurationMs
        )

        if (fullTrackStream != null) {
            val fullDataSource = OkHttpMediaDataSource.open(
                client = streamClient,
                url = fullTrackStream.url,
                userAgent = fullTrackStream.userAgent
            )
            if (fullDataSource != null) {
                val preparedFull = prepareMediaPlayer(
                    title = title,
                    dataSource = fullDataSource,
                    url = null
                )
                if (preparedFull != null) {
                    val started = startPreparedPlayer(
                        generation = generation,
                        preparedPlayer = preparedFull,
                        dataSource = fullDataSource
                    )
                    if (started) {
                        lastPlaybackIsFullTrack = true
                        Log.i(
                            TAG,
                            "Fallback full-track playing: $title (${fullTrackStream.durationMs / 1000L}s, ${fullTrackStream.sourceLabel})"
                        )
                        return@withContext true
                    }
                    lastPlaybackIsFullTrack = false
                    return@withContext false
                } else {
                    runCatching { fullDataSource.close() }
                }
            }
        }

        val previewUrl = spotifyPreviewUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: resolveItunesPreviewUrl(title, artist)
        if (previewUrl.isNullOrBlank()) {
            lastPlaybackIsFullTrack = false
            Log.w(TAG, "Fallback audio unavailable for: $title - $artist")
            return@withContext false
        }

        val preparedPreview = prepareMediaPlayer(
            title = title,
            dataSource = null,
            url = previewUrl
        ) ?: return@withContext false

        val started = startPreparedPlayer(
            generation = generation,
            preparedPlayer = preparedPreview,
            dataSource = null
        )
        if (started) {
            lastPlaybackIsFullTrack = false
            val host = runCatching { Uri.parse(previewUrl).host }.getOrNull() ?: "unknown"
            Log.i(TAG, "Fallback preview playing: $title ($host)")
        } else {
            lastPlaybackIsFullTrack = false
        }
        started
    }

    private fun prepareMediaPlayer(
        title: String,
        dataSource: OkHttpMediaDataSource?,
        url: String?
    ): MediaPlayer? {
        val player = MediaPlayer()
        return try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            if (dataSource != null) {
                player.setDataSource(dataSource)
            } else if (!url.isNullOrBlank()) {
                player.setDataSource(url)
            } else {
                player.release()
                return null
            }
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
    }

    private fun startPreparedPlayer(
        generation: Long,
        preparedPlayer: MediaPlayer,
        dataSource: OkHttpMediaDataSource?
    ): Boolean = synchronized(playerLock) {
        if (generation != playGeneration) {
            runCatching { preparedPlayer.release() }
            runCatching { dataSource?.close() }
            false
        } else {
            releasePlayerLocked()
            mediaPlayer = preparedPlayer
            activeDataSource = dataSource
            runCatching {
                preparedPlayer.start()
                isPlaying = true
                true
            }.onFailure { err ->
                Log.e(TAG, "Fallback MediaPlayer start failed: ${err.message}")
                releasePlayerLocked()
            }.getOrDefault(false)
        }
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
        val dataSource = activeDataSource
        activeDataSource = null
        isPlaying = false
        if (player != null) {
            runCatching {
                if (player.isPlaying) {
                    player.stop()
                }
            }
            runCatching { player.release() }
        }
        if (dataSource != null) {
            runCatching { dataSource.close() }
        }
    }

    private fun resolveItunesPreviewUrl(title: String, artist: String): String? {
        val primaryQuery = "$title $artist".trim()
        queryItunesPreviewUrl(primaryQuery)?.let { return it }

        var current = title
        repeat(4) {
            val next = current.replace(PARENTHETICAL_REGEX, " ")
            if (next == current) return@repeat
            current = next
        }
        val cleanedTitle = current.replace(Regex("\\s+"), " ").trim()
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
        private val PARENTHETICAL_REGEX = Regex(
            "\\s*(?:\\([^()]*\\)|\\[[^\\[\\]]*\\]|（[^（）]*）|【[^【】]*】|《[^《》]*》)"
        )
    }
}

private class OkHttpMediaDataSource private constructor(
    private val client: OkHttpClient,
    private val url: String,
    private val userAgent: String?,
    private val totalSize: Long,
    initialChunks: Map<Long, ByteArray>
) : MediaDataSource() {

    private val lock = Any()
    private val chunkCache = object : LinkedHashMap<Long, ByteArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ByteArray>?): Boolean {
            return size > MAX_CACHED_CHUNKS
        }
    }

    @Volatile
    private var closed = false

    init {
        synchronized(lock) {
            chunkCache.putAll(initialChunks)
        }
    }

    override fun getSize(): Long = totalSize

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (closed || position < 0L) return -1
        if (size == 0) return 0
        if (position >= totalSize) return -1

        val availableTotal = (totalSize - position).coerceAtMost(size.toLong()).toInt()
        var copied = 0
        while (copied < availableTotal) {
            if (closed) return -1
            val cursor = position + copied
            val chunkIndex = cursor / CHUNK_SIZE_BYTES
            val chunkOffset = (cursor % CHUNK_SIZE_BYTES).toInt()
            val chunk = loadChunk(chunkIndex) ?: return if (copied > 0) copied else -1
            val chunkAvail = chunk.size - chunkOffset
            if (chunkAvail <= 0) break
            val step = minOf(chunkAvail, availableTotal - copied)
            System.arraycopy(chunk, chunkOffset, buffer, offset + copied, step)
            copied += step
        }
        return if (copied > 0) copied else -1
    }

    override fun close() {
        closed = true
        synchronized(lock) {
            chunkCache.clear()
        }
    }

    private fun loadChunk(chunkIndex: Long): ByteArray? {
        synchronized(lock) {
            chunkCache[chunkIndex]?.let { return it }
        }
        if (closed) return null
        val start = chunkIndex * CHUNK_SIZE_BYTES
        if (start >= totalSize) return null
        val end = minOf(start + CHUNK_SIZE_BYTES - 1, totalSize - 1)
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Range", "bytes=$start-$end")
        if (!userAgent.isNullOrBlank()) {
            reqBuilder.header("User-Agent", userAgent)
        }
        val fetched = runCatching {
            client.newCall(reqBuilder.build()).execute().use { res ->
                if (!res.isSuccessful) {
                    throw IOException("HTTP ${res.code} for range bytes=$start-$end")
                }
                res.body?.bytes()
            }
        }.onFailure { err ->
            Log.w(TAG, "OkHttpMediaDataSource chunk $chunkIndex failed: ${err.message}")
        }.getOrNull() ?: return null

        synchronized(lock) {
            if (!closed) {
                chunkCache[chunkIndex] = fetched
            }
        }
        return fetched
    }

    companion object {
        private const val TAG = "SpotWearAudio"
        private const val CHUNK_SIZE_BYTES = 256 * 1024L
        private const val MAX_CACHED_CHUNKS = 16
        private const val MAX_FULL_BUFFER_BYTES = 24 * 1024 * 1024

        fun open(client: OkHttpClient, url: String, userAgent: String?): OkHttpMediaDataSource? {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Range", "bytes=0-${CHUNK_SIZE_BYTES - 1}")
            if (!userAgent.isNullOrBlank()) {
                reqBuilder.header("User-Agent", userAgent)
            }
            return runCatching {
                client.newCall(reqBuilder.build()).execute().use { res ->
                    if (!res.isSuccessful) {
                        Log.w(TAG, "OkHttpMediaDataSource probe HTTP ${res.code}")
                        return@runCatching null
                    }
                    val bytes = res.body?.bytes() ?: return@runCatching null
                    if (res.code == 206) {
                        val contentRange = res.header("Content-Range")
                        val total = parseTotalLength(contentRange) ?: bytes.size.toLong()
                        OkHttpMediaDataSource(
                            client = client,
                            url = url,
                            userAgent = userAgent,
                            totalSize = total,
                            initialChunks = mapOf(0L to bytes)
                        )
                    } else {
                        if (bytes.size > MAX_FULL_BUFFER_BYTES) {
                            Log.w(TAG, "OkHttpMediaDataSource stream too large without Range: ${bytes.size}")
                            return@runCatching null
                        }
                        val chunkMap = mutableMapOf<Long, ByteArray>()
                        var idx = 0L
                        var pos = 0
                        val chunkInt = CHUNK_SIZE_BYTES.toInt()
                        while (pos < bytes.size) {
                            val end = minOf(pos + chunkInt, bytes.size)
                            chunkMap[idx++] = bytes.copyOfRange(pos, end)
                            pos = end
                        }
                        OkHttpMediaDataSource(
                            client = client,
                            url = url,
                            userAgent = userAgent,
                            totalSize = bytes.size.toLong(),
                            initialChunks = chunkMap
                        )
                    }
                }
            }.onFailure { err ->
                Log.w(TAG, "OkHttpMediaDataSource open failed: ${err.message}")
            }.getOrNull()
        }

        private fun parseTotalLength(contentRange: String?): Long? {
            if (contentRange.isNullOrBlank()) return null
            val slash = contentRange.lastIndexOf('/')
            if (slash < 0 || slash + 1 >= contentRange.length) return null
            return contentRange.substring(slash + 1).trim().toLongOrNull()
        }
    }
}
