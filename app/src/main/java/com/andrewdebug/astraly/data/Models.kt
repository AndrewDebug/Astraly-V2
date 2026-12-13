package com.andrewdebug.astraly.data

import kotlinx.serialization.Serializable

@Serializable
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val cover: String? = null,
    val durationMs: Long = 0,
)

@Serializable
data class Library(
    val favorites: List<Track> = emptyList(),
    val downloads: List<Track> = emptyList(),
    val playlists: Map<String, List<Track>> = emptyMap(),
    val history: List<Track> = emptyList(),
    val searches: List<String> = emptyList(),
)

data class Settings(
    val bitrate: Int = 128,
    val autoplay: Boolean = true,
    val sleepUntil: Long = 0L,
)

enum class Category(val label: String) {
    SONGS("Músicas"), ALBUMS("Álbuns"), ARTISTS("Artistas")
}

data class CollectionItem(val title: String, val subtitle: String, val cover: String?, val url: String)

data class Results(
    val tracks: List<Track> = emptyList(),
    val collections: List<CollectionItem> = emptyList(),
)
