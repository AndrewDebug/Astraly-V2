package com.andrewdebug.astraly.data

import kotlinx.serialization.Serializable

@Serializable
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val cover: String? = null,
    val durationMs: Long = 0,
    val artistId: String? = null,
    val albumId: String? = null,
    val album: String? = null,
)

@Serializable
data class PlaylistInfo(
    val description: String = "",
    val image: String? = null,
    val pinned: Boolean = false,
    val added: Map<String, Long> = emptyMap(),
    val disc: DiscPrint? = null,
)

@Serializable
data class Library(
    val favorites: List<Track> = emptyList(),
    val downloads: List<Track> = emptyList(),
    val playlists: Map<String, List<Track>> = emptyMap(),
    val history: List<Track> = emptyList(),
    val playCounts: Map<String, Int> = emptyMap(),
    val searches: List<String> = emptyList(),
    val playlistInfo: Map<String, PlaylistInfo> = emptyMap(),
)

enum class AudioQuality(val kbps: Int, val label: String) {
    MAXIMUM(160, "Máxima (até 160 kbps Opus)"),
    HIGH(128, "Alta (128 kbps AAC)"),
    ECONOMY(64, "Economia (até 64 kbps)");

    companion object {
        fun fromPreference(value: Int?) = when (value) {
            48, 64, 70 -> ECONOMY
            128 -> HIGH
            else -> MAXIMUM
        }
    }
}

data class Settings(
    val quality: AudioQuality = AudioQuality.MAXIMUM,
    val autoplay: Boolean = true,
    val sleepUntil: Long = 0L,
)

enum class Category(val label: String) {
    ALL("Todos"), SONGS("Músicas"), LIVE("Ao vivo"), ALBUMS("Álbuns"), ARTISTS("Artistas"),
    ACOUSTIC("Acústicas"), REMASTER("Remasterizadas")
}

@Serializable
data class CollectionItem(
    val title: String, val subtitle: String, val cover: String?, val url: String,
    val artistId: String? = null,
)

data class Results(
    val tracks: List<Track> = emptyList(),
    val collections: List<CollectionItem> = emptyList(),
)
