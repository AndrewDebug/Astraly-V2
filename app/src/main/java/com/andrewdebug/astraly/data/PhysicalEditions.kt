package com.andrewdebug.astraly.data

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlin.math.abs

internal data class Pressing(
    val id: String, val name: String, val year: String, val country: String,
    val format: String, val packageName: String, val note: String, val barcode: String
) {
    val description get() = listOf(format, packageName, year, country, note, barcode)
        .filter { it.isNotBlank() }.joinToString(" · ")
}

internal data class PrintScan(val faces: List<String>, val url: String)
internal data class SleeveArchive(val matches: Boolean, val scans: List<PrintScan>)

// Metadata only. The transport, credentials and caches for playable media are never used.
internal object PhysicalEditions {
    private const val releases = "https://musicbrainz.org/ws/2/release"
    private val client by lazy {
        OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).retryOnConnectionFailure(false).build()
    }
    private val lock = Mutex()
    private var nextCall = 0L
    private val validId = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
    private val marks = Regex("\\p{M}+")
    private val punctuation = Regex("[^\\p{L}\\p{N}]+")
    private val versions = Regex("\\b(live|ao vivo|acoustic|acustic[oa]|remaster(?:ed)?|deluxe|anniversary|expanded|remix|special edition|unplugged)\\b")
    private fun String.key() = Normalizer.normalize(this, Normalizer.Form.NFD)
        .lowercase(Locale.ROOT).replace(marks, "").replace(punctuation, " ").trim()
    private fun String.tags() = versions.findAll(key()).map { it.value.removeSuffix("ed") }.toSet()
    private fun JSONObject.field(name: String) = optString(name).takeUnless { it == "null" }.orEmpty()
    private fun JSONObject.objects(name: String): List<JSONObject> {
        val a = optJSONArray(name) ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    }
    private fun JSONObject.credit(artist: String) = objects("artist-credit").any {
        it.field("name").key() == artist || it.optJSONObject("artist")?.field("name")?.key() == artist
    }
    private fun JSONObject.discs() = objects("media").filter {
        val f = it.field("format").uppercase(Locale.ROOT)
        f == "CD" || f.startsWith("CD-") || f.contains("DVD") || f == "SACD" || f == "ENHANCED CD"
    }
    private fun JSONObject.sameTrack(song: Track): Boolean {
        val recording = optJSONObject("recording") ?: this
        val title = field("title").ifBlank { recording.field("title") }
        val ms = optLong("length").takeIf { it > 0 } ?: recording.optLong("length")
        return title.key() == song.title.key() && (credit(song.artist.key()) || recording.credit(song.artist.key())) &&
            (song.durationMs <= 0 || ms <= 0 || abs(ms - song.durationMs) <= 4000L) &&
            song.title.tags().containsAll((recording.field("title") + " " + recording.field("disambiguation")).tags())
    }

    suspend fun search(context: Context, song: Track): List<Pressing> = withContext(Dispatchers.IO) {
        val album = song.album?.key().orEmpty()
        val artist = song.artist.key()
        if (artist.isBlank() || (album.isBlank() && song.title.key().isBlank())) return@withContext emptyList()
        val byRecording = album.isBlank()
        val path = if (byRecording) "https://musicbrainz.org/ws/2/recording/" else "$releases/"
        val term = if (byRecording) "recording:\"${song.title.key()}\"" else "release:\"$album\""
        val formats = if (byRecording) "" else " AND (format:CD OR format:DVD OR format:\"DVD-Video\" OR format:\"DVD-Audio\" OR format:\"Enhanced CD\" OR format:SACD)"
        val target = path.toHttpUrl().newBuilder().addQueryParameter("fmt","json")
            .addQueryParameter("limit", "60").addQueryParameter("query", "$term AND artist:\"$artist\"$formats").build()
        val json = read(context, target)
        val results = if (byRecording) json.objects("recordings").filter { it.sameTrack(song) }
            .flatMap { it.objects("releases") } else json.objects("releases")
        val expected = (song.album.orEmpty() + " " + song.title).tags()
        results.mapNotNull { entry ->
            val id = entry.field("id")
            val name = entry.field("title")
            val group = entry.optJSONObject("release-group")
            val notes = listOf(entry.field("disambiguation"), group?.field("disambiguation").orEmpty(),
                group?.optJSONArray("secondary-types")?.toString().orEmpty()).joinToString(" ")
            val discs = entry.discs()
            if (discs.isEmpty() || !id.matches(validId) || name.isBlank() ||
                (!byRecording && (!entry.credit(artist) || name.key() != album)) ||
                !expected.containsAll((name + " " + notes).tags())) return@mapNotNull null
            Pressing(id, name, entry.field("date").take(4), entry.field("country"),
                discs.map { it.field("format") }.distinct().joinToString(" / "),
                entry.field("packaging"), entry.field("disambiguation"), entry.field("barcode"))
        }.distinctBy { it.id }.sortedBy { it.year.ifEmpty { "9999" } }
    }

    suspend fun open(context: Context, edition: Pressing, song: Track): SleeveArchive = withContext(Dispatchers.IO) {
        val url = "$releases/${edition.id}?inc=recordings+artist-credits&fmt=json".toHttpUrl()
        val release = read(context, url)
        val checked = release.field("id") == edition.id && release.field("title").key() == edition.name.key() &&
            release.discs().any { medium -> medium.objects("tracks").any { it.sameTrack(song) } }
        if (!checked) return@withContext SleeveArchive(false, emptyList())
        val archive = "https://coverartarchive.org/release/${edition.id}"
        val art = read(context, archive.toHttpUrl(), archive = true)
        val scans = art.objects("images").mapNotNull { photo ->
            val id = photo.field("id").toLongOrNull() ?: return@mapNotNull null
            if (!photo.optBoolean("approved")) return@mapNotNull null
            val tags = photo.optJSONArray("types")
            val faces = (0 until (tags?.length() ?: 0)).map { tags!!.optString(it) }
            PrintScan(faces, "$archive/$id-500.jpg")
        }
        SleeveArchive(true, scans)
    }

    // One in-flight lookup. Metadata remains usable offline; Coil handles image caching.
    private suspend fun read(context: Context, url: HttpUrl, archive: Boolean = false): JSONObject = lock.withLock {
        val dir = File(context.cacheDir, "disc-editions")
        val saved = File(dir, UUID.nameUUIDFromBytes(url.toString().toByteArray()).toString())
        val cached = runCatching { JSONObject(saved.readText()) }.getOrNull()
        if (cached != null && System.currentTimeMillis() - saved.lastModified() in 0..604800000L)
            return@withLock cached
        delay((nextCall - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
        val request = Request.Builder().url(url).header("Accept", "application/json")
            .header("User-Agent", "Astraly/0.0.5 ( https://github.com/AndrewDebug/Astraly-V2 )").build()
        nextCall = SystemClock.elapsedRealtime() + 1100L
        val raw = try {
            suspendCancellableCoroutine<String> { waiting ->
                val call = client.newCall(request)
                waiting.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(e)
                    override fun onResponse(call: Call, response: Response) {
                        val result = runCatching {
                            response.use {
                                if (archive && it.code == 404) return@use """{"images":[]}"""
                                if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                                val body = it.body ?: throw IOException()
                                if (body.source().request(3L * 1024 * 1024)) throw IOException()
                                body.string()
                            }
                        }
                        waiting.resumeWith(result)
                    }
                })
            }
        } catch (e: IOException) {
            if (e.message == "HTTP 503" || e.message == "HTTP 429") nextCall = SystemClock.elapsedRealtime() + 5000
            return@withLock cached ?: throw e
        }
        val value = JSONObject(raw)
        runCatching {
            dir.mkdirs()
            saved.writeText(raw)
            var bytes = 0L
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.forEachIndexed { i, f ->
                bytes += f.length()
                if (i >= 72 || bytes > 12L * 1024 * 1024) f.delete()
            }
        }
        value
    }
}
