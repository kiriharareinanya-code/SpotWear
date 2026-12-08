package com.spotwear.app.model

enum class AppMode {
    DEMO,
    SPOTIFY_CONNECTED
}

enum class RepeatMode {
    OFF,
    CONTEXT,
    TRACK
}

enum class DeviceType {
    WATCH,
    SMARTPHONE,
    COMPUTER,
    SPEAKER
}

enum class AudioQuality(val label: String, val bitrateLabel: String) {
    NORMAL("标准", "96 kbps"),
    HIGH("高音质", "160 kbps"),
    VERY_HIGH("极高音质", "320 kbps")
}

enum class SleepTimerOption(val label: String, val minutes: Int?) {
    OFF("关闭", null),
    MIN_15("15 分钟", 15),
    MIN_30("30 分钟", 30),
    MIN_60("60 分钟", 60),
    END_OF_TRACK("播完当前曲目", -1)
}

enum class BackgroundStyle(val label: String, val subtitle: String) {
    AMBIENT_COLOR("取色氛围", "跟随专辑莫奈主色"),
    COVER_BLUR("封面模糊", "高斯模糊通透玻璃"),
    PURE_BLACK("纯黑 OLED", "极简零光晕省电")
}

data class Track(
    val id: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkUrl: String? = null,
    val palettePrimary: Long = 0xFF1ED760,
    val paletteSecondary: Long = 0xFF0A3D22,
    val isLiked: Boolean = false,
    val isExplicit: Boolean = false,
    val bpm: Int? = null,
    val previewUrl: String? = null
)

data class Playlist(
    val id: String,
    val uri: String,
    val name: String,
    val description: String,
    val ownerName: String,
    val trackCount: Int,
    val artworkUrl: String? = null,
    val palettePrimary: Long = 0xFF1ED760,
    val paletteSecondary: Long = 0xFF122319,
    val tracks: List<Track> = emptyList(),
    val isDownloaded: Boolean = false,
    val categoryTag: String = "Mix"
)

data class Album(
    val id: String,
    val uri: String,
    val title: String,
    val artist: String,
    val year: Int,
    val trackCount: Int,
    val artworkUrl: String? = null,
    val palettePrimary: Long = 0xFF1ED760,
    val paletteSecondary: Long = 0xFF10201A
)

data class ConnectDevice(
    val id: String,
    val name: String,
    val type: DeviceType,
    val isActive: Boolean,
    val volumePercent: Int,
    val supportsVolume: Boolean = true
)

data class UserProfile(
    val id: String,
    val displayName: String,
    val product: String,
    val isPremium: Boolean
)

data class PlaybackState(
    val currentTrack: Track? = null,
    val isPlaying: Boolean = false,
    val progressMs: Long = 0L,
    val volumePercent: Int = 72,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val activeDevice: ConnectDevice? = null,
    val activeContextUri: String? = null,
    val activeContextName: String? = null
)

data class SearchResults(
    val tracks: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList()
)

const val DEFAULT_SPOTIFY_CLIENT_ID = "6ae118efb84145f5a006720ac7652e3e"

data class AppSettings(
    val dynamicAlbumColor: Boolean = true,
    val hapticFeedback: Boolean = true,
    val audioQuality: AudioQuality = AudioQuality.VERY_HIGH,
    val offlineMode: Boolean = false,
    val spotifyClientId: String = DEFAULT_SPOTIFY_CLIENT_ID,
    val backgroundStyle: BackgroundStyle = BackgroundStyle.AMBIENT_COLOR
)
