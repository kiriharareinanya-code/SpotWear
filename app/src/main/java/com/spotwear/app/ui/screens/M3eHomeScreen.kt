@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.spotwear.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.BrushPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ButtonGroup
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScreenScaffoldDefaults
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import com.spotwear.app.data.repository.DemoCatalog
import com.spotwear.app.model.AppMode
import com.spotwear.app.model.BackgroundStyle
import com.spotwear.app.model.Track
import com.spotwear.app.ui.components.AlbumArtwork
import com.spotwear.app.ui.components.SpotWearBackground
import com.spotwear.app.ui.components.pressStretch
import com.spotwear.app.ui.m3e.CARD_BLACK_VEIL
import com.spotwear.app.ui.m3e.M3eHomeScrollIndicator
import com.spotwear.app.ui.m3e.homeCardPalette
import com.spotwear.app.ui.m3e.rememberHomeGridScrollInfo
import com.spotwear.app.ui.m3e.rememberHomeGridTransformation
import com.spotwear.app.ui.navigation.SpotWearRoutes
import com.spotwear.app.ui.theme.m3eSongSurface
import com.spotwear.app.viewmodel.SpotWearUiState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

private data class M3eHomeEntry(
    val title: String,
    val icon: ImageVector,
    val route: String,
    val subtitle: String? = null
)

/**
 * Ported faithfully from NetMusicLite `M3eHome.kt`:
 * - Swipe right -> Player; Swipe left -> Spatial-spring circular preview + 4-icon arc sidebar
 * - Centered `ButtonGroup` search + now-playing bar (`141.dp × 45.dp`)
 * - Full-width 135dp Apple-Music-styled multi-stop gradient poster cards with 66×59dp mini tile
 * - 2-column staggered track recommendation waterfall cards with curved right-edge `M3eHomeScrollIndicator`
 */
@Composable
fun M3eHomeScreen(
    uiState: SpotWearUiState,
    blurredBackdrop: ImageBitmap?,
    onNavigate: (String) -> Unit,
    onPlayTrack: (Track) -> Unit,
    initialSidebarOpen: Boolean = false,
    gridState: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    modifier: Modifier = Modifier
) {
    var sidebarOpen by remember { mutableStateOf(initialSidebarOpen) }
    val latestOnNavigate = rememberUpdatedState(onNavigate)
    val reveal by animateFloatAsState(
        targetValue = if (sidebarOpen) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "homeSidebarReveal"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val openThreshold = 28.dp.toPx()
                    val closeThreshold = 20.dp.toPx()
                    val slop = viewConfiguration.touchSlop
                    var dx = 0f
                    var dy = 0f
                    var horizontal: Boolean? = null
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val delta = change.positionChange()
                        dx += delta.x
                        dy += delta.y
                        if (horizontal == null && (abs(dx) > slop || abs(dy) > slop)) {
                            if (abs(dx) > abs(dy) * 1.5f) horizontal = true
                            else if (abs(dy) > abs(dx) * 1.5f) horizontal = false
                        }
                        if (horizontal == true) change.consume()
                    }
                    if (horizontal == true) {
                        if (sidebarOpen) {
                            if (dx >= closeThreshold) sidebarOpen = false
                        } else if (dx <= -openThreshold) {
                            sidebarOpen = true
                        } else if (dx >= openThreshold) {
                            latestOnNavigate.value(SpotWearRoutes.PLAYER)
                        }
                    }
                }
            }
    ) {
        val viewportWidth = maxWidth
        val viewportHeight = maxHeight

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = 1f - reveal * 0.38f
                    scaleY = 1f - reveal * 0.38f
                    translationX = -size.width * 0.15f * reveal
                    translationY = size.height * 0.04f * reveal
                    alpha = 1f - reveal * 0.32f
                    shape = CircleShape
                    clip = reveal > 0.001f
                }
                .drawWithContent {
                    drawContent()
                    if (reveal > 0.001f) {
                        drawCircle(
                            color = Color.White.copy(alpha = 0.3f * reveal),
                            radius = size.minDimension / 2f - 1.dp.toPx(),
                            style = Stroke(1.dp.toPx())
                        )
                    }
                }
        ) {
            SpotWearBackground(
                style = uiState.settings.backgroundStyle,
                blurredBackdrop = blurredBackdrop,
                isPlaying = uiState.playback.isPlaying
            )
            M3eHomeFeed(
                uiState = uiState,
                interactive = !sidebarOpen,
                viewportHeight = viewportHeight,
                gridState = gridState,
                onNavigate = onNavigate,
                onPlayTrack = onPlayTrack
            )
        }

        if (sidebarOpen || reveal > 0.001f) {
            val dismissInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (sidebarOpen) {
                            Modifier.clickable(
                                interactionSource = dismissInteraction,
                                indication = null,
                                onClick = { sidebarOpen = false }
                            )
                        } else {
                            Modifier
                        }
                    )
            ) {
                M3eHomeSidebar(
                    reveal = reveal,
                    viewportWidth = viewportWidth,
                    viewportHeight = viewportHeight,
                    onNavigate = { route ->
                        sidebarOpen = false
                        onNavigate(route)
                    }
                )
            }
        }
    }
}

