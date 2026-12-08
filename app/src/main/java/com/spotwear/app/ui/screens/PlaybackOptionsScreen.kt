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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.spotwear.app.model.AudioQuality
import com.spotwear.app.model.BackgroundStyle
import com.spotwear.app.model.RepeatMode
import com.spotwear.app.model.SleepTimerOption
import com.spotwear.app.ui.components.SpotWearBackground
import com.spotwear.app.ui.components.pressStretch
import com.spotwear.app.ui.theme.m3eSongSurface
import com.spotwear.app.viewmodel.SpotWearUiState

@Composable
fun PlaybackOptionsScreen(
    uiState: SpotWearUiState,
    blurredBackdrop: ImageBitmap?,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onAdjustVolume: (Int) -> Unit,
    onSelectSleepTimer: (SleepTimerOption) -> Unit,
    onSelectAudioQuality: (AudioQuality) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val playback = uiState.playback
    val isCoverBlur = uiState.settings.backgroundStyle == BackgroundStyle.COVER_BLUR

    val repeatText = when (playback.repeatMode) {
        RepeatMode.OFF -> "关闭"
        RepeatMode.CONTEXT -> "列表循环"
        RepeatMode.TRACK -> "单曲循环"
    }
    val repeatIcon = if (playback.repeatMode == RepeatMode.TRACK) {
        Icons.Rounded.RepeatOne
    } else {
        Icons.Rounded.Repeat
    }

    Box(modifier = modifier.fillMaxSize()) {
        SpotWearBackground(
            style = uiState.settings.backgroundStyle,
            blurredBackdrop = blurredBackdrop
        )

        ScreenScaffold(scrollState = listState) { contentPadding ->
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
                            text = "播放控制与音质",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                item {
                    val itemScope = this
                    val interactionSource = remember { MutableInteractionSource() }
                    SwitchButton(
                        checked = playback.shuffleEnabled,
                        onCheckedChange = { onToggleShuffle() },
                        interactionSource = interactionSource,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(itemScope, transformationSpec)
                            .pressStretch(interactionSource = interactionSource),
                        label = { Text("随机播放", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = {
                            Text(
                                text = if (playback.shuffleEnabled) "已打乱播放顺序" else "顺序播放",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        icon = { Icon(Icons.Rounded.Shuffle, contentDescription = null) }
                    )
                }

                item {
                    val itemScope = this
                    val interactionSource = remember { MutableInteractionSource() }
                    Button(
                        onClick = onCycleRepeat,
                        interactionSource = interactionSource,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(itemScope, transformationSpec)
                            .pressStretch(interactionSource = interactionSource),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (playback.repeatMode != RepeatMode.OFF) {
                                MaterialTheme.colorScheme.primaryContainer.m3eSongSurface(isCoverBlur, 0.14f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer.m3eSongSurface(isCoverBlur)
                            }
                        ),
                        icon = {
                            Icon(
                                imageVector = repeatIcon,
                                contentDescription = null,
                                tint = if (playback.repeatMode != RepeatMode.OFF) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        },
                        label = { Text("循环模式", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text(repeatText, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }

                item {
                    val volDownInteraction = remember { MutableInteractionSource() }
                    val volUpInteraction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalIconButton(
                            onClick = { onAdjustVolume(-10) },
                            interactionSource = volDownInteraction,
                            modifier = Modifier
                                .size(42.dp)
                                .pressStretch(interactionSource = volDownInteraction),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeDown, contentDescription = "音量减")
                        }
                        Text(
                            text = "音量 ${playback.volumePercent}%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium
                        )
                        FilledTonalIconButton(
                            onClick = { onAdjustVolume(10) },
                            interactionSource = volUpInteraction,
                            modifier = Modifier
                                .size(42.dp)
                                .pressStretch(interactionSource = volUpInteraction),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "音量加")
                        }
                    }
                }

                item {
                    ListHeader(
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier.transformedHeight(this, transformationSpec)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.Bedtime, contentDescription = null, modifier = Modifier.size(15.dp))
                            val suffix = if (uiState.sleepTimerRemainingSec > 0) {
                                " (${uiState.sleepTimerRemainingSec / 60}m)"
                            } else {
                                ""
                            }
                            Text("睡眠定时$suffix")
                        }
                    }
                }

                items(SleepTimerOption.entries, key = { it.name }) { option ->
                    val itemScope = this
                    val interactionSource = remember { MutableInteractionSource() }
                    RadioButton(
                        selected = uiState.sleepTimer == option,
                        onSelect = { onSelectSleepTimer(option) },
                        interactionSource = interactionSource,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(itemScope, transformationSpec)
                            .pressStretch(interactionSource = interactionSource),
                        label = {
                            Text(option.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    )
                }

                item {
                    ListHeader(
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier.transformedHeight(this, transformationSpec)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(15.dp))
                            Text("流媒体音质")
                        }
                    }
                }

                items(AudioQuality.entries, key = { it.name }) { quality ->
                    val itemScope = this
                    val interactionSource = remember { MutableInteractionSource() }
                    RadioButton(
                        selected = uiState.settings.audioQuality == quality,
                        onSelect = { onSelectAudioQuality(quality) },
                        interactionSource = interactionSource,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(itemScope, transformationSpec)
                            .pressStretch(interactionSource = interactionSource),
                        label = { Text(quality.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text(quality.bitrateLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }

                item { Spacer(modifier = Modifier.height(8.dp)) }
            }
        }
    }
}
