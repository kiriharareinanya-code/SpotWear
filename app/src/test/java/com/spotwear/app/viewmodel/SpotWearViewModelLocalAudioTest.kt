package com.spotwear.app.viewmodel

import com.spotwear.app.audio.FallbackAudioPlayer
import com.spotwear.app.audio.LibrespotNativeBridge
import com.spotwear.app.audio.LocalAudioEngine
import com.spotwear.app.audio.LocalAudioEvent
import com.spotwear.app.audio.LocalAudioState
import com.spotwear.app.data.repository.DemoCatalog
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
import com.spotwear.app.model.Track
import com.spotwear.app.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SpotWearViewModelLocalAudioTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeLocalAudioEngine(
        override val isNativeAvailable: Boolean = true
    ) : LocalAudioEngine {
        private val _state = MutableStateFlow(
            LocalAudioState(isNativeAvailable = isNativeAvailable, volumePercent = 70)
        )
        override val state: StateFlow<LocalAudioState> = _state.asStateFlow()

        private val _events = MutableSharedFlow<LocalAudioEvent>(extraBufferCapacity = 16)
        override val events: SharedFlow<LocalAudioEvent> = _events.asSharedFlow()

        val connectedTokens = mutableListOf<String>()
        val playedTracks = mutableListOf<Pair<String, Long>>()
        var playCalls = 0
        var pauseCalls = 0
        val seekPositions = mutableListOf<Long>()
        var stopCalls = 0
        val volumeUpdates = mutableListOf<Int>()
        var disconnectCalls = 0

        override fun connect(accessToken: String) {
            connectedTokens += accessToken
            _state.update { it.copy(isConnected = true, isConnecting = false) }
        }

        override fun playTrack(uri: String, positionMs: Long) {
            playedTracks += uri to positionMs
            _state.update {
                it.copy(
                    isPlaying = true,
                    currentTrackId = uri,
                    positionMs = positionMs
                )
            }
        }

        override fun play() {
            playCalls++
            _state.update { it.copy(isPlaying = true) }
        }

        override fun pause() {
            pauseCalls++
            _state.update { it.copy(isPlaying = false) }
        }

        override fun seekTo(positionMs: Long) {
            seekPositions += positionMs
            _state.update { it.copy(positionMs = positionMs) }
        }

        override fun stop() {
            stopCalls++
            _state.update { it.copy(isPlaying = false) }
        }

        override fun setVolumePercent(percent: Int) {
            volumeUpdates += percent
            _state.update { it.copy(volumePercent = percent) }
        }

        override fun disconnect() {
            disconnectCalls++
            _state.update { it.copy(isConnected = false, isPlaying = false) }
        }

        fun emitEvent(event: LocalAudioEvent) {
            _events.tryEmit(event)
        }
    }

    private class FakeFallbackAudioPlayer(
        var playResult: Boolean = true,
        override var lastPlaybackIsFullTrack: Boolean = false
    ) : FallbackAudioPlayer {
        override var isPlaying: Boolean = false
        override var onCompletion: (() -> Unit)? = null

        val playedRequests = mutableListOf<Triple<String, String, String?>>()
        var resumeCalls = 0
        var pauseCalls = 0
        val seekPositions = mutableListOf<Long>()
        var stopCalls = 0
        var releaseCalls = 0

        override suspend fun playTrack(
            title: String,
            artist: String,
            spotifyPreviewUrl: String?,
            expectedDurationMs: Long
        ): Boolean {
            playedRequests += Triple(title, artist, spotifyPreviewUrl)
            isPlaying = playResult
            return playResult
        }

        override fun resume() {
            resumeCalls++
            isPlaying = true
        }

        override fun pause() {
            pauseCalls++
            isPlaying = false
        }

        override fun seekTo(positionMs: Long) {
            seekPositions += positionMs
        }

        override fun stop() {
            stopCalls++
            isPlaying = false
        }

        override fun release() {
            releaseCalls++
            isPlaying = false
        }
    }

    private class ConnectedSpotifyRepository(
        var devicesToReturn: List<ConnectDevice> = emptyList(),
        var validToken: String? = "spotify_web_token_abc",
        var validAudioToken: String? = "spotify_audio_token_xyz"
    ) : SpotifyRepository {
        private val settings = MutableStateFlow(AppSettings())
        override val settingsFlow: Flow<AppSettings> = settings
        var delaySettingsUpdate = false

        var remotePlayCalls = 0
        var remotePauseCalls = 0
        var remoteNextCalls = 0
        var remotePrevCalls = 0
        var remoteSeekCalls = 0
        var remoteVolumeCalls = 0
        val transferredDevices = mutableListOf<String>()

        override suspend fun isSpotifyConnected(): Boolean = true
        override suspend fun getValidAccessToken(): String? = validToken
        override suspend fun getValidAudioAccessToken(): String? = validAudioToken ?: validToken
        override suspend fun getMode(): AppMode = AppMode.SPOTIFY_CONNECTED
        override suspend fun getUserProfile(): Result<UserProfile> = Result.success(DemoCatalog.userProfile)
        override suspend fun getPlaybackState(): Result<PlaybackState> = Result.success(PlaybackState())
        override suspend fun getPlaylists(): Result<List<Playlist>> = Result.success(DemoCatalog.playlists)
        override suspend fun getPlaylistTracks(playlistId: String): Result<List<Track>> =
            Result.success(DemoCatalog.playlists.firstOrNull { it.id == playlistId }?.tracks ?: DemoCatalog.tracks)
        override suspend fun getLikedSongs(): Result<List<Track>> = Result.success(DemoCatalog.tracks.filter { it.isLiked })
        override suspend fun getRecentlyPlayed(): Result<List<Track>> = Result.success(DemoCatalog.tracks.take(4))
        override suspend fun getSavedAlbums(): Result<List<Album>> = Result.success(DemoCatalog.albums)
        override suspend fun getDevices(): Result<List<ConnectDevice>> = Result.success(devicesToReturn)
        override suspend fun getQueue(): Result<List<Track>> = Result.success(DemoCatalog.tracks.drop(1))
        override suspend fun playOrResume(contextUri: String?, trackUri: String?): Result<Unit> {
            remotePlayCalls++
            return Result.success(Unit)
        }
        override suspend fun pause(): Result<Unit> {
            remotePauseCalls++
            return Result.success(Unit)
        }
        override suspend fun skipNext(): Result<Unit> {
            remoteNextCalls++
            return Result.success(Unit)
        }
        override suspend fun skipPrevious(): Result<Unit> {
            remotePrevCalls++
            return Result.success(Unit)
        }
        override suspend fun seekTo(positionMs: Long): Result<Unit> {
            remoteSeekCalls++
            return Result.success(Unit)
        }
        override suspend fun setVolume(volumePercent: Int): Result<Unit> {
            remoteVolumeCalls++
            return Result.success(Unit)
        }
        override suspend fun setShuffle(enabled: Boolean): Result<Unit> = Result.success(Unit)
        override suspend fun setRepeat(mode: RepeatMode): Result<Unit> = Result.success(Unit)
        override suspend fun transferPlayback(deviceId: String): Result<Unit> {
            transferredDevices += deviceId
            return Result.success(Unit)
        }
        override suspend fun toggleLikeTrack(trackId: String, currentlyLiked: Boolean): Result<Boolean> =
            Result.success(!currentlyLiked)
        override suspend fun addToQueue(trackUri: String): Result<Unit> = Result.success(Unit)
        override suspend fun search(query: String): Result<SearchResults> = Result.success(SearchResults())
        override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
            if (delaySettingsUpdate) {
                kotlinx.coroutines.delay(500L)
            }
            settings.value = transform(settings.value)
        }
        fun emitStaleSettings(stale: AppSettings) {
            settings.value = stale
        }
        override suspend fun saveClientId(clientId: String) {}
        override suspend fun disconnectSpotify() {}
    }

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `native bridge fails gracefully in JVM unit tests without crashing`() {
        assertFalse(LibrespotNativeBridge.isLibraryLoaded)
    }

    @Test
    fun `watch speaker is prepended and active when no remote device is active`() = runTest {
        val remotePhone = ConnectDevice(
            id = "phone_1",
            name = "Pixel 9 Pro",
            type = DeviceType.SMARTPHONE,
            isActive = false,
            volumePercent = 60
        )
        val repo = ConnectedSpotifyRepository(devicesToReturn = listOf(remotePhone))
        val engine = FakeLocalAudioEngine()

        val vm = SpotWearViewModel(repo, localAudioEngine = engine, enableTicker = false)
        advanceUntilIdle()

        val devices = vm.uiState.value.devices
        assertEquals(2, devices.size)
        assertEquals(SpotWearViewModel.WATCH_SPEAKER_DEVICE.id, devices.first().id)
        assertTrue(devices.first().isActive)
        assertEquals(SpotWearViewModel.WATCH_SPEAKER_DEVICE.id, vm.uiState.value.playback.activeDevice?.id)
    }

    @Test
    fun `playTrack and playPlaylist auto-connect and route through localAudioEngine`() = runTest {
        val repo = ConnectedSpotifyRepository()
        val engine = FakeLocalAudioEngine()
        val vm = SpotWearViewModel(repo, localAudioEngine = engine, enableTicker = false)
        advanceUntilIdle()

        val track = DemoCatalog.tracks[1]
        vm.playTrack(track)
        advanceUntilIdle()

        assertEquals(listOf("spotify_audio_token_xyz"), engine.connectedTokens)
        assertEquals(listOf(track.uri to 0L), engine.playedTracks)
        assertEquals(0, repo.remotePlayCalls)

        val playlist = DemoCatalog.playlists.first()
        vm.playPlaylist(playlist)
        advanceUntilIdle()

        assertEquals(1, engine.connectedTokens.size)
        assertEquals(playlist.tracks.first().uri to 0L, engine.playedTracks.last())
        assertEquals(0, repo.remotePlayCalls)
    }

    @Test
    fun `pause play seek next prev and volume route through localAudioEngine`() = runTest {
        val repo = ConnectedSpotifyRepository()
        val engine = FakeLocalAudioEngine()
        val vm = SpotWearViewModel(repo, localAudioEngine = engine, enableTicker = false)
        advanceUntilIdle()

        val playlist = DemoCatalog.playlists.first()
        vm.playPlaylist(playlist)
        advanceUntilIdle()

        vm.togglePlayPause()
        advanceUntilIdle()
        assertEquals(1, engine.pauseCalls)
        assertFalse(vm.uiState.value.playback.isPlaying)

        vm.togglePlayPause()
        advanceUntilIdle()
        assertEquals(1, engine.playCalls)
        assertTrue(vm.uiState.value.playback.isPlaying)

        vm.seekTo(45_000L)
        advanceUntilIdle()
        assertEquals(listOf(45_000L), engine.seekPositions)

        vm.skipNext()
        advanceUntilIdle()
        val secondTrack = playlist.tracks[1]
        assertEquals(secondTrack.id, vm.uiState.value.playback.currentTrack?.id)
        assertEquals(secondTrack.uri to 0L, engine.playedTracks.last())

        vm.skipPrevious()
        advanceUntilIdle()
        assertEquals(playlist.tracks[0].id, vm.uiState.value.playback.currentTrack?.id)
        assertEquals(playlist.tracks[0].uri to 0L, engine.playedTracks.last())

        vm.adjustVolumeByDelta(12)
        advanceUntilIdle()
        assertEquals(listOf(82), engine.volumeUpdates)
        assertEquals(82, vm.uiState.value.playback.volumePercent)
        assertEquals(0, repo.remotePauseCalls)
        assertEquals(0, repo.remoteNextCalls)
        assertEquals(0, repo.remotePrevCalls)
        assertEquals(0, repo.remoteSeekCalls)
        assertEquals(0, repo.remoteVolumeCalls)
    }

    @Test
    fun `switching to another Connect device pauses localAudioEngine and transfers playback`() = runTest {
        val remoteSpeaker = ConnectDevice(
            id = "sonos_1",
            name = "Sonos Era 300",
            type = DeviceType.SPEAKER,
            isActive = false,
            volumePercent = 50
        )
        val repo = ConnectedSpotifyRepository(devicesToReturn = listOf(remoteSpeaker))
        val engine = FakeLocalAudioEngine()
        val vm = SpotWearViewModel(repo, localAudioEngine = engine, enableTicker = false)
        advanceUntilIdle()

        vm.playTrack(DemoCatalog.tracks.first())
        advanceUntilIdle()
        assertTrue(engine.state.value.isPlaying)

        vm.selectDevice(remoteSpeaker)
        advanceUntilIdle()

        assertEquals(1, engine.pauseCalls)
        assertEquals(listOf("sonos_1"), repo.transferredDevices)
        assertEquals("sonos_1", vm.uiState.value.playback.activeDevice?.id)
    }

    @Test
    fun `EndOfTrack auto-advances to next track on watch speaker`() = runTest {
        val repo = ConnectedSpotifyRepository()
        val engine = FakeLocalAudioEngine()
        val vm = SpotWearViewModel(repo, localAudioEngine = engine, enableTicker = false)
        advanceUntilIdle()

        val playlist = DemoCatalog.playlists.first()
        vm.playPlaylist(playlist)
        advanceUntilIdle()

        val firstTrack = playlist.tracks[0]
        val secondTrack = playlist.tracks[1]
        assertEquals(firstTrack.id, vm.uiState.value.playback.currentTrack?.id)

        engine.emitEvent(LocalAudioEvent.EndOfTrack(firstTrack.id))
        advanceUntilIdle()

        assertEquals(secondTrack.id, vm.uiState.value.playback.currentTrack?.id)
        assertEquals(secondTrack.uri to 0L, engine.playedTracks.last())
    }

    @Test
    fun `BadCredentials error surfaces streaming re-auth hint in statusBanner`() = runTest {
        val repo = ConnectedSpotifyRepository()
        val engine = FakeLocalAudioEngine()
        val vm = SpotWearViewModel(repo, localAudioEngine = engine, enableTicker = false)
        advanceUntilIdle()

        vm.playTrack(DemoCatalog.tracks.first())
        runCurrent()

        engine.emitEvent(LocalAudioEvent.Error("Session failed: BadCredentials"))
        advanceTimeBy(100)
        runCurrent()

        assertFalse(vm.uiState.value.playback.isPlaying)
        val banner = vm.uiState.value.statusBanner
        assertNotNull(banner)
        assertTrue(banner!!.contains("streaming", ignoreCase = true))
    }

    @Test
    fun `optimistic settings toggles and radios update synchronously without DataStore race`() = runTest {
        val repo = ConnectedSpotifyRepository().apply { delaySettingsUpdate = true }
        val engine = FakeLocalAudioEngine()
        val vm = SpotWearViewModel(repo, localAudioEngine = engine, enableTicker = false)
        advanceUntilIdle()

        vm.setBackgroundStyle(BackgroundStyle.PURE_BLACK)
        assertEquals(BackgroundStyle.PURE_BLACK, vm.uiState.value.settings.backgroundStyle)

        vm.toggleDynamicAlbumColor()
        assertFalse(vm.uiState.value.settings.dynamicAlbumColor)

        vm.toggleHapticFeedback()
        assertFalse(vm.uiState.value.settings.hapticFeedback)

        vm.toggleOfflineMode()
        assertTrue(vm.uiState.value.settings.offlineMode)

        vm.setAudioQuality(AudioQuality.NORMAL)
        assertEquals(AudioQuality.NORMAL, vm.uiState.value.settings.audioQuality)

        // Simulate stale DataStore emission arriving while writes are still in flight
        repo.emitStaleSettings(AppSettings())
        runCurrent()
        assertEquals(BackgroundStyle.PURE_BLACK, vm.uiState.value.settings.backgroundStyle)
        assertFalse(vm.uiState.value.settings.dynamicAlbumColor)
        assertFalse(vm.uiState.value.settings.hapticFeedback)
        assertTrue(vm.uiState.value.settings.offlineMode)
        assertEquals(AudioQuality.NORMAL, vm.uiState.value.settings.audioQuality)

        advanceUntilIdle()
        assertEquals(BackgroundStyle.PURE_BLACK, vm.uiState.value.settings.backgroundStyle)
        assertFalse(vm.uiState.value.settings.dynamicAlbumColor)
        assertFalse(vm.uiState.value.settings.hapticFeedback)
        assertTrue(vm.uiState.value.settings.offlineMode)
        assertEquals(AudioQuality.NORMAL, vm.uiState.value.settings.audioQuality)
    }

    @Test
    fun `stale LocalAudioEvents do not revert optimistic pause or skip`() = runTest {
        val repo = ConnectedSpotifyRepository()
        val engine = FakeLocalAudioEngine()
        val vm = SpotWearViewModel(repo, localAudioEngine = engine, enableTicker = false)
        advanceUntilIdle()

        val playlist = DemoCatalog.playlists.first()
        val trackA = playlist.tracks[0]
        val trackB = playlist.tracks[1]

        vm.playPlaylist(playlist)
        assertTrue(vm.uiState.value.playback.isPlaying)

        // User immediately pauses before late Playing(trackA) arrives
        vm.togglePlayPause()
        assertFalse(vm.uiState.value.playback.isPlaying)

        engine.emitEvent(LocalAudioEvent.Playing(trackA.id, 120L, trackA.durationMs))
        runCurrent()
        assertFalse(vm.uiState.value.playback.isPlaying)

        // User skips to trackB, then stale Paused/EndOfTrack for trackA arrives
        vm.skipNext()
        assertEquals(trackB.id, vm.uiState.value.playback.currentTrack?.id)
        assertTrue(vm.uiState.value.playback.isPlaying)

        engine.emitEvent(LocalAudioEvent.Paused(trackA.id, 0L, trackA.durationMs))
        engine.emitEvent(LocalAudioEvent.EndOfTrack(trackA.id))
        engine.emitEvent(LocalAudioEvent.Paused(trackB.id, 0L, trackB.durationMs))
        runCurrent()

        assertEquals(trackB.id, vm.uiState.value.playback.currentTrack?.id)
        assertTrue(vm.uiState.value.playback.isPlaying)
    }

    @Test
    fun `like, shuffle, and repeat update state synchronously on click`() = runTest {
        val repo = ConnectedSpotifyRepository()
        val engine = FakeLocalAudioEngine()
        val vm = SpotWearViewModel(repo, localAudioEngine = engine, enableTicker = false)
        advanceUntilIdle()

        val unliked = DemoCatalog.tracks.first { !it.isLiked }
        vm.playTrack(unliked)
        assertFalse(vm.uiState.value.playback.currentTrack!!.isLiked)

        vm.toggleLikeCurrentTrack()
        assertTrue(vm.uiState.value.playback.currentTrack!!.isLiked)
        assertTrue(vm.uiState.value.recentlyPlayed.first { it.id == unliked.id }.isLiked)

        val beforeShuffle = vm.uiState.value.playback.shuffleEnabled
        vm.toggleShuffle()
        assertEquals(!beforeShuffle, vm.uiState.value.playback.shuffleEnabled)

        val beforeRepeat = vm.uiState.value.playback.repeatMode
        vm.cycleRepeatMode()
        assertTrue(vm.uiState.value.playback.repeatMode != beforeRepeat)
    }

    @Test
    fun `Unavailable triggers PreviewFallbackPlayer and routes pause resume seek completion`() = runTest {
        val repo = ConnectedSpotifyRepository()
        val engine = FakeLocalAudioEngine()
        val fallback = FakeFallbackAudioPlayer(playResult = true)
        val vm = SpotWearViewModel(
            repository = repo,
            localAudioEngine = engine,
            fallbackAudioPlayer = fallback,
            enableTicker = false
        )
        advanceUntilIdle()

        val playlist = DemoCatalog.playlists.first()
        val trackA = playlist.tracks[0]
        val trackB = playlist.tracks[1]

        vm.playPlaylist(playlist)
        runCurrent()

        engine.emitEvent(LocalAudioEvent.Unavailable(trackA.id))
        advanceTimeBy(100)
        runCurrent()

        assertEquals(1, engine.stopCalls)
        assertEquals(listOf(Triple(trackA.title, trackA.artist, trackA.previewUrl)), fallback.playedRequests)
        assertTrue(vm.uiState.value.playback.isPlaying)
        assertEquals("Spotify 密钥受限，已切换扬声器试听外放", vm.uiState.value.statusBanner)

        // Pause, resume, and seek route through fallbackAudioPlayer rather than localAudioEngine
        vm.togglePlayPause()
        runCurrent()
        assertEquals(1, fallback.pauseCalls)
        assertEquals(0, engine.pauseCalls)
        assertFalse(vm.uiState.value.playback.isPlaying)

        vm.togglePlayPause()
        runCurrent()
        assertEquals(1, fallback.resumeCalls)
        assertEquals(0, engine.playCalls)
        assertTrue(vm.uiState.value.playback.isPlaying)

        vm.seekTo(12_000L)
        runCurrent()
        assertEquals(listOf(12_000L), fallback.seekPositions)
        assertTrue(engine.seekPositions.isEmpty())

        // Fallback completion auto-advances to trackB via session AudioKey fast-path
        val enginePlaysBeforeSkip = engine.playedTracks.size
        fallback.onCompletion?.invoke()
        runCurrent()
        assertEquals(trackB.id, vm.uiState.value.playback.currentTrack?.id)
        assertEquals(enginePlaysBeforeSkip, engine.playedTracks.size)
        assertEquals(Triple(trackB.title, trackB.artist, trackB.previewUrl), fallback.playedRequests.last())
    }

    @Test
    fun `full-track fallback banner and session fast-path persist until disconnect`() = runTest {
        val repo = ConnectedSpotifyRepository()
        val engine = FakeLocalAudioEngine()
        val fallback = FakeFallbackAudioPlayer(playResult = true, lastPlaybackIsFullTrack = true)
        val vm = SpotWearViewModel(
            repository = repo,
            localAudioEngine = engine,
            fallbackAudioPlayer = fallback,
            enableTicker = false
        )
        advanceUntilIdle()

        val trackA = DemoCatalog.tracks[0]
        val trackB = DemoCatalog.tracks[1]

        vm.playTrack(trackA)
        runCurrent()
        assertEquals(1, engine.playedTracks.size)

        engine.emitEvent(LocalAudioEvent.Unavailable(trackA.id))
        advanceTimeBy(100)
        runCurrent()
        assertEquals("已切换全曲外放 (YouTube Music)", vm.uiState.value.statusBanner)

        // Subsequent track skips librespot wait and uses fallback directly
        vm.playTrack(trackB)
        runCurrent()
        assertEquals(1, engine.playedTracks.size)
        assertEquals(2, fallback.playedRequests.size)
        assertEquals(trackB.title, fallback.playedRequests.last().first)

        // Disconnecting clears the blocked flag so a new session tries librespot again
        vm.disconnectSpotify()
        runCurrent()
        assertFalse(fallback.isPlaying)
    }

    @Test
    fun `fallback stops cleanly on new track or remote device switch and handles failure`() = runTest {
        val remoteSpeaker = ConnectDevice(
            id = "sonos_1",
            name = "Sonos Era 300",
            type = DeviceType.SPEAKER,
            isActive = false,
            volumePercent = 50
        )
        val repo = ConnectedSpotifyRepository(devicesToReturn = listOf(remoteSpeaker))
        val engine = FakeLocalAudioEngine()
        val fallback = FakeFallbackAudioPlayer(playResult = true)
        val vm = SpotWearViewModel(
            repository = repo,
            localAudioEngine = engine,
            fallbackAudioPlayer = fallback,
            enableTicker = false
        )
        advanceUntilIdle()

        val trackA = DemoCatalog.tracks[0]
        val trackB = DemoCatalog.tracks[1]

        vm.playTrack(trackA)
        runCurrent()
        engine.emitEvent(LocalAudioEvent.Unavailable(trackA.id))
        runCurrent()
        assertTrue(fallback.isPlaying)

        // Switching to a new track stops the active fallback first, then fast-path starts trackB directly
        vm.playTrack(trackB)
        runCurrent()
        assertEquals(1, fallback.stopCalls)
        assertTrue(fallback.isPlaying)
        assertEquals(trackB.title, fallback.playedRequests.last().first)

        // Switching to a remote Connect device stops the active fallback cleanly
        vm.selectDevice(remoteSpeaker)
        runCurrent()
        assertEquals(2, fallback.stopCalls)
        assertFalse(fallback.isPlaying)

        // Switch back to watch speaker and verify failure path when fallback cannot start
        vm.selectDevice(SpotWearViewModel.WATCH_SPEAKER_DEVICE)
        fallback.playResult = false
        vm.playTrack(trackA)
        advanceTimeBy(100)
        runCurrent()
        assertFalse(vm.uiState.value.playback.isPlaying)
        assertEquals("该曲目暂不支持手表本地播放", vm.uiState.value.statusBanner)
    }
}
