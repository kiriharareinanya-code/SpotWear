package com.spotwear.app.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.wear.compose.material3.MaterialTheme
import com.spotwear.app.model.BackgroundStyle
import com.spotwear.app.ui.theme.LocalSpotWearPalette
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Ported from NetMusicLite `NcmBackground` + enhanced with low-power draw-phase dual aurora drift:
 * - AMBIENT_COLOR: darkened Monet seed + breathing dual-tone aurora orbs when playing
 * - COVER_BLUR: Gaussian-blurred & exposure-normalized cover artwork + subtle aurora shimmer
 * - PURE_BLACK: pure OLED black
 */
@Composable
fun SpotWearBackground(
    style: BackgroundStyle,
    blurredBackdrop: ImageBitmap?,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier
) {
    val palette = LocalSpotWearPalette.current
    val scheme = MaterialTheme.colorScheme
    val ambientTarget = if (style == BackgroundStyle.PURE_BLACK) {
        Color.Black
    } else {
        lerp(palette.seedColor, Color(0xFF0A0A0C), 0.75f)
    }
    val ambientColor by animateColorAsState(
        targetValue = ambientTarget,
        animationSpec = tween(durationMillis = 220),
        label = "ambientBg"
    )
    val auroraAlpha by animateFloatAsState(
        targetValue = if (isPlaying && style != BackgroundStyle.PURE_BLACK) 1f else 0.35f,
        animationSpec = tween(durationMillis = 550),
        label = "auroraIntensity"
    )

    val playingNow = rememberUpdatedState(isPlaying && style != BackgroundStyle.PURE_BLACK)
    val auroraPhase = remember { mutableFloatStateOf(0.18f) }

    LaunchedEffect(style) {
        if (style == BackgroundStyle.PURE_BLACK) return@LaunchedEffect
        val periodNanos = 14_000_000_000L
        var accumulatedNanos = (auroraPhase.floatValue * periodNanos).toLong()
        var lastFrameNanos = withFrameNanos { it }
        while (true) {
            if (!playingNow.value) {
                delay(140)
                lastFrameNanos = withFrameNanos { it }
                continue
            }
            withFrameNanos { now ->
                val delta = (now - lastFrameNanos).coerceIn(0L, 100_000_000L)
                lastFrameNanos = now
                accumulatedNanos = (accumulatedNanos + delta) % periodNanos
                auroraPhase.floatValue = accumulatedNanos.toFloat() / periodNanos
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ambientColor)
    ) {
        if (style == BackgroundStyle.COVER_BLUR && blurredBackdrop != null) {
            Crossfade(
                targetState = blurredBackdrop,
                animationSpec = tween(durationMillis = 420),
                label = "coverBlurCrossfade"
            ) { bmp ->
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        bitmap = bmp,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.24f))
                    )
                }
            }
        }

        if (style != BackgroundStyle.PURE_BLACK) {
            val primaryOrb = scheme.primary
            val tertiaryOrb = scheme.tertiary
            Canvas(modifier = Modifier.fillMaxSize()) {
                val t = auroraPhase.floatValue * 2f * PI.toFloat()
                val orb1Center = Offset(
                    x = size.width * (0.36f + 0.16f * cos(t)),
                    y = size.height * (0.28f + 0.12f * sin(t * 2f))
                )
                val orb2Center = Offset(
                    x = size.width * (0.64f + 0.15f * sin(t + 1.2f)),
                    y = size.height * (0.58f + 0.12f * cos(t))
                )
                val baseAlpha = if (style == BackgroundStyle.AMBIENT_COLOR) 0.26f else 0.14f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryOrb.copy(alpha = baseAlpha * auroraAlpha),
                            Color.Transparent
                        ),
                        center = orb1Center,
                        radius = size.minDimension * 0.58f
                    ),
                    center = orb1Center,
                    radius = size.minDimension * 0.58f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            tertiaryOrb.copy(alpha = (baseAlpha * 0.72f) * auroraAlpha),
                            Color.Transparent
                        ),
                        center = orb2Center,
                        radius = size.minDimension * 0.52f
                    ),
                    center = orb2Center,
                    radius = size.minDimension * 0.52f
                )
            }
        }
    }
}
