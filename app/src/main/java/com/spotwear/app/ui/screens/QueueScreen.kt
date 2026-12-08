package com.spotwear.app.ui.screens

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlaylistRemove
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
import androidx.wear.compose.foundation.lazy.itemsIndexed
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
import com.spotwear.app.model.Track
import com.spotwear.app.ui.components.AlbumArtwork
import com.spotwear.app.ui.components.AnimatedEqualizer
import com.spotwear.app.ui.components.SpotWearBackground
import com.spotwear.app.ui.components.pressStretch
import com.spotwear.app.ui.theme.m3eSongSurface
import com.spotwear.app.viewmodel.SpotWearUiState

@Composable
fun QueueScreen(
    uiState: SpotWearUiState,
    blurredBackdrop: ImageBitmap?,
    onPlayTrack: (Track) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onClearQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val currentTrack = uiState.playback.currentTrack
    val isCoverBlur = uiState.settings.backgroundStyle == BackgroundStyle.COVER_BLUR

    Box(modifier = modifier.fillMaxSize()) {
        SpotWearBackground(
            style = uiState.settings.backgroundStyle,
            blurredBackdrop = blurredBackdrop
        )

        ScreenScaffold(
            scrollState = listState,
            edgeButton = {
                if (uiState.queue.isNotEmpty()) {
                    EdgeButton(
                        onClick = onClearQueue,
                        buttonSize = EdgeButtonSize.Medium
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlaylistRemove,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text("清空待播")
                        }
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
                            text = "播放队列",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (currentTrack != null) {
                    item {
                        val itemScope = this
                        val interactionSource = remember { MutableInteractionSource() }
                        Button(
                            onClick = {},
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
                                AnimatedEqualizer(
                                    isPlaying = uiState.playback.isPlaying,
                                    tint = MaterialTheme.colorScheme.primary,
                                    height = 14.dp
                                )
                            },
                            label = {
                                Text(
                                    text = currentTrack.title,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            secondaryLabel = {
                                Text(
                                    text = "正在播放 • ${currentTrack.artist}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }

                item {
                    ListHeader(
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier.transformedHeight(this, transformationSpec)
                    ) {
                        Text("接下来播放 (${uiState.queue.size})")
                    }
                }

                if (uiState.queue.isEmpty()) {
                    item {
                        Text(
                            text = "队列为空，从歌单或搜索中添加歌曲吧",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                        )
                    }
                } else {
                    itemsIndexed(uiState.queue, key = { index, track -> "${track.id}_$index" }) { index, track ->
                        val itemScope = this
                        val interactionSource = remember { MutableInteractionSource() }
                        Button(
                            onClick = { onPlayTrack(track) },
                            onLongClick = { onRemoveFromQueue(index) },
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
                                    artworkUrl = track.artworkUrl,
                                    primaryColor = Color(track.palettePrimary),
                                    secondaryColor = Color(track.paletteSecondary),
                                    contentDescription = track.title,
                                    size = 30.dp,
                                    shape = RoundedCornerShape(8.dp)
                                )
                            },
                            label = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = track.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "长按移除",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            },
                            secondaryLabel = {
                                Text(
                                    text = "${track.artist} • 长按移出",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(6.dp)) }
            }
        }
    }
}
