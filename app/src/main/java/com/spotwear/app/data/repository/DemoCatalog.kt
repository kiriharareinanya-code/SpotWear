package com.spotwear.app.data.repository

import com.spotwear.app.model.Album
import com.spotwear.app.model.ConnectDevice
import com.spotwear.app.model.DeviceType
import com.spotwear.app.model.Playlist
import com.spotwear.app.model.Track
import com.spotwear.app.model.UserProfile

object DemoCatalog {

    val userProfile = UserProfile(
        id = "demo_alex",
        displayName = "Alex Rivera",
        product = "premium",
        isPremium = true
    )

    val devices: List<ConnectDevice> = listOf(
        ConnectDevice(
            id = "dev_watch",
            name = "Pixel Watch 3",
            type = DeviceType.WATCH,
            isActive = true,
            volumePercent = 74
        ),
        ConnectDevice(
            id = "dev_phone",
            name = "Pixel 9 Pro",
            type = DeviceType.SMARTPHONE,
            isActive = false,
            volumePercent = 65
        ),
        ConnectDevice(
            id = "dev_mac",
            name = "MacBook Pro 14\"",
            type = DeviceType.COMPUTER,
            isActive = false,
            volumePercent = 58
        ),
        ConnectDevice(
            id = "dev_sonos",
            name = "Sonos Era 300",
            type = DeviceType.SPEAKER,
            isActive = false,
            volumePercent = 48
        )
    )

    val tracks: List<Track> = listOf(
        Track(
            id = "trk_01",
            uri = "spotify:track:trk_01",
            title = "Midnight Telemetry",
            artist = "Neon Horizon",
            album = "Afterglow Protocol",
            durationMs = 214_000L,
            palettePrimary = 0xFF1ED760,
            paletteSecondary = 0xFF0C3B24,
            isLiked = true,
            bpm = 118
        ),
        Track(
            id = "trk_02",
            uri = "spotify:track:trk_02",
            title = "Velvet Orbit",
            artist = "Clara Vance & Koto",
            album = "Solar Drift",
            durationMs = 196_000L,
            palettePrimary = 0xFF4CC9F0,
            paletteSecondary = 0xFF15294A,
            isLiked = true,
            bpm = 104
        ),
        Track(
            id = "trk_03",
            uri = "spotify:track:trk_03",
            title = "Pulse Runner 170",
            artist = "Kinetix",
            album = "Cadence Lab",
            durationMs = 182_000L,
            palettePrimary = 0xFFFF6B35,
            paletteSecondary = 0xFF4A180D,
            isLiked = false,
            bpm = 170
        ),
        Track(
            id = "trk_04",
            uri = "spotify:track:trk_04",
            title = "Rain on Shibuya Glass",
            artist = "Sora Takahashi",
            album = "Late Train Lo-Fi",
            durationMs = 165_000L,
            palettePrimary = 0xFFB583FF,
            paletteSecondary = 0xFF281746,
            isLiked = true,
            bpm = 82
        ),
        Track(
            id = "trk_05",
            uri = "spotify:track:trk_05",
            title = "Emerald Static",
            artist = "Mireia",
            album = "Afterglow Protocol",
            durationMs = 228_000L,
            palettePrimary = 0xFF2EE59D,
            paletteSecondary = 0xFF0A382C,
            isLiked = false,
            bpm = 122
        ),
        Track(
            id = "trk_06",
            uri = "spotify:track:trk_06",
            title = "Monochrome Espresso",
            artist = "Juno Quartet",
            album = "Quiet Studio",
            durationMs = 205_000L,
            palettePrimary = 0xFFF4A261,
            paletteSecondary = 0xFF3E2212,
            isLiked = true,
            bpm = 90
        ),
        Track(
            id = "trk_07",
            uri = "spotify:track:trk_07",
            title = "Hyperdrive Warmup",
            artist = "Darius Volt",
            album = "Cadence Lab",
            durationMs = 174_000L,
            palettePrimary = 0xFFFF4D6D,
            paletteSecondary = 0xFF4B0E21,
            isLiked = false,
            bpm = 166
        ),
        Track(
            id = "trk_08",
            uri = "spotify:track:trk_08",
            title = "Deep Focus Kernel",
            artist = "Analog Mind",
            album = "Binary Reverie",
            durationMs = 249_000L,
            palettePrimary = 0xFF56CFE1,
            paletteSecondary = 0xFF10313D,
            isLiked = true,
            bpm = 96
        ),
        Track(
            id = "trk_09",
            uri = "spotify:track:trk_09",
            title = "Paper Lantern Echo",
            artist = "Sora Takahashi",
            album = "Late Train Lo-Fi",
            durationMs = 158_000L,
            palettePrimary = 0xFFC77DFF,
            paletteSecondary = 0xFF31134A,
            isLiked = false,
            bpm = 78
        ),
        Track(
            id = "trk_10",
            uri = "spotify:track:trk_10",
            title = "Starlight Freeway",
            artist = "Neon Horizon",
            album = "Chrome Horizon",
            durationMs = 232_000L,
            palettePrimary = 0xFF00F5D4,
            paletteSecondary = 0xFF0B3B3A,
            isLiked = true,
            bpm = 124
        ),
        Track(
            id = "trk_11",
            uri = "spotify:track:trk_11",
            title = "Sprint Interval",
            artist = "Kinetix",
            album = "Aero Pace",
            durationMs = 169_000L,
            palettePrimary = 0xFFFF9F1C,
            paletteSecondary = 0xFF472804,
            isLiked = false,
            bpm = 174
        ),
        Track(
            id = "trk_12",
            uri = "spotify:track:trk_12",
            title = "Nordic Dawn",
            artist = "Elina Lind",
            album = "Glass Fjords",
            durationMs = 261_000L,
            palettePrimary = 0xFF80ED99,
            paletteSecondary = 0xFF123624,
            isLiked = true,
            bpm = 88
        )
    )