@Composable
private fun M3eHomeFeed(
    uiState: SpotWearUiState,
    interactive: Boolean,
    viewportHeight: Dp,
    gridState: LazyStaggeredGridState,
    onNavigate: (String) -> Unit,
    onPlayTrack: (Track) -> Unit
) {
    val spec = rememberTransformationSpec()
    val scrollInfo = rememberHomeGridScrollInfo(gridState)
    val focusRequester = remember { FocusRequester() }
    val density = LocalDensity.current
    val entryStartPadding = with(density) { 26.dp }
    val recommendationTextInset = with(density) { 2.5.dp }

    val featuredPlaylistName = uiState.playlists.firstOrNull()?.name
    val entries = remember(
        uiState.queue.size,
        uiState.likedSongs.size,
        uiState.playlists.size,
        uiState.recentlyPlayed.size,
        uiState.playback.activeDevice?.name,
        uiState.mode,
        featuredPlaylistName
    ) {
        listOf(
            M3eHomeEntry("播放队列", Icons.AutoMirrored.Rounded.QueueMusic, SpotWearRoutes.QUEUE, "${uiState.queue.size} 首歌曲"),
            M3eHomeEntry("我喜欢", Icons.Rounded.Star, SpotWearRoutes.LIKED_SONGS, "${uiState.likedSongs.size} 首歌曲"),
            M3eHomeEntry("我的歌单", Icons.Rounded.LibraryMusic, SpotWearRoutes.PLAYLISTS, "${uiState.playlists.size} 个歌单"),
            M3eHomeEntry("每日精选", Icons.Rounded.Whatshot, SpotWearRoutes.PLAYLIST_DETAIL, featuredPlaylistName ?: "合成器 & 精选"),
            M3eHomeEntry("播放设备", Icons.Rounded.SpeakerGroup, SpotWearRoutes.DEVICES, uiState.playback.activeDevice?.name ?: "Spotify Connect"),
            M3eHomeEntry("播放选项", Icons.Rounded.Tune, SpotWearRoutes.PLAYBACK_OPTIONS, "音质 • 定时"),
            M3eHomeEntry("最近播放", Icons.Rounded.History, SpotWearRoutes.SEARCH, "${uiState.recentlyPlayed.size} 首记录"),
            M3eHomeEntry(
                "系统设置",
                Icons.Rounded.Settings,
                SpotWearRoutes.SETTINGS,
                if (uiState.mode == AppMode.SPOTIFY_CONNECTED) "Spotify 已连接" else "账号与主题"
            )
        )
    }

    val searchTopPadding = ((viewportHeight - 45.dp) / 2f).coerceAtLeast(0.dp)
    val isCoverBlur = uiState.settings.backgroundStyle == BackgroundStyle.COVER_BLUR

    ScreenScaffold(
        scrollInfoProvider = scrollInfo,
        contentPadding = PaddingValues(
            top = searchTopPadding,
            bottom = ScreenScaffoldDefaults.contentPadding.calculateBottomPadding()
        ),
        scrollIndicator = { M3eHomeScrollIndicator(gridState) }
    ) { padding ->
        val rotary = RotaryScrollableDefaults.behavior(gridState)
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Fixed(2),
            state = gridState,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (interactive) {
                        Modifier
                            .requestFocusOnHierarchyActive()
                            .rotaryScrollable(behavior = rotary, focusRequester = focusRequester)
                    } else {
                        Modifier
                    }
                ),
            contentPadding = PaddingValues(
                start = 9.dp,
                end = 16.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding()
            ),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalItemSpacing = 8.dp,
            userScrollEnabled = interactive
        ) {
            // Top Centered Search + Now Playing ButtonGroup
            item(key = "search_play", span = StaggeredGridItemSpan.FullLine) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset(x = 3.5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ButtonGroup(
                        modifier = Modifier.width(141.dp),
                        contentPadding = PaddingValues(0.dp),
                        spacing = 6.dp
                    ) {
                        val searchInteraction = remember { MutableInteractionSource() }
                        val playerInteraction = remember { MutableInteractionSource() }
                        Button(
                            onClick = { onNavigate(SpotWearRoutes.SEARCH) },
                            enabled = interactive,
                            modifier = Modifier
                                .weight(2f)
                                .animateWidth(searchInteraction)
                                .height(45.dp),
                            interactionSource = searchInteraction,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "搜索",
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(5.dp))
                                Text("搜索", maxLines = 1, textAlign = TextAlign.Center)
                            }
                        }
                        FilledIconButton(
                            onClick = { onNavigate(SpotWearRoutes.PLAYER) },
                            enabled = interactive,
                            modifier = Modifier
                                .weight(1f)
                                .animateWidth(playerInteraction)
                                .height(45.dp),
                            interactionSource = playerInteraction,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = "正在播放")
                        }
                    }
                }
            }

            // Full-Width Apple-Music-Inspired Multi-Stop Gradient Cards
            entries.forEach { entry ->
                item(key = entry.route, span = StaggeredGridItemSpan.FullLine) {
                    val palette = homeCardPalette(entry.route)
                    val gradient = remember(palette) {
                        BrushPainter(
                            Brush.linearGradient(
                                palette.colors.map { lerp(it, Color.Black, CARD_BLACK_VEIL) }
                            )
                        )
                    }
                    val glow = remember(palette) {
                        Brush.radialGradient(
                            listOf(palette.glow.copy(alpha = 0.45f), palette.glow.copy(alpha = 0f))
                        )
                    }
                    val painter = CardDefaults.containerPainter(image = gradient, scrim = glow)
                    val transformation = rememberHomeGridTransformation(gridState, entry.route, spec)
                    val cardInteraction = remember { MutableInteractionSource() }

                    Card(
                        onClick = { onNavigate(entry.route) },
                        containerPainter = painter,
                        enabled = interactive,
                        interactionSource = cardInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(135.dp)
                            .animateItem()
                            .pressStretch(enabled = interactive, interactionSource = cardInteraction),
                        colors = CardDefaults.cardWithContainerPainterColors(
                            contentColor = palette.ink,
                            titleColor = palette.ink
                        ),
                        contentPadding = PaddingValues(
                            start = entryStartPadding,
                            end = 16.dp,
                            top = 12.dp,
                            bottom = 12.dp
                        ),
                        transformation = transformation
                    ) {
                        val tileBrush = remember(palette) { Brush.linearGradient(palette.tile) }
                        Box(
                            modifier = Modifier
                                .size(width = 66.dp, height = 59.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(tileBrush)
                                .border(
                                    width = 0.8.dp,
                                    color = Color.White.copy(alpha = 0.22f),
                                    shape = MaterialTheme.shapes.medium
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = entry.icon,
                                contentDescription = null,
                                modifier = Modifier.size(34.dp),
                                tint = palette.tileInk
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        entry.subtitle?.let { sub ->
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 2-Column Waterfall Track Recommendations (real tracks when logged in)
            val recommendedTracks = if (uiState.mode == AppMode.SPOTIFY_CONNECTED) {
                (uiState.recentlyPlayed + uiState.likedSongs).distinctBy { it.id }.take(10)
            } else {
                DemoCatalog.tracks
            }
            items(recommendedTracks, key = { "rec_${it.id}" }) { track ->
                val transformation = rememberHomeGridTransformation(gridState, "rec_${track.id}", spec)
                val container = MaterialTheme.colorScheme.surfaceContainer
                val trackInteraction = remember { MutableInteractionSource() }
                Card(
                    onClick = {
                        onPlayTrack(track)
                        onNavigate(SpotWearRoutes.PLAYER)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem()
                        .pressStretch(enabled = interactive, interactionSource = trackInteraction),
                    enabled = interactive,
                    interactionSource = trackInteraction,
                    colors = CardDefaults.cardColors(
                        containerColor = container
                            .copy(alpha = (container.alpha - 0.12f).coerceAtLeast(0f))
                            .m3eSongSurface(isCoverBlur, 0.05f)
                    ),
                    contentPadding = PaddingValues(8.dp),
                    transformation = transformation
                ) {
                    AlbumArtwork(
                        artworkUrl = track.artworkUrl,
                        primaryColor = Color(track.palettePrimary),
                        secondaryColor = Color(track.paletteSecondary),
                        contentDescription = track.title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f),
                        shape = MaterialTheme.shapes.medium
                    )
                    Spacer(Modifier.height(5.dp))
                    val titleDensity = LocalDensity.current
                    CompositionLocalProvider(
                        LocalDensity provides Density(titleDensity.density, 1f)
                    ) {
                        Text(
                            text = track.title,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = recommendationTextInset),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = track.artist,
                        modifier = Modifier.padding(start = recommendationTextInset),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun M3eHomeSidebar(
    reveal: Float,
    viewportWidth: Dp,
    viewportHeight: Dp,
    onNavigate: (String) -> Unit
) {
    val entries = remember {
        listOf(
            M3eHomeEntry("播放队列", Icons.AutoMirrored.Rounded.QueueMusic, SpotWearRoutes.QUEUE),
            M3eHomeEntry("播放设备", Icons.Rounded.SpeakerGroup, SpotWearRoutes.DEVICES),
            M3eHomeEntry("搜索音乐", Icons.Rounded.Search, SpotWearRoutes.SEARCH),
            M3eHomeEntry("设置", Icons.Rounded.Settings, SpotWearRoutes.SETTINGS)
        )
    }
    val density = LocalDensity.current
    val radiusPx = with(density) { minOf(viewportWidth, viewportHeight).toPx() / 2f - 24.dp.toPx() - 4f }
    val stepPx = with(density) { minOf(48.dp, (viewportHeight - 64.dp) / 3f).toPx() }
    val pairGapHalfPx = with(density) { 2.5.dp.toPx() }

    Box(Modifier.fillMaxSize()) {
        entries.forEachIndexed { index, entry ->
            val splitShift = if (index < 2) -pairGapHalfPx else pairGapHalfPx
            val dy = (index - (entries.size - 1) / 2f) * stepPx + splitShift
            val dx = sqrt((radiusPx * radiusPx - dy * dy).coerceAtLeast(0f))
            val delayOffset = index * 0.06f
            val localReveal = ((reveal - delayOffset) / (1f - delayOffset)).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { IntOffset(dx.roundToInt(), dy.roundToInt()) }
                    .graphicsLayer {
                        alpha = localReveal
                        val sc = 0.68f + 0.32f * localReveal
                        scaleX = sc
                        scaleY = sc
                        translationX = 24.dp.toPx() * (1f - localReveal)
                    }
                    .size(48.dp)
            ) {
                val sidebarInteraction = remember(entry.route) { MutableInteractionSource() }
                Card(
                    onClick = { onNavigate(entry.route) },
                    interactionSource = sidebarInteraction,
                    modifier = Modifier
                        .fillMaxSize()
                        .pressStretch(interactionSource = sidebarInteraction),
                    shape = IconButtonDefaults.shape,
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(entry.icon, contentDescription = entry.title, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}
