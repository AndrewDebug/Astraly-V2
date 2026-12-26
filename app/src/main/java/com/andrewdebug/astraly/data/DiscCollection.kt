package com.andrewdebug.astraly.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import java.io.IOException

@Serializable
data class DiscPrint(
    val id: String, val inscription: String = "", val finish: Int = 0,
    val image: String? = null, val created: Long = 0
)

@Serializable
internal data class DiscArt(
    val box: Int = 0, val wear: Int = 0, val glare: Int = 1,
    val light: Int = 1, val room: Int = 0, val director: Int = 0,
    val rack: Int = 0, val group: Int = 0, val transport: Int = 0,
    val sounds: Boolean = false, val exhibit: Int = 0, val tempo: Int = 0,
    val rendering: Int = 0, val stage: Int = 0, val framing: Int = 0, val rotation: Int = 1
) {
    val rpm get() = when (rotation) { 0 -> 30; 2 -> 90; else -> 60 }
    fun safe() = copy(rotation = rotation.coerceIn(0,2), box = box.coerceIn(0, 4), rendering = rendering.coerceIn(0, 1),
        stage = stage.coerceIn(0, 2), framing = framing.coerceIn(0, 2), wear = wear.coerceIn(0, 2), glare = glare.coerceIn(0, 2),
        light = light.coerceIn(0, 2), room = room.coerceIn(0, 6), director = director.coerceIn(0, 3),
        rack = rack.coerceIn(0, 2), group = group.coerceIn(0, 5), transport = transport.coerceIn(0, 2),
        exhibit = exhibit.coerceIn(0, 2), tempo = tempo.coerceIn(0, 2))
}

// Entries store the same catalogue IDs as playback. Never persist playback URLs or media bytes.
@Serializable
internal data class DiscRecord(
    val key: String, val title: String, val artist: String, val cover: String?,
    val songs: List<Track>, val year: String = "", val ordered: Boolean = false,
    val added: Long = 0, val print: DiscPrint? = null, val note: String = ""
) {
    val fromSession get() = songs.firstOrNull()?.id?.startsWith("connect:") == true
    val coverTrack get() = songs.firstOrNull()?.id?.takeIf { print == null }
    val subtitle get() = if (print != null) "CD virtual" else if (ordered) "Álbum" else "Seleção parcial"
    val route get() = key.removePrefix("album:").takeIf { key.startsWith("album:") && (it.startsWith("MPRE") || it.startsWith("VL")) }
}

internal fun Track.discKey() = albumId?.takeIf { it.isNotBlank() }?.let { "album:$it" }
    ?: album?.takeIf { it.isNotBlank() }?.let { "title:${artist.lowercase()}/${it.lowercase()}" } ?: "song:$id"

internal fun discFrom(song: Track, songs: List<Track> = listOf(song)) =
    DiscRecord(song.discKey(), song.album ?: song.title, song.artist, song.cover, songs)

internal fun DiscRecord.reference(): Track? {
    if (print != null || key.startsWith("playlist:")) return null
    val first = songs.firstOrNull() ?: return null
    // A lone search result may repeat its song title in the album field.
    // Without a release ID, let the recording establish its album in this case.
    val album = when {
        ordered && title.isNotBlank() -> title
        songs.size==1 && first.albumId.isNullOrBlank() && first.album?.trim().equals(first.title.trim(),true) -> null
        else -> first.album?.takeIf { it.isNotBlank() }
    }
    return first.copy(album=album)
}

@Serializable
internal data class DiscEdition(val pressing: Pressing, val archive: SleeveArchive,
    val artist: String = "", val album: String = "", val conventional: Boolean = false)

