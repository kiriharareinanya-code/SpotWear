package com.spotwear.app.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.spotwear.app.data.visual.CoverBackdropEngine
import com.spotwear.app.ui.components.StatusToastBanner
import com.spotwear.app.ui.components.VolumeOverlayHud
import com.spotwear.app.ui.screens.DevicesScreen
import com.spotwear.app.ui.screens.M3eHomeScreen
import com.spotwear.app.ui.screens.M3eHorologistPlayerScreen
import com.spotwear.app.ui.screens.PlaybackOptionsScreen
import com.spotwear.app.ui.screens.PlaylistDetailScreen
import com.spotwear.app.ui.screens.PlaylistsScreen
import com.spotwear.app.ui.screens.QueueScreen
import com.spotwear.app.ui.screens.SearchScreen
import com.spotwear.app.ui.screens.SettingsScreen
import com.spotwear.app.ui.theme.SpotWearTheme
import com.spotwear.app.ui.theme.SpotifyGreen
import com.spotwear.app.ui.theme.SpotifyGreenDark
import com.spotwear.app.viewmodel.SpotWearUiState
import com.spotwear.app.viewmodel.SpotWearViewModel

object SpotWearRoutes {
    const val HOME = "home"
    const val PLAYER = "player"
    const val PLAYLISTS = "playlists"
    const val PLAYLIST_DETAIL = "playlist_detail"
    const val LIKED_SONGS = "liked_songs"
    const val QUEUE = "queue"
    const val DEVICES = "devices"
    const val SEARCH = "search"
    const val PLAYBACK_OPTIONS = "playback_options"
    const val SETTINGS = "settings"
}

