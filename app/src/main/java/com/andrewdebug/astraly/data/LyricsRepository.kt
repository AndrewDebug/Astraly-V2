package com.andrewdebug.astraly.data

import android.os.SystemClock
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal sealed interface LyricsState {
    data object Loading : LyricsState
    data object Missing : LyricsState
    data object Instrumental : LyricsState
    data class Ready(val lyrics: Lyrics) : LyricsState
    data class Error(val message: String) : LyricsState
}

internal class LyricsRepository(private val http: OkHttpClient, private val directory: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val gate = Mutex()
    private var nextRequest = 0L
    private var retryAfter = 0L
    private val memory = LinkedHashMap<LyricsQuery, Entry>(24, .75f, true)
    private data class Entry(val state: LyricsState, val until: Long, val offlineUntil: Long = 0)
    @Serializable private data class Saved(val until: Long, val seconds: Int, val lyrics: Lyrics)

    private fun file(query: LyricsQuery): File {
        val identity = listOf(query.id, query.artist, query.title, query.album).joinToString("\u0000")
        val hash = MessageDigest.getInstance("SHA-256").digest(identity.toByteArray())
        return File(directory, hash.joinToString("") { "%02x".format(it) } + ".json")
    }

    private fun read(query: LyricsQuery): Entry? {
        val target = file(query)
        if (!target.isFile || target.length() !in 1..1_048_576L) return null
        return try {
            val saved = json.decodeFromString<Saved>(target.readText())
            if (saved.until <= System.currentTimeMillis() || kotlin.math.abs(saved.seconds - query.seconds) > 2) {
                target.delete()
                null
            } else Entry(LyricsState.Ready(saved.lyrics), saved.until, saved.until)
        } catch (_: Exception) {
            target.delete()
            null
        }
    }

    private fun save(query: LyricsQuery, entry: Entry) {
        val ready = entry.state as? LyricsState.Ready ?: return
        if (entry.offlineUntil <= System.currentTimeMillis()) return
        // Keep cache failures independent of both playback and the offline audio library.
        runCatching {
            directory.mkdirs()
            val target = file(query)
            val bytes = json.encodeToString(Saved(entry.offlineUntil, query.seconds, ready.lyrics)).toByteArray()
            if (bytes.size > 1_048_576) return
            val temp = File(directory, "pending")
            temp.writeBytes(bytes)
            if (!temp.renameTo(target)) temp.delete()
            var size = 0L
            directory.listFiles()?.sortedByDescending { it.lastModified() }?.forEach {
                size += it.length()
                if (size > 8L * 1024 * 1024) it.delete()
            }
        }
    }

    suspend fun get(query: LyricsQuery, downloaded: Boolean, retry: Boolean = false): LyricsState =
        withContext(Dispatchers.IO) {
            gate.withLock {
                val now = System.currentTimeMillis()
                val cached = memory[query]?.takeIf { it.until > now && (!retry || it.state is LyricsState.Ready) }
                if (cached != null) {
                    if (downloaded && !file(query).exists()) save(query, cached)
                    return@withLock cached.state
                }
                // The offline library's StateFlow can still be empty during cold start.
                // Only completed downloads populate this cache, but valid hits need no network.
                val local = read(query)
                val entry = local ?: try {
                    fetch(query)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: IOException) {
                    currentCoroutineContext().ensureActive()
                    Entry(LyricsState.Error("Não foi possível conectar ao LRCLIB."), now + 15_000)
                } catch (_: Exception) {
                    Entry(LyricsState.Error("Não foi possível ler a letra."), now + 30_000)
                }
                currentCoroutineContext().ensureActive()
                if (entry.until > now) {
                    memory[query] = entry
                    if (memory.size > 24) memory.remove(memory.keys.first())
                    if (downloaded && local == null) save(query, entry)
                }
                entry.state
            }
        }

    private suspend fun fetch(query: LyricsQuery): Entry = coroutineScope {
        val now = SystemClock.elapsedRealtime()
        val busy = LyricsState.Error("O LRCLIB está ocupado. Tente novamente em instantes.")
        if (now < retryAfter) return@coroutineScope Entry(busy, 0)
        delay((nextRequest - now).coerceAtLeast(0))
        val url = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", query.title)
            .addQueryParameter("artist_name", query.artist)
            .addQueryParameter("duration", query.seconds.toString())
        if (query.album.isNotBlank()) url.addQueryParameter("album_name", query.album)
        val request = Request.Builder().url(url.build()).header("Accept", "application/json")
            .header("User-Agent", "Astraly/0.0.3 (https://github.com/AndrewDebug/Astraly-V2)").build()
        val call = http.newCall(request)
        call.timeout().timeout(12, TimeUnit.SECONDS)
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { call.cancel() }
        }
        try {
            call.execute().use { response ->
                val time = System.currentTimeMillis()
                when (response.code) {
                    404 -> Entry(LyricsState.Missing, time + 600_000)
                    429, 503 -> {
                        val wait = response.header("Retry-After")?.toLongOrNull()?.coerceIn(1L, Long.MAX_VALUE / 2000)
                        val delayMs = wait?.times(1000)
                            ?: response.headers.getDate("Retry-After")?.let { (it.time - time).coerceAtLeast(1000) }
                            ?: 60_000L
                        retryAfter = SystemClock.elapsedRealtime() + delayMs + Random.nextLong(200, 800)
                        Entry(busy, 0)
                    }
                    200 -> decode(query, response, time)
                    else -> Entry(LyricsState.Error("LRCLIB indisponível (HTTP ${response.code})."), time + 30_000)
                }
            }
        } finally {
            nextRequest = SystemClock.elapsedRealtime() + 350
            watcher.cancel()
        }
    }

    private fun decode(query: LyricsQuery, response: Response, now: Long): Entry {
        val body = requireNotNull(response.body)
        require(body.contentType()?.subtype == "json" && !body.source().request(524_289))
        val record = json.decodeFromString<LyricsRecord>(body.string())
        if (!query.matches(record)) return Entry(LyricsState.Missing, now + 600_000)
        val state = if (record.instrumental) LyricsState.Instrumental
            else LyricsParser.parse(record)?.let { LyricsState.Ready(it) } ?: LyricsState.Missing
        val policy = response.cacheControl
        if (policy.noStore || policy.noCache) return Entry(state, 0)
        // Persist only while the source explicitly permits a fresh cached response.
        val age = response.header("Age")?.toLongOrNull()?.coerceAtLeast(0) ?: 0
        val expires = if (policy.maxAgeSeconds >= 0)
            now + (policy.maxAgeSeconds - age).coerceIn(0, 30L * 86400) * 1000
        else response.headers.getDate("Expires")?.time?.coerceAtMost(now + 30L * 86400_000) ?: 0L
        return Entry(state, if (expires > 0) minOf(expires, now + 6 * 3600_000) else now + 6 * 3600_000, expires)
    }
}
