@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.spotwear.app.ui.screens

import android.graphics.PathMeasure
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.ButtonGroup
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.spotwear.app.ui.components.SpotWearBackground
import com.spotwear.app.ui.components.pressStretch
import com.spotwear.app.ui.m3e.MorphingScallopShape
import com.spotwear.app.ui.m3e.morphedScallopRingPath
import com.spotwear.app.ui.m3e.progressSegment
import com.spotwear.app.ui.m3e.topLengthOn
import com.spotwear.app.viewmodel.SpotWearUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Ported faithfully from NetMusicLite `M3eHorologistPlayer.kt` with expressive motion upgrades:
 * - True polygon Morph (`circle` <-> `10-petal scallop`) on button & wavy progress ring
 * - Smooth rotational inertia + subtle draw-phase breathing pulse when playing
 * - Directional track title slide/fade transition + side control spring nudge
 * - 6-particle Monet radial burst + elastic scale bounce on Like
 */
@Composable
fun M3eHorologistPlayerScreen(
    uiState: SpotWearUiState,
    blurredBackdrop: ImageBitmap?,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleLike: () -> Unit,
    onAdjustVolume: (Int) -> Unit,
    onOpenDevices: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenOptions: () -> Unit,
    onShowSeekTip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playback = uiState.playback
    val track = playback.currentTrack
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val config = LocalConfiguration.current
    val uiH = config.screenHeightDp.dp
    val isRound = config.isScreenRound

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    var skipDirection by remember { mutableIntStateOf(1) }
    val prevNudge = remember { Animatable(0f) }
    val nextNudge = remember { Animatable(0f) }
    val likeBurst = remember { Animatable(0f) }
    val likeBounce = remember { Animatable(1f) }

    val middleH = 80.dp
    val topH = maxOf(68.dp, (uiH - middleH) / 2f)

    val progress = if (track != null && track.durationMs > 0L) {
        (playback.progressMs.toFloat() / track.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val latestOnOpenQueue = rememberUpdatedState(onOpenQueue)

    Box(
        modifier = modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .focusable()
            .pointerInput(Unit) {
                var totalY = 0f
                detectVerticalDragGestures(
                    onDragStart = { totalY = 0f },
                    onDragEnd = {
                        if (totalY > 70.dp.toPx()) {
                            latestOnOpenQueue.value()
                        }
                    }
                ) { change, amount ->
                    change.consume()
                    totalY += amount
                }
            }
            .onRotaryScrollEvent { event ->
                val delta = (event.verticalScrollPixels / 18f).roundToInt()
                val step = if (delta != 0) delta else if (event.verticalScrollPixels > 0) 2 else -2
                onAdjustVolume(step)
                if (uiState.settings.hapticFeedback) {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                true
            }
    ) {
        SpotWearBackground(
            style = uiState.settings.backgroundStyle,
            blurredBackdrop = blurredBackdrop,
            isPlaying = playback.isPlaying
        )

        if (uiState.sleepTimerRemainingSec > 0) {
            Text(
                text = "定时 ${uiState.sleepTimerRemainingSec / 60}:${"%02d".format(uiState.sleepTimerRemainingSec % 60)}",
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp)
            )
        }

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // ① Top Band: Directional Animated Marquee Title & Artist
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .requiredHeight(topH)
                    .padding(bottom = 2.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                AnimatedContent(
                    targetState = track,
                    contentKey = { it?.id ?: "none" },
                    transitionSpec = {
                        val dir = if (skipDirection >= 0) 1 else -1
                        (slideInHorizontally(tween(240)) { it / 4 * dir } +
                            fadeIn(tween(240)) +
                            scaleIn(initialScale = 0.94f, animationSpec = tween(240)))
                            .togetherWith(
                                slideOutHorizontally(tween(180)) { -it / 4 * dir } +
                                    fadeOut(tween(160))
                            )
                    },
                    label = "trackHeaderSlide"
                ) { animatedTrack ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier.width(150.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = animatedTrack?.title ?: "未在播放",
                                fontSize = 15.4.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Clip,
                                modifier = Modifier
                                    .basicMarquee()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = onOpenQueue
                                    )
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = animatedTrack?.artist ?: "选择歌单开始播放",
                            fontSize = 9.9.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 46.dp)
                        )
                    }
                }
            }

            // ② Middle Band: Horologist 3-button Expressive Group
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .requiredHeight(middleH),
                contentAlignment = Alignment.Center
            ) {
                val middleInteraction = remember { MutableInteractionSource() }
                ButtonGroup(
                    modifier = Modifier.fillMaxWidth(),
                    spacing = 0.dp,
                    contentPadding = PaddingValues(horizontal = 2.5.dp),
                    expansionWidth = 12.dp
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .offset { IntOffset(prevNudge.value.roundToInt(), 0) },
                        contentAlignment = Alignment.Center
                    ) {
                        HorologistSideControl(
                            icon = Icons.Rounded.SkipPrevious,
                            description = "上一首",
                            onClick = {
                                skipDirection = -1
                                scope.launch {
                                    prevNudge.snapTo(-10f)
                                    prevNudge.animateTo(
                                        0f,
                                        spring(dampingRatio = 0.42f, stiffness = 520f)
                                    )
                                }
                                if (uiState.settings.hapticFeedback) {
                                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                }
                                onSkipPrevious()
                            }
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(0.5f)
                            .minWidth(80.dp)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        HorologistScallopPlayButton(
                            playing = playback.isPlaying,
                            progress = progress,
                            interactionSource = middleInteraction,
                            onToggle = {
                                if (uiState.settings.hapticFeedback) {
                                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                }
                                onTogglePlayPause()
                            },
                            onLongPress = onShowSeekTip
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .offset { IntOffset(nextNudge.value.roundToInt(), 0) },
                        contentAlignment = Alignment.Center
                    ) {
                        HorologistSideControl(
                            icon = Icons.Rounded.SkipNext,
                            description = "下一首",
                            onClick = {
                                skipDirection = 1
                                scope.launch {
                                    nextNudge.snapTo(10f)
                                    nextNudge.animateTo(
                                        0f,
                                        spring(dampingRatio = 0.42f, stiffness = 520f)
                                    )
                                }
                                if (uiState.settings.hapticFeedback) {
                                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                }
                                onSkipNext()
                            }
                        )
                    }
                }
            }

            // ③ Bottom Band: 3 Stadium Pill Actions + Radial Heart Particle Burst
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val scheme = MaterialTheme.colorScheme
                val liked = track?.isLiked == true
                Row(
                    modifier = if (!isRound) Modifier else Modifier.offset(y = (-10).dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (likeBurst.value > 0f && likeBurst.value < 1f) {
                            val burstColor = scheme.primary
                            Canvas(modifier = Modifier.size(64.dp)) {
                                val p = likeBurst.value
                                val alpha = (1f - p).coerceIn(0f, 1f)
                                val radius = size.minDimension * (0.22f + 0.28f * p)
                                val dotRadius = 2.6.dp.toPx() * (1f - 0.55f * p)
                                for (i in 0 until 6) {
                                    val angle = (i * 60.0 + 15.0) * PI / 180.0
                                    val cx = size.width / 2f + (radius * cos(angle)).toFloat()
                                    val cy = size.height / 2f + (radius * sin(angle)).toFloat()
                                    drawCircle(
                                        color = burstColor.copy(alpha = alpha),
                                        radius = dotRadius,
                                        center = Offset(cx, cy)
                                    )
                                }
                            }
                        }
                        HorologistPillButton(
                            icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            description = "喜欢",
                            tint = if (liked) scheme.primary else scheme.onSurface,
                            iconScale = likeBounce.value,
                            onClick = {
                                val becomingLiked = !liked
                                scope.launch {
                                    likeBounce.snapTo(if (becomingLiked) 1.34f else 0.85f)
                                    likeBounce.animateTo(
                                        1f,
                                        spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessMedium
                                        )
                                    )
                                }
                                if (becomingLiked) {
                                    scope.launch {
                                        likeBurst.snapTo(0.01f)
                                        likeBurst.animateTo(1f, tween(420))
                                        likeBurst.snapTo(0f)
                                    }
                                }
                                if (uiState.settings.hapticFeedback) {
                                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                }
                                onToggleLike()
                            }
                        )
                    }
                    HorologistPillButton(
                        icon = if (playback.activeDevice != null) Icons.Rounded.SpeakerGroup else Icons.AutoMirrored.Rounded.QueueMusic,
                        description = "播放设备",
                        tint = scheme.onSurface,
                        onClick = onOpenDevices
                    )
                    HorologistPillButton(
                        icon = Icons.Rounded.MoreHoriz,
                        description = "更多选项",
                        tint = scheme.onSurface,
                        onClick = onOpenOptions
                    )
                }
            }
        }
    }
}

