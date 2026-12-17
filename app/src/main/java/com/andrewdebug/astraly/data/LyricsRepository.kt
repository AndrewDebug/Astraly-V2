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
    data class Ready(val lyrics: Lyrics, val revision: String = lyrics.revision(), val exact: Boolean = true) : LyricsState
    data class Error(val message: String) : LyricsState
}

internal class LyricsRepository(private val http: OkHttpClient, private val directory: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val gate = Mutex()
    private var nextRequest = 0L
    private val retryAfter = mutableMapOf<String, Long>()
    private val memory = LinkedHashMap<LyricsQuery, Entry>(24, .75f, true)
    private data class Entry(val state: LyricsState, val until: Long, val offlineUntil: Long = 0, val closeDuration: Boolean = true)
    @Serializable private data class Saved(val until: Long, val seconds: Int, val lyrics: Lyrics, val exact: Boolean = true)

    private fun file(query: LyricsQuery): File {
        // Keep the pre-existing offline file names even though the first request is verbatim.
        val names = query.cleaned()
        val identity = listOf(query.id, names.artist, names.title, query.album).joinToString("\u0000")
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
            } else Entry(LyricsState.Ready(saved.lyrics, exact = saved.exact), saved.until, saved.until)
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
            val bytes = json.encodeToString(Saved(entry.offlineUntil, query.seconds, ready.lyrics, ready.exact)).toByteArray()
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
    private val amllSearch = LinkedHashMap<LyricsQuery, Pair<Long, List<LyricsRecord>>>(8, .75f, true)
    private val amllApi = "https://api.amll.dev/v1/lyrics"

    private fun org.json.JSONObject.valuesOf(key: String): List<String> {
        val array = optJSONArray(key) ?: return emptyList()
        return List(array.length()) { array.getString(it) }.filter { it.isNotBlank() }
    }

    // Native SongItem contains aliases, not the duration of the recording.
    private fun amllRecord(item: org.json.JSONObject, query: LyricsQuery): LyricsRecord? {
        val id = item.getLong("id").takeIf { it in 1..MAX_AMLL_ID } ?: return null
        val titles = item.valuesOf("musicNames")
        val artists = item.valuesOf("artistNames")
        val albums = item.valuesOf("albumNames")
        val title = titles.find { it.equals(query.title, true) }
            ?: titles.find { query.acceptsLabels(listOf(it), emptyList()) } ?: return null
        val artist = artists.find { it.equals(query.artist, true) }
            ?: artists.find { query.acceptsLabels(emptyList(), listOf(it)) } ?: return null
        val record = LyricsRecord(title, artist, duration = 0.0, id = id)
        val releases = albums.ifEmpty { listOf("") }.map { record.copy(albumName = it) }
        if (query.album.isBlank() && releases.any { !query.matchesMetadata(it) }) return null
        return releases.firstOrNull(query::exact) ?: releases.firstOrNull(query::matchesMetadata)
    }

    private suspend fun searchAmll(query: LyricsQuery): List<LyricsRecord> {
        amllSearch[query]?.takeIf { it.first > System.currentTimeMillis() }?.let { return it.second }
        var until = System.currentTimeMillis() + 600_000
        suspend fun search(names: LyricsQuery): List<LyricsRecord> {
            val url = "$amllApi/search".toHttpUrl().newBuilder()
                .addQueryParameter("musicName", names.title).addQueryParameter("artistName", names.artist)
                .addQueryParameter("pageSize", "20")
                .apply { if (names.album.isNotBlank()) addQueryParameter("albumName", names.album) }.build()
            return request(url, { throw IOException() }) { response, now ->
                if (!response.isSuccessful) throw IOException()
                val ttl = freshness(response, now)
                if (ttl >= 0) until = minOf(until, ttl)
                val items = org.json.JSONObject(payload(response)).getJSONObject("data").getJSONArray("items")
                (0 until items.length()).mapNotNull { amllRecord(items.getJSONObject(it), query) }.distinctBy { it.id }
            }
        }
        val records = search(query).ifEmpty { query.supplemental()?.let { search(it) }.orEmpty() }
            .sortedByDescending(query::exact)
        if (until > System.currentTimeMillis()) {
            amllSearch[query] = until to records
            if (amllSearch.size > 8) amllSearch.remove(amllSearch.keys.first())
        }
        return records
    }

    private suspend fun amll(query: LyricsQuery, downloaded: Boolean, retry: Boolean): LyricsState {
        val chosen = query.selection.amllId
        val base = query.copy(selection = 0)
        val key = base.copy(selection = if (chosen == null) Long.MIN_VALUE else query.selection)
        val now = System.currentTimeMillis()
        val cached = amllCache[key]?.takeIf { it.until > now && (!retry || it.state is LyricsState.Ready) } ?: read(key)
        if (cached != null) {
            if (downloaded && !file(key).exists()) save(key, cached)
            return cached.state
        }
        val entry = if (chosen == null) {
            val matches = searchAmll(base)
            val best = matches.firstOrNull()
            // Multiple releases without a known album require a manual choice.
            val ambiguous = base.album.isBlank() && matches.map { it.albumName.lowercase() }.distinct().size > 1
            if (best == null || ambiguous) Entry(LyricsState.Missing, now + 600_000)
            else {
                var winner = Entry(LyricsState.Missing, now + 600_000)
                var level = -1
                for (record in matches.take(3)) {
                    if (base.exact(best) && !base.exact(record)) break
                    val selected = base.copy(selection = Long.MIN_VALUE + record.id)
                    val result = try { amll(selected, false, retry) }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { if (level >= 0) break else throw e }
                    val detail = (result as? LyricsState.Ready)?.lyrics?.detail ?: continue
                    if (detail > level) {
                        winner = amllCache[selected] ?: Entry(result, 0)
                        level = detail
                    }
                    if (level == 3) break
                }
                winner
            }
        } else {
            request("$amllApi/get?id=$chosen".toHttpUrl(), { throw IOException() }) { response, time ->
                if (response.code == 404) return@request Entry(LyricsState.Missing, time + 600_000)
                if (!response.isSuccessful) throw IOException()
                val data = org.json.JSONObject(payload(response)).getJSONObject("data")
                val match = amllRecord(data, base)
                if (match == null || match.id != chosen) return@request Entry(LyricsState.Missing, time + 600_000)
                val parsed = TimedText.parse(data.getString("lyrics"), base.seconds, base)
                val state = parsed?.let {
                    LyricsState.Ready(it.copy(source = LyricSource.AMLL, sourceId = chosen,
                        credits = (it.credits + data.valuesOf("authorUsernames")).distinct()), exact = base.exact(match))
                } ?: LyricsState.Missing
                val expiry = freshness(response, time)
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
            if (query.selection.isImport && local != null) return@withContext LyricsState.Ready(local)
            if (query.selection > 0 && LyricSource.LRCLIB in enabled)
                return@withContext lrclib(query, downloaded, retry)
            if (query.selection.amllId != null && LyricSource.AMLL in enabled) {
                return@withContext try { gate.withLock { amll(query, downloaded, retry) } }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { LyricsState.Error("Não foi possível consultar o AMLL TTML DB.") }
            }
            val auto = query.copy(selection = 0)
            var best: LyricsState.Ready? = null
            var fallback: LyricsState = LyricsState.Missing
            for (source in sources.order) {
                if (source !in enabled) continue
                // This LRCLIB adapter provides at most word timing. A tie keeps the earlier source.
                if (source == LyricSource.LRCLIB && best?.exact == true && best.lyrics.detail >= 2) continue
                val result = try {
                    when (source) {
                        LyricSource.LOCAL -> local?.let { LyricsState.Ready(it) } ?: continue
                        LyricSource.LRCLIB -> lrclib(auto, downloaded, retry)
                        LyricSource.AMLL -> gate.withLock { amll(auto, downloaded, retry) }
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { LyricsState.Error("Não foi possível consultar ${source.title}.") }
                if (result is LyricsState.Ready) {
                    val current = best
                    if (current == null || result.exact && !current.exact ||
                        result.exact == current.exact && result.lyrics.detail > current.lyrics.detail) best = result
                    if (result.exact && result.lyrics.detail == 3) break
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

    private suspend fun searchLrc(base: LyricsQuery): List<LyricsRecord> {
        alternatives[base]?.takeIf { it.first > System.currentTimeMillis() }?.let { return it.second }
        var until = System.currentTimeMillis() + 600_000
        suspend fun search(names: LyricsQuery): List<LyricsRecord> {
            val url = "https://lrclib.net/api/v2/search".toHttpUrl().newBuilder()
                .addQueryParameter("track_name", names.title).addQueryParameter("artist_name", names.artist).build()
            return request(url, { throw IOException("LRCLIB ocupado") }) { response, now ->
                if (response.code == 404) return@request emptyList()
                if (!response.isSuccessful) throw IOException("LRCLIB indisponível")
                val ttl = freshness(response, now)
                if (ttl >= 0) until = minOf(until, ttl)
                json.decodeFromString<List<LyricsRecord>>(payload(response))
                    .filter { it.id > 0 && !it.instrumental && (it.hasPlainLyrics || it.hasSyncedLyrics || it.hasWordSync) }
            }
        }
        val original = search(base)
        val more = if (original.none(base::matches)) base.supplemental()?.let { search(it) }.orEmpty() else emptyList()
        val records = (original + more).distinctBy { it.id }
            .sortedWith(compareByDescending<LyricsRecord> { base.matches(it) }
                .thenByDescending(base::exact).thenByDescending(base::near)
                .thenByDescending { it.hasWordSync }.thenByDescending { it.hasSyncedLyrics }
                .thenBy(base::distance))
            .take(20)
        if (until > System.currentTimeMillis()) {
            alternatives[base] = until to records
            if (alternatives.size > 8) alternatives.remove(alternatives.keys.first())
        }
        return records
    }

    internal suspend fun alternatives(query: LyricsQuery, sources: Set<LyricSource>): List<LyricOption> =
        withContext(Dispatchers.IO) {
            gate.withLock {
                val base = query.copy(selection = 0)
                val results = mutableListOf<LyricOption>()
                var failed = false
                if (LyricSource.AMLL in sources) {
                    // Search metadata alone cannot tell whether individual spans are timed.
                    // Inspect only a bounded set of matching documents, sharing the playback cache.
                    try {
                        for (record in searchAmll(base).take(3)) {
                            val selected = base.copy(selection = Long.MIN_VALUE + record.id)
                            val state = amll(selected, false, false) as? LyricsState.Ready ?: continue
                            results += LyricOption(record, LyricSource.AMLL, state.lyrics.detail, true)
                        }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { failed = true }
                }
                if (LyricSource.LRCLIB in sources) {
                    try {
                        for (record in searchLrc(base)) {
                            val level = when {
                                record.hasWordSync -> 2
                                record.hasSyncedLyrics -> 1
                                else -> 0
                            }
                            results += LyricOption(record, LyricSource.LRCLIB, level,
                                base.copy(selection = record.id).matches(record))
                        }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { failed = true }
                }
                if (failed && results.isEmpty()) throw IOException()
                results.sortedWith(compareByDescending<LyricOption> { it.compatible }
                    .thenByDescending { it.detail }.thenByDescending { base.exact(it.record) }
                    .thenBy { if (it.record.duration > 0) base.distance(it.record) else Double.MAX_VALUE })
            }
        }

    private fun better(exact: Boolean, near: Boolean, detail: Int, current: LyricsState.Ready, close: Boolean) = when {
        exact != current.exact -> exact
        near != close -> near
        else -> detail > current.lyrics.detail
    }

    private suspend fun fetch(query: LyricsQuery): Entry {
        if (query.selection > 0) return fetchRecord(query)
        val first = fetchRecord(query)
        val ready = first.state as? LyricsState.Ready
        if (first.state != LyricsState.Missing && (ready == null ||
            ready.exact && ready.lyrics.detail >= 2 && first.closeDuration)) return first
        // The automatic get can return a line-only release even when a word sync exists.
        // Keep that usable copy if the optional lookup is unavailable.
        return try {
            val alternate = searchLrc(query).firstOrNull { candidate ->
                val detail = when {
                    candidate.hasWordSync -> 2
                    candidate.hasSyncedLyrics -> 1
                    else -> 0
                }
                query.matches(candidate) && (ready == null || candidate.id != ready.lyrics.sourceId &&
                    better(query.exact(candidate), query.near(candidate), detail, ready, first.closeDuration))
            } ?: return first
            val extra = fetchRecord(query.copy(selection = alternate.id))
            val detailed = extra.state as? LyricsState.Ready
            if (ready == null || detailed != null && better(detailed.exact, extra.closeDuration,
                    detailed.lyrics.detail, ready, first.closeDuration)) extra else first
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { if (ready == null) throw IOException() else first }
    }

    private suspend fun fetchRecord(query: LyricsQuery): Entry {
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
            nextRequest = SystemClock.elapsedRealtime() + if (url.host == "lrclib.net") 750L else 350L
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
            else LyricsParser.parse(record)?.let { LyricsState.Ready(it.copy(sourceId = record.id), exact = query.exact(record)) } ?: LyricsState.Missing
        val expires = freshness(response, now)
        return Entry(state, if (expires >= 0) minOf(expires, now + 6 * 3600_000) else now + 6 * 3600_000, expires, query.near(record))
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
