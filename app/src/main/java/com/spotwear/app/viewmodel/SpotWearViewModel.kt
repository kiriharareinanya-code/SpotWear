package com.spotwear.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spotwear.app.audio.FallbackAudioPlayer
import com.spotwear.app.audio.LocalAudioEngine
import com.spotwear.app.audio.LocalAudioEvent
import com.spotwear.app.data.auth.PendingAuthSession
import com.spotwear.app.data.auth.SpotifyPkceAuth
import com.spotwear.app.data.auth.TokenStore
import com.spotwear.app.data.repository.DemoCatalog
import com.spotwear.app.data.repository.HybridSpotifyRepository
import com.spotwear.app.data.repository.SpotifyRepository
import com.spotwear.app.model.Album
import com.spotwear.app.model.AppMode
import com.spotwear.app.model.AppSettings
import com.spotwear.app.model.AudioQuality
import com.spotwear.app.model.BackgroundStyle
import com.spotwear.app.model.ConnectDevice
import com.spotwear.app.model.DeviceType
import com.spotwear.app.model.PlaybackState
import com.spotwear.app.model.Playlist
import com.spotwear.app.model.RepeatMode
import com.spotwear.app.model.SearchResults
import com.spotwear.app.model.SleepTimerOption
import com.spotwear.app.model.Track
import com.spotwear.app.model.UserProfile
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class SpotWearUiState(
    val mode: AppMode = AppMode.DEMO,
    val isSpotifyAuthorized: Boolean = false,
    val userProfile: UserProfile = DemoCatalog.userProfile,
    val playback: PlaybackState = PlaybackState(
        currentTrack = DemoCatalog.tracks.first(),
        isPlaying = true,
        progressMs = 68_000L,
        volumePercent = 74,
        shuffleEnabled = false,
        repeatMode = RepeatMode.CONTEXT,
        activeDevice = DemoCatalog.devices.first(),
        activeContextUri = DemoCatalog.playlists.first().uri,
        activeContextName = DemoCatalog.playlists.first().name
    ),
    val playlists: List<Playlist> = DemoCatalog.playlists,
    val likedSongs: List<Track> = DemoCatalog.tracks.filter { it.isLiked },
    val recentlyPlayed: List<Track> = DemoCatalog.tracks.take(6),
    val savedAlbums: List<Album> = DemoCatalog.albums,
    val devices: List<ConnectDevice> = DemoCatalog.devices,
    val queue: List<Track> = DemoCatalog.tracks.drop(1).take(6),
    val selectedPlaylist: Playlist? = DemoCatalog.playlists.first(),
    val selectedPlaylistTracks: List<Track> = DemoCatalog.playlists.first().tracks,
    val searchQuery: String = "",
    val selectedMoodTag: String? = null,
    val searchResults: SearchResults = SearchResults(
        tracks = DemoCatalog.tracks.take(4),
        playlists = DemoCatalog.playlists.take(3)
    ),
    val settings: AppSettings = AppSettings(),
    val sleepTimer: SleepTimerOption = SleepTimerOption.OFF,
    val sleepTimerRemainingSec: Int = 0,
    val showVolumeHud: Boolean = false,
    val statusBanner: String? = null,
    val isAuthInProgress: Boolean = false,
    val pendingAuthUrl: String? = null,
    val isLoading: Boolean = false
)

