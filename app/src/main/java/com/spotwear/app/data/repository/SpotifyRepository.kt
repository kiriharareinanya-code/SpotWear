package com.spotwear.app.data.repository

import com.spotwear.app.data.api.AlbumDto
import com.spotwear.app.data.api.DeviceDto
import com.spotwear.app.data.api.OffsetBody
import com.spotwear.app.data.api.PlaylistDto
import com.spotwear.app.data.api.SpotifyApiService
import com.spotwear.app.data.api.StartPlaybackBody
import com.spotwear.app.data.api.TrackDto
import com.spotwear.app.data.api.TransferPlaybackBody
import com.spotwear.app.data.auth.SpotifyPkceAuth
import com.spotwear.app.data.auth.TokenStore
import com.spotwear.app.model.Album
import com.spotwear.app.model.AppMode
import com.spotwear.app.model.AppSettings
import com.spotwear.app.model.ConnectDevice
import com.spotwear.app.model.DeviceType
import com.spotwear.app.model.PlaybackState
import com.spotwear.app.model.Playlist
import com.spotwear.app.model.RepeatMode
import com.spotwear.app.model.SearchResults
import com.spotwear.app.model.Track
import com.spotwear.app.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlin.math.abs

interface SpotifyRepository {
    val settingsFlow: Flow<AppSettings>
    suspend fun isSpotifyConnected(): Boolean
    suspend fun getValidAccessToken(): String?
    suspend fun getValidAudioAccessToken(): String? = getValidAccessToken()
    suspend fun getMode(): AppMode
    suspend fun getUserProfile(): Result<UserProfile>
    suspend fun getPlaybackState(): Result<PlaybackState>
    suspend fun getPlaylists(): Result<List<Playlist>>
    suspend fun getPlaylistTracks(playlistId: String): Result<List<Track>>
    suspend fun getLikedSongs(): Result<List<Track>>
    suspend fun getRecentlyPlayed(): Result<List<Track>>
    suspend fun getSavedAlbums(): Result<List<Album>>
    suspend fun getDevices(): Result<List<ConnectDevice>>
    suspend fun getQueue(): Result<List<Track>>
    suspend fun playOrResume(contextUri: String? = null, trackUri: String? = null): Result<Unit>
    suspend fun pause(): Result<Unit>
    suspend fun skipNext(): Result<Unit>
    suspend fun skipPrevious(): Result<Unit>
    suspend fun seekTo(positionMs: Long): Result<Unit>
    suspend fun setVolume(volumePercent: Int): Result<Unit>
    suspend fun setShuffle(enabled: Boolean): Result<Unit>
    suspend fun setRepeat(mode: RepeatMode): Result<Unit>
    suspend fun transferPlayback(deviceId: String): Result<Unit>
    suspend fun toggleLikeTrack(trackId: String, currentlyLiked: Boolean): Result<Boolean>
    suspend fun addToQueue(trackUri: String): Result<Unit>
    suspend fun search(query: String): Result<SearchResults>
    suspend fun updateSettings(transform: (AppSettings) -> AppSettings)
    suspend fun saveClientId(clientId: String)
    suspend fun disconnectSpotify()
}

