package com.spotwear.app.audio

import android.util.Log
import androidx.annotation.Keep

@Keep
class LibrespotNativeBridge(
    private val listener: Listener
) {
    interface Listener {
        fun onPcmData(pcm: ByteArray)
        fun onSinkStart()
        fun onSinkStop()
        fun onConnected()
        fun onError(message: String)
        fun onPlayerEvent(type: String, trackId: String, positionMs: Long, durationMs: Long)
    }

    external fun nativeInit()
    external fun nativeConnect(accessToken: String)
    external fun nativeLoadAndPlay(trackUri: String, positionMs: Long, startPlaying: Boolean)
    external fun nativePlay()
    external fun nativePause()
    external fun nativeSeek(positionMs: Long)
    external fun nativeStop()
    external fun nativeDisconnect()

    @Keep
    fun onPcmData(pcm: ByteArray) {
        listener.onPcmData(pcm)
    }

    @Keep
    fun onSinkStart() {
        listener.onSinkStart()
    }

    @Keep
    fun onSinkStop() {
        listener.onSinkStop()
    }

    @Keep
    fun onConnected() {
        listener.onConnected()
    }

    @Keep
    fun onError(message: String) {
        listener.onError(message)
    }

    @Keep
    fun onPlayerEvent(type: String, trackId: String, positionMs: Long, durationMs: Long) {
        listener.onPlayerEvent(type, trackId, positionMs, durationMs)
    }

    companion object {
        private const val TAG = "SpotWearAudio"

        val isLibraryLoaded: Boolean = try {
            System.loadLibrary("spotwear_audio")
            runCatching { Log.i(TAG, "Loaded native library spotwear_audio") }
            true
        } catch (err: UnsatisfiedLinkError) {
            runCatching { Log.w(TAG, "Native library spotwear_audio unavailable: ${err.message}") }
            false
        }
    }
}
