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
import kotlinx.serialization.Serializable
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlin.math.abs

@Serializable
internal data class Pressing(
    val id: String, val name: String, val year: String, val country: String,
    val format: String, val packageName: String, val note: String, val barcode: String
) {
    val description get() = listOf(format, packageName, year, country, note, barcode)
        .filter { it.isNotBlank() }.joinToString(" · ")
}

@Serializable
internal data class PrintScan(val faces: List<String>, val url: String, val large: String = url, val caption: String = "",
    val original: String = large, val personal: Boolean = false, val discNumber: Int? = null)

@Serializable
internal data class PressTrack(
    val number: String, val title: String, val recording: String, val playableId: String?,
    val credits: List<String>, val links: List<String>
)

@Serializable
internal data class Medium(val number: Int, val format: String, val title: String, val tracks: List<PressTrack>)

@Serializable
internal data class SleeveArchive(
    val matches: Boolean, val scans: List<PrintScan>, val media: List<Medium> = emptyList(),
    val labels: List<String> = emptyList(), val credits: List<String> = emptyList(),
    val genres: List<String> = emptyList(), val date: String = "", val group: String = "",
    val unavailable: Boolean = false, val packaging: String = "", val barcode: String = ""
)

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
    private val editionSuffix = Regex("""\s+(?:(?:19|20)\d{2} )?(?:remaster(?:ed)?|deluxe|expanded|special edition|anniversary|collector s edition|edition deluxe)\b.*""")
    private fun String.baseTitle() = key().replace(editionSuffix, "").trim().ifBlank { key() }
    private fun JSONObject.credits() = objects("relations").mapNotNull {
        val party = (it.optJSONObject("artist") ?: it.optJSONObject("place"))?.field("name")
            ?.takeIf(String::isNotBlank) ?: return@mapNotNull null
        val attrs = it.optJSONArray("attributes")
        val roles = if (attrs == null) "" else (0 until attrs.length()).joinToString { i -> attrs.optString(i) }
        listOf(it.field("type"), roles, party).filter(String::isNotBlank).joinToString(" · ")
    }.distinct()

    private fun JSONObject.sameTrack(song: Track): Boolean {
        val recording = optJSONObject("recording") ?: this
        val title = field("title").ifBlank { recording.field("title") }
        val ms = optLong("length").takeIf { it > 0 } ?: recording.optLong("length")
        return title.key() == song.title.key() && (credit(song.artist.removeSuffix(" - Topic").key()) || recording.credit(song.artist.removeSuffix(" - Topic").key())) &&
            (song.durationMs <= 0 || ms <= 0 || abs(ms - song.durationMs) <= 4000L) &&
            song.title.tags() == (recording.field("title") + " " + recording.field("disambiguation")).tags()
    }

    suspend fun search(context: Context, song: Track, offset: Int = 0, barcode: String = ""): Pair<List<Pressing>, Boolean> = withContext(Dispatchers.IO) {
        val album = song.album?.baseTitle().orEmpty()
        val artist = song.artist.removeSuffix(" - Topic").key()
        if (artist.isBlank() || (album.isBlank() && song.title.key().isBlank())) return@withContext emptyList<Pressing>() to false
        val exactCode = barcode.takeIf { it.matches(Regex("[0-9]{8,14}")) }
        val byRecording = album.isBlank() && exactCode == null
        val path = if (byRecording) "https://musicbrainz.org/ws/2/recording/" else "$releases/"
        val term = if (byRecording) "recording:\"${song.title.key()}\"" else "release:\"$album\""
        val formats = if (byRecording) "" else " AND (format:CD OR format:DVD OR format:\"DVD-Video\" OR format:\"DVD-Audio\" OR format:\"Enhanced CD\" OR format:SACD)"
        val target = path.toHttpUrl().newBuilder().addQueryParameter("fmt","json")
            .addQueryParameter("limit", "60").addQueryParameter("offset", offset.toString()).addQueryParameter("query", if (exactCode == null) "$term AND artist:\"$artist\"$formats" else "barcode:$exactCode").build()
        val json = read(context, target)
        val results = if (byRecording) json.objects("recordings").filter { it.sameTrack(song) }
            .flatMap { it.objects("releases") } else json.objects("releases")
        val expected = song.album.orEmpty().key()
        results.mapNotNull { entry ->
            val id = entry.field("id")
            val name = entry.field("title")
            val discs = entry.discs()
            if (discs.isEmpty() || !id.matches(validId) || name.isBlank() ||
                (exactCode != null && entry.field("barcode") != exactCode) ||
                (exactCode == null && !byRecording && (!entry.credit(artist) || name.baseTitle() != album))) return@mapNotNull null
            Pressing(id, name, entry.field("date").take(4), entry.field("country"),
                discs.map { it.field("format") }.distinct().joinToString(" / "),
                entry.field("packaging"), entry.field("disambiguation"), entry.field("barcode"))
        }.distinctBy { it.id }.sortedWith(compareBy<Pressing> { it.name.key() != expected }
            .thenBy { it.year.ifEmpty { "9999" } }) to (offset + 60 < json.optInt("count"))
    }

    suspend fun open(context: Context, edition: Pressing, songs: List<Track>, refreshArt: Boolean = false): SleeveArchive = withContext(Dispatchers.IO) {
        require(edition.id.matches(validId))
        val include = "recordings+artist-credits+release-groups+labels+genres+artist-rels+place-rels+url-rels+recording-level-rels"
        val release = read(context, "$releases/${edition.id}?inc=$include&fmt=json".toHttpUrl())
        if (release.field("id") != edition.id || release.field("title").key() != edition.name.key())
            return@withContext SleeveArchive(false, emptyList())
        val group = release.optJSONObject("release-group")
        val note = release.field("disambiguation")
        val actual = (edition.name + " " + note + " " + group?.optJSONArray("secondary-types").toString().orEmpty()).tags()
        val song = songs.firstOrNull() ?: return@withContext SleeveArchive(false, emptyList())
        val expected = (song.album.orEmpty() + " " + song.title).tags()
        val compatible = song.album.isNullOrBlank() || (song.album.baseTitle() == edition.name.baseTitle() &&
            actual.all { it in expected } && expected.all { it in actual || it in song.title.tags() })
        val videos = Regex("""https://(?:www\.)?(?:youtube\.com/watch\?v=|youtu\.be/)[a-zA-Z0-9_-]{11}""")
        val media = release.discs().mapIndexed { index, disc ->
            Medium(disc.optInt("position", index + 1), disc.field("format"), disc.field("title"),
                disc.objects("tracks").map { row ->
                    val recording = row.optJSONObject("recording") ?: row
                    val match = songs.singleOrNull { row.sameTrack(it) }
                    val links = recording.objects("relations").mapNotNull {
                        it.optJSONObject("url")?.field("resource")?.takeIf(videos::matches)
                    }
                    PressTrack(row.field("number"), row.field("title").ifBlank { recording.field("title") },
                        recording.field("id"), match?.id, recording.credits(), links)
                })
        }
        // A labelled alternate may be inspected, but only a recording-compatible
        // release can supply the artwork for playback or the virtual shelf.
        val tracks = media.flatMap { it.tracks }
        val matched = tracks.mapNotNull { it.playableId }.distinct()
        val verified = compatible && song.id in matched &&
            (songs.size == 1 || matched.size * 2 >= songs.size)
        val labels = release.objects("label-info").mapNotNull { row ->
            val name = row.optJSONObject("label")?.field("name").orEmpty()
            listOf(name, row.field("catalog-number")).filter(String::isNotBlank)
                .joinToString(" · ").ifBlank { null }
        }
        val genres = (release.objects("genres") + group?.objects("genres").orEmpty())
            .filter { it.optInt("count") > 0 }.map { it.field("name") }.distinct()
        val archive = "https://coverartarchive.org/release/${edition.id}"
        val art = try { read(context, archive.toHttpUrl(), archive = true, refresh = refreshArt) }
            catch (_: IOException) { null }
        val validated = art?.takeIf {
            it.field("release").trimEnd('/').substringAfterLast('/') == edition.id
        }
        val scans = validated?.objects("images").orEmpty().mapNotNull { photo ->
            val id = photo.field("id").toLongOrNull() ?: return@mapNotNull null
            if (!photo.optBoolean("approved")) return@mapNotNull null
            val tags = photo.optJSONArray("types")
            val caption = photo.field("comment")
            val faces = buildSet<String> {
                if (tags != null) for (i in 0 until tags.length()) add(tags.optString(i))
                if (photo.optBoolean("front")) add("Front")
                if (photo.optBoolean("back")) add("Back")
                // An unspecified spine can be examined in the gallery, but has no implied side.
                if ("Spine" in this && "Back" !in this && "Front" !in this) {
                    when (caption.lowercase(Locale.ROOT).trim()) {
                        "left spine", "spine left", "lombada esquerda" -> add("Left")
                        "right spine", "spine right", "lombada direita" -> add("Right")
                        else -> Unit
                    }
                }
            }.toList()
            fun asset(value: String): String? {
                val candidate = runCatching { value.toHttpUrl() }.getOrNull() ?: return null
                val path = candidate.pathSegments
                if (candidate.host != "coverartarchive.org" || path.size != 3 ||
                    path[0] != "release" || path[1] != edition.id ||
                    path[2].takeWhile(Char::isDigit) != id.toString()) return null
                return candidate.newBuilder().scheme("https").build().toString()
            }
            val sizes = photo.optJSONObject("thumbnails")
            val original = asset(photo.field("image")) ?: "$archive/$id"
            val thumb = sizes?.let { asset(it.field("500")) ?: asset(it.field("large")) }
            val high = sizes?.let { asset(it.field("1200")) }
            val number = Regex("""(?i)\b(?:disc|cd|dvd|disco|medium)\s*#?\s*(\d+)\b""")
                .find(caption)?.groupValues?.get(1)?.toIntOrNull()
            PrintScan(faces, thumb ?: high ?: original, high ?: original, caption, original, discNumber = number)
        }
        SleeveArchive(verified, scans, media, labels, release.credits(), genres,
            release.field("date"), group?.field("title").orEmpty(), art == null || (validated == null && art.has("release")), release.field("packaging"), release.field("barcode"))
    }

    // One in-flight lookup. Metadata remains usable offline; Coil handles image caching.
    private suspend fun read(context: Context, url: HttpUrl, archive: Boolean = false, refresh: Boolean = false): JSONObject = lock.withLock {
        val dir = File(context.cacheDir, "disc-editions")
        val saved = File(dir, UUID.nameUUIDFromBytes(url.toString().toByteArray()).toString())
        val cached = runCatching { JSONObject(saved.readText()) }.getOrNull()
        if (!refresh && cached != null && System.currentTimeMillis() - saved.lastModified() in 0..604800000L)
            return@withLock cached
        delay((nextCall - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
        val request = Request.Builder().url(url).header("Accept", "application/json")
            .header("User-Agent", "Astraly/0.0.6 ( https://github.com/AndrewDebug/Astraly-V2 )").build()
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