@Composable
private fun HorologistSideControl(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    FilledIconButton(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = Modifier
            .size(52.dp)
            .pressStretch(interactionSource = interactionSource),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = scheme.primaryDim,
            contentColor = scheme.onPrimary
        )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(IconButtonDefaults.LargeIconSize),
            tint = scheme.onPrimary
        )
    }
}

@Composable
private fun HorologistPillButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    iconScale: Float = 1f
) {
    val interactionSource = remember { MutableInteractionSource() }
    FilledTonalIconButton(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = Modifier
            .size(width = 52.dp, height = 40.dp)
            .pressStretch(interactionSource = interactionSource),
        shapes = IconButtonDefaults.shapes(shape = RoundedCornerShape(50)),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = tint
        )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
            tint = tint
        )
    }
}

@Composable
private fun HorologistScallopPlayButton(
    playing: Boolean,
    progress: Float,
    interactionSource: MutableInteractionSource,
    onToggle: () -> Unit,
    onLongPress: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val morphProgress by animateFloatAsState(
        targetValue = if (playing) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.50f, stiffness = 260f),
        label = "scallopMorph"
    )
    val scallopShape = remember(morphProgress) { MorphingScallopShape(morphProgress = morphProgress) }
    val playingNow = rememberUpdatedState(playing)
    val progressNow = rememberUpdatedState(progress)
    val morphNow = rememberUpdatedState(morphProgress)
    val ringRotation = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        val periodNanos = 6_000_000_000L
        var accumulatedNanos = 0L
        var speedFactor = if (playingNow.value) 1f else 0f
        var lastFrameNanos = withFrameNanos { it }
        while (true) {
            if (!playingNow.value && speedFactor <= 0.01f) {
                speedFactor = 0f
                delay(100)
                lastFrameNanos = withFrameNanos { it }
                continue
            }
            withFrameNanos { now ->
                val delta = (now - lastFrameNanos).coerceIn(0L, 100_000_000L)
                lastFrameNanos = now
                val targetSpeed = if (playingNow.value) 1f else 0f
                speedFactor += (targetSpeed - speedFactor) * 0.16f
                accumulatedNanos = (accumulatedNanos + (delta * speedFactor).toLong()) % periodNanos
                ringRotation.floatValue = accumulatedNanos.toFloat() / periodNanos
            }
        }
    }

    Box(
        modifier = Modifier.size(80.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawWithCache {
                    val stroke = 3.dp.toPx()
                    val ringOuter = 34.5.dp.toPx() * 1.05f + 4f
                    val buttonOuter = 31.dp.toPx()
                    val corner = 12.dp.toPx() * (ringOuter / buttonOuter)
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val ring = morphedScallopRingPath(
                        outerRadius = ringOuter,
                        corner = corner,
                        center = center,
                        morphProgress = morphNow.value
                    )
                    val ringCompose = ring.asComposePath()
                    val measure = PathMeasure(ring, false)
                    val total = measure.length
                    val startLen = topLengthOn(measure, total)
                    val trackColor = scheme.onSurface.copy(alpha = 0.14f)
                    val progressColor = scheme.onSecondaryContainer

                    onDrawBehind {
                        val rot = ringRotation.floatValue
                        val curProgress = progressNow.value
                        rotate(degrees = 360f * rot) {
                            drawPath(ringCompose, trackColor, style = Stroke(width = stroke))
                            if (curProgress > 0f) {
                                val start = (startLen + total * rot) % total
                                val segment = progressSegment(measure, start, total, curProgress)
                                if (!segment.isEmpty) {
                                    drawPath(
                                        segment.asComposePath(),
                                        progressColor,
                                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                                    )
                                }
                            }
                        }
                    }
                }
        )

        Box(
            modifier = Modifier
                .size(62.dp)
                .pressStretch(interactionSource = interactionSource)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onLongClickLabel = "播放进度",
                    onLongClick = onLongPress,
                    onClick = onToggle
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        val rot = ringRotation.floatValue
                        val breath = 1f + 0.028f * sin(rot * 2f * PI.toFloat() * 2f) * morphNow.value
                        scaleX = breath
                        scaleY = breath
                        rotationZ = 360f * rot
                    }
                    .clip(scallopShape)
                    .background(scheme.primary)
            )
            Crossfade(
                targetState = playing,
                animationSpec = tween(160),
                label = "playPauseIcon"
            ) { isPlaying ->
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "暂停" else "播放",
                    modifier = Modifier.size(30.dp),
                    tint = scheme.onPrimary
                )
            }
        }
    }
}
