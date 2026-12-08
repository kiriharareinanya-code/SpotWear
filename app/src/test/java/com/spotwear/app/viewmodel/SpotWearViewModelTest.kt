package com.spotwear.app.viewmodel

import com.spotwear.app.data.repository.DemoCatalog
import com.spotwear.app.data.repository.SpotifyRepository
import com.spotwear.app.model.Album
import com.spotwear.app.model.AppMode
import com.spotwear.app.model.AppSettings
import com.spotwear.app.model.AudioQuality
import com.spotwear.app.model.ConnectDevice
import com.spotwear.app.model.PlaybackState
import com.spotwear.app.model.Playlist
import com.spotwear.app.model.RepeatMode
import com.spotwear.app.model.SearchResults
import com.spotwear.app.model.SleepTimerOption
import com.spotwear.app.model.Track
import com.spotwear.app.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SpotWearViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeSpotifyRepository : SpotifyRepository {
        private val settings = MutableStateFlow(AppSettings())
        override val settingsFlow: Flow<AppSettings> = settings

        override suspend fun isSpotifyConnected(): Boolean = false
        override suspend fun getValidAccessToken(): String? = null
        override suspend fun getMode(): AppMode = AppMode.DEMO
        override suspend fun getUserProfile(): Result<UserProfile> = Result.success(DemoCatalog.userProfile)
        override suspend fun getPlaybackState(): Result<PlaybackState> = Result.success(PlaybackState())
        override suspend fun getPlaylists(): Result<List<Playlist>> = Result.success(DemoCatalog.playlists)
        override suspend fun getPlaylistTracks(playlistId: String): Result<List<Track>> =
            Result.success(DemoCatalog.playlists.firstOrNull { it.id == playlistId }?.tracks ?: DemoCatalog.tracks)
        override suspend fun getLikedSongs(): Result<List<Track>> =
            Result.success(DemoCatalog.tracks.filter { it.isLiked })
        override suspend fun getRecentlyPlayed(): Result<List<Track>> =
            Result.success(DemoCatalog.tracks.take(6))
        override suspend fun getSavedAlbums(): Result<List<Album>> =
            Result.success(DemoCatalog.albums)
        override suspend fun getDevices(): Result<List<ConnectDevice>> =
            Result.success(DemoCatalog.devices)
        override suspend fun getQueue(): Result<List<Track>> =
            Result.success(DemoCatalog.tracks.drop(1))
        override suspend fun playOrResume(contextUri: String?, trackUri: String?): Result<Unit> = Result.success(Unit)
        override suspend fun pause(): Result<Unit> = Result.success(Unit)
        override suspend fun skipNext(): Result<Unit> = Result.success(Unit)
        override suspend fun skipPrevious(): Result<Unit> = Result.success(Unit)
        override suspend fun seekTo(positionMs: Long): Result<Unit> = Result.success(Unit)
        override suspend fun setVolume(volumePercent: Int): Result<Unit> = Result.success(Unit)
        override suspend fun setShuffle(enabled: Boolean): Result<Unit> = Result.success(Unit)
        override suspend fun setRepeat(mode: RepeatMode): Result<Unit> = Result.success(Unit)
        override suspend fun transferPlayback(deviceId: String): Result<Unit> = Result.success(Unit)
        override suspend fun toggleLikeTrack(trackId: String, currentlyLiked: Boolean): Result<Boolean> =
            Result.success(!currentlyLiked)
        override suspend fun addToQueue(trackUri: String): Result<Unit> = Result.success(Unit)
        override suspend fun search(query: String): Result<SearchResults> {
            val q = query.lowercase()
            return Result.success(
                SearchResults(
                    tracks = DemoCatalog.tracks.filter { it.title.lowercase().contains(q) },
                    playlists = DemoCatalog.playlists.filter { it.name.lowercase().contains(q) }
                )
            )
        }
        override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
            settings.value = transform(settings.value)
        }
        override suspend fun saveClientId(clientId: String) {
            settings.value = settings.value.copy(spotifyClientId = clientId)
        }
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
    fun `playback controls toggle play pause, skip next and adjust volume`() = runTest {
        val vm = SpotWearViewModel(FakeSpotifyRepository(), enableTicker = false)
        advanceUntilIdle()

        val initialTrack = vm.uiState.value.playback.currentTrack
        assertTrue(vm.uiState.value.playback.isPlaying)

        vm.togglePlayPause()
        assertFalse(vm.uiState.value.playback.isPlaying)

        vm.skipNext()
        val nextTrack = vm.uiState.value.playback.currentTrack
        assertNotEquals(initialTrack?.id, nextTrack?.id)
        assertTrue(vm.uiState.value.playback.isPlaying)

        vm.adjustVolumeByDelta(15)
        assertEquals(89, vm.uiState.value.playback.volumePercent)
        assertTrue(vm.uiState.value.showVolumeHud)
    }

    @Test
    fun `like track updates liked collection and playback state`() = runTest {
        val vm = SpotWearViewModel(FakeSpotifyRepository(), enableTicker = false)
        advanceUntilIdle()

        val unlikedTrack = DemoCatalog.tracks.first { !it.isLiked }
        val beforeCount = vm.uiState.value.likedSongs.size

        vm.toggleLikeTrack(unlikedTrack)
        assertEquals(beforeCount + 1, vm.uiState.value.likedSongs.size)
        assertTrue(vm.uiState.value.likedSongs.any { it.id == unlikedTrack.id })
    }

    @Test
    fun `device transfer, search and playback options update state cleanly`() = runTest {
        val vm = SpotWearViewModel(FakeSpotifyRepository(), enableTicker = false)
        advanceUntilIdle()

        val speaker = DemoCatalog.devices.last()
        vm.selectDevice(speaker)
        assertEquals(speaker.id, vm.uiState.value.playback.activeDevice?.id)

        vm.updateSearchQuery("Pulse")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.searchResults.tracks.any { it.title.contains("Pulse") })

        vm.cycleRepeatMode()
        assertEquals(RepeatMode.TRACK, vm.uiState.value.playback.repeatMode)

        vm.setSleepTimer(SleepTimerOption.MIN_15)
        assertEquals(900, vm.uiState.value.sleepTimerRemainingSec)

        vm.setAudioQuality(AudioQuality.HIGH)
        advanceUntilIdle()
        assertEquals(AudioQuality.HIGH, vm.uiState.value.settings.audioQuality)
    }
}
