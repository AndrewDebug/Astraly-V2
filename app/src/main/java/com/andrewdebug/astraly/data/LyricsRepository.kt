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
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal sealed interface LyricsState {
    data object Loading : LyricsState
    data object Missing : LyricsState
    data object Instrumental : LyricsState
    data class Ready(val lyrics: Lyrics, val revision: String = lyrics.revision()) : LyricsState
    data class Error(val message: String) : LyricsState
}

internal fun interface AuthorizedSpicySource {
    suspend fun lookup(query: LyricsQuery): LyricsState
}

internal class LyricsRepository(private val http: OkHttpClient, private val directory: File,
    private val spicy: AuthorizedSpicySource? = null) {
    private val json = Json { ignoreUnknownKeys = true }
    private val gate = Mutex()
    private var nextRequest = 0L
    private val retryAfter = mutableMapOf<String, Long>()
    private val memory = LinkedHashMap<LyricsQuery, Entry>(24, .75f, true)
    private data class Entry(val state: LyricsState, val until: Long, val offlineUntil: Long = 0)
    @Serializable private data class Saved(val until: Long, val seconds: Int, val lyrics: Lyrics)

    private fun file(query: LyricsQuery): File {
        val identity = listOf(query.id, query.artist, query.title, query.album).joinToString("\u0000")
        val key = if (query.selection == 0L) identity else "$identity\u0000${query.selection}"
        val hash = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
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

    private val imports = File(directory.parentFile, "imported-lyrics")
    private fun imported(id: String) = File(imports, MessageDigest.getInstance("SHA-256")
        .digest(id.toByteArray()).joinToString("") { "%02x".format(it) })

    suspend fun importFile(query: LyricsQuery, stream: () -> java.io.InputStream?): Long = withContext(Dispatchers.IO) {
        gate.withLock {
            val bytes = requireNotNull(stream()).use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(out.size() + count <= 524288)
                    out.write(buffer, 0, count)
                }
                out.toByteArray()
            }
            val text = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF").trim()
            val parsed = if (text.startsWith("<")) TimedText.parse(text, query.seconds, query)
            else LyricsParser.parseLocal(text, query)
            val lyrics = requireNotNull(parsed).copy(source = LyricSource.LOCAL)
            val encoded = json.encodeToString(lyrics)
            require(encoded.length <= 1_048_576)
            imports.mkdirs()
            val file = imported(query.id)
            val temp = File(imports, "pending")
            temp.writeText(encoded)
            check(temp.renameTo(file))
            // A replacement also invalidates the observed selection.
            -lyrics.revision().take(15).toLong(16).coerceAtLeast(1L)
        }
    }

    suspend fun hasImport(id: String) = withContext(Dispatchers.IO) { imported(id).isFile }

    suspend fun removeImport(id: String) = withContext(Dispatchers.IO) {
        gate.withLock {
            val target = imported(id)
            if (target.exists() && !target.delete()) throw IOException()
        }
    }

    private val amllCache = LinkedHashMap<LyricsQuery, Entry>(12, .75f, true)
    private suspend fun amll(query: LyricsQuery, downloaded: Boolean, retry: Boolean): LyricsState {
        val key = query.copy(selection = Long.MIN_VALUE)
        val now = System.currentTimeMillis()
        val cached = amllCache[key]?.takeIf { it.until > now && (!retry || it.state is LyricsState.Ready) } ?: read(key)
        if (cached != null) {
            if (downloaded && !file(key).exists()) save(key, cached)
            return cached.state
        }
        val base = "https://api.amll.dev/v1"
        val search = "$base/lrclib/search".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", query.title).addQueryParameter("artist_name", query.artist)
            .addQueryParameter("pageSize", "6")
            .apply { if (query.album.isNotBlank()) addQueryParameter("album_name", query.album) }.build()
        val records = request(search, { throw IOException() }) { response, _ ->
            if (!response.isSuccessful) throw IOException()
            json.decodeFromString<List<LyricsRecord>>(payload(response))
        }
        // AMLL reports the last timestamp, not recording duration. Require exact release
        // metadata or, if absent, a close endpoint and no competing edition.
        val match = records.distinctBy { it.id }.singleOrNull {
            it.id > 0 && it.duration > 0 && it.duration <= query.seconds + 2 &&
                (query.album.isNotBlank() || it.duration >= query.seconds - 2) &&
                query.matchesMetadata(it)
        }
        val entry = if (match == null) Entry(LyricsState.Missing, now + 600000) else {
            request("$base/lyrics/get?id=${match.id}".toHttpUrl(), { throw IOException() }) { response, time ->
                if (!response.isSuccessful) throw IOException()
                val data = org.json.JSONObject(payload(response)).getJSONObject("data")
                require(data.getLong("id") == match.id)
                val names = data.optJSONArray("authorUsernames")
                val authors = List(names?.length() ?: 0) { names!!.getString(it) }
                val parsed = TimedText.parse(data.getString("lyrics"), query.seconds, query)
                val state = parsed?.let { LyricsState.Ready(it.copy(source = LyricSource.AMLL, sourceId = match.id,
                    credits = (it.credits + authors).distinct())) } ?: LyricsState.Missing
                val expiry = freshness(response, time)
                // Immutable AMLL ids may be cached. Recheck the recording match daily.
                val until = if (expiry < 0) time + 86400000L else minOf(expiry, time + 86400000L)
                Entry(state, until, until)
            }
        }
        if (entry.until > now) {
            amllCache[key] = entry
            if (amllCache.size > 12) amllCache.remove(amllCache.keys.first())
            if (downloaded) save(key, entry)
        }
        return entry.state
    }

    suspend fun get(query: LyricsQuery, downloaded: Boolean, retry: Boolean, sources: LyricSources): LyricsState =
        withContext(Dispatchers.IO) {
            val enabled = sources.enabled
            val local = if (LyricSource.LOCAL in enabled) gate.withLock {
                val file = imported(query.id)
                if (file.isFile) runCatching { json.decodeFromString<Lyrics>(file.readText()) }.getOrNull() else null
            } else null
            if (query.selection < 0 && local != null) return@withContext LyricsState.Ready(local)
            if (query.selection > 0 && LyricSource.LRCLIB in enabled)
                return@withContext lrclib(query, downloaded, retry)
            val auto = query.copy(selection = 0)
            var best: LyricsState.Ready? = null
            var fallback: LyricsState = LyricsState.Missing
            for (source in sources.order) {
                if (source !in enabled) continue
                // This LRCLIB adapter provides at most word timing. A tie keeps the earlier source.
                if (source == LyricSource.LRCLIB && (best?.lyrics?.detail ?: -1) >= 2) continue
                val result = try {
                    when (source) {
                        LyricSource.LOCAL -> local?.let { LyricsState.Ready(it) } ?: continue
                        LyricSource.LRCLIB -> lrclib(auto, downloaded, retry)
                        LyricSource.AMLL -> gate.withLock { amll(auto, downloaded, retry) }
                        // No approved Android credentials or verified Spotify ID mapping.
                        // Keep responses out of disk/export paths even when an adapter is supplied.
                        LyricSource.SPICY -> spicy?.lookup(auto) ?: continue
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { LyricsState.Error("Não foi possível consultar ${source.title}.") }
                if (result is LyricsState.Ready) {
                    if (result.lyrics.detail > (best?.lyrics?.detail ?: -1)) best = result
                    if (result.lyrics.detail == 3) break
                } else if (result != LyricsState.Missing) fallback = result
            }
            best ?: fallback
        }

    private suspend fun lrclib(query: LyricsQuery, downloaded: Boolean, retry: Boolean = false): LyricsState =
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

    private val alternatives = LinkedHashMap<LyricsQuery, Pair<Long, List<LyricsRecord>>>(8, .75f, true)

    internal suspend fun alternatives(query: LyricsQuery): List<LyricsRecord> = withContext(Dispatchers.IO) {
        gate.withLock {
            val base = query.copy(selection = 0)
            alternatives[base]?.takeIf { it.first > System.currentTimeMillis() }?.let { return@withLock it.second }
            val url = "https://lrclib.net/api/v2/search".toHttpUrl().newBuilder()
                .addQueryParameter("track_name", query.title).addQueryParameter("artist_name", query.artist).build()
            request(url, { throw IOException("LRCLIB ocupado") }) { response, now ->
                if (response.code == 404) return@request emptyList()
                if (!response.isSuccessful) throw IOException("LRCLIB indisponível")
                val records = json.decodeFromString<List<LyricsRecord>>(payload(response))
                    .filter { it.id > 0 && !it.instrumental && (it.hasPlainLyrics || it.hasSyncedLyrics || it.hasWordSync) }
                    .distinctBy { it.id }
                    .sortedWith(compareByDescending<LyricsRecord> { base.matches(it) }
                        .thenByDescending { it.hasSyncedLyrics }.thenBy { kotlin.math.abs(it.duration - query.seconds) })
                    .take(20)
                val until = freshness(response, now).takeUnless { it < 0 } ?: (now + 600_000)
                if (until > now) {
                    alternatives[base] = minOf(until, now + 600_000) to records
                    if (alternatives.size > 8) alternatives.remove(alternatives.keys.first())
                }
                records
            }
        }
    }

    private suspend fun fetch(query: LyricsQuery): Entry {
        val url = if (query.selection > 0) "https://lrclib.net/api/get/${query.selection}".toHttpUrl()
        else "https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", query.title)
            .addQueryParameter("artist_name", query.artist)
            .addQueryParameter("duration", query.seconds.toString())
            .apply { if (query.album.isNotBlank()) addQueryParameter("album_name", query.album) }.build()
        return request(url, { Entry(LyricsState.Error("O LRCLIB está ocupado. Tente novamente em instantes."), 0) }) { response, time ->
            when (response.code) {
                404 -> Entry(LyricsState.Missing, time + 600_000)
                200 -> decode(query, response, time)
                else -> Entry(LyricsState.Error("LRCLIB indisponível (HTTP ${response.code})."), time + 30_000)
            }
        }
    }

    private suspend fun <T> request(url: HttpUrl, busy: () -> T, parse: (Response, Long) -> T): T = coroutineScope {
        val now = SystemClock.elapsedRealtime()
        if (now < (retryAfter[url.host] ?: 0L)) return@coroutineScope busy()
        delay((nextRequest - now).coerceAtLeast(0))
        val request = Request.Builder().url(url).header("Accept", "application/json")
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
                    429, 503 -> {
                        val wait = response.header("Retry-After")?.toLongOrNull()?.coerceIn(1L, Long.MAX_VALUE / 2000)
                        val delayMs = wait?.times(1000)
                            ?: response.headers.getDate("Retry-After")?.let { (it.time - time).coerceAtLeast(1000) }
                            ?: 60_000L
                        retryAfter[url.host] = SystemClock.elapsedRealtime() + delayMs + Random.nextLong(200, 800)
                        busy()
                    }
                    else -> parse(response, time)
                }
            }
        } finally {
            nextRequest = SystemClock.elapsedRealtime() + 350
            watcher.cancel()
        }
    }

    private fun payload(response: Response): String {
        val body = requireNotNull(response.body)
        require(body.contentType()?.subtype == "json" && !body.source().request(524_289))
        return body.string()
    }

    private fun decode(query: LyricsQuery, response: Response, now: Long): Entry {
        val record = json.decodeFromString<LyricsRecord>(payload(response))
        if (!query.matches(record)) return Entry(LyricsState.Missing, now + 600_000)
        val state = if (record.instrumental) LyricsState.Instrumental
            else LyricsParser.parse(record)?.let { LyricsState.Ready(it.copy(sourceId = record.id)) } ?: LyricsState.Missing
        val expires = freshness(response, now)
        return Entry(state, if (expires >= 0) minOf(expires, now + 6 * 3600_000) else now + 6 * 3600_000, expires)
    }

    private fun freshness(response: Response, now: Long): Long {
        val policy = response.cacheControl
        if (policy.noStore || policy.noCache) return 0L
        // Persist only while the source explicitly permits a fresh cached response.
        val age = response.header("Age")?.toLongOrNull()?.coerceAtLeast(0) ?: 0
        return if (policy.maxAgeSeconds >= 0)
            now + (policy.maxAgeSeconds - age).coerceIn(0, 30L * 86400) * 1000
        else response.headers.getDate("Expires")?.time?.coerceAtMost(now + 30L * 86400_000) ?: -1L
    }
}
