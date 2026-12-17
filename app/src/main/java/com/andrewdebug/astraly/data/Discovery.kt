package com.andrewdebug.astraly.data

import android.util.LruCache
import kotlin.math.ln
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class Mix(val name: String, val description: String, val tracks: List<Track>)
internal data class RadioSeed(val artist: String, val artistId: String?, val song: Track? = null) {
    constructor(song: Track) : this(song.artist, song.artistId, song)
    val name get() = song?.title ?: artist
}

private val Track.artistKey get() = artistId ?: artist.trim().lowercase()
private val Track.releaseKey get() = albumId ?: album?.let { "$artistKey/$it" }

// Rank locally. Each round contributes at most one recording per artist.
internal fun Iterable<Track>.balanced(limit: Int, perArtist: Int = limit): List<Track> {
    val groups = distinctBy { it.id }.groupBy { it.artistKey }.values
    return buildList {
        for (round in 0 until perArtist) {
            val before = size
            for (songs in groups) {
                songs.getOrNull(round)?.let { add(it) }
                if (size >= limit) return@buildList
            }
            if (before == size) break
        }
    }
}

internal class Taste(val library: Library) {
    private val recent = library.history.mapIndexed { index, track -> track.id to index }.toMap()
    private val favorites = library.favorites.mapTo(hashSetOf()) { it.id }
    private val playlists = library.playlists.values.flatten().groupingBy { it.id }.eachCount()
    val familiar = (library.history + library.favorites + library.playlists.values.flatten()).distinctBy { it.id }
    private val affinity = familiar.associate { track ->
        val plays = library.playCounts[track.id] ?: 0
        track.id to (ln(1.0 + plays) * 2 + (recent[track.id]?.let { 3.0 / (1 + it * .12) } ?: 0.0) +
            (if (track.id in favorites) 3.0 else 0.0) + (playlists[track.id] ?: 0).coerceAtMost(3))
    }
    private val artistWeights = familiar.groupBy { it.artistKey }.mapValues { (_, songs) ->
        songs.map { affinity.getValue(it.id) }.sortedDescending().take(6).sum()
    }
    private val albums = library.history.filter { it.releaseKey != null }.groupBy { it.releaseKey }
        .mapValues { (_, songs) -> songs.sumOf { affinity.getValue(it.id) } }
    val seeds = familiar.filter { !it.isTidal && it.artist.isNotBlank() }.sortedByDescending { affinity[it.id] }
        .distinctBy { it.artistKey }.sortedByDescending { artistWeights[it.artistKey] }.take(6)
    val known = affinity.keys
    val recentIds = library.history.take(12).mapTo(hashSetOf()) { it.id }
    val signature = seeds.take(4).map { it.artistKey }.sorted().joinToString("|")
    fun rank(tracks: List<Track>): List<Track> = tracks.sortedByDescending {
        ln(1 + (artistWeights[it.artistKey] ?: 0.0)) + ln(1 + (albums[it.releaseKey] ?: 0.0)) +
            (affinity[it.id] ?: 0.0) * .35 - if (it.id in recentIds) 5.0 else 0.0
    }

    fun smartLists(): List<Mix> {
        val dates = library.playlistInfo.values.flatMap { it.added.entries }
            .groupBy({ it.key }, { it.value }).mapValues { it.value.max() }
        val additions = library.playlists.values.flatten().distinctBy { it.id }
            .filter { it.id in dates }.sortedByDescending { dates[it.id] }.take(100)
        val artists = seeds.take(4).map { it.artistKey }
        return listOf(
            Mix("Mais ouvidas", "Por reproduções no histórico recente",
                library.history.sortedByDescending { library.playCounts[it.id] ?: 1 }),
            Mix("Adicionadas recentemente", "Últimas inclusões com data registrada em playlists", additions),
            Mix("Tocadas recentemente", "Seu histórico mais recente", library.history),
            Mix("Favoritas", "Faixas que você marcou", library.favorites),
            Mix("Músicas esquecidas", "Fora das suas 20 últimas faixas", library.history.drop(20).asReversed()),
            Mix("Músicas baixadas", "Disponíveis neste dispositivo", library.downloads),
            Mix("Artistas favoritos", "Seus artistas de maior afinidade",
                rank(familiar).filter { it.artistKey in artists }.balanced(100))
        )
    }