class SpotWearViewModel(
    private val repository: SpotifyRepository,
    private val pkceAuth: SpotifyPkceAuth? = null,
    private val tokenStore: TokenStore? = null,
    private val localAudioEngine: LocalAudioEngine? = null,
    private val fallbackAudioPlayer: FallbackAudioPlayer? = null,
    enableTicker: Boolean = true
) : ViewModel() {

    private val _uiState = MutableStateFlow(SpotWearUiState())
    val uiState: StateFlow<SpotWearUiState> = _uiState.asStateFlow()

    private var pendingAuthSession: PendingAuthSession? = null
    private var volumeHudJob: Job? = null
    private var bannerJob: Job? = null
    private var fallbackJob: Job? = null
    private val settingsMutex = Mutex()
    private var settingsMutationSeq = 0L
    private var completedSettingsMutationSeq = 0L
    private var expectedLocalPlaying: Boolean? = null
    private var hasObservedPlayingForIntent: Boolean = false
    private var isFallbackActive: Boolean = false
    private var librespotAudioKeyBlocked: Boolean = false

    init {
        viewModelScope.launch {
            repository.settingsFlow.collect { settings ->
                if (completedSettingsMutationSeq >= settingsMutationSeq) {
                    _uiState.update { it.copy(settings = settings) }
                }
            }
        }
        localAudioEngine?.let { engine ->
            viewModelScope.launch {
                engine.events.collect { event ->
                    handleLocalAudioEvent(event)
                }
            }
        }
        fallbackAudioPlayer?.onCompletion = {
            viewModelScope.launch {
                handleFallbackCompletion()
            }
        }
        viewModelScope.launch {
            refreshFromRepository()
        }
        if (enableTicker) {
            startPlaybackTicker()
        }
    }

    override fun onCleared() {
        super.onCleared()
        fallbackJob?.cancel()
        fallbackAudioPlayer?.release()
    }

    private fun stopFallbackIfActive() {
        fallbackJob?.cancel()
        fallbackJob = null
        if (isFallbackActive || fallbackAudioPlayer?.isPlaying == true) {
            isFallbackActive = false
            fallbackAudioPlayer?.stop()
        }
    }

    private fun handleFallbackCompletion() {
        if (!isFallbackActive) return
        val state = _uiState.value
        if (state.playback.activeDevice?.id != WATCH_SPEAKER_DEVICE.id) {
            stopFallbackIfActive()
            return
        }
        when {
            state.sleepTimer == SleepTimerOption.END_OF_TRACK -> {
                stopFallbackIfActive()
                expectedLocalPlaying = false
                hasObservedPlayingForIntent = false
                _uiState.update {
                    it.copy(
                        playback = it.playback.copy(isPlaying = false, progressMs = 0L),
                        sleepTimer = SleepTimerOption.OFF,
                        sleepTimerRemainingSec = 0
                    )
                }
                showBanner("睡眠定时已暂停播放")
            }
            state.playback.repeatMode == RepeatMode.TRACK -> {
                val currentTrack = state.playback.currentTrack ?: return
                expectedLocalPlaying = true
                _uiState.update {
                    it.copy(playback = it.playback.copy(progressMs = 0L, isPlaying = true))
                }
                fallbackJob?.cancel()
                fallbackJob = viewModelScope.launch {
                    val restarted = fallbackAudioPlayer?.playTrack(
                        currentTrack.title,
                        currentTrack.artist,
                        currentTrack.previewUrl,
                        currentTrack.durationMs
                    ) ?: false
                    if (!restarted) {
                        isFallbackActive = false
                        expectedLocalPlaying = false
                        _uiState.update { it.copy(playback = it.playback.copy(isPlaying = false)) }
                    }
                }
            }
            else -> {
                isFallbackActive = false
                skipNext()
            }
        }
    }

    private fun isLocalWatchSpeakerPlayback(state: SpotWearUiState = _uiState.value): Boolean {
        val engine = localAudioEngine ?: return false
        return engine.isNativeAvailable &&
            state.mode == AppMode.SPOTIFY_CONNECTED &&
            state.playback.activeDevice?.id == WATCH_SPEAKER_DEVICE.id
    }

    private suspend fun ensureLocalConnected(engine: LocalAudioEngine): Boolean {
        val engineState = engine.state.value
        if (engineState.isConnected || engineState.isConnecting) return true
        val token = repository.getValidAudioAccessToken()
        if (token.isNullOrBlank()) {
            expectedLocalPlaying = false
            _uiState.update { it.copy(playback = it.playback.copy(isPlaying = false)) }
            showBanner("未获取到有效 Spotify 令牌，请在设置中重新授权")
            return false
        }
        engine.connect(token)
        return true
    }

    private fun matchesCurrentTrack(eventTrackId: String, currentTrack: Track?): Boolean {
        if (eventTrackId.isBlank() || currentTrack == null) return true
        return eventTrackId == currentTrack.id ||
            eventTrackId == currentTrack.uri ||
            eventTrackId.substringAfterLast(':') == currentTrack.id
    }

    private fun handleLocalAudioEvent(event: LocalAudioEvent) {
        when (event) {
            is LocalAudioEvent.Connected -> Unit
            is LocalAudioEvent.Playing -> {
                val state = _uiState.value
                if (state.playback.activeDevice?.id == WATCH_SPEAKER_DEVICE.id &&
                    matchesCurrentTrack(event.trackId, state.playback.currentTrack) &&
                    expectedLocalPlaying != false
                ) {
                    hasObservedPlayingForIntent = true
                    _uiState.update { cur ->
                        cur.copy(
                            playback = cur.playback.copy(
                                isPlaying = true,
                                progressMs = event.positionMs.coerceAtLeast(0L)
                            )
                        )
                    }
                }
            }
            is LocalAudioEvent.Paused -> {
                val state = _uiState.value
                if (state.playback.activeDevice?.id == WATCH_SPEAKER_DEVICE.id &&
                    matchesCurrentTrack(event.trackId, state.playback.currentTrack)
                ) {
                    if (expectedLocalPlaying == true && !hasObservedPlayingForIntent) {
                        return
                    }
                    _uiState.update { cur ->
                        cur.copy(
                            playback = cur.playback.copy(
                                isPlaying = false,
                                progressMs = event.positionMs.coerceAtLeast(0L)
                            )
                        )
                    }
                }
            }
            is LocalAudioEvent.Stopped -> {
                val state = _uiState.value
                if (state.playback.activeDevice?.id == WATCH_SPEAKER_DEVICE.id &&
                    matchesCurrentTrack(event.trackId, state.playback.currentTrack)
                ) {
                    if (expectedLocalPlaying == true && !hasObservedPlayingForIntent) {
                        return
                    }
                    _uiState.update { cur ->
                        cur.copy(playback = cur.playback.copy(isPlaying = false))
                    }
                }
            }
            is LocalAudioEvent.EndOfTrack -> {
                val state = _uiState.value
                if (state.playback.activeDevice?.id != WATCH_SPEAKER_DEVICE.id) return
                if (!matchesCurrentTrack(event.trackId, state.playback.currentTrack)) return
                when {
                    state.sleepTimer == SleepTimerOption.END_OF_TRACK -> {
                        expectedLocalPlaying = false
                        hasObservedPlayingForIntent = false
                        _uiState.update {
                            it.copy(
                                playback = it.playback.copy(isPlaying = false, progressMs = 0L),
                                sleepTimer = SleepTimerOption.OFF,
                                sleepTimerRemainingSec = 0
                            )
                        }
                        showBanner("睡眠定时已暂停播放")
                    }
                    state.playback.repeatMode == RepeatMode.TRACK -> {
                        val currentTrack = state.playback.currentTrack
                        expectedLocalPlaying = true
                        hasObservedPlayingForIntent = false
                        _uiState.update {
                            it.copy(playback = it.playback.copy(progressMs = 0L, isPlaying = true))
                        }
                        if (currentTrack != null) {
                            viewModelScope.launch {
                                val engine = localAudioEngine ?: return@launch
                                if (ensureLocalConnected(engine)) {
                                    engine.playTrack(currentTrack.uri, 0L)
                                }
                            }
                        }
                    }
                    else -> skipNext()
                }
            }
            is LocalAudioEvent.Loading -> Unit
            is LocalAudioEvent.Unavailable -> {
                val state = _uiState.value
                if (state.playback.activeDevice?.id != WATCH_SPEAKER_DEVICE.id) return
                if (!matchesCurrentTrack(event.trackId, state.playback.currentTrack)) return
                if (expectedLocalPlaying == false) return
                localAudioEngine?.stop()
                val track = state.playback.currentTrack
                launchWatchFallbackForTrack(track = track, markBlocked = true)
            }
            is LocalAudioEvent.Error -> {
                expectedLocalPlaying = false
                hasObservedPlayingForIntent = false
                _uiState.update { it.copy(playback = it.playback.copy(isPlaying = false)) }
                val message = event.message
                if (message.contains("BadCredentials", ignoreCase = true) ||
                    message.contains("bad credentials", ignoreCase = true) ||
                    message.contains("invalid_credentials", ignoreCase = true) ||
                    message.contains("streaming", ignoreCase = true)
                ) {
                    showBanner("Spotify 凭据缺少 streaming 权限，请在设置中重新登录授权")
                } else {
                    showBanner("手表音频错误：$message")
                }
            }
        }
    }

    private fun launchWatchFallbackForTrack(
        track: Track?,
        markBlocked: Boolean = false
    ) {
        val fallback = fallbackAudioPlayer
        if (track == null || fallback == null) {
            expectedLocalPlaying = false
            hasObservedPlayingForIntent = false
            _uiState.update { it.copy(playback = it.playback.copy(isPlaying = false)) }
            showBanner("该曲目暂不支持手表本地播放")
            return
        }
        fallbackJob?.cancel()
        val targetTrackId = track.id
        fallbackJob = viewModelScope.launch {
            val started = fallback.playTrack(
                title = track.title,
                artist = track.artist,
                spotifyPreviewUrl = track.previewUrl,
                expectedDurationMs = track.durationMs
            )
            val latest = _uiState.value
            if (latest.playback.currentTrack?.id != targetTrackId ||
                latest.playback.activeDevice?.id != WATCH_SPEAKER_DEVICE.id ||
                expectedLocalPlaying == false
            ) {
                if (started) fallback.stop()
                return@launch
            }
            if (started) {
                isFallbackActive = true
                if (markBlocked) {
                    librespotAudioKeyBlocked = true
                }
                expectedLocalPlaying = true
                _uiState.update {
                    it.copy(playback = it.playback.copy(isPlaying = true, progressMs = 0L))
                }
                val banner = if (fallback.lastPlaybackIsFullTrack) {
                    "已切换全曲外放 (YouTube Music)"
                } else {
                    "Spotify 密钥受限，已切换扬声器试听外放"
                }
                showBanner(banner)
            } else {
                isFallbackActive = false
                expectedLocalPlaying = false
                hasObservedPlayingForIntent = false
                _uiState.update { it.copy(playback = it.playback.copy(isPlaying = false)) }
                showBanner("该曲目暂不支持手表本地播放")
            }
        }
    }

    private fun playOnWatchSpeaker(engine: LocalAudioEngine, track: Track, positionMs: Long) {
        if (librespotAudioKeyBlocked && fallbackAudioPlayer != null) {
            launchWatchFallbackForTrack(track = track, markBlocked = true)
            return
        }
        viewModelScope.launch {
            if (ensureLocalConnected(engine)) {
                engine.playTrack(track.uri, positionMs)
            }
        }
    }

    private fun startPlaybackTicker() {
        viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                val state = _uiState.value
                val playback = state.playback
                val track = playback.currentTrack

                if (playback.isPlaying && track != null) {
                    val nextProgress = playback.progressMs + 1000L
                    if (isLocalWatchSpeakerPlayback(state)) {
                        _uiState.update {
                            it.copy(
                                playback = it.playback.copy(
                                    progressMs = nextProgress.coerceAtMost(track.durationMs)
                                )
                            )
                        }
                    } else if (nextProgress >= track.durationMs) {
                        if (state.sleepTimer == SleepTimerOption.END_OF_TRACK) {
                            _uiState.update {
                                it.copy(
                                    playback = it.playback.copy(isPlaying = false, progressMs = 0L),
                                    sleepTimer = SleepTimerOption.OFF,
                                    sleepTimerRemainingSec = 0
                                )
                            }
                            showBanner("睡眠定时已暂停播放")
                        } else if (playback.repeatMode == RepeatMode.TRACK) {
                            _uiState.update {
                                it.copy(playback = it.playback.copy(progressMs = 0L))
                            }
                        } else {
                            skipNext()
                        }
                    } else {
                        _uiState.update {
                            it.copy(playback = it.playback.copy(progressMs = nextProgress))
                        }
                    }
                }

                if (state.sleepTimerRemainingSec > 0) {
                    val remaining = state.sleepTimerRemainingSec - 1
                    if (remaining <= 0) {
                        _uiState.update {
                            it.copy(
                                playback = it.playback.copy(isPlaying = false),
                                sleepTimer = SleepTimerOption.OFF,
                                sleepTimerRemainingSec = 0
                            )
                        }
                        showBanner("睡眠定时结束，已暂停")
                    } else {
                        _uiState.update { it.copy(sleepTimerRemainingSec = remaining) }
                    }
                }
            }
        }
    }

    private fun logAuth(message: String) {
        runCatching { android.util.Log.i("SpotWearAuth", message) }
    }

    suspend fun refreshFromRepository() {
        val authorized = repository.isSpotifyConnected()
        val mode = repository.getMode()
        _uiState.update { it.copy(mode = mode, isSpotifyAuthorized = authorized) }

        var profileResult: Result<UserProfile> = Result.failure(IllegalStateException("pending"))
        var playlists: List<Playlist> = emptyList()
        var liked: List<Track> = emptyList()
        var recent: List<Track> = emptyList()
        var albums: List<Album> = emptyList()
        var remoteDevices: List<ConnectDevice> = emptyList()
        var remotePlayback: PlaybackState? = null
        var remoteQueueOrNull: List<Track>? = null

        coroutineScope {
            val profileDeferred = async { repository.getUserProfile() }
            val playlistsDeferred = async {
                repository.getPlaylists().getOrNull().orEmpty().ifEmpty { DemoCatalog.playlists }
            }
            val likedDeferred = async {
                repository.getLikedSongs().getOrNull().orEmpty().ifEmpty {
                    if (mode == AppMode.DEMO) DemoCatalog.tracks.filter { it.isLiked } else emptyList()
                }
            }
            val recentDeferred = async {
                repository.getRecentlyPlayed().getOrNull().orEmpty().ifEmpty {
                    if (mode == AppMode.DEMO) DemoCatalog.tracks.take(6) else emptyList()
                }
            }
            val albumsDeferred = async {
                repository.getSavedAlbums().getOrNull().orEmpty().ifEmpty {
                    if (mode == AppMode.DEMO) DemoCatalog.albums else emptyList()
                }
            }
            val devicesDeferred = async {
                repository.getDevices().getOrNull().orEmpty().ifEmpty {
                    if (mode == AppMode.DEMO) DemoCatalog.devices else emptyList()
                }
            }
            val playbackDeferred = async {
                if (mode == AppMode.SPOTIFY_CONNECTED) repository.getPlaybackState().getOrNull() else null
            }
            val queueDeferred = async {
                if (mode == AppMode.SPOTIFY_CONNECTED) repository.getQueue().getOrNull() else null
            }

            profileResult = profileDeferred.await()
            playlists = playlistsDeferred.await()
            liked = likedDeferred.await()
            recent = recentDeferred.await()
            albums = albumsDeferred.await()
            remoteDevices = devicesDeferred.await()
            remotePlayback = playbackDeferred.await()
            remoteQueueOrNull = queueDeferred.await()
        }

        val profile = profileResult.getOrNull() ?: DemoCatalog.userProfile
        val engine = localAudioEngine
        val hasActiveRemote = remoteDevices.any { it.isActive }
        val devices = if (engine?.isNativeAvailable == true) {
            val localDevice = WATCH_SPEAKER_DEVICE.copy(
                isActive = !hasActiveRemote,
                volumePercent = engine.state.value.volumePercent
            )
            listOf(localDevice) + remoteDevices.filterNot { it.id == WATCH_SPEAKER_DEVICE.id }
        } else {
            remoteDevices
        }

        _uiState.update { current ->
            val remoteQueue = if (mode == AppMode.SPOTIFY_CONNECTED) {
                remoteQueueOrNull.orEmpty()
            } else {
                current.queue
            }
            val activeLocalDevice = devices.firstOrNull { it.id == WATCH_SPEAKER_DEVICE.id && it.isActive }
            val resolvedPlayback = when {
                remotePlayback == null -> {
                    if (activeLocalDevice != null) {
                        current.playback.copy(
                            activeDevice = activeLocalDevice,
                            volumePercent = activeLocalDevice.volumePercent
                        )
                    } else {
                        current.playback
                    }
                }
                activeLocalDevice != null && remotePlayback!!.activeDevice == null -> {
                    if (remotePlayback!!.currentTrack == null && current.playback.activeDevice?.id == WATCH_SPEAKER_DEVICE.id) {
                        current.playback.copy(
                            activeDevice = activeLocalDevice,
                            volumePercent = activeLocalDevice.volumePercent
                        )
                    } else {
                        remotePlayback!!.copy(
                            activeDevice = activeLocalDevice,
                            volumePercent = activeLocalDevice.volumePercent
                        )
                    }
                }
                else -> remotePlayback!!
            }
            current.copy(
                mode = mode,
                isSpotifyAuthorized = authorized,
                userProfile = profile,
                playlists = playlists,
                likedSongs = liked,
                recentlyPlayed = recent,
                savedAlbums = albums,
                devices = devices,
                playback = resolvedPlayback,
                queue = remoteQueue
            )
        }
        logAuth(
            "refreshFromRepository: mode=$mode authorized=$authorized product=${profile.product} playlists=${playlists.size} liked=${liked.size} profileErr=${profileResult.exceptionOrNull()?.message}"
        )
    }

    fun togglePlayPause() {
        val current = _uiState.value.playback
        val nextPlaying = !current.isPlaying
        expectedLocalPlaying = nextPlaying
        hasObservedPlayingForIntent = false
        _uiState.update {
            it.copy(playback = it.playback.copy(isPlaying = nextPlaying))
        }
        viewModelScope.launch {
            if (isLocalWatchSpeakerPlayback()) {
                if (isFallbackActive) {
                    if (nextPlaying) {
                        fallbackAudioPlayer?.resume()
                    } else {
                        fallbackAudioPlayer?.pause()
                    }
                    return@launch
                }
                val engine = localAudioEngine ?: return@launch
                if (nextPlaying) {
                    if (!engine.state.value.isConnected || engine.state.value.currentTrackId == null) {
                        val track = current.currentTrack
                        if (track == null) {
                            _uiState.update { it.copy(playback = it.playback.copy(isPlaying = false)) }
                            showBanner("请先选择一首曲目")
                        } else {
                            playOnWatchSpeaker(engine, track, current.progressMs)
                        }
                    } else {
                        engine.play()
                    }
                } else {
                    engine.pause()
                }
            } else if (_uiState.value.mode == AppMode.SPOTIFY_CONNECTED) {
                val res = if (nextPlaying) repository.playOrResume() else repository.pause()
                res.onFailure { err -> showBanner("播放控制失败：${err.message ?: "请先打开活跃设备"}") }
            }
        }
    }

    fun playTrack(track: Track, contextPlaylist: Playlist? = null) {
        stopFallbackIfActive()
        expectedLocalPlaying = true
        hasObservedPlayingForIntent = false
        _uiState.update { state ->
            val playlistTracks = contextPlaylist?.tracks ?: state.selectedPlaylistTracks
            val trackIndex = playlistTracks.indexOfFirst { it.id == track.id }
            val nextQueue = if (trackIndex >= 0) {
                playlistTracks.drop(trackIndex + 1) + playlistTracks.take(trackIndex)
            } else {
                state.queue.filterNot { it.id == track.id }
            }
            val updatedRecent = (listOf(track) + state.recentlyPlayed.filterNot { it.id == track.id }).take(8)
            state.copy(
                playback = state.playback.copy(
                    currentTrack = track,
                    isPlaying = true,
                    progressMs = 0L,
                    activeContextUri = contextPlaylist?.uri ?: state.playback.activeContextUri,
                    activeContextName = contextPlaylist?.name ?: track.album
                ),
                queue = nextQueue.ifEmpty { DemoCatalog.tracks.filterNot { it.id == track.id }.take(5) },
                recentlyPlayed = updatedRecent
            )
        }
        viewModelScope.launch {
            if (isLocalWatchSpeakerPlayback()) {
                val engine = localAudioEngine ?: return@launch
                playOnWatchSpeaker(engine, track, 0L)
            } else if (_uiState.value.mode == AppMode.SPOTIFY_CONNECTED) {
                repository.playOrResume(contextUri = contextPlaylist?.uri, trackUri = track.uri)
            }
        }
    }

    fun playPlaylist(playlist: Playlist, shuffle: Boolean = false) {
        stopFallbackIfActive()
        val tracks = when {
            playlist.tracks.isNotEmpty() -> playlist.tracks
            _uiState.value.selectedPlaylist?.id == playlist.id -> _uiState.value.selectedPlaylistTracks
            else -> emptyList()
        }
        if (tracks.isEmpty()) {
            if (_uiState.value.mode == AppMode.SPOTIFY_CONNECTED) {
                viewModelScope.launch {
                    val loaded = repository.getPlaylistTracks(playlist.id).getOrNull().orEmpty()
                    val ordered = if (shuffle) loaded.shuffled() else loaded
                    val first = ordered.firstOrNull()
                    if (first != null) {
                        expectedLocalPlaying = true
                        hasObservedPlayingForIntent = false
                        _uiState.update { state ->
                            state.copy(
                                selectedPlaylist = playlist,
                                selectedPlaylistTracks = loaded,
                                playback = state.playback.copy(
                                    currentTrack = first,
                                    isPlaying = true,
                                    progressMs = 0L,
                                    shuffleEnabled = shuffle,
                                    activeContextUri = playlist.uri,
                                    activeContextName = playlist.name
                                ),
                                queue = ordered.drop(1)
                            )
                        }
                        showBanner("正在播放 ${playlist.name}")
                        if (isLocalWatchSpeakerPlayback()) {
                            val engine = localAudioEngine ?: return@launch
                            playOnWatchSpeaker(engine, first, 0L)
                        } else {
                            repository.setShuffle(shuffle)
                            repository.playOrResume(contextUri = playlist.uri)
                        }
                    } else if (!isLocalWatchSpeakerPlayback()) {
                        repository.setShuffle(shuffle)
                        repository.playOrResume(contextUri = playlist.uri)
                    }
                }
            }
            return
        }
        val ordered = if (shuffle) tracks.shuffled() else tracks
        val first = ordered.firstOrNull() ?: return
        expectedLocalPlaying = true
        hasObservedPlayingForIntent = false
        _uiState.update { state ->
            state.copy(
                playback = state.playback.copy(
                    currentTrack = first,
                    isPlaying = true,
                    progressMs = 0L,
                    shuffleEnabled = shuffle,
                    activeContextUri = playlist.uri,
                    activeContextName = playlist.name
                ),
                queue = ordered.drop(1)
            )
        }
        showBanner("正在播放 ${playlist.name}")
        viewModelScope.launch {
            if (isLocalWatchSpeakerPlayback()) {
                val engine = localAudioEngine ?: return@launch
                playOnWatchSpeaker(engine, first, 0L)
            } else if (_uiState.value.mode == AppMode.SPOTIFY_CONNECTED) {
                repository.setShuffle(shuffle)
                repository.playOrResume(contextUri = playlist.uri)
            }
        }
    }

    fun skipNext() {
        stopFallbackIfActive()
        expectedLocalPlaying = true
        hasObservedPlayingForIntent = false
        var selectedNextTrack: Track? = null
        _uiState.update { state ->
            val current = state.playback.currentTrack
            val queue = state.queue
            val nextTrack = queue.firstOrNull()
                ?: DemoCatalog.tracks.firstOrNull { it.id != current?.id }
                ?: current
            selectedNextTrack = nextTrack
            val remaining = if (queue.isNotEmpty()) {
                val dropped = queue.drop(1)
                if (current != null && state.playback.repeatMode == RepeatMode.CONTEXT) {
                    dropped + current
                } else {
                    dropped
                }
            } else {
                DemoCatalog.tracks.filterNot { it.id == nextTrack?.id }.take(5)
            }
            val updatedRecent = if (nextTrack != null) {
                (listOf(nextTrack) + state.recentlyPlayed.filterNot { it.id == nextTrack.id }).take(8)
            } else {
                state.recentlyPlayed
            }
            state.copy(
                playback = state.playback.copy(
                    currentTrack = nextTrack,
                    isPlaying = true,
                    progressMs = 0L
                ),
                queue = remaining,
                recentlyPlayed = updatedRecent
            )
        }
        viewModelScope.launch {
            if (isLocalWatchSpeakerPlayback()) {
                val engine = localAudioEngine ?: return@launch
                val track = selectedNextTrack ?: return@launch
                playOnWatchSpeaker(engine, track, 0L)
            } else if (_uiState.value.mode == AppMode.SPOTIFY_CONNECTED) {
                repository.skipNext()
            }
        }
    }

    fun skipPrevious() {
        var restartedCurrent = false
        var selectedPrevTrack: Track? = null
        _uiState.update { state ->
            if (state.playback.progressMs > 5_000L) {
                restartedCurrent = true
                state.copy(playback = state.playback.copy(progressMs = 0L))
            } else {
                expectedLocalPlaying = true
                hasObservedPlayingForIntent = false
                val current = state.playback.currentTrack
                val prev = state.recentlyPlayed.firstOrNull { it.id != current?.id }
                    ?: DemoCatalog.tracks.lastOrNull { it.id != current?.id }
                    ?: current
                selectedPrevTrack = prev
                val updatedQueue = if (current != null) {
                    (listOf(current) + state.queue.filterNot { it.id == current.id }).take(8)
                } else {
                    state.queue
                }
                state.copy(
                    playback = state.playback.copy(
                        currentTrack = prev,
                        isPlaying = true,
                        progressMs = 0L
                    ),
                    queue = updatedQueue
                )
            }
        }
        viewModelScope.launch {
            if (isLocalWatchSpeakerPlayback()) {
                if (restartedCurrent) {
                    if (isFallbackActive) {
                        fallbackAudioPlayer?.seekTo(0L)
                    } else {
                        localAudioEngine?.seekTo(0L)
                    }
                } else {
                    stopFallbackIfActive()
                    val engine = localAudioEngine ?: return@launch
                    val track = selectedPrevTrack ?: return@launch
                    playOnWatchSpeaker(engine, track, 0L)
                }
            } else if (_uiState.value.mode == AppMode.SPOTIFY_CONNECTED) {
                repository.skipPrevious()
            }
        }
    }

    fun toggleLikeCurrentTrack() {
        val track = _uiState.value.playback.currentTrack ?: return
        toggleLikeTrack(track)
    }

    fun toggleLikeTrack(track: Track) {
        val targetLiked = !track.isLiked
        _uiState.update { state ->
            val updatedTrack = track.copy(isLiked = targetLiked)
            val updatedCurrent = if (state.playback.currentTrack?.id == track.id) {
                updatedTrack
            } else {
                state.playback.currentTrack
            }
            val updatedLikedList = if (targetLiked) {
                listOf(updatedTrack) + state.likedSongs.filterNot { it.id == track.id }
            } else {
                state.likedSongs.filterNot { it.id == track.id }
            }
            val updatedPlaylists = state.playlists.map { pl ->
                pl.copy(tracks = pl.tracks.map { if (it.id == track.id) updatedTrack else it })
            }
            val updatedSelectedTracks = state.selectedPlaylistTracks.map {
                if (it.id == track.id) updatedTrack else it
            }
            val updatedQueue = state.queue.map { if (it.id == track.id) updatedTrack else it }
            val updatedRecent = state.recentlyPlayed.map { if (it.id == track.id) updatedTrack else it }
            val updatedSearchTracks = state.searchResults.tracks.map {
                if (it.id == track.id) updatedTrack else it
            }
            state.copy(
                playback = state.playback.copy(currentTrack = updatedCurrent),
                likedSongs = updatedLikedList,
                playlists = updatedPlaylists,
                selectedPlaylistTracks = updatedSelectedTracks,
                recentlyPlayed = updatedRecent,
                queue = updatedQueue,
                searchResults = state.searchResults.copy(tracks = updatedSearchTracks)
            )
        }
        showBanner(if (targetLiked) "已添加到我喜欢的音乐" else "已从我喜欢的音乐移除")
        viewModelScope.launch {
            if (_uiState.value.mode == AppMode.SPOTIFY_CONNECTED) {
                repository.toggleLikeTrack(track.id, !targetLiked)
            }
        }
    }

    fun adjustVolumeByDelta(delta: Int) {
        val current = _uiState.value.playback.volumePercent
        setVolume((current + delta).coerceIn(0, 100), showHud = true)
    }

    fun setVolume(volumePercent: Int, showHud: Boolean = true) {
        val clamped = volumePercent.coerceIn(0, 100)
        _uiState.update { state ->
            val activeId = state.playback.activeDevice?.id
            val updatedDevices = state.devices.map { dev ->
                if (dev.id == activeId || dev.isActive) dev.copy(volumePercent = clamped) else dev
            }
            val updatedActive = state.playback.activeDevice?.copy(volumePercent = clamped)
            state.copy(
                playback = state.playback.copy(volumePercent = clamped, activeDevice = updatedActive),
                devices = updatedDevices,
                showVolumeHud = showHud
            )
        }
        if (showHud) {
            volumeHudJob?.cancel()
            volumeHudJob = viewModelScope.launch {
                delay(1800L)
                _uiState.update { it.copy(showVolumeHud = false) }
            }
        }
        viewModelScope.launch {
            if (isLocalWatchSpeakerPlayback()) {
                localAudioEngine?.setVolumePercent(clamped)
            } else if (_uiState.value.mode == AppMode.SPOTIFY_CONNECTED) {
                repository.setVolume(clamped)
            }
        }
    }

    fun toggleShuffle() {
        val next = !_uiState.value.playback.shuffleEnabled
        _uiState.update { state ->
            val shuffledQueue = if (next) state.queue.shuffled() else state.queue
            state.copy(
                playback = state.playback.copy(shuffleEnabled = next),
                queue = shuffledQueue
            )
        }
        showBanner(if (next) "已开启随机播放" else "已关闭随机播放")
        viewModelScope.launch {
            if (_uiState.value.mode == AppMode.SPOTIFY_CONNECTED) {
                repository.setShuffle(next)
            }
        }
    }

    fun cycleRepeatMode() {
        val next = when (_uiState.value.playback.repeatMode) {
            RepeatMode.OFF -> RepeatMode.CONTEXT
            RepeatMode.CONTEXT -> RepeatMode.TRACK
            RepeatMode.TRACK -> RepeatMode.OFF
        }
        _uiState.update {
            it.copy(playback = it.playback.copy(repeatMode = next))
        }
        val label = when (next) {
            RepeatMode.OFF -> "关闭循环"
            RepeatMode.CONTEXT -> "列表循环"
            RepeatMode.TRACK -> "单曲循环"
        }
        showBanner(label)
        viewModelScope.launch {
            if (_uiState.value.mode == AppMode.SPOTIFY_CONNECTED) {
                repository.setRepeat(next)
            }
        }
    }

    fun selectDevice(device: ConnectDevice) {
        val previousDeviceId = _uiState.value.playback.activeDevice?.id
        val wasPlaying = _uiState.value.playback.isPlaying
        val currentTrack = _uiState.value.playback.currentTrack
        val currentProgress = _uiState.value.playback.progressMs
        _uiState.update { state ->
            val updatedDevices = state.devices.map {
                it.copy(isActive = it.id == device.id)
            }
            val active = device.copy(isActive = true)
            state.copy(
                devices = updatedDevices,
                playback = state.playback.copy(
                    activeDevice = active,
                    volumePercent = active.volumePercent
                )
            )
        }
        showBanner("已切换至 ${device.name}")
        viewModelScope.launch {
            if (_uiState.value.mode == AppMode.SPOTIFY_CONNECTED) {
                if (device.id == WATCH_SPEAKER_DEVICE.id) {
                    localAudioEngine?.setVolumePercent(device.volumePercent)
                    if (wasPlaying && currentTrack != null && previousDeviceId != WATCH_SPEAKER_DEVICE.id) {
                        repository.pause()
                        val engine = localAudioEngine ?: return@launch
                        if (ensureLocalConnected(engine)) {
                            engine.playTrack(currentTrack.uri, currentProgress)
                        }
                    }
                } else {
                    if (previousDeviceId == WATCH_SPEAKER_DEVICE.id ||
                        localAudioEngine?.state?.value?.isPlaying == true ||
                        isFallbackActive
                    ) {
                        expectedLocalPlaying = false
                        hasObservedPlayingForIntent = false
                        stopFallbackIfActive()
                        localAudioEngine?.pause()
                    }
                    repository.transferPlayback(device.id)
                }
            }
        }
    }

    fun openPlaylist(playlistId: String) {
        val existing = _uiState.value.playlists.firstOrNull { it.id == playlistId }
        if (existing != null) {
            _uiState.update {
                it.copy(
                    selectedPlaylist = existing,
                    selectedPlaylistTracks = existing.tracks.ifEmpty { DemoCatalog.tracks }
                )
            }
        }
        viewModelScope.launch {
            val loaded = repository.getPlaylistTracks(playlistId).getOrNull()
            if (!loaded.isNullOrEmpty()) {
                _uiState.update { it.copy(selectedPlaylistTracks = loaded) }
            }
        }
    }

    fun togglePlaylistDownload(playlistId: String) {
        var nowDownloaded = false
        _uiState.update { state ->
            val updated = state.playlists.map { pl ->
                if (pl.id == playlistId) {
                    nowDownloaded = !pl.isDownloaded
                    pl.copy(isDownloaded = nowDownloaded)
                } else {
                    pl
                }
            }
            val selected = state.selectedPlaylist?.let { sel ->
                if (sel.id == playlistId) sel.copy(isDownloaded = nowDownloaded) else sel
            }
            state.copy(playlists = updated, selectedPlaylist = selected)
        }
        showBanner(if (nowDownloaded) "已离线缓存至手表" else "已移除离线缓存")
    }

    fun addTrackToQueue(track: Track) {
        _uiState.update { state ->
            state.copy(queue = state.queue + track)
        }
        showBanner("已加入播放队列")
        viewModelScope.launch {
            if (_uiState.value.mode == AppMode.SPOTIFY_CONNECTED) {
                repository.addToQueue(track.uri)
            }
        }
    }

    fun removeFromQueue(index: Int) {
        _uiState.update { state ->
            if (index !in state.queue.indices) state
            else state.copy(queue = state.queue.toMutableList().apply { removeAt(index) })
        }
    }

    fun clearQueue() {
        _uiState.update { it.copy(queue = emptyList()) }
        showBanner("已清空待播队列")
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query, selectedMoodTag = null) }
        viewModelScope.launch {
            if (query.isBlank()) {
                _uiState.update {
                    it.copy(
                        searchResults = SearchResults(
                            tracks = DemoCatalog.tracks.take(4),
                            playlists = DemoCatalog.playlists.take(3)
                        )
                    )
                }
            } else {
                val results = repository.search(query).getOrNull() ?: SearchResults()
                _uiState.update { it.copy(searchResults = results) }
            }
        }
    }

    fun selectMoodTag(tag: String) {
        val nextTag = if (_uiState.value.selectedMoodTag == tag) null else tag
        _uiState.update { it.copy(selectedMoodTag = nextTag, searchQuery = nextTag.orEmpty()) }
        viewModelScope.launch {
            if (nextTag == null) {
                _uiState.update {
                    it.copy(
                        searchResults = SearchResults(
                            tracks = DemoCatalog.tracks.take(4),
                            playlists = DemoCatalog.playlists.take(3)
                        )
                    )
                }
            } else {
                val matchedPlaylists = DemoCatalog.playlists.filter {
                    it.categoryTag.equals(nextTag, ignoreCase = true) ||
                        it.name.contains(nextTag, ignoreCase = true)
                }
                val matchedTracks = matchedPlaylists.flatMap { it.tracks }.distinctBy { it.id }
                _uiState.update {
                    it.copy(searchResults = SearchResults(tracks = matchedTracks, playlists = matchedPlaylists))
                }
            }
        }
    }

    fun setSleepTimer(option: SleepTimerOption) {
        val seconds = when (val min = option.minutes) {
            null, -1 -> 0
            else -> min * 60
        }
        _uiState.update {
            it.copy(sleepTimer = option, sleepTimerRemainingSec = seconds)
        }
        showBanner(if (option == SleepTimerOption.OFF) "睡眠定时已关闭" else "睡眠定时：${option.label}")
    }

    private fun updateSettingsOptimistically(transform: (AppSettings) -> AppSettings) {
        val mySeq = ++settingsMutationSeq
        _uiState.update { it.copy(settings = transform(it.settings)) }
        viewModelScope.launch {
            settingsMutex.withLock {
                repository.updateSettings(transform)
                completedSettingsMutationSeq = maxOf(completedSettingsMutationSeq, mySeq)
            }
        }
    }

    fun setDynamicAlbumColor(enabled: Boolean) {
        updateSettingsOptimistically { it.copy(dynamicAlbumColor = enabled) }
    }

    fun toggleDynamicAlbumColor() {
        setDynamicAlbumColor(!_uiState.value.settings.dynamicAlbumColor)
    }

    fun setHapticFeedback(enabled: Boolean) {
        updateSettingsOptimistically { it.copy(hapticFeedback = enabled) }
    }

    fun toggleHapticFeedback() {
        setHapticFeedback(!_uiState.value.settings.hapticFeedback)
    }

    fun setAudioQuality(quality: AudioQuality) {
        updateSettingsOptimistically { it.copy(audioQuality = quality) }
        showBanner("音质已设为 ${quality.label}")
    }

    fun setOfflineMode(enabled: Boolean) {
        updateSettingsOptimistically { it.copy(offlineMode = enabled) }
        showBanner(if (enabled) "已切换为离线模式" else "已恢复在线流媒体")
    }

    fun toggleOfflineMode() {
        setOfflineMode(!_uiState.value.settings.offlineMode)
    }

    fun setBackgroundStyle(style: BackgroundStyle) {
        updateSettingsOptimistically { it.copy(backgroundStyle = style) }
        showBanner("背景风格：${style.label}")
    }

    fun seekTo(positionMs: Long) {
        val track = _uiState.value.playback.currentTrack ?: return
        val clamped = positionMs.coerceIn(0L, track.durationMs)
        _uiState.update { it.copy(playback = it.playback.copy(progressMs = clamped)) }
        viewModelScope.launch {
            if (isLocalWatchSpeakerPlayback()) {
                if (isFallbackActive) {
                    fallbackAudioPlayer?.seekTo(clamped)
                } else {
                    localAudioEngine?.seekTo(clamped)
                }
            } else if (_uiState.value.mode == AppMode.SPOTIFY_CONNECTED) {
                repository.seekTo(clamped)
            }
        }
    }

    fun saveClientId(clientId: String) {
        updateSettingsOptimistically { it.copy(spotifyClientId = clientId.trim()) }
        viewModelScope.launch {
            repository.saveClientId(clientId)
            showBanner("Client ID 已保存")
        }
    }

    fun prepareSpotifyAuth(clientId: String): String? {
        val auth = pkceAuth ?: return null
        val trimmed = clientId.trim()
        if (trimmed.isBlank()) {
            showBanner("请先填写 Spotify Client ID")
            return null
        }
        val verifier = auth.generateCodeVerifier()
        val challenge = auth.generateCodeChallenge(verifier)
        val state = auth.generateState()
        val url = auth.buildAuthorizationUrl(
            clientId = trimmed,
            codeChallenge = challenge,
            state = state
        )
        pendingAuthSession = PendingAuthSession(
            clientId = trimmed,
            codeVerifier = verifier,
            state = state,
            redirectUri = SpotifyPkceAuth.DEFAULT_REDIRECT_URI
        )
        _uiState.update {
            it.copy(isAuthInProgress = true, pendingAuthUrl = url)
        }
        viewModelScope.launch {
            repository.saveClientId(trimmed)
        }
        return url
    }

    fun importTokensDirectly(
        accessToken: String,
        refreshToken: String?,
        expiresInSeconds: Long = 3600L,
        clientId: String? = null,
        audioAccessToken: String? = null,
        audioRefreshToken: String? = null,
        audioExpiresInSeconds: Long = 3600L,
        audioClientId: String? = null
    ) {
        val store = tokenStore ?: return
        val resolvedClientId = clientId?.ifBlank { null }
            ?: _uiState.value.settings.spotifyClientId.ifBlank { com.spotwear.app.model.DEFAULT_SPOTIFY_CLIENT_ID }
        viewModelScope.launch {
            store.saveTokens(
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresInSeconds = expiresInSeconds,
                clientId = resolvedClientId
            )
            if (!audioAccessToken.isNullOrBlank()) {
                store.saveAudioTokens(
                    accessToken = audioAccessToken,
                    refreshToken = audioRefreshToken,
                    expiresInSeconds = audioExpiresInSeconds,
                    clientId = audioClientId?.ifBlank { null }
                )
                librespotAudioKeyBlocked = false
                localAudioEngine?.disconnect()
            }
            (repository as? HybridSpotifyRepository)?.setForceDemoMode(false)
            pendingAuthSession = null
            _uiState.update { it.copy(isAuthInProgress = false, pendingAuthUrl = null) }
            logAuth(
                "importTokensDirectly: saved=true hasRefresh=${!refreshToken.isNullOrBlank()} hasAudio=${!audioAccessToken.isNullOrBlank()}"
            )
            refreshFromRepository()
            showBanner("已连接 Spotify 账号")
        }
    }

    fun handleAuthCallback(
        code: String?,
        state: String?,
        error: String?,
        overrideClientId: String? = null,
        overrideVerifier: String? = null,
        overrideRedirectUri: String? = null
    ) {
        if (!error.isNullOrBlank()) {
            _uiState.update { it.copy(isAuthInProgress = false, pendingAuthUrl = null) }
            logAuth("handleAuthCallback error=$error")
            showBanner("Spotify 授权已取消：$error")
            return
        }
        val usingOverride = !overrideVerifier.isNullOrBlank()
        val session = if (usingOverride) {
            PendingAuthSession(
                clientId = overrideClientId?.ifBlank { null }
                    ?: _uiState.value.settings.spotifyClientId.ifBlank { com.spotwear.app.model.DEFAULT_SPOTIFY_CLIENT_ID },
                codeVerifier = overrideVerifier.orEmpty(),
                state = state.orEmpty(),
                redirectUri = overrideRedirectUri?.ifBlank { null } ?: SpotifyPkceAuth.DEFAULT_REDIRECT_URI
            )
        } else {
            pendingAuthSession
        }
        val auth = pkceAuth
        val store = tokenStore
        if (code.isNullOrBlank() || session == null || auth == null || store == null) {
            _uiState.update { it.copy(isAuthInProgress = false, pendingAuthUrl = null) }
            logAuth("handleAuthCallback invalid session hasCode=${!code.isNullOrBlank()} hasSession=${session != null}")
            showBanner("授权会话无效，请重试")
            return
        }
        if (!usingOverride && pendingAuthSession != null && state != session.state) {
            _uiState.update { it.copy(isAuthInProgress = false, pendingAuthUrl = null) }
            logAuth("handleAuthCallback state mismatch")
            showBanner("State 校验失败，已拦截回调")
            return
        }
        viewModelScope.launch {
            logAuth("Exchanging authorization code (override=$usingOverride)")
            auth.exchangeCodeForToken(
                clientId = session.clientId,
                code = code,
                codeVerifier = session.codeVerifier,
                redirectUri = session.redirectUri
            ).onSuccess { tokenRes ->
                store.saveTokens(
                    accessToken = tokenRes.accessToken,
                    refreshToken = tokenRes.refreshToken,
                    expiresInSeconds = tokenRes.expiresIn,
                    clientId = session.clientId
                )
                (repository as? HybridSpotifyRepository)?.setForceDemoMode(false)
                pendingAuthSession = null
                _uiState.update { it.copy(isAuthInProgress = false, pendingAuthUrl = null) }
                logAuth("Token exchange succeeded hasRefresh=${!tokenRes.refreshToken.isNullOrBlank()}")
                refreshFromRepository()
                showBanner("已连接 Spotify 账号")
            }.onFailure { err ->
                _uiState.update { it.copy(isAuthInProgress = false, pendingAuthUrl = null) }
                logAuth("Token exchange failed: ${err.message}")
                showBanner("Token 换取失败：${err.message ?: "网络错误"}")
            }
        }
    }

    fun toggleDemoModeOverride() {
        val hybrid = repository as? HybridSpotifyRepository ?: return
        val nextDemo = _uiState.value.mode != AppMode.DEMO
        if (nextDemo) {
            expectedLocalPlaying = false
            hasObservedPlayingForIntent = false
            librespotAudioKeyBlocked = false
            stopFallbackIfActive()
            localAudioEngine?.pause()
        }
        hybrid.setForceDemoMode(nextDemo)
        viewModelScope.launch {
            refreshFromRepository()
            showBanner(if (nextDemo) "已切换至交互演示模式" else "已切换至 Spotify 账号模式")
        }
    }

    fun disconnectSpotify() {
        viewModelScope.launch {
            expectedLocalPlaying = false
            hasObservedPlayingForIntent = false
            librespotAudioKeyBlocked = false
            stopFallbackIfActive()
            localAudioEngine?.disconnect()
            repository.disconnectSpotify()
            (repository as? HybridSpotifyRepository)?.setForceDemoMode(true)
            refreshFromRepository()
            showBanner("已断开 Spotify 连接")
        }
    }

    fun showBanner(message: String) {
        _uiState.update { it.copy(statusBanner = message) }
        bannerJob?.cancel()
        bannerJob = viewModelScope.launch {
            delay(2200L)
            _uiState.update { it.copy(statusBanner = null) }
        }
    }

    class Factory(
        private val repository: SpotifyRepository,
        private val pkceAuth: SpotifyPkceAuth,
        private val tokenStore: TokenStore,
        private val localAudioEngine: LocalAudioEngine? = null,
        private val fallbackAudioPlayer: FallbackAudioPlayer? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SpotWearViewModel(
                repository = repository,
                pkceAuth = pkceAuth,
                tokenStore = tokenStore,
                localAudioEngine = localAudioEngine,
                fallbackAudioPlayer = fallbackAudioPlayer
            ) as T
        }
    }

    companion object {
        val WATCH_SPEAKER_DEVICE = ConnectDevice(
            id = "spotwear_local_speaker",
            name = "本机扬声器 (手表直出)",
            type = DeviceType.WATCH,
            isActive = true,
            volumePercent = 70
        )
    }
}