@Serializable
internal data class DiscVault(
    val photographs: Map<String, List<PrintScan>> = emptyMap(),
    val jackets: Map<String, Jacket> = emptyMap(),
    val personal: Set<String> = emptySet(),
    val automatic: Set<String> = emptySet(),
    val manualOnly: Set<String> = emptySet(),
    val records: Map<String, DiscRecord> = emptyMap(),
    val stars: Set<String> = emptySet(),
    val wishes: Set<String> = emptySet(),
    val selections: Map<String, DiscEdition> = emptyMap(),
    val wanted: Map<String, Pressing> = emptyMap(),
    val pressings: Map<String, List<Pressing>> = emptyMap(),
    val groups: Map<String, List<String>> = emptyMap(),
    val slots: List<String> = emptyList(),
    val sets: Map<String, List<String>> = emptyMap(),
    val additions: Map<String,List<PrintScan>> = emptyMap(),
    val compared: Map<String,Long> = emptyMap(),
    @kotlinx.serialization.Transient val restored: Boolean = true
) {
    fun usableSelection(key: String): DiscEdition? {
        val item = selections[key] ?: return null
        return item.takeIf { key !in automatic || it.cdFor(it.album) }
    }
    fun edition(key: String): DiscEdition? {
        val item = usableSelection(key)?.takeUnless { key in personal } ?: return null
        val extras = additions["$key|${item.pressing.id}"].orEmpty()
        if (extras.isEmpty()) return item
        return item.copy(archive=item.archive.copy(scans=extras+item.archive.scans))
    }
    fun artwork(): Map<String,List<PrintScan>> = if (personal.isEmpty()) photographs else buildMap {
        putAll(photographs)
        personal.forEach { key -> jackets[key]?.let { put("$key|personal", it.scans) } }
    }
    fun keep(item: DiscRecord): DiscVault {
        // An external session can have a saved jacket or pressing, but its
        // temporary cover and media IDs never belong in the native playlist.
        if (item.fromSession || item.print != null || item.songs.isEmpty()) return this
        val old = records[item.key]
        if (old != null && (old.ordered && !item.ordered || old == item)) return this
        val songs = if (item.ordered) item.songs else (item.songs + old?.songs.orEmpty()).distinctBy { it.id }
        return copy(records = records + (item.key to item.copy(songs = songs, added = old?.added ?: System.currentTimeMillis())))
    }

    fun remove(id: String) = copy(compared=compared-id, additions=additions.filterKeys { !it.startsWith("$id|") }, jackets = jackets - id, personal = personal - id,
        automatic = automatic - id, manualOnly = manualOnly - id, photographs = photographs.filterKeys { !it.startsWith("$id|") }, records = records - id, selections = selections - id,
        stars = stars - id, wishes = wishes - id, slots = slots - id, pressings = pressings - id,
        sets = sets.mapValues { it.value - id }, groups = groups.mapValues { it.value - id })

    fun load(disc: DiscRecord): DiscVault {
        if (disc.key in slots || slots.size >= 5) return this
        return keep(disc).copy(slots = slots + disc.key)
    }
}

private val Context.discData by preferencesDataStore("physical_shelf_v1")

// Independent writes keep the playback service's preference file small. A damaged
// shelf is never overwritten by a write based on an empty fallback value.
internal class DiscStore(context: Context) {
    private val data = context.applicationContext.discData
    private val json = Json { ignoreUnknownKeys = true }
    private val index = stringPreferencesKey("index")
    private fun read(raw: String?): DiscVault = try {
        raw?.let { json.decodeFromString<DiscVault>(it) } ?: DiscVault()
    } catch (e: IllegalArgumentException) { throw IOException(e) }
    val flow = data.data.map { read(it[index]) }.flowOn(Dispatchers.IO)
    suspend fun change(block: DiscVault.() -> DiscVault) = withContext(Dispatchers.IO) {
        data.edit { prefs ->
            val current = read(prefs[index])
            val updated = current.block()
            if (current !== updated) prefs[index] = json.encodeToString(updated)
        }
    }
}

internal fun virtualShelf(vault: DiscVault, library: Library, albums: List<OfflineAlbum>): List<DiscRecord> {
    val rows = LinkedHashMap(vault.records)
    albums.forEach { album ->
        val first = album.tracks.firstOrNull() ?: return@forEach
        val key = "album:${album.id}"
        if (rows[key]?.ordered != true) rows[key] = DiscRecord(key, album.title, first.artist,
            first.cover, album.tracks, ordered = true, added = rows[key]?.added ?: 0L)
    }
    val known = rows.values.flatMap { it.songs }.mapTo(hashSetOf()) { it.id }
    val songs = (library.favorites + library.downloads + library.playlists.values.flatten())
        .distinctBy { it.id }.filter { it.id !in known && (!it.album.isNullOrBlank() || it.albumId != null) }
    songs.groupBy { it.discKey() }.forEach { (key, parts) ->
        val prior = rows[key]
        if (prior == null) rows[key] = discFrom(parts.first(), parts)
        else if (!prior.ordered) rows[key] = prior.copy(songs = prior.songs + parts)
    }
    library.playlists.forEach { (name, tracks) ->
        val info = library.playlistInfo[name] ?: return@forEach
        val print = info.disc ?: return@forEach
        val key = "cd:${print.id}"
        rows[key] = DiscRecord(key, name, print.inscription.ifBlank { "Coletânea pessoal" },
            info.image ?: tracks.firstOrNull()?.cover, tracks, added = print.created, print = print, note = info.description)
    }
    return rows.values.sortedByDescending { it.added }
}

internal data class DiscVisit(val count: Int, val first: Long?, val last: Long?, val undated: Boolean)

internal suspend fun ListeningHistory.passport(store: LibraryStore, ids: List<String>): Map<String, DiscVisit> =
    access(pendingHistory(store)) {
        buildMap {
            ids.distinct().chunked(400).forEach { slice ->
                val args = slice.joinToString(",") { "?" }
                rawQuery("SELECT media,COUNT(*),MIN(recorded),MAX(recorded),COUNT(recorded) " +
                    "FROM plays WHERE media IN ($args) GROUP BY media", slice.toTypedArray()).use { cursor ->
                    while (cursor.moveToNext()) put(cursor.getString(0), DiscVisit(cursor.getInt(1),
                        if (cursor.isNull(2)) null else cursor.getLong(2),
                        if (cursor.isNull(3)) null else cursor.getLong(3), cursor.getInt(4) < cursor.getInt(1)))
                }
            }
        }
    }