    fun mixes(personal: List<Track>, weekly: List<Track>, day: Long): List<Mix> = buildList {
        if (seeds.isEmpty()) return@buildList
        fun mix(name: String, description: String, pool: List<Track>) {
            val songs = pool.distinctBy { it.id }.take(24)
            if (songs.isNotEmpty()) add(Mix(name, description, songs))
        }
        val random = Random(day)
        mix("Mix Diário", "Favoritas e novas escolhas para hoje",
            (personal + rank(familiar).take(20) + weekly.take(6)).distinctBy { it.id }.shuffled(random).balanced(24, 6))
        val artists = seeds.take(4).map { it.artistKey }
        mix("Artistas favoritos", seeds.take(3).joinToString(" • ") { it.artist },
            (personal + rank(familiar)).filter { it.artistKey in artists }.balanced(24, 8))
        mix("Descobertas", "Novas no seu histórico", weekly.filterNot { it.id in known })
        mix("Recentes", "Suas últimas reproduções", library.history.take(20))
        mix("Esquecidas", "Fora das suas 20 últimas faixas", library.history.drop(20).asReversed().balanced(20, 5))
    }
}

internal suspend fun <T> catalogOrNull(load: suspend () -> T): T? = try {
    load()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

// Share the normal catalog cache with artist pages. No profile or weights leave the device.
internal class Discovery(private val catalog: MusicCatalog, private val metadata: CatalogRepository) {
    private val locks = Array(12) { Mutex() }
    private val lists = LruCache<String, List<Track>>(24)
    private fun lock(key: String) = locks[(key.hashCode() and Int.MAX_VALUE) % locks.size]

    suspend fun artist(seed: RadioSeed): CatalogDetail? {
        val id = seed.artistId ?: seed.song?.let { "video:${it.id}" } ?: return null
        return lock(id).withLock { catalogOrNull { metadata.load(id, false, seed.artist, null) } }
    }

    private suspend fun cached(key: String, load: suspend () -> List<Track>) = lock(key).withLock {
        lists.get(key) ?: catalogOrNull { load().distinctBy { it.id }.take(30).also { lists.put(key, it) } }.orEmpty()
    }

    suspend fun songs(seed: RadioSeed): List<Track> {
        val songs = artist(seed)?.sections.orEmpty().flatMap { it.tracks }.distinctBy { it.id }
        if (songs.isNotEmpty() || seed.artist.isBlank()) return songs
        return cached("artist:${seed.artistId ?: seed.artist}") {
            catalog.search(seed.artist).tracks.filter {
                if (seed.artistId != null && it.artistId != null) seed.artistId == it.artistId
                else it.artist.equals(seed.artist, ignoreCase = true)
            }
        }
    }

    suspend fun related(seed: RadioSeed, round: Int = 0): List<Track> {
        if (seed.song?.isTidal == true || seed.artistId?.startsWith("tidal:") == true) return emptyList()
        val direct = seed.song?.let { song ->
            cached("song:${song.id}") { metadata.recommendations(song.id) }
        }.orEmpty()
        val page = artist(seed)
        val neighbors = page?.sections.orEmpty().filter { it.kind == SectionKind.RELATED }.flatMap { it.cards }
        val nearby = if (neighbors.isEmpty()) emptyList() else {
            val neighbor = neighbors[round % neighbors.size]
            songs(RadioSeed(neighbor.name, neighbor.id)).take(8)
        }
        return (direct + songs(seed) + nearby).filterNot { it.id == seed.song?.id }.distinctBy { it.id }
    }

    suspend fun next(seed: RadioSeed, library: Library, excluded: Set<String>, round: Int): List<Track> =
        withContext(Dispatchers.Default) {
            val taste = Taste(library)
            val candidates = related(seed, round).filterNot { it.id in excluded || it.id in taste.recentIds }
            taste.rank(candidates).balanced(8, 4)
        }
}
