package com.spotwear.app.ui.preview

import androidx.compose.runtime.Composable
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import com.spotwear.app.ui.screens.M3eHomeScreen
import com.spotwear.app.ui.screens.M3eHorologistPlayerScreen
import com.spotwear.app.ui.screens.PlaylistDetailScreen
import com.spotwear.app.ui.screens.PlaylistsScreen
import com.spotwear.app.ui.theme.SpotWearTheme
import com.spotwear.app.viewmodel.SpotWearUiState

@WearPreviewDevices
@Composable
fun HorologistPlayerPreview() {
    SpotWearTheme {
        AppScaffold(timeText = { TimeText() }) {
            M3eHorologistPlayerScreen(
                uiState = SpotWearUiState(),
                blurredBackdrop = null,
                onTogglePlayPause = {},
                onSkipNext = {},
                onSkipPrevious = {},
                onToggleLike = {},
                onAdjustVolume = {},
                onOpenDevices = {},
                onOpenQueue = {},
                onOpenOptions = {},
                onShowSeekTip = {}
            )
        }
    }
}

@WearPreviewDevices
@Composable
fun M3eHomePreview() {
    SpotWearTheme {
        AppScaffold(timeText = { TimeText() }) {
            M3eHomeScreen(
                uiState = SpotWearUiState(),
                blurredBackdrop = null,
                onNavigate = {},
                onPlayTrack = {}
            )
        }
    }
}

@WearPreviewDevices
@Composable
fun PlaylistsPreview() {
    SpotWearTheme {
        AppScaffold(timeText = { TimeText() }) {
            PlaylistsScreen(
                uiState = SpotWearUiState(),
                blurredBackdrop = null,
                onOpenLikedSongs = {},
                onOpenPlaylist = {},
                onOpenSettings = {}
            )
        }
    }
}

@WearPreviewDevices
@Composable
fun PlaylistDetailPreview() {
    SpotWearTheme {
        AppScaffold(timeText = { TimeText() }) {
            PlaylistDetailScreen(
                uiState = SpotWearUiState(),
                blurredBackdrop = null,
                isLikedCollection = false,
                onPlayPlaylist = { _, _ -> },
                onPlayTrack = { _, _ -> },
                onToggleDownload = {},
                onToggleLikeTrack = {}
            )
        }
    }
}
