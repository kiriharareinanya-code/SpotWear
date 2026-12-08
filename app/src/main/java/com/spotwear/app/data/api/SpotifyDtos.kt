package com.spotwear.app.data.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ImageDto(
    val url: String,
    val width: Int? = null,
    val height: Int? = null
)

@Serializable
data class ArtistDto(
    val id: String = "",
    val name: String = "Unknown Artist",
    val uri: String = ""
)

@Serializable
data class AlbumDto(
    val id: String = "",
    val name: String = "Unknown Album",
    val uri: String = "",
    val images: List<ImageDto> = emptyList(),
    val artists: List<ArtistDto> = emptyList(),
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("total_tracks") val totalTracks: Int = 0
)

@Serializable
data class TrackDto(
    val id: String = "",
    val uri: String = "",
    val name: String = "Unknown Track",
    val artists: List<ArtistDto> = emptyList(),
    val album: AlbumDto = AlbumDto(),
    @SerialName("duration_ms") val durationMs: Long = 0L,
    val explicit: Boolean = false,
    @SerialName("preview_url") val previewUrl: String? = null
)

@Serializable
data class DeviceDto(
    val id: String? = null,
    val name: String = "Unknown Device",
    val type: String = "Smartphone",
    @SerialName("is_active") val isActive: Boolean = false,
    @SerialName("volume_percent") val volumePercent: Int? = 50,
    @SerialName("supports_volume") val supportsVolume: Boolean = true
)

@Serializable
data class DevicesResponseDto(
    val devices: List<DeviceDto> = emptyList()
)

@Serializable
data class ContextDto(
    val type: String = "",
    val uri: String = ""
)

@Serializable
data class PlaybackStateDto(
    val device: DeviceDto? = null,
    @SerialName("shuffle_state") val shuffleState: Boolean = false,
    @SerialName("repeat_state") val repeatState: String = "off",
    @SerialName("progress_ms") val progressMs: Long? = 0L,
    @SerialName("is_playing") val isPlaying: Boolean = false,
    val item: TrackDto? = null,
    val context: ContextDto? = null
)

@Serializable
data class OwnerDto(
    val id: String = "",
    @SerialName("display_name") val displayName: String? = null
)

@Serializable
data class TracksCountDto(
    val total: Int = 0
)

@Serializable
data class PlaylistDto(
    val id: String = "",
    val uri: String = "",
    val name: String = "",
    val description: String? = null,
    val images: List<ImageDto> = emptyList(),
    val owner: OwnerDto = OwnerDto(),
    val tracks: TracksCountDto = TracksCountDto()
)

@Serializable
data class PagingDto<T>(
    val items: List<T> = emptyList(),
    val total: Int = 0,
    val limit: Int = 20,
    val offset: Int = 0
)

@Serializable
data class PlaylistTrackItemDto(
    val track: TrackDto? = null
)

@Serializable
data class SavedTrackItemDto(
    val track: TrackDto
)

@Serializable
data class SavedAlbumItemDto(
    val album: AlbumDto
)

@Serializable
data class PlayHistoryItemDto(
    val track: TrackDto
)

@Serializable
data class QueueResponseDto(
    @SerialName("currently_playing") val currentlyPlaying: TrackDto? = null,
    val queue: List<TrackDto> = emptyList()
)

@Serializable
data class SearchResponseDto(
    val tracks: PagingDto<TrackDto>? = null,
    val playlists: PagingDto<PlaylistDto>? = null
)

@Serializable
data class UserProfileDto(
    val id: String = "",
    @SerialName("display_name") val displayName: String? = null,
    val product: String = "free"
)

@Serializable
data class StartPlaybackBody(
    @SerialName("context_uri") val contextUri: String? = null,
    val uris: List<String>? = null,
    val offset: OffsetBody? = null,
    @SerialName("position_ms") val positionMs: Long? = null
)

@Serializable
data class OffsetBody(
    val uri: String? = null,
    val position: Int? = null
)

@Serializable
data class TransferPlaybackBody(
    @SerialName("device_ids") val deviceIds: List<String>,
    val play: Boolean = true
)
