package com.spotwear.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.spotwear.app.BuildConfig
import com.spotwear.app.model.AppMode
import com.spotwear.app.model.BackgroundStyle
import com.spotwear.app.ui.components.SpotWearBackground
import com.spotwear.app.ui.components.pressStretch
import com.spotwear.app.ui.theme.m3eSongSurface
import com.spotwear.app.viewmodel.SpotWearUiState

@Composable
fun SettingsScreen(
    uiState: SpotWearUiState,
    blurredBackdrop: ImageBitmap?,
    onStartSpotifyLogin: (String) -> Unit,
    onToggleDemoMode: () -> Unit,
    onDisconnectSpotify: () -> Unit,
    onSetBackgroundStyle: (BackgroundStyle) -> Unit,
    onSetDynamicAlbumColor: (Boolean) -> Unit,
    onSetHapticFeedback: (Boolean) -> Unit,
    onSetOfflineMode: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val isCoverBlur = uiState.settings.backgroundStyle == BackgroundStyle.COVER_BLUR
    var clientIdInput by remember(uiState.settings.spotifyClientId) {
        mutableStateOf(uiState.settings.spotifyClientId)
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
                            text = "设置与 Spotify 账号",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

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
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        label = {
                            Text(
                                text = uiState.userProfile.displayName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        secondaryLabel = {
                            val modeLabel = if (uiState.mode == AppMode.SPOTIFY_CONNECTED) {
                                "已连接真实 Spotify (${uiState.userProfile.product})"
                            } else {
                                "交互式演示模式 (开箱体验)"
                            }
                            Text(modeLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    )
                }

                item {
                    ListHeader(
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier.transformedHeight(this, transformationSpec)
                    ) {
                        Text(
                            text = "播放背景风格",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                items(BackgroundStyle.entries, key = { it.name }) { style ->
                    val itemScope = this
                    val interactionSource = remember { MutableInteractionSource() }
                    RadioButton(
                        selected = uiState.settings.backgroundStyle == style,
                        onSelect = { onSetBackgroundStyle(style) },
                        interactionSource = interactionSource,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(itemScope, transformationSpec)
                            .pressStretch(interactionSource = interactionSource),
                        label = { Text(style.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text(style.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }

                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Spotify Client ID (PKCE)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant,
                                    RoundedCornerShape(14.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            if (clientIdInput.isEmpty()) {
                                Text(
                                    text = "粘贴开发者 Client ID...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            BasicTextField(
                                value = clientIdInput,
                                onValueChange = { clientIdInput = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                item {
                    val itemScope = this
                    val interactionSource = remember { MutableInteractionSource() }
                    Button(
                        onClick = { onStartSpotifyLogin(clientIdInput) },
                        interactionSource = interactionSource,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(itemScope, transformationSpec)
                            .pressStretch(interactionSource = interactionSource),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        icon = {
                            Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null)
                        },
                        label = {
                            Text(
                                text = if (uiState.isSpotifyAuthorized) "重新授权 Spotify" else "登录 Spotify 账号",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        secondaryLabel = {
                            Text("通过手机浏览器 PKCE 授权", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    )
                }

                if (uiState.isSpotifyAuthorized) {
                    item {
                        val itemScope = this
                        val interactionSource = remember { MutableInteractionSource() }
                        Button(
                            onClick = onToggleDemoMode,
                            interactionSource = interactionSource,
                            transformation = SurfaceTransformation(transformationSpec),
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(itemScope, transformationSpec)
                                .pressStretch(interactionSource = interactionSource),
                            colors = ButtonDefaults.filledTonalButtonColors(),
                            icon = { Icon(Icons.Rounded.SwapHoriz, contentDescription = null) },
                            label = {
                                Text(
                                    text = if (uiState.mode == AppMode.DEMO) "切回真实 Spotify" else "切到演示模式",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }

                    item {
                        val itemScope = this
                        val interactionSource = remember { MutableInteractionSource() }
                        Button(
                            onClick = onDisconnectSpotify,
                            interactionSource = interactionSource,
                            transformation = SurfaceTransformation(transformationSpec),
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(itemScope, transformationSpec)
                                .pressStretch(interactionSource = interactionSource),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            icon = { Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null) },
                            label = { Text("退出 Spotify 登录", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }

                item {
                    ListHeader(
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier.transformedHeight(this, transformationSpec)
                    ) {
                        Text("莫奈取色与交互", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                item {
                    val itemScope = this
                    val interactionSource = remember { MutableInteractionSource() }
                    SwitchButton(
                        checked = uiState.settings.dynamicAlbumColor,
                        onCheckedChange = onSetDynamicAlbumColor,
                        interactionSource = interactionSource,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(itemScope, transformationSpec)
                            .pressStretch(interactionSource = interactionSource),
                        icon = { Icon(Icons.Rounded.ColorLens, contentDescription = null) },
                        label = { Text("动态莫奈取色", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text("HCT 色调随曲目封面变化", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }

                item {
                    val itemScope = this
                    val interactionSource = remember { MutableInteractionSource() }
                    SwitchButton(
                        checked = uiState.settings.hapticFeedback,
                        onCheckedChange = onSetHapticFeedback,
                        interactionSource = interactionSource,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(itemScope, transformationSpec)
                            .pressStretch(interactionSource = interactionSource),
                        icon = { Icon(Icons.Rounded.Vibration, contentDescription = null) },
                        label = { Text("触感振动反馈", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text("表冠调音与按键振动", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }

                item {
                    val itemScope = this
                    val interactionSource = remember { MutableInteractionSource() }
                    SwitchButton(
                        checked = uiState.settings.offlineMode,
                        onCheckedChange = onSetOfflineMode,
                        interactionSource = interactionSource,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(itemScope, transformationSpec)
                            .pressStretch(interactionSource = interactionSource),
                        icon = { Icon(Icons.Rounded.CloudOff, contentDescription = null) },
                        label = { Text("离线模式", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text("仅播放已缓存歌单", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "SpotWear v${BuildConfig.VERSION_NAME} • NetMusicLite M3E",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(8.dp)) }
            }
        }
    }
}
