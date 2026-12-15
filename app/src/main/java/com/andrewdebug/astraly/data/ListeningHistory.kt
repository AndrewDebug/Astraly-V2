package com.andrewdebug.astraly.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal data class PlayEvent(val id: Long, val track: Track, val time: Long?)
internal enum class LibraryOrder(val label: String, val column: String) {
    ADDED("Data de adição", "id DESC"), TITLE("Título", "title"),
    ARTIST("Artista", "artist"), ALBUM("Álbum", "album")
}

// Append events independently of the bounded recent profile used by Home.
internal class ListeningHistory(context: Context) : SQLiteOpenHelper(context.applicationContext, "listening.db", null, 2) {
    @Volatile private var imported = false

    suspend fun pendingHistory(store: LibraryStore): List<Track> =
        if (imported) emptyList() else store.library.first().history

    val stats = ListeningStats(this)
    val revision = MutableStateFlow(0L)
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE plays(id INTEGER PRIMARY KEY, media TEXT, title TEXT, artist TEXT, album TEXT, recorded INTEGER, data TEXT)")
        db.execSQL("CREATE INDEX plays_media ON plays(media)")
        db.execSQL("CREATE TABLE imported(done INTEGER PRIMARY KEY)")
        db.createStats()
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.createStats()
            // Import once. The original event log stays independent of the stats privacy controls.
            db.rawQuery("SELECT id,recorded,data FROM plays", null).use { rows ->
                while (rows.moveToNext()) {
                    val track = runCatching { json.decodeFromString<Track>(rows.getString(2)) }.getOrNull() ?: continue
                    db.addListen("old-${rows.getLong(0)}", track,
                        if (rows.isNull(1)) null else hourSlot(rows.getLong(1)), legacy = true)
                }
            }
        }
    }

    private fun SQLiteDatabase.add(song: Track, time: Long?) {
        val id = insertOrThrow("plays", null, ContentValues().apply {
            put("media", song.id)
            put("title", song.title.lowercase())
            put("artist", song.artist.lowercase())
            put("album", song.album?.lowercase())
            put("recorded", time)
            put("data", json.encodeToString(song))
        })
        if (time == null) addListen("old-$id", song, null, legacy = true)
    }

    internal suspend fun <T> access(legacy: List<Track>?, block: SQLiteDatabase.() -> T) =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                try {
                    val db = writableDatabase
                    if (!imported && legacy != null && db.rawQuery("SELECT done FROM imported", null).use { !it.moveToFirst() }) {
                        db.beginTransaction()
                        try {
                            legacy.asReversed().forEach { db.add(it, null) }
                            db.execSQL("INSERT INTO imported VALUES(1)")
                            db.setTransactionSuccessful()
                        } finally { db.endTransaction() }
                    }
                    if (legacy != null) imported = true
                    db.block()
                } catch (e: SQLiteException) { throw IOException(e) }
            }
        }

    suspend fun record(song: Track, legacy: List<Track>) = access(legacy) {
        add(song, System.currentTimeMillis())
        revision.value++
    }

    suspend fun remove(event: PlayEvent?, legacy: List<Track>) = access(legacy) {
        if (event == null) delete("plays", null, null)
        else delete("plays", "id=?", arrayOf(event.id.toString()))
        revision.value++
        event == null || rawQuery("SELECT 1 FROM plays WHERE media=? LIMIT 1", arrayOf(event.track.id))
            .use { !it.moveToFirst() }
    }

    suspend fun list(legacy: List<Track>, filter: String, order: LibraryOrder, limit: Int) = access(legacy) {
        val query = filter.trim().lowercase()
        rawQuery("SELECT id,data,recorded FROM plays WHERE instr(title,?) OR instr(artist,?) OR instr(album,?) " +
            "ORDER BY ${order.column}, id DESC LIMIT ?", arrayOf(query, query, query, limit.toString())).use { rows ->
            buildList {
                while (rows.moveToNext()) add(PlayEvent(rows.getLong(0), json.decodeFromString<Track>(rows.getString(1)),
                    if (rows.isNull(2)) null else rows.getLong(2)))
            }
        }
    }
}