    val playlists: List<Playlist> = listOf(
        Playlist(
            id = "pl_synthwave",
            uri = "spotify:playlist:pl_synthwave",
            name = "Midnight Synthwave",
            description = "霓虹夜跑与合成器浪潮精选",
            ownerName = "SpotWear Curated",
            trackCount = 5,
            palettePrimary = 0xFF1ED760,
            paletteSecondary = 0xFF0B3520,
            tracks = listOf(tracks[0], tracks[1], tracks[4], tracks[9], tracks[11]),
            isDownloaded = true,
            categoryTag = "Synthwave"
        ),
        Playlist(
            id = "pl_focus",
            uri = "spotify:playlist:pl_focus",
            name = "Deep Focus Coding",
            description = "沉浸编码与极简环境电子",
            ownerName = "Alex Rivera",
            trackCount = 4,
            palettePrimary = 0xFF4CC9F0,
            paletteSecondary = 0xFF102A43,
            tracks = listOf(tracks[7], tracks[5], tracks[11], tracks[1]),
            isDownloaded = true,
            categoryTag = "Focus"
        ),
        Playlist(
            id = "pl_run",
            uri = "spotify:playlist:pl_run",
            name = "Morning Run 170 BPM",
            description = "高步频有氧节奏驱动",
            ownerName = "SpotWear Running",
            trackCount = 4,
            palettePrimary = 0xFFFF6B35,
            paletteSecondary = 0xFF4B180A,
            tracks = listOf(tracks[2], tracks[6], tracks[10], tracks[0]),
            isDownloaded = false,
            categoryTag = "Workout"
        ),
        Playlist(
            id = "pl_lofi",
            uri = "spotify:playlist:pl_lofi",
            name = "Chill Lo-Fi Beats",
            description = "深夜松弛感节拍与温暖采样",
            ownerName = "SpotWear Chill",
            trackCount = 4,
            palettePrimary = 0xFFB583FF,
            paletteSecondary = 0xFF2B184B,
            tracks = listOf(tracks[3], tracks[8], tracks[5], tracks[7]),
            isDownloaded = false,
            categoryTag = "Chill"
        ),
        Playlist(
            id = "pl_hits",
            uri = "spotify:playlist:pl_hits",
            name = "Top Hits 2026",
            description = "全球实时热播电子与流行",
            ownerName = "Spotify",
            trackCount = 5,
            palettePrimary = 0xFFFF4D6D,
            paletteSecondary = 0xFF4A0E1F,
            tracks = listOf(tracks[9], tracks[0], tracks[2], tracks[4], tracks[1]),
            isDownloaded = false,
            categoryTag = "Hits"
        )
    )

    val albums: List<Album> = listOf(
        Album(
            id = "alb_afterglow",
            uri = "spotify:album:alb_afterglow",
            title = "Afterglow Protocol",
            artist = "Neon Horizon",
            year = 2026,
            trackCount = 10,
            palettePrimary = 0xFF1ED760,
            paletteSecondary = 0xFF0A3822
        ),
        Album(
            id = "alb_shibuya",
            uri = "spotify:album:alb_shibuya",
            title = "Late Train Lo-Fi",
            artist = "Sora Takahashi",
            year = 2025,
            trackCount = 12,
            palettePrimary = 0xFFB583FF,
            paletteSecondary = 0xFF281746
        ),
        Album(
            id = "alb_cadence",
            uri = "spotify:album:alb_cadence",
            title = "Cadence Lab",
            artist = "Kinetix",
            year = 2026,
            trackCount = 8,
            palettePrimary = 0xFFFF6B35,
            paletteSecondary = 0xFF4A180D
        ),
        Album(
            id = "alb_fjords",
            uri = "spotify:album:alb_fjords",
            title = "Glass Fjords",
            artist = "Elina Lind",
            year = 2024,
            trackCount = 9,
            palettePrimary = 0xFF80ED99,
            paletteSecondary = 0xFF123624
        )
    )

    val quickMoodTags: List<String> = listOf(
        "Synthwave",
        "Focus",
        "Workout",
        "Chill",
        "Hits"
    )
}
