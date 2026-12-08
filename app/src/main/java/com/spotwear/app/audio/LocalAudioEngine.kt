package com.spotwear.app.audio

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

data class LocalAudioState(
    val isNativeAvailable: Boolean = false,
    val isConnected: Boolean = false,
    val isConnecting: Boolean = false,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val currentTrackId: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volumePercent: Int = 70,
    val lastError: String? = null
)

sealed interface LocalAudioEvent {
    data object Connected : LocalAudioEvent
    data class Playing(val trackId: String, val positionMs: Long, val durationMs: Long) : LocalAudioEvent
    data class Paused(val trackId: String, val positionMs: Long, val durationMs: Long) : LocalAudioEvent
    data class Stopped(val trackId: String) : LocalAudioEvent
    data class EndOfTrack(val trackId: String) : LocalAudioEvent
    data class Loading(val trackId: String, val positionMs: Long) : LocalAudioEvent
    data class Unavailable(val trackId: String) : LocalAudioEvent
    data class Error(val message: String) : LocalAudioEvent
}

interface LocalAudioEngine {
    val isNativeAvailable: Boolean
    val state: StateFlow<LocalAudioState>
    val events: SharedFlow<LocalAudioEvent>

    fun connect(accessToken: String)
    fun playTrack(uri: String, positionMs: Long = 0L)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun stop()
    fun setVolumePercent(percent: Int)
    fun disconnect()
}
