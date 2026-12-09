package com.spotwear.app.audio

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.concurrent.TimeUnit

data class ResolvedAudioStream(
    val url: String,
    val durationMs: Long,
    val isFullTrack: Boolean,
    val sourceLabel: String,
    val userAgent: String? = null
)

private class OkHttpNewPipeDownloader(
    baseClient: OkHttpClient
) : Downloader() {

    @Volatile
    var lastPlayerUserAgent: String? = null
        private set

    private val client: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    override fun execute(request: Request): Response {
        val builder = okhttp3.Request.Builder().url(request.url())
        val requestUa = request.headers().entries
            .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value?.firstOrNull()
        if (requestUa.isNullOrBlank()) {
            builder.header("User-Agent", DESKTOP_USER_AGENT)
        }
        if (request.url().contains("youtubei/v1/player")) {
            lastPlayerUserAgent = requestUa ?: DESKTOP_USER_AGENT
        }

        request.headers().forEach { (key, values) ->
            values.forEach { value -> builder.addHeader(key, value) }
        }

        val method = request.httpMethod().uppercase()
        val data = request.dataToSend()
        when (method) {
            "POST", "PUT", "PATCH" -> {
                builder.method(method, (data ?: ByteArray(0)).toRequestBody(null))
            }
            "HEAD" -> builder.head()
            "DELETE" -> {
                if (data != null) builder.delete(data.toRequestBody(null)) else builder.delete()
            }
            else -> builder.get()
        }

        client.newCall(builder.build()).execute().use { res ->
            val latestUrl = res.request.url.toString()
            if (res.code == 429 || latestUrl.contains("google.com/sorry")) {
                throw ReCaptchaException("reCaptcha Challenge requested", latestUrl)
            }
            val body = res.body?.string().orEmpty()
            return Response(
                res.code,
                res.message,
                res.headers.toMultimap(),
                body,
                latestUrl
            )
        }
    }

    companion object {
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
    }
}

