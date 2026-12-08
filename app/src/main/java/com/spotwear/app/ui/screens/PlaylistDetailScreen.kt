package com.spotwear.app.ui.screens

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.spotwear.app.model.BackgroundStyle
import com.spotwear.app.model.Playlist
import com.spotwear.app.model.Track
import com.spotwear.app.ui.components.AlbumArtwork
import com.spotwear.app.ui.components.AnimatedEqualizer
import com.spotwear.app.ui.components.SpotWearBackground
import com.spotwear.app.ui.components.formatDurationMs
import com.spotwear.app.ui.components.pressStretch
import com.spotwear.app.ui.theme.m3eSongSurface
import com.spotwear.app.viewmodel.SpotWearUiState

@Composable
fun PlaylistDetailScreen(
    uiState: SpotWearUiState,
    blurredBackdrop: ImageBitmap?,
    isLikedCollection: Boolean,
    onPlayPlaylist: (Playlist, Boolean) -> Unit,
    onPlayTrack: (Track, Playlist?) -> Unit,
    onToggleDownload: (String) -> Unit,
    onToggleLikeTrack: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val isCoverBlur = uiState.settings.backgroundStyle == BackgroundStyle.COVER_BLUR

    val playlist = if (isLikedCollection) {
        Playlist(
            id = "liked_songs",
            uri = "spotify:collection:tracks",
            name = "我喜欢的音乐",
            description = "已收藏的喜爱单曲",
            ownerName = uiState.userProfile.displayName,
            trackCount = uiState.likedSongs.size,
            palettePrimary = 0xFF1ED760,
            paletteSecondary = 0xFF0B3520,
            tracks = uiState.likedSongs,
            isDownloaded = true
        )
    } else {
        uiState.selectedPlaylist ?: uiState.playlists.firstOrNull() ?: Playlist(
            id = "empty_playlist",
            uri = "spotify:playlist:empty",
            name = "歌单",
            description = "",
            ownerName = uiState.userProfile.displayName,
            trackCount = 0,
            palettePrimary = 0xFF1ED760,
            paletteSecondary = 0xFF0B3520
        )
    }

    val tracks = if (isLikedCollection) uiState.likedSongs else uiState.selectedPlaylistTracks
    val currentTrackId = uiState.playback.currentTrack?.id

    Box(modifier = modifier.fillMaxSize()) {
        SpotWearBackground(
            style = uiState.settings.backgroundStyle,
            blurredBackdrop = blurredBackdrop
        )

        ScreenScaffold(
            scrollState = listState,
            edgeButton = {
                EdgeButton(
                    onClick = { onPlayPlaylist(playlist.copy(tracks = tracks), false) },
                    buttonSize = EdgeButtonSize.Medium
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("播放全部")
                    }
                }
            }
        ) { contentPadding ->
            TransformingLazyColumn(
                state = listState,
                contentPadding = contentPadding,
                modifier = Modifier.fillMaxSize()
            ) {
                item {
                    val shuffleInteraction = remember { MutableInteractionSource() }
                    val downloadInteraction = remember { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AlbumArtwork(
                            artworkUrl = playlist.artworkUrl,
                            primaryColor = Color(playlist.palettePrimary),
                            secondaryColor = Color(playlist.paletteSecondary),
                            contentDescription = playlist.name,
                            size = 56.dp,
                            shape = RoundedCornerShape(16.dp)
                        )
                        Text(
                            text = playlist.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${tracks.size} 首歌曲 • ${playlist.ownerName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalIconButton(
                                onClick = { onPlayPlaylist(playlist.copy(tracks = tracks), true) },
                                interactionSource = shuffleInteraction,
                                modifier = Modifier
                                    .size(42.dp)
                                    .pressStretch(interactionSource = shuffleInteraction),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.primary
                                )
                            ) {
                                Icon(Icons.Rounded.Shuffle, contentDescription = "随机播放")
                            }
                            if (!isLikedCollection) {
                                FilledTonalIconButton(
                                    onClick = { onToggleDownload(playlist.id) },
                                    interactionSource = downloadInteraction,
                                    modifier = Modifier
                                        .size(42.dp)
                                        .pressStretch(interactionSource = downloadInteraction),
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = if (playlist.isDownloaded) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        },
                                        contentColor = if (playlist.isDownloaded) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                ) {
                                    Icon(
                                        imageVector = if (playlist.isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                        contentDescription = if (playlist.isDownloaded) "已离线下载" else "下载到本地"
                                    )
                                }
                            }
                        }
                    }
                }

                items(tracks, key = { it.id }) { track ->
                    val itemScope = this
                    val interactionSource = remember { MutableInteractionSource() }
                    val isCurrent = track.id == currentTrackId
                    Button(
                        onClick = { onPlayTrack(track, playlist.copy(tracks = tracks)) },
                        interactionSource = interactionSource,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(itemScope, transformationSpec)
                            .pressStretch(interactionSource = interactionSource),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer.m3eSongSurface(isCoverBlur, 0.14f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer.m3eSongSurface(isCoverBlur)
                            }
                        ),
                        icon = {
                            if (isCurrent) {
                                AnimatedEqualizer(
                                    isPlaying = uiState.playback.isPlaying,
                                    tint = MaterialTheme.colorScheme.primary,
                                    height = 14.dp
                                )
                            } else {
                                AlbumArtwork(
                                    artworkUrl = track.artworkUrl,
                                    primaryColor = Color(track.palettePrimary),
                                    secondaryColor = Color(track.paletteSecondary),
                                    contentDescription = track.title,
                                    size = 30.dp,
                                    shape = RoundedCornerShape(8.dp)
                                )
                            }
                        },
                        label = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = track.title,
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Icon(
                                    imageVector = if (track.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = null,
                                    tint = if (track.isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        },
                        secondaryLabel = {
                            Text(
                                text = "${track.artist} • ${formatDurationMs(track.durationMs)}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        onLongClick = { onToggleLikeTrack(track) }
                    )
                }

                item { Spacer(modifier = Modifier.height(6.dp)) }
            }
        }
    }
}