class HybridSpotifyRepository(
    private val api: SpotifyApiService,
    private val tokenStore: TokenStore,
    private val pkceAuth: SpotifyPkceAuth
) : SpotifyRepository {

    override val settingsFlow: Flow<AppSettings> = tokenStore.settingsFlow

    private var forceDemoMode: Boolean = false

    private val palettePool: List<Pair<Long, Long>> = listOf(
        0xFF1ED760L to 0xFF0A3820L,
        0xFF4CC9F0L to 0xFF122845L,
        0xFFB583FFL to 0xFF2B184BL,
        0xFFFF6B35L to 0xFF49170AL,
        0xFF2EE59DL to 0xFF0A382CL,
        0xFFFF4D6DL to 0xFF4B0E21L
    )

    fun setForceDemoMode(demo: Boolean) {
        forceDemoMode = demo
    }

    override suspend fun isSpotifyConnected(): Boolean {
        return tokenStore.getTokens().hasValidRefreshOrAccess
    }

    override suspend fun getMode(): AppMode {
        return if (!forceDemoMode && isSpotifyConnected()) AppMode.SPOTIFY_CONNECTED else AppMode.DEMO
    }

    override suspend fun getValidAccessToken(): String? {
        return getBearerHeader()?.removePrefix("Bearer ")?.takeIf { it.isNotBlank() }
    }

    override suspend fun getValidAudioAccessToken(): String? {
        val audioTokens = tokenStore.getAudioTokens()
        if (audioTokens.hasValidRefreshOrAccess) {
            if (!audioTokens.isAccessTokenExpired()) {
                val cached = audioTokens.accessToken?.takeIf { it.isNotBlank() }
                if (cached != null) return cached
            }
            val refresh = audioTokens.refreshToken
            val clientId = audioTokens.clientId.ifBlank { null }
            if (!refresh.isNullOrBlank() && clientId != null) {
                val refreshed = pkceAuth.refreshAccessToken(clientId, refresh).getOrNull()
                if (refreshed != null) {
                    tokenStore.saveAudioTokens(
                        accessToken = refreshed.accessToken,
                        refreshToken = refreshed.refreshToken ?: refresh,
                        expiresInSeconds = refreshed.expiresIn,
                        clientId = clientId
                    )
                    return refreshed.accessToken.takeIf { it.isNotBlank() }
                }
            }
        }
        return getValidAccessToken()
    }

    private suspend fun getBearerHeader(): String? {
        val tokens = tokenStore.getTokens()
        if (!tokens.hasValidRefreshOrAccess) return null
        if (!tokens.isAccessTokenExpired()) {
            return "Bearer ${tokens.accessToken}"
        }
        val refresh = tokens.refreshToken ?: return null
        if (tokens.clientId.isBlank()) return null
        val refreshed = pkceAuth.refreshAccessToken(tokens.clientId, refresh).getOrNull() ?: return null
        tokenStore.saveTokens(
            accessToken = refreshed.accessToken,
            refreshToken = refreshed.refreshToken ?: refresh,
            expiresInSeconds = refreshed.expiresIn,
            clientId = tokens.clientId
        )
        return "Bearer ${refreshed.accessToken}"
    }

    override suspend fun getUserProfile(): Result<UserProfile> = runCatching {
        if (getMode() == AppMode.DEMO) return@runCatching DemoCatalog.userProfile
        val auth = getBearerHeader() ?: return@runCatching DemoCatalog.userProfile
        val dto = api.getCurrentUser(auth)
        UserProfile(
            id = dto.id,
            displayName = dto.displayName ?: dto.id,
            product = dto.product,
            isPremium = dto.product.equals("premium", ignoreCase = true)
        )
    }

    override suspend fun getPlaybackState(): Result<PlaybackState> = runCatching {
        val auth = getBearerHeader() ?: error("Not connected")
        val response = api.getPlaybackState(auth)
        if (response.code() == 204 || response.body() == null) {
            return@runCatching PlaybackState()
        }
        val dto = response.body()!!
        val track = dto.item?.let { mapTrack(it, false) }
        val liked = if (track != null && track.id.isNotBlank()) {
            runCatching { api.checkSavedTracks(auth, track.id).firstOrNull() ?: false }.getOrDefault(false)
        } else {
            false
        }
        PlaybackState(
            currentTrack = track?.copy(isLiked = liked),
            isPlaying = dto.isPlaying,
            progressMs = dto.progressMs ?: 0L,
            volumePercent = dto.device?.volumePercent ?: 70,
            shuffleEnabled = dto.shuffleState,
            repeatMode = when (dto.repeatState.lowercase()) {
                "track" -> RepeatMode.TRACK
                "context" -> RepeatMode.CONTEXT
                else -> RepeatMode.OFF
            },
            activeDevice = dto.device?.let(::mapDevice),
            activeContextUri = dto.context?.uri
        )
    }

    override suspend fun getPlaylists(): Result<List<Playlist>> = runCatching {
        if (getMode() == AppMode.DEMO) return@runCatching DemoCatalog.playlists
        val auth = getBearerHeader() ?: return@runCatching DemoCatalog.playlists
        api.getUserPlaylists(auth).items.map(::mapPlaylist)
    }

    override suspend fun getPlaylistTracks(playlistId: String): Result<List<Track>> = runCatching {
        if (getMode() == AppMode.DEMO) {
            return@runCatching DemoCatalog.playlists.firstOrNull { it.id == playlistId }?.tracks
                ?: DemoCatalog.tracks
        }
        val auth = getBearerHeader() ?: return@runCatching emptyList()
        val tracks = api.getPlaylistTracks(auth, playlistId).items.mapNotNull { it.track }.map { mapTrack(it, false) }
        val ids = tracks.map { it.id }.filter { it.isNotBlank() }.take(50)
        val likedFlags = if (ids.isNotEmpty()) {
            runCatching { api.checkSavedTracks(auth, ids.joinToString(",")) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        tracks.mapIndexed { index, track ->
            track.copy(isLiked = likedFlags.getOrNull(index) ?: false)
        }
    }

    override suspend fun getLikedSongs(): Result<List<Track>> = runCatching {
        if (getMode() == AppMode.DEMO) return@runCatching DemoCatalog.tracks.filter { it.isLiked }
        val auth = getBearerHeader() ?: return@runCatching emptyList()
        api.getLikedSongs(auth).items.map { mapTrack(it.track, isLiked = true) }
    }

    override suspend fun getRecentlyPlayed(): Result<List<Track>> = runCatching {
        if (getMode() == AppMode.DEMO) return@runCatching DemoCatalog.tracks.take(6)
        val auth = getBearerHeader() ?: return@runCatching emptyList()
        api.getRecentlyPlayed(auth).items.map { mapTrack(it.track, isLiked = false) }.distinctBy { it.id }
    }

    override suspend fun getSavedAlbums(): Result<List<Album>> = runCatching {
        if (getMode() == AppMode.DEMO) return@runCatching DemoCatalog.albums
        val auth = getBearerHeader() ?: return@runCatching emptyList()
        api.getSavedAlbums(auth).items.map { mapAlbum(it.album) }
    }

    override suspend fun getDevices(): Result<List<ConnectDevice>> = runCatching {
        if (getMode() == AppMode.DEMO) return@runCatching DemoCatalog.devices
        val auth = getBearerHeader() ?: return@runCatching emptyList()
        api.getAvailableDevices(auth).devices.map(::mapDevice)
    }

    override suspend fun getQueue(): Result<List<Track>> = runCatching {
        if (getMode() == AppMode.DEMO) return@runCatching DemoCatalog.tracks.drop(1)
        val auth = getBearerHeader() ?: return@runCatching emptyList()
        api.getQueue(auth).queue.map { mapTrack(it, false) }
    }

    override suspend fun playOrResume(contextUri: String?, trackUri: String?): Result<Unit> = runCatching {
        if (getMode() == AppMode.DEMO) return@runCatching
        val auth = getBearerHeader() ?: error("Not authenticated")
        val body = when {
            contextUri != null && trackUri != null -> StartPlaybackBody(
                contextUri = contextUri,
                offset = OffsetBody(uri = trackUri)
            )
            contextUri != null -> StartPlaybackBody(contextUri = contextUri)
            trackUri != null -> StartPlaybackBody(uris = listOf(trackUri))
            else -> null
        }
        val response = api.startResumePlayback(auth, body = body)
        if (!response.isSuccessful) error("Play failed (${response.code()})")
    }

    override suspend fun pause(): Result<Unit> = runCatching {
        if (getMode() == AppMode.DEMO) return@runCatching
        val auth = getBearerHeader() ?: error("Not authenticated")
        val response = api.pausePlayback(auth)
        if (!response.isSuccessful) error("Pause failed (${response.code()})")
    }

    override suspend fun skipNext(): Result<Unit> = runCatching {
        if (getMode() == AppMode.DEMO) return@runCatching
        val auth = getBearerHeader() ?: error("Not authenticated")
        val response = api.skipToNext(auth)
        if (!response.isSuccessful) error("Skip next failed (${response.code()})")
    }

    override suspend fun skipPrevious(): Result<Unit> = runCatching {
        if (getMode() == AppMode.DEMO) return@runCatching
        val auth = getBearerHeader() ?: error("Not authenticated")
        val response = api.skipToPrevious(auth)
        if (!response.isSuccessful) error("Skip previous failed (${response.code()})")
    }

    override suspend fun seekTo(positionMs: Long): Result<Unit> = runCatching {
        if (getMode() == AppMode.DEMO) return@runCatching
        val auth = getBearerHeader() ?: error("Not authenticated")
        val response = api.seekToPosition(auth, positionMs)
        if (!response.isSuccessful) error("Seek failed (${response.code()})")
    }

    override suspend fun setVolume(volumePercent: Int): Result<Unit> = runCatching {
        if (getMode() == AppMode.DEMO) return@runCatching
        val auth = getBearerHeader() ?: error("Not authenticated")
        val response = api.setVolume(auth, volumePercent.coerceIn(0, 100))
        if (!response.isSuccessful) error("Volume failed (${response.code()})")
    }

    override suspend fun setShuffle(enabled: Boolean): Result<Unit> = runCatching {
        if (getMode() == AppMode.DEMO) return@runCatching
        val auth = getBearerHeader() ?: error("Not authenticated")
        val response = api.setShuffle(auth, enabled)
        if (!response.isSuccessful) error("Shuffle failed (${response.code()})")
    }

    override suspend fun setRepeat(mode: RepeatMode): Result<Unit> = runCatching {
        if (getMode() == AppMode.DEMO) return@runCatching
        val auth = getBearerHeader() ?: error("Not authenticated")
        val state = when (mode) {
            RepeatMode.OFF -> "off"
            RepeatMode.CONTEXT -> "context"
            RepeatMode.TRACK -> "track"
        }
        val response = api.setRepeat(auth, state)
        if (!response.isSuccessful) error("Repeat failed (${response.code()})")
    }

    override suspend fun transferPlayback(deviceId: String): Result<Unit> = runCatching {
        if (getMode() == AppMode.DEMO) return@runCatching
        val auth = getBearerHeader() ?: error("Not authenticated")
        val response = api.transferPlayback(auth, TransferPlaybackBody(listOf(deviceId), play = true))
        if (!response.isSuccessful) error("Transfer playback failed (${response.code()})")
    }

    override suspend fun toggleLikeTrack(trackId: String, currentlyLiked: Boolean): Result<Boolean> = runCatching {
        val nextLiked = !currentlyLiked
        if (getMode() == AppMode.DEMO) return@runCatching nextLiked
        val auth = getBearerHeader() ?: error("Not authenticated")
        val response = if (nextLiked) api.saveTracks(auth, trackId) else api.removeTracks(auth, trackId)
        if (!response.isSuccessful) error("Update liked track failed (${response.code()})")
        nextLiked
    }

    override suspend fun addToQueue(trackUri: String): Result<Unit> = runCatching {
        if (getMode() == AppMode.DEMO) return@runCatching
        val auth = getBearerHeader() ?: error("Not authenticated")
        val response = api.addToQueue(auth, trackUri)
        if (!response.isSuccessful) error("Add to queue failed (${response.code()})")
    }

    override suspend fun search(query: String): Result<SearchResults> = runCatching {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@runCatching SearchResults()
        if (getMode() == AppMode.DEMO) {
            val q = trimmed.lowercase()
            val matchedTracks = DemoCatalog.tracks.filter {
                it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.album.lowercase().contains(q)
            }
            val matchedPlaylists = DemoCatalog.playlists.filter {
                it.name.lowercase().contains(q) ||
                    it.description.lowercase().contains(q) ||
                    it.categoryTag.lowercase().contains(q)
            }
            return@runCatching SearchResults(tracks = matchedTracks, playlists = matchedPlaylists)
        }
        val auth = getBearerHeader() ?: return@runCatching SearchResults()
        val dto = api.search(auth, trimmed)
        SearchResults(
            tracks = dto.tracks?.items?.map { mapTrack(it, false) }.orEmpty(),
            playlists = dto.playlists?.items?.map(::mapPlaylist).orEmpty()
        )
    }

    override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        tokenStore.updateSettings(transform)
    }

    override suspend fun saveClientId(clientId: String) {
        tokenStore.saveClientId(clientId)
    }

    override suspend fun disconnectSpotify() {
        tokenStore.clearTokens()
    }

    private fun paletteFor(seed: String): Pair<Long, Long> {
        val idx = abs(seed.hashCode()) % palettePool.size
        return palettePool[idx]
    }

    private fun mapTrack(dto: TrackDto, isLiked: Boolean): Track {
        val (primary, secondary) = paletteFor(dto.id.ifBlank { dto.name })
        return Track(
            id = dto.id,
            uri = dto.uri,
            title = dto.name,
            artist = dto.artists.joinToString(", ") { it.name }.ifBlank { "Unknown Artist" },
            album = dto.album.name,
            durationMs = dto.durationMs,
            artworkUrl = dto.album.images.firstOrNull()?.url,
            palettePrimary = primary,
            paletteSecondary = secondary,
            isLiked = isLiked,
            isExplicit = dto.explicit,
            previewUrl = dto.previewUrl
        )
    }

    private fun mapPlaylist(dto: PlaylistDto): Playlist {
        val (primary, secondary) = paletteFor(dto.id.ifBlank { dto.name })
        return Playlist(
            id = dto.id,
            uri = dto.uri,
            name = dto.name,
            description = dto.description.orEmpty(),
            ownerName = dto.owner.displayName ?: dto.owner.id,
            trackCount = dto.tracks.total,
            artworkUrl = dto.images.firstOrNull()?.url,
            palettePrimary = primary,
            paletteSecondary = secondary
        )
    }

    private fun mapAlbum(dto: AlbumDto): Album {
        val (primary, secondary) = paletteFor(dto.id.ifBlank { dto.name })
        val year = dto.releaseDate?.take(4)?.toIntOrNull() ?: 2025
        return Album(
            id = dto.id,
            uri = dto.uri,
            title = dto.name,
            artist = dto.artists.joinToString(", ") { it.name }.ifBlank { "Unknown Artist" },
            year = year,
            trackCount = dto.totalTracks,
            artworkUrl = dto.images.firstOrNull()?.url,
            palettePrimary = primary,
            paletteSecondary = secondary
        )
    }

    private fun mapDevice(dto: DeviceDto): ConnectDevice {
        val type = when (dto.type.lowercase()) {
            "computer" -> DeviceType.COMPUTER
            "speaker", "avr", "castvideo", "castaudio" -> DeviceType.SPEAKER
            "watch" -> DeviceType.WATCH
            else -> DeviceType.SMARTPHONE
        }
        return ConnectDevice(
            id = dto.id ?: dto.name,
            name = dto.name,
            type = type,
            isActive = dto.isActive,
            volumePercent = dto.volumePercent ?: 60,
            supportsVolume = dto.supportsVolume
        )
    }
}
