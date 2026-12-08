package com.spotwear.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.max
import kotlin.math.roundToInt

class WatchSpeakerAudioEngine(
    context: Context
) : LocalAudioEngine, LibrespotNativeBridge.Listener {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    override val isNativeAvailable: Boolean
        get() = LibrespotNativeBridge.isLibraryLoaded

    private val _state = MutableStateFlow(
        LocalAudioState(
            isNativeAvailable = isNativeAvailable,
            volumePercent = readCurrentVolumePercent()
        )
    )
    override val state: StateFlow<LocalAudioState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<LocalAudioEvent>(extraBufferCapacity = 32)
    override val events: SharedFlow<LocalAudioEvent> = _events.asSharedFlow()

    private val bridge = LibrespotNativeBridge(this)
    private val trackLock = Any()

    @Volatile
    private var audioTrack: AudioTrack? = null

    @Volatile
    private var pendingPlay: PendingPlay? = null

    @Volatile
    private var lastRequestedTrack: PendingPlay? = null

    @Volatile
    private var hasLoadedTrackInNative: Boolean = false

    private var focusRequest: AudioFocusRequest? = null
    private var hasAudioFocus: Boolean = false

    private data class PendingPlay(
        val uri: String,
        val positionMs: Long
    )

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                Log.i(TAG, "Audio focus lost ($focusChange), pausing local playback")
                pause()
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                Log.d(TAG, "Audio focus gained")
            }
        }
    }

    init {
        if (isNativeAvailable) {
            bridge.nativeInit()
            Log.i(TAG, "WatchSpeakerAudioEngine initialized (nativeAvailable=true)")
        } else {
            Log.w(TAG, "WatchSpeakerAudioEngine initialized (nativeAvailable=false)")
        }
    }

    override fun connect(accessToken: String) {
        if (!isNativeAvailable) {
            emitError("本地音频引擎未就绪 (libspotwear_audio 未加载)")
            return
        }
        if (accessToken.isBlank()) {
            emitError("Spotify 访问令牌为空，无法建立本地连接")
            return
        }
        Log.i(TAG, "Connecting librespot session (token redacted)")
        _state.update { it.copy(isConnecting = true, lastError = null) }
        bridge.nativeConnect(accessToken)
    }

    override fun playTrack(uri: String, positionMs: Long) {
        if (!isNativeAvailable) {
            emitError("本地音频引擎未就绪 (libspotwear_audio 未加载)")
            return
        }
        val clampedPos = positionMs.coerceAtLeast(0L)
        val request = PendingPlay(uri, clampedPos)
        lastRequestedTrack = request
        if (!_state.value.isConnected) {
            Log.i(TAG, "Queueing playTrack($uri) until session connects")
            pendingPlay = request
            _state.update {
                it.copy(
                    isPlaying = true,
                    isLoading = true,
                    currentTrackId = uri,
                    positionMs = clampedPos,
                    lastError = null
                )
            }
            return
        }
        pendingPlay = null
        Log.i(TAG, "Loading and playing track: $uri at ${clampedPos}ms")
        _state.update {
            it.copy(
                isPlaying = true,
                isLoading = true,
                currentTrackId = uri,
                positionMs = clampedPos,
                lastError = null
            )
        }
        hasLoadedTrackInNative = true
        bridge.nativeLoadAndPlay(uri, clampedPos, true)
    }

    override fun play() {
        if (!isNativeAvailable) return
        val fallback = lastRequestedTrack
        if (!hasLoadedTrackInNative && fallback != null) {
            Log.i(TAG, "Resuming via playTrack(${fallback.uri}) since track was not loaded yet")
            playTrack(fallback.uri, fallback.positionMs)
            return
        }
        Log.i(TAG, "Resuming local playback")
        _state.update { it.copy(isPlaying = true, lastError = null) }
        bridge.nativePlay()
    }

    override fun pause() {
        if (!isNativeAvailable) return
        Log.i(TAG, "Pausing local playback")
        pendingPlay = null
        _state.update { it.copy(isPlaying = false, isLoading = false) }
        if (hasLoadedTrackInNative) {
            bridge.nativePause()
        }
    }

    override fun seekTo(positionMs: Long) {
        if (!isNativeAvailable) return
        val clamped = positionMs.coerceAtLeast(0L)
        Log.d(TAG, "Seeking local playback to ${clamped}ms")
        lastRequestedTrack = lastRequestedTrack?.copy(positionMs = clamped)
        _state.update { it.copy(positionMs = clamped) }
        if (hasLoadedTrackInNative) {
            bridge.nativeSeek(clamped)
        }
    }

    override fun stop() {
        pendingPlay = null
        hasLoadedTrackInNative = false
        if (isNativeAvailable) {
            Log.i(TAG, "Stopping local playback")
            bridge.nativeStop()
        }
        releaseAudioTrackAndFocus()
        _state.update { it.copy(isPlaying = false, isLoading = false) }
    }

    override fun setVolumePercent(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        runCatching {
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val minVol = audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC)
            val targetVol = minVol + ((clamped / 100f) * (maxVol - minVol)).roundToInt()
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
        }.onFailure { err ->
            Log.w(TAG, "Failed to update STREAM_MUSIC volume: ${err.message}")
        }
        _state.update { it.copy(volumePercent = clamped) }
    }

    override fun disconnect() {
        pendingPlay = null
        hasLoadedTrackInNative = false
        if (isNativeAvailable) {
            Log.i(TAG, "Disconnecting librespot session")
            bridge.nativeDisconnect()
        }
        releaseAudioTrackAndFocus()
        _state.update {
            it.copy(
                isConnected = false,
                isConnecting = false,
                isPlaying = false,
                isLoading = false
            )
        }
    }

    override fun onSinkStart() {
        Log.i(TAG, "Sink start: configuring AudioTrack (${SAMPLE_RATE_HZ}Hz stereo PCM16)")
        requestAudioFocus()
        synchronized(trackLock) {
            releaseAudioTrackLocked()
            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).let { if (it <= 0) DEFAULT_FALLBACK_MIN_BUF else it }
            val bufferBytes = max(minBuf * 4, MIN_BUFFER_BYTES)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE_HZ)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            if (track.state == AudioTrack.STATE_INITIALIZED) {
                track.play()
                audioTrack = track
                Log.i(TAG, "AudioTrack started (bufferBytes=$bufferBytes)")
            } else {
                Log.e(TAG, "AudioTrack failed to initialize (state=${track.state})")
                track.release()
            }
        }
    }

    override fun onPcmData(pcm: ByteArray) {
        if (pcm.isEmpty()) return
        val track = audioTrack ?: return
        if (track.state != AudioTrack.STATE_INITIALIZED) return
        try {
            track.write(pcm, 0, pcm.size, AudioTrack.WRITE_BLOCKING)
        } catch (err: IllegalStateException) {
            Log.w(TAG, "AudioTrack write interrupted: ${err.message}")
        }
    }

    override fun onSinkStop() {
        Log.i(TAG, "Sink stop: releasing AudioTrack and abandoning audio focus")
        releaseAudioTrackAndFocus()
    }

    override fun onConnected() {
        Log.i(TAG, "Librespot session connected")
        _state.update {
            it.copy(
                isConnected = true,
                isConnecting = false,
                lastError = null
            )
        }
        _events.tryEmit(LocalAudioEvent.Connected)

        val queued = pendingPlay
        if (queued != null) {
            pendingPlay = null
            Log.i(TAG, "Dispatching queued track after connect: ${queued.uri}")
            hasLoadedTrackInNative = true
            bridge.nativeLoadAndPlay(queued.uri, queued.positionMs, true)
        }
    }

    override fun onError(message: String) {
        Log.e(TAG, "Librespot error: $message")
        pendingPlay = null
        hasLoadedTrackInNative = false
        val sessionBroken = message.contains("BadCredentials", ignoreCase = true) ||
            message.contains("disconnect", ignoreCase = true) ||
            message.contains("session", ignoreCase = true)
        _state.update {
            it.copy(
                isConnected = if (sessionBroken) false else it.isConnected,
                isConnecting = false,
                isLoading = false,
                isPlaying = false,
                lastError = message
            )
        }
        _events.tryEmit(LocalAudioEvent.Error(message))
    }

    override fun onPlayerEvent(type: String, trackId: String, positionMs: Long, durationMs: Long) {
        Log.d(TAG, "Player event: type=$type trackId=$trackId pos=$positionMs dur=$durationMs")
        when (type.uppercase()) {
            "PLAYING" -> {
                _state.update {
                    it.copy(
                        isPlaying = true,
                        isLoading = false,
                        currentTrackId = trackId,
                        positionMs = positionMs,
                        durationMs = durationMs,
                        lastError = null
                    )
                }
                _events.tryEmit(LocalAudioEvent.Playing(trackId, positionMs, durationMs))
            }
            "PAUSED" -> {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isLoading = false,
                        currentTrackId = trackId,
                        positionMs = positionMs,
                        durationMs = durationMs
                    )
                }
                _events.tryEmit(LocalAudioEvent.Paused(trackId, positionMs, durationMs))
            }
            "STOPPED" -> {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isLoading = false,
                        currentTrackId = trackId
                    )
                }
                _events.tryEmit(LocalAudioEvent.Stopped(trackId))
            }
            "END_OF_TRACK" -> {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isLoading = false,
                        currentTrackId = trackId
                    )
                }
                _events.tryEmit(LocalAudioEvent.EndOfTrack(trackId))
            }
            "LOADING" -> {
                _state.update {
                    it.copy(
                        isLoading = true,
                        currentTrackId = trackId,
                        positionMs = positionMs
                    )
                }
                _events.tryEmit(LocalAudioEvent.Loading(trackId, positionMs))
            }
            "UNAVAILABLE" -> {
                _state.update {
                    it.copy(
                        isLoading = false,
                        isPlaying = false,
                        currentTrackId = trackId,
                        lastError = "曲目不可播放 ($trackId)"
                    )
                }
                _events.tryEmit(LocalAudioEvent.Unavailable(trackId))
            }
            else -> {
                Log.w(TAG, "Unhandled player event type: $type")
            }
        }
    }

    private fun requestAudioFocus() {
        if (hasAudioFocus) return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setOnAudioFocusChangeListener(focusChangeListener)
            .build()
        focusRequest = request
        val result = audioManager.requestAudioFocus(request)
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        Log.d(TAG, "Audio focus request result=$result granted=$hasAudioFocus")
    }

    private fun abandonAudioFocus() {
        val request = focusRequest ?: return
        audioManager.abandonAudioFocusRequest(request)
        focusRequest = null
        hasAudioFocus = false
    }

    private fun releaseAudioTrackAndFocus() {
        synchronized(trackLock) {
            releaseAudioTrackLocked()
        }
        abandonAudioFocus()
    }

    private fun releaseAudioTrackLocked() {
        val track = audioTrack ?: return
        audioTrack = null
        runCatching {
            if (track.state == AudioTrack.STATE_INITIALIZED) {
                track.pause()
                track.flush()
                track.stop()
            }
        }.onFailure { err ->
            Log.w(TAG, "Error stopping AudioTrack: ${err.message}")
        }
        runCatching {
            track.release()
        }.onFailure { err ->
            Log.w(TAG, "Error releasing AudioTrack: ${err.message}")
        }
    }

    private fun readCurrentVolumePercent(): Int {
        return runCatching {
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (maxVol <= 0) return 70
            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            ((curVol.toFloat() / maxVol.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
        }.getOrDefault(70)
    }

    private fun emitError(message: String) {
        Log.e(TAG, message)
        _state.update { it.copy(isConnecting = false, isLoading = false, lastError = message) }
        _events.tryEmit(LocalAudioEvent.Error(message))
    }

    companion object {
        private const val TAG = "SpotWearAudio"
        private const val SAMPLE_RATE_HZ = 44100
        private const val MIN_BUFFER_BYTES = 32768
        private const val DEFAULT_FALLBACK_MIN_BUF = 8192
    }
}
