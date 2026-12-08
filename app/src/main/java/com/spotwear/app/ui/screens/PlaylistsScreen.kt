package com.spotwear.app.ui.screens

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.spotwear.app.model.BackgroundStyle
import com.spotwear.app.model.Playlist
import com.spotwear.app.ui.components.AlbumArtwork
import com.spotwear.app.ui.components.SpotWearBackground
import com.spotwear.app.ui.components.pressStretch
import com.spotwear.app.ui.theme.m3eSongSurface
import com.spotwear.app.viewmodel.SpotWearUiState

@Composable
fun PlaylistsScreen(
    uiState: SpotWearUiState,
    blurredBackdrop: ImageBitmap?,
    onOpenLikedSongs: () -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val isCoverBlur = uiState.settings.backgroundStyle == BackgroundStyle.COVER_BLUR

    Box(modifier = modifier.fillMaxSize()) {
        SpotWearBackground(
            style = uiState.settings.backgroundStyle,
            blurredBackdrop = blurredBackdrop
        )

        ScreenScaffold(
            scrollState = listState,
            edgeButton = {
                EdgeButton(
                    onClick = onOpenSettings,
                    buttonSize = EdgeButtonSize.Medium
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("设置")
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
                    ListHeader(
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier.transformedHeight(this, transformationSpec)
                    ) {
                        Text(
                            text = "我的歌单与专辑",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                item {
                    val itemScope = this
                    val interactionSource = remember { MutableInteractionSource() }
                    Button(
                        onClick = onOpenLikedSongs,
                        interactionSource = interactionSource,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(itemScope, transformationSpec)
                            .pressStretch(interactionSource = interactionSource),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.m3eSongSurface(isCoverBlur, 0.14f)
                        ),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = "我喜欢的音乐",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        },
                        label = { Text("我喜欢的音乐", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text("${uiState.likedSongs.size} 首歌曲", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }

                items(uiState.playlists, key = { it.id }) { playlist ->
                    val itemScope = this
                    val interactionSource = remember { MutableInteractionSource() }
                    Button(
                        onClick = { onOpenPlaylist(playlist) },
                        interactionSource = interactionSource,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(itemScope, transformationSpec)
                            .pressStretch(interactionSource = interactionSource),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer.m3eSongSurface(isCoverBlur)
                        ),
                        icon = {
                            AlbumArtwork(
                                artworkUrl = playlist.artworkUrl,
                                primaryColor = Color(playlist.palettePrimary),
                                secondaryColor = Color(playlist.paletteSecondary),
                                contentDescription = playlist.name,
                                size = 32.dp,
                                shape = RoundedCornerShape(8.dp)
                            )
                        },
                        label = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = playlist.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (playlist.isDownloaded) {
                                    Icon(
                                        imageVector = Icons.Rounded.DownloadDone,
                                        contentDescription = "已离线下载",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        },
                        secondaryLabel = {
                            Text(
                                text = "${playlist.trackCount} 首 • ${playlist.ownerName}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }

                item {
                    ListHeader(
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier.transformedHeight(this, transformationSpec)
                    ) {
                        Text("收藏专辑")
                    }
                }

                items(uiState.savedAlbums, key = { it.id }) { album ->
                    val itemScope = this
                    val interactionSource = remember { MutableInteractionSource() }
                    Button(
                        onClick = { uiState.playlists.firstOrNull()?.let(onOpenPlaylist) },
                        interactionSource = interactionSource,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(itemScope, transformationSpec)
                            .pressStretch(interactionSource = interactionSource),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow.m3eSongSurface(isCoverBlur)
                        ),
                        icon = {
                            AlbumArtwork(
                                artworkUrl = album.artworkUrl,
                                primaryColor = Color(album.palettePrimary),
                                secondaryColor = Color(album.paletteSecondary),
                                contentDescription = album.title,
                                size = 32.dp,
                                shape = RoundedCornerShape(8.dp)
                            )
                        },
                        label = {
                            Text(album.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        secondaryLabel = {
                            Text("${album.artist} • ${album.year}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    )
                }

                item { Spacer(Modifier.height(6.dp)) }
            }
        }
    }
}