class NewPipeAudioResolver(
    private val okHttpClient: OkHttpClient = OkHttpClient()
) {
    private fun ensureInitialized(): OkHttpNewPipeDownloader {
        downloader?.let { return it }
        synchronized(initLock) {
            downloader?.let { return it }
            val created = OkHttpNewPipeDownloader(okHttpClient)
            NewPipe.init(
                created,
                Localization.DEFAULT,
                ContentCountry.DEFAULT
            )
            downloader = created
            return created
        }
    }

    suspend fun resolveFullTrackStream(
        title: String,
        artist: String,
        expectedDurationMs: Long = 0L
    ): ResolvedAudioStream? = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext null
        runCatching {
            val activeDownloader = ensureInitialized()
            val cleanTitle = cleanTitle(title)
            val primaryArtist = artist.substringBefore(',').substringBefore('、').trim()

            val songQuery = listOf(cleanTitle, primaryArtist).filter { it.isNotBlank() }.joinToString(" ")
            val candidates = searchCandidates(songQuery, listOf("music_songs")).ifEmpty {
                searchCandidates("$songQuery audio".trim(), listOf("videos"))
            }.ifEmpty {
                val rawQuery = listOf(title.trim(), primaryArtist).filter { it.isNotBlank() }.joinToString(" ")
                searchCandidates(rawQuery, listOf("videos"))
            }

            if (candidates.isEmpty()) {
                Log.w(TAG, "NewPipe found no candidates for $title - $artist")
                return@runCatching null
            }

            val bestItem = pickBestCandidate(candidates, primaryArtist, expectedDurationMs)
                ?: return@runCatching null

            val streamInfo = StreamInfo.getInfo(ServiceList.YouTube, bestItem.url)
            if (streamInfo.duration <= MIN_FULL_TRACK_SEC) {
                Log.w(TAG, "NewPipe stream too short (${streamInfo.duration}s) for $title")
                return@runCatching null
            }

            val bestAudio = selectBestAudioStream(streamInfo.audioStreams) ?: run {
                Log.w(TAG, "NewPipe returned no playable M4A/audio stream for $title")
                return@runCatching null
            }

            val url = bestAudio.content
            val durationMs = streamInfo.duration * 1000L
            Log.i(
                TAG,
                "Resolved full-length stream: $title (duration=${streamInfo.duration}s, format=${bestAudio.format?.name ?: "UNKNOWN"}, delivery=${bestAudio.deliveryMethod}, bitrate=${bestAudio.averageBitrate}kbps)"
            )
            ResolvedAudioStream(
                url = url,
                durationMs = durationMs,
                isFullTrack = true,
                sourceLabel = "YouTube Music",
                userAgent = activeDownloader.lastPlayerUserAgent
            )
        }.onFailure { err ->
            Log.w(TAG, "NewPipe resolve failed for $title - $artist: ${err.message}")
        }.getOrNull()
    }

    private fun searchCandidates(query: String, contentFilters: List<String>): List<StreamInfoItem> {
        if (query.isBlank()) return emptyList()
        return runCatching {
            val extractor = ServiceList.YouTube.getSearchExtractor(query, contentFilters, "")
            extractor.fetchPage()
            extractor.initialPage.items
                .filterIsInstance<StreamInfoItem>()
                .filter { item ->
                    val sec = item.duration
                    sec in (MIN_FULL_TRACK_SEC + 1)..MAX_TRACK_DURATION_SEC
                }
                .take(8)
        }.onFailure { err ->
            Log.w(TAG, "NewPipe search failed ($contentFilters) for '$query': ${err.message}")
        }.getOrDefault(emptyList())
    }

    private fun pickBestCandidate(
        candidates: List<StreamInfoItem>,
        primaryArtist: String,
        expectedDurationMs: Long
    ): StreamInfoItem? {
        if (candidates.isEmpty()) return null
        val expectedSec = expectedDurationMs / 1000L
        return candidates.minByOrNull { item ->
            var penalty = if (expectedSec > 30L) {
                kotlin.math.abs(item.duration - expectedSec)
            } else {
                0L
            }
            val uploaderMatch = primaryArtist.isNotBlank() && (
                item.uploaderName.orEmpty().contains(primaryArtist, ignoreCase = true) ||
                    item.name.orEmpty().contains(primaryArtist, ignoreCase = true)
                )
            if (!uploaderMatch) {
                penalty += 25L
            }
            penalty
        }
    }

    private fun selectBestAudioStream(streams: List<AudioStream>): AudioStream? {
        val playable = streams.filter {
            it.isUrl && !it.content.isNullOrBlank() && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
        }.ifEmpty {
            streams.filter { it.isUrl && !it.content.isNullOrBlank() }
        }
        if (playable.isEmpty()) return null
        return playable
            .filter { it.format == MediaFormat.M4A || it.format == MediaFormat.MPEG_4 }
            .maxByOrNull { it.averageBitrate }
            ?: playable.maxByOrNull { it.averageBitrate }
    }

    private fun cleanTitle(title: String): String {
        var current = title
        repeat(4) {
            val next = current.replace(PARENTHETICAL_REGEX, " ")
            if (next == current) return@repeat
            current = next
        }
        val stripped = current.replace(Regex("\\s+"), " ").trim()
        return stripped.ifBlank { title.trim() }
    }

    companion object {
        private const val TAG = "SpotWearAudio"
        private const val MIN_FULL_TRACK_SEC = 45L
        private const val MAX_TRACK_DURATION_SEC = 900L
        private val PARENTHETICAL_REGEX = Regex(
            "\\s*(?:\\([^()]*\\)|\\[[^\\[\\]]*\\]|（[^（）]*）|【[^【】]*】|《[^《》]*》)"
        )
        private val initLock = Any()

        @Volatile
        private var downloader: OkHttpNewPipeDownloader? = null
    }
}
