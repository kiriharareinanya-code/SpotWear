package com.spotwear.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.TimeText
import com.spotwear.app.data.repository.DemoCatalog
import com.spotwear.app.data.visual.CoverBackdropEngine
import com.spotwear.app.data.visual.dominantColorOf
import com.spotwear.app.model.BackgroundStyle
import com.spotwear.app.ui.screens.DevicesScreen
import com.spotwear.app.ui.screens.M3eHomeScreen
import com.spotwear.app.ui.screens.M3eHorologistPlayerScreen
import com.spotwear.app.ui.screens.PlaybackOptionsScreen
import com.spotwear.app.ui.screens.PlaylistDetailScreen
import com.spotwear.app.ui.screens.QueueScreen
import com.spotwear.app.ui.screens.SearchScreen
import com.spotwear.app.ui.screens.SettingsScreen
import com.spotwear.app.ui.theme.SpotWearTheme
import com.spotwear.app.viewmodel.SpotWearUiState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w227dp-h227dp-round-xhdpi")
class WearScreensScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val outputDir = File("build/outputs/wear_screenshots").apply { mkdirs() }

    private fun buildVisuals(state: SpotWearUiState): Pair<Color, ImageBitmap> {
        val track = state.playback.currentTrack ?: DemoCatalog.tracks.first()
        val coverBmp = CoverBackdropEngine.renderProceduralCoverBitmap(
            primaryArgb = track.palettePrimary.toInt(),
            secondaryArgb = track.paletteSecondary.toInt(),
            seed = track.id.hashCode()
        )
        val seed = dominantColorOf(coverBmp, Color(track.palettePrimary))
        val (blurred, _) = CoverBackdropEngine.buildBlurredBackdrop(coverBmp)
        coverBmp.recycle()
        return seed to blurred.asImageBitmap()
    }

    private fun renderAndSave(
        fileName: String,
        state: SpotWearUiState = SpotWearUiState(),
        content: @Composable (ImageBitmap) -> Unit
    ) {
        val (seed, blurred) = buildVisuals(state)
        val track = state.playback.currentTrack
        lateinit var hostView: View
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            hostView = LocalView.current
            SpotWearTheme(
                seedColor = seed,
                ambientColor = track?.let { Color(it.paletteSecondary) } ?: Color(0xFF0A3D22),
                dynamicColorEnabled = true
            ) {
                AppScaffold(timeText = { TimeText() }) {
                    content(blurred)
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(450L)
        composeRule.waitForIdle()

        val outFile = File(outputDir, fileName)
        var nonBlackPixels = 0
        composeRule.runOnUiThread {
            assertTrue("Host view width must be > 0", hostView.width > 0)
            assertTrue("Host view height must be > 0", hostView.height > 0)
            val rawBitmap = Bitmap.createBitmap(hostView.width, hostView.height, Bitmap.Config.ARGB_8888)
            hostView.draw(Canvas(rawBitmap))

            val circularBitmap = maskCircularWatchBezel(rawBitmap)
            val centerPixel = circularBitmap.getPixel(circularBitmap.width / 2, circularBitmap.height / 2)
            for (y in 0 until circularBitmap.height step 8) {
                for (x in 0 until circularBitmap.width step 8) {
                    val p = circularBitmap.getPixel(x, y)
                    if ((p and 0x00FFFFFF) != 0) nonBlackPixels++
                }
            }
            assertTrue("Center pixel alpha should be non-zero", (centerPixel ushr 24) > 0)
            FileOutputStream(outFile).use { out ->
                circularBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }
        assertTrue("Screenshot file should exist and be non-empty", outFile.exists() && outFile.length() > 1000L)
        assertTrue("Rendered screenshot should contain visible UI pixels", nonBlackPixels > 20)
    }

    private fun maskCircularWatchBezel(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val path = Path().apply {
            addOval(RectF(0f, 0f, src.width.toFloat(), src.height.toFloat()), Path.Direction.CW)
        }
        canvas.clipPath(path)
        canvas.drawBitmap(src, 0f, 0f, null)
        return out
    }

    @Test
    fun render01_playerScallopGreen() {
        val state = SpotWearUiState()
        renderAndSave("01_player_scallop_green.png", state) { blurred ->
            M3eHorologistPlayerScreen(
                uiState = state,
                blurredBackdrop = blurred,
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

    @Test
    fun render02_playerScallopOrangeCoverBlur() {
        val base = SpotWearUiState()
        val altTrack = DemoCatalog.tracks[2]
        val altState = base.copy(
            playback = base.playback.copy(
                currentTrack = altTrack,
                progressMs = 92_000L,
                isPlaying = false
            ),
            settings = base.settings.copy(backgroundStyle = BackgroundStyle.COVER_BLUR)
        )
        renderAndSave("02_player_scallop_orange_blur.png", altState) { blurred ->
            M3eHorologistPlayerScreen(
                uiState = altState,
                blurredBackdrop = blurred,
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

    @Test
    fun render03_homeTop() {
        val state = SpotWearUiState()
        renderAndSave("03_home_top.png", state) { blurred ->
            M3eHomeScreen(
                uiState = state,
                blurredBackdrop = blurred,
                onNavigate = {},
                onPlayTrack = {}
            )
        }
    }

    @Test
    fun render04_homeCardsAndWaterfall() {
        val state = SpotWearUiState()
        renderAndSave("04_home_cards_waterfall.png", state) { blurred ->
            val scrolledState = rememberLazyStaggeredGridState(
                initialFirstVisibleItemIndex = 2,
                initialFirstVisibleItemScrollOffset = 24
            )
            M3eHomeScreen(
                uiState = state,
                blurredBackdrop = blurred,
                onNavigate = {},
                onPlayTrack = {},
                gridState = scrolledState
            )
        }
    }

    @Test
    fun render04b_homeWaterfallTracks() {
        val state = SpotWearUiState()
        renderAndSave("04b_home_waterfall_tracks.png", state) { blurred ->
            val scrolledState = rememberLazyStaggeredGridState(
                initialFirstVisibleItemIndex = 8,
                initialFirstVisibleItemScrollOffset = 0
            )
            M3eHomeScreen(
                uiState = state,
                blurredBackdrop = blurred,
                onNavigate = {},
                onPlayTrack = {},
                gridState = scrolledState
            )
        }
    }

    @Test
    fun render05_homeSidebarOpen() {
        val state = SpotWearUiState()
        renderAndSave("05_home_sidebar_open.png", state) { blurred ->
            M3eHomeScreen(
                uiState = state,
                blurredBackdrop = blurred,
                onNavigate = {},
                onPlayTrack = {},
                initialSidebarOpen = true
            )
        }
    }

    @Test
    fun render06_playlistDetail() {
        val state = SpotWearUiState()
        renderAndSave("06_playlist_detail.png", state) { blurred ->
            PlaylistDetailScreen(
                uiState = state,
                blurredBackdrop = blurred,
                isLikedCollection = false,
                onPlayPlaylist = { _, _ -> },
                onPlayTrack = { _, _ -> },
                onToggleDownload = {},
                onToggleLikeTrack = {}
            )
        }
    }

    @Test
    fun render07_devices() {
        val state = SpotWearUiState()
        renderAndSave("07_devices.png", state) { blurred ->
            DevicesScreen(
                uiState = state,
                blurredBackdrop = blurred,
                onSelectDevice = {},
                onAdjustVolume = {}
            )
        }
    }

    @Test
    fun render08_queue() {
        val state = SpotWearUiState()
        renderAndSave("08_queue.png", state) { blurred ->
            QueueScreen(
                uiState = state,
                blurredBackdrop = blurred,
                onPlayTrack = {},
                onRemoveFromQueue = {},
                onClearQueue = {}
            )
        }
    }

    @Test
    fun render09_search() {
        val state = SpotWearUiState()
        renderAndSave("09_search.png", state) { blurred ->
            SearchScreen(
                uiState = state,
                blurredBackdrop = blurred,
                onQueryChange = {},
                onSelectMoodTag = {},
                onPlayTrack = {},
                onAddToQueue = {},
                onOpenPlaylist = {}
            )
        }
    }

    @Test
    fun render10_settings() {
        val state = SpotWearUiState()
        renderAndSave("10_settings.png", state) { blurred ->
            SettingsScreen(
                uiState = state,
                blurredBackdrop = blurred,
                onStartSpotifyLogin = {},
                onToggleDemoMode = {},
                onDisconnectSpotify = {},
                onSetBackgroundStyle = {},
                onSetDynamicAlbumColor = {},
                onSetHapticFeedback = {},
                onSetOfflineMode = {}
            )
        }
    }
}
