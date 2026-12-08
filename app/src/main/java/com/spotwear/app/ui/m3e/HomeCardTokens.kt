package com.spotwear.app.ui.m3e

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.spotwear.app.ui.navigation.SpotWearRoutes

/**
 * Ported directly from NetMusicLite `HomeCardTokens.kt`:
 * Apple Music inspired multi-stop gradients + soft center glow + top-left mini poster tile
 * with crisp high-contrast ink tokens and 22% black veil on the card backdrop.
 */
@Immutable
data class HomeCardPalette(
    val colors: List<Color>,
    val glow: Color,
    val ink: Color,
    val tile: List<Color> = colors,
    val tileInk: Color = ink
)

const val CARD_BLACK_VEIL = 0.22f

/** Favourite Songs: crisp light gray backdrop + crimson star */
val favoritePalette = HomeCardPalette(
    colors = listOf(Color(0xFFF7F8FA), Color(0xFFEDEEF1), Color(0xFFE1E3E8), Color(0xFFF2F3F6)),
    glow = Color(0xFFFFFFFF),
    ink = Color(0xFF1B1B1F),
    tile = listOf(Color(0xFFFFFFFF), Color(0xFFE8E9ED), Color(0xFFD3D6DC)),
    tileInk = Color(0xFFF4233F)
)

/** Daily Mix / Discover: vivid magenta-rose gradient */
val discoveryPalette = HomeCardPalette(
    colors = listOf(Color(0xFFE8004C), Color(0xFFFF3D6E), Color(0xFFFF8FAE), Color(0xFFFFC9D8)),
    glow = Color(0xFFFFA8C0),
    ink = Color(0xFFFFFFFF),
    tile = listOf(Color(0xFFD80048), Color(0xFFFF4D7D), Color(0xFFFFB3C9)),
    tileInk = Color(0xFFFFFFFF)
)

/** Spotify Connect / Radio: deep teal -> emerald cyan gradient */
val roamPalette = HomeCardPalette(
    colors = listOf(Color(0xFF0A5C7A), Color(0xFF0E8FA8), Color(0xFF17C9C9), Color(0xFF3CE09A)),
    glow = Color(0xFF7FE8C8),
    ink = Color(0xFFFFFFFF),
    tile = listOf(Color(0xFF0A5C7A), Color(0xFF12B6B6), Color(0xFF3BE38B)),
    tileInk = Color(0xFFFFFFFF)
)

/** Playback Queue: cobalt -> sky blue gradient */
val queuePalette = HomeCardPalette(
    colors = listOf(Color(0xFF20306E), Color(0xFF3B5FC8), Color(0xFF6BA3EC), Color(0xFFA8D2F5)),
    glow = Color(0xFFB8D9FF),
    ink = Color(0xFFFFFFFF),
    tile = listOf(Color(0xFF20306E), Color(0xFF4C7BE0), Color(0xFF8FC8F5)),
    tileInk = Color(0xFFFFFFFF)
)

/** Playlists: royal violet -> orchid gradient */
val playlistPalette = HomeCardPalette(
    colors = listOf(Color(0xFF4B2A78), Color(0xFF7E4FC4), Color(0xFFB583E8), Color(0xFFE0B8F5)),
    glow = Color(0xFFE8C8FF),
    ink = Color(0xFFFFFFFF),
    tile = listOf(Color(0xFF4B2A78), Color(0xFF9B6BE0), Color(0xFFD8B0F5)),
    tileInk = Color(0xFFFFFFFF)
)

/** Recently Played: seafoam teal -> mist */
val historyPalette = HomeCardPalette(
    colors = listOf(Color(0xFF3E6E80), Color(0xFF6FA8B8), Color(0xFF9FD0D0), Color(0xFFC6E5E0)),
    glow = Color(0xFFD8F0E8),
    ink = Color(0xFF0F2E38),
    tile = listOf(Color(0xFF3E6E80), Color(0xFF7FBEBE), Color(0xFFBDE0D8)),
    tileInk = Color(0xFFFFFFFF)
)

/** Top Hits / Energy: warm amber -> mint */
val energyPalette = HomeCardPalette(
    colors = listOf(Color(0xFFF5C518), Color(0xFFEDD98A), Color(0xFFB7E3C0), Color(0xFF7FD6C2)),
    glow = Color(0xFFFFF0B8),
    ink = Color(0xFF3A2A12),
    tile = listOf(Color(0xFFF5C518), Color(0xFFC7E7BE), Color(0xFF8FDCD0)),
    tileInk = Color(0xFF3A2A12)
)

/** Settings / Fallback */
val settingsPalette = HomeCardPalette(
    colors = listOf(Color(0xFFEDEEF1), Color(0xFFDDE0E5), Color(0xFFCBD0D8), Color(0xFFE4E7EC)),
    glow = Color(0xFFFFFFFF),
    ink = Color(0xFF1E2126),
    tile = listOf(Color(0xFF9AA0AB), Color(0xFFBFC5CF), Color(0xFFDDE1E7)),
    tileInk = Color(0xFFFFFFFF)
)

fun homeCardPalette(route: String): HomeCardPalette = when (route) {
    SpotWearRoutes.LIKED_SONGS -> favoritePalette
    SpotWearRoutes.QUEUE -> queuePalette
    SpotWearRoutes.PLAYLISTS -> playlistPalette
    SpotWearRoutes.PLAYLIST_DETAIL -> discoveryPalette
    SpotWearRoutes.DEVICES -> roamPalette
    SpotWearRoutes.PLAYBACK_OPTIONS -> energyPalette
    SpotWearRoutes.SEARCH -> historyPalette
    else -> settingsPalette
}