@Composable
fun SpotWearApp(
    uiState: SpotWearUiState,
    viewModel: SpotWearViewModel,
    onLaunchExternalAuth: (String) -> Unit
) {
    val context = LocalContext.current
    val latestUiStateState = rememberUpdatedState(uiState)
    val latestLaunchExternalAuth = rememberUpdatedState(onLaunchExternalAuth)
    val currentTrack = uiState.playback.currentTrack
    val fallbackSeed = currentTrack?.let { Color(it.palettePrimary) } ?: SpotifyGreen
    val ambient = currentTrack?.let { Color(it.paletteSecondary) } ?: SpotifyGreenDark

    var extractedSeed by remember { mutableStateOf(fallbackSeed) }
    val blurredBackdropState = remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(currentTrack?.id, currentTrack?.artworkUrl) {
        if (currentTrack != null) {
            val result = CoverBackdropEngine.generateForTrack(
                context = context,
                track = currentTrack,
                fallbackSeed = Color(currentTrack.palettePrimary)
            )
            extractedSeed = result.seedColor
            blurredBackdropState.value = result.blurredBackdrop
        } else {
            extractedSeed = SpotifyGreen
            blurredBackdropState.value = null
        }
    }

    SpotWearTheme(
        seedColor = extractedSeed,
        ambientColor = ambient,
        dynamicColorEnabled = uiState.settings.dynamicAlbumColor
    ) {
        val navController = rememberSwipeDismissableNavController()

        AppScaffold(timeText = { TimeText() }) {
            Box(modifier = Modifier.fillMaxSize()) {
                SwipeDismissableNavHost(
                    navController = navController,
                    startDestination = SpotWearRoutes.HOME
                ) {
                    composable(SpotWearRoutes.HOME) {
                        val state = latestUiStateState.value
                        M3eHomeScreen(
                            uiState = state,
                            blurredBackdrop = blurredBackdropState.value,
                            onNavigate = { route ->
                                if (route == SpotWearRoutes.PLAYLIST_DETAIL) {
                                    latestUiStateState.value.playlists.firstOrNull()?.let { viewModel.openPlaylist(it.id) }
                                }
                                navController.navigate(route)
                            },
                            onPlayTrack = { track -> viewModel.playTrack(track) }
                        )
                    }

                    composable(SpotWearRoutes.PLAYER) {
                        M3eHorologistPlayerScreen(
                            uiState = latestUiStateState.value,
                            blurredBackdrop = blurredBackdropState.value,
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSkipNext = viewModel::skipNext,
                            onSkipPrevious = viewModel::skipPrevious,
                            onToggleLike = viewModel::toggleLikeCurrentTrack,
                            onAdjustVolume = viewModel::adjustVolumeByDelta,
                            onOpenDevices = { navController.navigate(SpotWearRoutes.DEVICES) },
                            onOpenQueue = { navController.navigate(SpotWearRoutes.QUEUE) },
                            onOpenOptions = { navController.navigate(SpotWearRoutes.PLAYBACK_OPTIONS) },
                            onShowSeekTip = { viewModel.showBanner("提示：旋转表冠调音，下滑进入队列") }
                        )
                    }

                    composable(SpotWearRoutes.PLAYLISTS) {
                        PlaylistsScreen(
                            uiState = latestUiStateState.value,
                            blurredBackdrop = blurredBackdropState.value,
                            onOpenLikedSongs = { navController.navigate(SpotWearRoutes.LIKED_SONGS) },
                            onOpenPlaylist = { playlist ->
                                viewModel.openPlaylist(playlist.id)
                                navController.navigate(SpotWearRoutes.PLAYLIST_DETAIL)
                            },
                            onOpenSettings = { navController.navigate(SpotWearRoutes.SETTINGS) }
                        )
                    }

                    composable(SpotWearRoutes.PLAYLIST_DETAIL) {
                        PlaylistDetailScreen(
                            uiState = latestUiStateState.value,
                            blurredBackdrop = blurredBackdropState.value,
                            isLikedCollection = false,
                            onPlayPlaylist = { pl, shuffle ->
                                viewModel.playPlaylist(pl, shuffle)
                                navController.navigate(SpotWearRoutes.PLAYER) {
                                    popUpTo(SpotWearRoutes.HOME)
                                }
                            },
                            onPlayTrack = { track, pl ->
                                viewModel.playTrack(track, pl)
                                navController.navigate(SpotWearRoutes.PLAYER) {
                                    popUpTo(SpotWearRoutes.HOME)
                                }
                            },
                            onToggleDownload = viewModel::togglePlaylistDownload,
                            onToggleLikeTrack = viewModel::toggleLikeTrack
                        )
                    }

                    composable(SpotWearRoutes.LIKED_SONGS) {
                        PlaylistDetailScreen(
                            uiState = latestUiStateState.value,
                            blurredBackdrop = blurredBackdropState.value,
                            isLikedCollection = true,
                            onPlayPlaylist = { pl, shuffle ->
                                viewModel.playPlaylist(pl, shuffle)
                                navController.navigate(SpotWearRoutes.PLAYER) {
                                    popUpTo(SpotWearRoutes.HOME)
                                }
                            },
                            onPlayTrack = { track, pl ->
                                viewModel.playTrack(track, pl)
                                navController.navigate(SpotWearRoutes.PLAYER) {
                                    popUpTo(SpotWearRoutes.HOME)
                                }
                            },
                            onToggleDownload = {},
                            onToggleLikeTrack = viewModel::toggleLikeTrack
                        )
                    }

                    composable(SpotWearRoutes.QUEUE) {
                        QueueScreen(
                            uiState = latestUiStateState.value,
                            blurredBackdrop = blurredBackdropState.value,
                            onPlayTrack = { track ->
                                viewModel.playTrack(track)
                                navController.navigate(SpotWearRoutes.PLAYER) {
                                    popUpTo(SpotWearRoutes.HOME)
                                }
                            },
                            onRemoveFromQueue = viewModel::removeFromQueue,
                            onClearQueue = viewModel::clearQueue
                        )
                    }

                    composable(SpotWearRoutes.DEVICES) {
                        DevicesScreen(
                            uiState = latestUiStateState.value,
                            blurredBackdrop = blurredBackdropState.value,
                            onSelectDevice = viewModel::selectDevice,
                            onAdjustVolume = viewModel::adjustVolumeByDelta
                        )
                    }

                    composable(SpotWearRoutes.SEARCH) {
                        SearchScreen(
                            uiState = latestUiStateState.value,
                            blurredBackdrop = blurredBackdropState.value,
                            onQueryChange = viewModel::updateSearchQuery,
                            onSelectMoodTag = viewModel::selectMoodTag,
                            onPlayTrack = { track ->
                                viewModel.playTrack(track)
                                navController.navigate(SpotWearRoutes.PLAYER) {
                                    popUpTo(SpotWearRoutes.HOME)
                                }
                            },
                            onAddToQueue = viewModel::addTrackToQueue,
                            onOpenPlaylist = { playlist ->
                                viewModel.openPlaylist(playlist.id)
                                navController.navigate(SpotWearRoutes.PLAYLIST_DETAIL)
                            }
                        )
                    }

                    composable(SpotWearRoutes.PLAYBACK_OPTIONS) {
                        PlaybackOptionsScreen(
                            uiState = latestUiStateState.value,
                            blurredBackdrop = blurredBackdropState.value,
                            onToggleShuffle = viewModel::toggleShuffle,
                            onCycleRepeat = viewModel::cycleRepeatMode,
                            onAdjustVolume = viewModel::adjustVolumeByDelta,
                            onSelectSleepTimer = viewModel::setSleepTimer,
                            onSelectAudioQuality = viewModel::setAudioQuality
                        )
                    }

                    composable(SpotWearRoutes.SETTINGS) {
                        SettingsScreen(
                            uiState = latestUiStateState.value,
                            blurredBackdrop = blurredBackdropState.value,
                            onStartSpotifyLogin = { clientId ->
                                val url = viewModel.prepareSpotifyAuth(clientId)
                                if (url != null) {
                                    latestLaunchExternalAuth.value(url)
                                }
                            },
                            onToggleDemoMode = viewModel::toggleDemoModeOverride,
                            onDisconnectSpotify = viewModel::disconnectSpotify,
                            onSetBackgroundStyle = viewModel::setBackgroundStyle,
                            onSetDynamicAlbumColor = viewModel::setDynamicAlbumColor,
                            onSetHapticFeedback = viewModel::setHapticFeedback,
                            onSetOfflineMode = viewModel::setOfflineMode
                        )
                    }
                }

                val activeState = latestUiStateState.value
                VolumeOverlayHud(
                    visible = activeState.showVolumeHud,
                    volumePercent = activeState.playback.volumePercent
                )

                StatusToastBanner(
                    message = activeState.statusBanner,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}
