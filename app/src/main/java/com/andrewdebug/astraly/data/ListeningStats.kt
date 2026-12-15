package com.andrewdebug.astraly.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.os.SystemClock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// Local civil hours at the time of listening. A repeated DST hour shares the same bucket.
internal fun hourSlot(time: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
    Instant.ofEpochMilli(time).atZone(zone).let { it.toLocalDate().toEpochDay() * 24 + it.hour }

internal enum class AudioOrigin(val code: Int) { UNKNOWN(0), STREAM(1), FILE(2) }
internal enum class ListenEnd(val code: Int) { OPEN(0), COMPLETE(1), SKIP(2) }
internal data class ListeningSlice(val start: Long, val ms: Long, val origin: AudioOrigin)
internal data class ListeningBatch(
    val id: String, val song: Track, val slices: List<ListeningSlice>,
    val end: ListenEnd, val zone: ZoneId
)

internal data class ListeningPeriod(val start: LocalDate?, val end: LocalDate) {
    val first get() = (start?.toEpochDay() ?: 0L) * 24
    val until get() = (end.toEpochDay() + 1) * 24
    val days get() = (until - first) / 24
}

internal data class Ranked(val track: Track, val plays: Int, val ms: Long, val legacy: Int)
internal data class Weekly(val ms: Long, val artist: String?, val incomplete: Boolean)
internal data class MusicReport(
    val period: ListeningPeriod, val plays: Int, val songs: Int, val artists: Int, val albums: Int,
    val completed: Int, val skipped: Int, val legacy: Int, val undated: Int,
    val topSongs: List<Ranked>, val topArtists: List<Ranked>, val topAlbums: List<Ranked>,
    val daily: Map<LocalDate, Long>, val hourly: List<Long>, val sources: Map<AudioOrigin, Long>,
    val previousMs: Long?, val discoveries: Int, val newArtists: Int
) {
    val ms = daily.values.sum()
    val average = ms / (period.start?.let { period.days }
        ?: daily.keys.minOrNull()?.let { period.end.toEpochDay() - it.toEpochDay() + 1 } ?: 1L).coerceAtLeast(1)
    val busiest = daily.maxByOrNull { it.value }
    val streak: Int = run {
        var day = period.end
        if (day == LocalDate.now() && day !in daily) day = day.minusDays(1)
        var n = 0
        while (day in daily) { n++; day = day.minusDays(1) }
        n
    }
}

internal fun SQLiteDatabase.createStats() {
    execSQL("""CREATE TABLE listens(sid TEXT PRIMARY KEY, media TEXT NOT NULL, performer TEXT, releaseKey TEXT,
        started INTEGER, metadata TEXT NOT NULL, legacy INTEGER NOT NULL, outcome INTEGER DEFAULT 0, finished INTEGER)""")
    execSQL("CREATE INDEX listens_start ON listens(started)")
    execSQL("CREATE INDEX listens_media ON listens(media,started)")
    execSQL("CREATE INDEX listens_artist ON listens(performer,started)")
    execSQL("""CREATE TABLE listening_time(sid TEXT NOT NULL, slot INTEGER NOT NULL, origin INTEGER NOT NULL,
        ms INTEGER NOT NULL, PRIMARY KEY(sid,slot,origin))""")
    execSQL("CREATE INDEX time_by_hour ON listening_time(slot,sid)")
}

internal fun SQLiteDatabase.addListen(id: String, song: Track, slot: Long?, legacy: Boolean) {
    val artist = song.artist.removeSuffix(" - Topic").trim().lowercase().takeIf { it.isNotBlank() }
    val performer = song.artistId?.takeIf { it.isNotBlank() } ?: artist?.let { "name:$it" }
    val release = song.albumId?.takeIf { it.isNotBlank() } ?: song.album?.trim()?.takeIf { it.isNotBlank() }
        ?.let { "album:$performer/${it.lowercase()}" }
    insertWithOnConflict("listens", null, ContentValues().apply {
        put("sid", id)
        put("media", song.id)
        put("performer", performer)
        put("releaseKey", release)
        put("started", slot)
        put("metadata", Json.encodeToString(song))
        put("legacy", if (legacy) 1 else 0)
    }, SQLiteDatabase.CONFLICT_IGNORE)
}

internal class ListeningStats(private val history: ListeningHistory) {
    val revision = MutableStateFlow(0L)
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = LinkedHashMap<ListeningPeriod, MusicReport>(3, .75f, true)
    private var week: Pair<ListeningPeriod, Weekly>? = null

    private var lastUpdate = -60_000L

    private fun invalidate(force: Boolean) {
        cache.clear()
        week = null
        // Readers entering a screen always get fresh data. Visible dashboards need no 15 s polling.
        val now = SystemClock.elapsedRealtime()
        if (force || now - lastUpdate >= 60_000L) {
            revision.value++
            lastUpdate = now
        }
    }

    suspend fun write(batch: ListeningBatch) = history.access(null) {
        beginTransaction()
        try {
            val sid = batch.id
            if (batch.slices.isNotEmpty() && rawQuery("SELECT 1 FROM listens WHERE sid=?", arrayOf(sid))
                    .use { !it.moveToFirst() }) {
                addListen(sid, batch.song, hourSlot(batch.slices.first().start, batch.zone), false)
            }
            for (slice in batch.slices) {
                var cursor = Instant.ofEpochMilli(slice.start).atZone(batch.zone)
                var left = slice.ms
                while (left > 0) {
                    val boundary = cursor.withMinute(0).withSecond(0).withNano(0).plusHours(1)
                    val ms = minOf(left, (boundary.toInstant().toEpochMilli() - cursor.toInstant().toEpochMilli()).coerceAtLeast(1))
                    val slot = cursor.toLocalDate().toEpochDay() * 24 + cursor.hour
                    val code = slice.origin.code
                    // SQLite on Android 8 predates UPSERT.
                    execSQL("INSERT OR IGNORE INTO listening_time VALUES(?,?,?,0)", arrayOf(sid, slot, code))
                    execSQL("UPDATE listening_time SET ms=ms+? WHERE sid=? AND slot=? AND origin=?",
                        arrayOf(ms, sid, slot, code))
                    left -= ms
                    cursor = boundary
                }
            }
            if (batch.end != ListenEnd.OPEN) {
                // A skip after a long pause belongs to the last hour with actual audio.
                execSQL("""UPDATE listens SET outcome=?,finished=(SELECT MAX(slot) FROM listening_time WHERE sid=?)
                    WHERE sid=? AND outcome=0""", arrayOf(batch.end.code, sid, sid))
            }
            setTransactionSuccessful()
        } finally { endTransaction() }
        invalidate(batch.end != ListenEnd.OPEN)
    }

    suspend fun clear(legacy: List<Track>) = history.access(legacy) {
        beginTransaction()
        try {
            delete("listening_time", null, null)
            delete("listens", null, null)
            setTransactionSuccessful()
        } finally { endTransaction() }
        invalidate(true)
    }

    private fun SQLiteDatabase.scalar(sql: String) = rawQuery(sql, null).use {
        if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
    }

    // Only numeric calendar boundaries and internal column names enter these queries.
    private fun ListeningPeriod.range(field: String) = "$field >= $first AND $field < $until"
    private fun ListeningPeriod.sessions(): String {
        val starts = if (start == null) "(started IS NULL OR ${range("started")})" else range("started")
        // Timed sessions can span midnight. Aggregate once per session in the selected
        // interval. Legacy events have no time rows, so these two sets never overlap.
        val fields = "l.rowid AS rid,media,performer,releaseKey,started,legacy,outcome,finished"
        return """WITH period AS (
            SELECT sid,SUM(ms) AS ms FROM listening_time WHERE ${range("slot")} GROUP BY sid
        ), playsInRange AS (
            SELECT $fields,p.ms AS heard FROM period p JOIN listens l ON l.sid=p.sid
            UNION ALL SELECT $fields,0 AS heard FROM listens l WHERE legacy=1 AND $starts
        ) """
    }

    suspend fun weekly(period: ListeningPeriod, legacy: List<Track>) = history.access(legacy) {
        week?.takeIf { it.first == period }?.let { return@access it.second }
        val sum = scalar("SELECT SUM(ms) FROM listening_time WHERE ${period.range("slot")}") ?: 0L
        val incomplete = scalar("SELECT 1 FROM listens WHERE legacy=1 AND ${period.range("started")} LIMIT 1") != null
        val best = ranking(period.sessions(), "performer", 1).firstOrNull()
        Weekly(sum, best?.track?.artist, incomplete).also { week = period to it }
    }

    private fun SQLiteDatabase.ranking(cte: String, column: String, limit: Int = 50): List<Ranked> {
        // The representative row belongs to the most recent play of the group (SQLite MAX).
        return rawQuery(cte + """SELECT metadata,n,measured,partial FROM (
            SELECT rid,COUNT(*) AS n,SUM(heard) AS measured,SUM(legacy) AS partial,MAX(started) AS latest,$column AS k
            FROM playsInRange WHERE $column IS NOT NULL GROUP BY $column
            ORDER BY n DESC,measured DESC,latest DESC,k LIMIT $limit
        ) ranked JOIN listens l ON l.rowid=ranked.rid ORDER BY n DESC,measured DESC,latest DESC,k""", null).use { rows ->
            buildList {
                while (rows.moveToNext()) {
                    val song = json.decodeFromString<Track>(rows.getString(0))
                    add(Ranked(song, rows.getInt(1), rows.getLong(2), rows.getInt(3)))
                }
            }
        }
    }

    private fun SQLiteDatabase.firstIn(period: ListeningPeriod, column: String): Int {
        // An undated historical appearance rules out claiming a new discovery.
        if (period.start == null) {
            return scalar("""SELECT COUNT(*) FROM (SELECT $column FROM listens WHERE $column IS NOT NULL
                GROUP BY $column HAVING COUNT(started)=COUNT(*) AND MIN(started)<${period.until})""")?.toInt() ?: 0
        }
        return scalar("""SELECT COUNT(DISTINCT a.$column) FROM listens a WHERE ${period.range("a.started")}
            AND NOT EXISTS (SELECT 1 FROM listens b WHERE b.$column=a.$column
                AND (b.started IS NULL OR b.started < ${period.first}))""")?.toInt() ?: 0
    }

    suspend fun report(period: ListeningPeriod, legacy: List<Track>) = history.access(legacy) {
        cache[period]?.let { return@access it }
        val cte = period.sessions()
        val counts = rawQuery(cte + """SELECT COUNT(*),COUNT(DISTINCT media),COUNT(DISTINCT performer),
            COUNT(DISTINCT releaseKey),SUM(outcome=1 AND ${period.range("finished")}),
            SUM(outcome=2 AND ${period.range("finished")}),SUM(legacy),SUM(started IS NULL) FROM playsInRange""", null)
            .use { rows -> rows.moveToFirst(); List(8) { rows.getInt(it) } }
        val daily = sortedMapOf<LocalDate, Long>()
        val hourly = MutableList(24) { 0L }
        val sources = mutableMapOf<AudioOrigin, Long>()
        rawQuery("""SELECT slot,origin,SUM(ms) FROM listening_time WHERE ${period.range("slot")}
            GROUP BY slot,origin ORDER BY slot""", null).use { rows ->
            while (rows.moveToNext()) {
                val slot = rows.getLong(0)
                val day = LocalDate.ofEpochDay(slot / 24)
                val source = AudioOrigin.entries.first { it.code == rows.getInt(1) }
                val ms = rows.getLong(2)
                daily[day] = (daily[day] ?: 0L) + ms
                hourly[(slot % 24).toInt()] += ms
                sources[source] = (sources[source] ?: 0L) + ms
            }
        }
        val previous = period.start?.let {
            val last = ListeningPeriod(it.minusDays(period.days), it.minusDays(1))
            scalar("SELECT SUM(ms) FROM listening_time WHERE ${last.range("slot")}")
        }
        MusicReport(period, counts[0], counts[1], counts[2], counts[3], counts[4], counts[5], counts[6], counts[7],
            ranking(cte, "media"), ranking(cte, "performer"), ranking(cte, "releaseKey"),
            daily, hourly, sources, previous, firstIn(period, "media"), firstIn(period, "performer")).also {
            cache[period] = it
            if (cache.size > 3) cache.remove(cache.keys.first())
        }
    }
}
