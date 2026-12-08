@file:Suppress("RestrictedApi")

package com.spotwear.app.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.MotionScheme
import androidx.wear.compose.material3.Shapes
import androidx.wear.compose.material3.Typography
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.TonalPalette

val SpotifyGreen = Color(0xFF1ED760)
val SpotifyGreenDark = Color(0xFF0A3D22)

private const val CHROMA_GAIN = 1.07 * 0.80
private const val SURFACE_OPACITY = 0.93f

/** Surface-only transparency matching NetMusicLite M3eTheme. */
fun Color.m3eSurface(): Color = copy(alpha = alpha * SURFACE_OPACITY)

/** Extra song-card transparency when cover-blur backdrop is active. */
fun Color.m3eSongSurface(
    isCoverBlur: Boolean,
    additionalTransparency: Float = 0.20f
): Color {
    return if (isCoverBlur) {
        copy(alpha = (alpha - additionalTransparency).coerceIn(0f, 1f))
    } else {
        this
    }
}

/** Official Material Color Utilities HCT tonal palette generator matching NetMusicLite. */
fun monetColor(seed: Color, tone: Int, chroma: Double? = null): Color {
    val hct = Hct.fromInt(seed.toArgb())
    return Color(TonalPalette.fromHueAndChroma(hct.hue, (chroma ?: hct.chroma) * CHROMA_GAIN).tone(tone))
}

data class SpotWearDynamicPalette(
    val seedColor: Color = SpotifyGreen,
    val deepAmbient: Color = SpotifyGreenDark
)

val LocalSpotWearPalette = staticCompositionLocalOf { SpotWearDynamicPalette() }

@Composable
fun SpotWearTheme(
    seedColor: Color = SpotifyGreen,
    ambientColor: Color = SpotifyGreenDark,
    dynamicColorEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val targetSeed = if (dynamicColorEnabled) seedColor else SpotifyGreen
    val animatedSeed by animateColorAsState(
        targetValue = targetSeed,
        animationSpec = tween(durationMillis = 360),
        label = "monetSeed"
    )
    val animatedAmbient by animateColorAsState(
        targetValue = if (dynamicColorEnabled) ambientColor else SpotifyGreenDark,
        animationSpec = tween(durationMillis = 360),
        label = "ambientSeed"
    )

    val colors = remember(animatedSeed) {
        val hct = Hct.fromInt(animatedSeed.toArgb())
        fun primary(tone: Int) = monetColor(animatedSeed, tone, hct.chroma.coerceIn(24.0, 48.0))
        fun secondary(tone: Int) = monetColor(animatedSeed, tone, 16.0)
        fun tertiary(tone: Int) = Color(
            TonalPalette.fromHueAndChroma((hct.hue + 60.0) % 360.0, 24.0 * CHROMA_GAIN).tone(tone)
        )
        ColorScheme(
            primary = primary(80).m3eSurface(),
            primaryDim = primary(70).m3eSurface(),
            primaryContainer = primary(30).m3eSurface(),
            onPrimary = primary(20),
            onPrimaryContainer = primary(90),
            secondary = secondary(80).m3eSurface(),
            secondaryDim = secondary(70).m3eSurface(),
            secondaryContainer = secondary(30).m3eSurface(),
            onSecondary = secondary(20),
            onSecondaryContainer = secondary(90),
            tertiary = tertiary(80).m3eSurface(),
            tertiaryDim = tertiary(70).m3eSurface(),
            tertiaryContainer = tertiary(30).m3eSurface(),
            onTertiary = tertiary(20),
            onTertiaryContainer = tertiary(90),
            background = Color.Black,
            onBackground = Color(0xFFF5F5F5),
            surfaceContainerLow = Color(0xFF141414).m3eSurface(),
            surfaceContainer = Color(0xFF1C1C1C).m3eSurface(),
            surfaceContainerHigh = Color(0xFF292929).m3eSurface(),
            onSurface = Color(0xFFF5F5F5),
            onSurfaceVariant = Color(0xFFCAC4D0),
            outline = Color(0xFF938F99),
            outlineVariant = Color(0xFF49454F),
            error = Color(0xFFFF6B6B),
            onError = Color(0xFF2B0004),
            errorContainer = Color(0xFF4D1414),
            onErrorContainer = Color(0xFFFFDAD6)
        )
    }

    CompositionLocalProvider(
        LocalSpotWearPalette provides SpotWearDynamicPalette(
            seedColor = animatedSeed,
            deepAmbient = animatedAmbient
        )
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = Typography(),
            shapes = Shapes(small = RoundedCornerShape(9.dp)),
            motionScheme = MotionScheme.expressive(),
            content = content
        )
    }
}
