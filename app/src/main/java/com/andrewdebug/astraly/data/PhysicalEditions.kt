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
    val format: String, val packageName: String, val note: String, val barcode: String,
    val groupId: String = "", val official: Boolean = false, val tracks: Int = 0,
    val groupTitle: String = "", val groupType: String = ""
) {
    val description get() = listOf(format, packageName, year, country, note, barcode)
        .filter { it.isNotBlank() }.joinToString(" · ")
}

@Serializable
internal data class PrintScan(val faces: List<String>, val url: String, val large: String = url, val caption: String = "",
    val original: String = large, val personal: Boolean = false, val discNumber: Int? = null, val designed: Boolean = false, val box: Int? = null, val material: Int? = null)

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

    private val mediaSuffix = Regex("""\s*(?:\(|\[)(?:official\s+)?(?:audio|music video|video|lyric video|lyrics?|visuali[sz]er)(?:\)|\])\s*$""",RegexOption.IGNORE_CASE)
    private fun String.trackKey() = replace(mediaSuffix,"").replace('×','x').key()
    private fun JSONObject.sameTrack(song: Track): Boolean {
        val recording = optJSONObject("recording") ?: this
        val title = field("title").ifBlank { recording.field("title") }
        val ms = optLong("length").takeIf { it > 0 } ?: recording.optLong("length")
        return (title.trackKey() == song.title.trackKey() || title.trackKey() == song.title.trackKey().removePrefix(song.artist.removeSuffix(" - Topic").key() + " ")) && (credit(song.artist.removeSuffix(" - Topic").key()) || recording.credit(song.artist.removeSuffix(" - Topic").key())) &&
            (song.durationMs <= 0 || ms <= 0 || abs(ms - song.durationMs) <= 4000L) &&
            song.title.tags() == (recording.field("title") + " " + recording.field("disambiguation")).tags()
    }

    private fun JSONObject.pressing(groupId: String = ""): Pressing? {
        val discs = discs()
        if (discs.isEmpty() || !field("id").matches(validId) || field("title").isBlank()) return null
        return Pressing(field("id"),field("title"),field("date").take(4),field("country"),
            discs.map { it.field("format") }.distinct().joinToString(" / "), field("packaging"),
            field("disambiguation"),field("barcode"),optJSONObject("release-group")?.field("id") ?: groupId,
            field("status").equals("Official",true),discs.sumOf { it.optInt("track-count") },
            optJSONObject("release-group")?.field("title").orEmpty(),
            optJSONObject("release-group")?.field("primary-type").orEmpty())
    }

    private suspend fun query(context: Context, type: String, term: String, offset: Int, count: Int) =
        read(context,"https://musicbrainz.org/ws/2/$type/".toHttpUrl().newBuilder()
            .addQueryParameter("fmt","json").addQueryParameter("query",term)
            .addQueryParameter("limit",count.toString()).addQueryParameter("offset",offset.toString()).build())

    // A recording search can return only a handful of nested releases, often digital.
    // Use it to establish a release group. Look up the physical pressings separately.
    private suspend fun groupsFor(context: Context, song: Track): List<Pair<String,String>> {
        val artist = song.artist.removeSuffix(" - Topic").key()
        val track = song.title.trackKey().removePrefix("$artist ")
        if (track.isBlank() || artist.isBlank()) return emptyList()
        val base = "recording:\"$track\" AND artist:\"$artist\""
        val ms = song.durationMs
        val terms = buildList {
            if (ms > 0) add("$base AND dur:[${(ms-6000).coerceAtLeast(0)} TO ${ms+6000}]")
            add("$base AND primarytype:album AND format:cd AND status:official")
        }
        for (term in terms) {
            val results = query(context,"recording",term,0,36).objects("recordings")
                .filter { it.sameTrack(song) }
                .flatMap { it.objects("releases") }
                .filter { it.field("status").equals("Official",true) }
                .mapNotNull { it.optJSONObject("release-group") }
                .filter { it.field("primary-type") == "Album" && validId.matches(it.field("id")) }
                .filter {
                    val extra = it.optJSONArray("secondary-types")?.toString()?.key().orEmpty()
                    "compilation" !in extra && ("live" !in extra || "live" in song.title.tags())
                }
                .map { it.field("id") to it.field("title") }
                .distinctBy { it.first }
            if (results.isNotEmpty()) return results
        }
        return emptyList()
    }

    suspend fun search(context: Context, song: Track, offset: Int = 0, barcode: String = ""): Pair<List<Pressing>, Boolean> = withContext(Dispatchers.IO) {
        val album = song.album?.baseTitle().orEmpty()
        val artist = song.artist.removeSuffix(" - Topic").key()
        val code = barcode.takeIf { it.matches(Regex("[0-9]{8,14}")) }
        if (artist.isBlank() && code == null) return@withContext emptyList<Pressing>() to false
        val groups = if (code == null && album.isBlank()) groupsFor(context,song) else emptyList()
        if (code == null && album.isBlank() && groups.isEmpty()) return@withContext emptyList<Pressing>() to false
        val clause = when {
            code != null -> "barcode:$code"
            groups.isNotEmpty() -> groups.take(3).joinToString(" OR ","(",")") { "rgid:${it.first}" }
            else -> "release:\"$album\" AND artist:\"$artist\""
        }
        val formats = " AND (format:CD OR format:DVD OR format:\"DVD-Video\" OR format:\"DVD-Audio\" OR format:\"Enhanced CD\" OR format:SACD)"
        val json = query(context,"release",if (code != null) clause else clause + formats,offset,60)
        val expected = song.album.orEmpty().key()
        val found = json.objects("releases").mapNotNull { entry ->
            val item = entry.pressing() ?: return@mapNotNull null
            if (code != null) return@mapNotNull item.takeIf { it.barcode == code }
            if (!entry.credit(artist)) return@mapNotNull null
            item.takeIf { if (groups.isNotEmpty()) groups.any { it.first == item.groupId } else item.name.baseTitle() == album }
        }.distinctBy { it.id }.sortedWith(compareByDescending<Pressing> { it.official }
            .thenBy { it.name.key() != expected }.thenBy { it.year.ifEmpty { "9999" } })
        found to (offset + 60 < json.optInt("count"))
    }

    suspend fun discover(context: Context, record: DiscRecord): DiscEdition? = withContext(Dispatchers.IO) {
        val song = record.reference() ?: return@withContext null
        val candidates = if (song.album.isNullOrBlank()) emptyList()
            else search(context,song).first.filter { it.official && it.groupId.matches(validId) }
        // A release titled "Load" also exists in the single group "Mama Said".
        // Rank album groups by their own names before resolving a pressing.
        val albums = candidates.filter { it.groupType == "Album" && it.groupTitle.baseTitle() == song.album?.baseTitle() }
        val groups = when {
            albums.isNotEmpty() -> albums.map { it.groupId }.distinct()
            candidates.isEmpty() -> groupsFor(context,song).map { it.first }
            else -> candidates.filter { it.groupTitle.baseTitle() == song.album?.baseTitle() }.map { it.groupId }.distinct()
        }
        if (groups.size != 1) return@withContext null // ambiguous album: ask the listener
        val group = groups.first()
        val artist = song.artist.removeSuffix(" - Topic").key()
        val expected = (song.title+" "+song.album.orEmpty()).tags()
        val ranked = linkedMapOf<String,Int>()
        val candidatesById = candidates.filter { it.groupId == group }.associateBy { it.id }.toMutableMap()
        var offset = 0
        do {
            val batch = try {
                read(context,"$releases?release-group=$group&status=official&inc=media+artist-credits&limit=80&offset=$offset&fmt=json".toHttpUrl())
            } catch (error: IOException) {
                if (candidatesById.isEmpty() || error is Busy) throw error
                break
            }
            for (row in batch.objects("releases")) {
                val p = row.pressing(group) ?: continue
                if (!p.official || !row.credit(artist)) continue
                val art = row.optJSONObject("cover-art-archive") ?: continue
                candidatesById[p.id] = p
                ranked[p.id] = (if (art.optBoolean("back")) 1000 else 0) +
                    (if (art.optBoolean("front")) 35 else 0) + art.optInt("count").coerceIn(0,30)
            }
            offset += 80
        } while (offset < minOf(160, batch.optInt("release-count")) && ranked.values.none { it >= 1000 })
        val ordered = candidatesById.values.filter {
            val tags = (it.name+" "+it.note).tags()
            tags.all { tag -> tag in expected } &&
                (song.album.isNullOrBlank() || song.album.baseTitle() == it.name.baseTitle())
        }.sortedWith(compareByDescending<Pressing> {
            (ranked[it.id] ?: 0) + (if (it.year == record.year && it.year.isNotBlank()) 12 else 0) +
                (if (it.tracks == record.songs.size && record.ordered) 25 else 0)
        }.thenBy { it.year.ifEmpty { "9999" } })
        var best: DiscEdition? = null
        for (p in ordered.take(4)) {
            val archive = try { open(context,p,record) } catch (error: IOException) {
                if (error is Busy) throw error
                continue
            }
            if (archive.unavailable) throw IOException("Arquivo ocupado")
            if (!archive.matches || archive.scans.isEmpty()) continue
            val option = DiscEdition(p,archive)
            if (archive.scans.any { "Back" in it.faces }) return@withContext option
            if (best == null) best = option
        }
        best
    }

    suspend fun open(context: Context, edition: Pressing, record: DiscRecord, refreshArt: Boolean = false): SleeveArchive = withContext(Dispatchers.IO) {
        require(edition.id.matches(validId))
        val include = "recordings+artist-credits+release-groups+labels+genres+artist-rels+place-rels+url-rels+recording-level-rels"
        val release = read(context, "$releases/${edition.id}?inc=$include&fmt=json".toHttpUrl())
        if (release.field("id") != edition.id || release.field("title").key() != edition.name.key())
            return@withContext SleeveArchive(false, emptyList())
        val group = release.optJSONObject("release-group")
        val note = release.field("disambiguation")
        val actual = (edition.name + " " + note + " " + group?.optJSONArray("secondary-types").toString().orEmpty()).tags()
        val songs = record.songs
        val song = record.reference() ?: return@withContext SleeveArchive(false, emptyList())
        val expected = (song.album.orEmpty() + " " + song.title).tags()
        val compatible = (song.album.isNullOrBlank() || song.album.baseTitle() == edition.name.baseTitle()) &&
            (edition.groupId.isBlank() || group?.field("id") == edition.groupId) &&
            actual.all { it in expected } && expected.all { it in actual || it in song.title.tags() }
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
        val verified = compatible && if (songs.size == 1) song.id in matched
            else matched.size >= 2 && matched.size * 3 >= songs.size * 2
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
    private class Busy(val cooldown: Long) : IOException()
    private suspend fun read(context: Context, url: HttpUrl, archive: Boolean = false, refresh: Boolean = false): JSONObject {
        repeat(3) { n ->
            try { return retrieve(context, url, archive, refresh) }
            catch (e: Busy) {
                if (n == 2 || e.cooldown > 15000L) throw e
                delay(maxOf(e.cooldown, 2400L shl n))
            }
        }
        throw IOException()
    }
    private suspend fun retrieve(context: Context, url: HttpUrl, archive: Boolean = false, refresh: Boolean = false): JSONObject = lock.withLock {
        val dir = File(context.cacheDir, "disc-editions")
        val saved = File(dir, UUID.nameUUIDFromBytes(url.toString().toByteArray()).toString())
        val cached = runCatching { JSONObject(saved.readText()) }.getOrNull()
        if (!refresh && cached != null && System.currentTimeMillis() - saved.lastModified() in 0..604800000L)
            return@withLock cached
        val wait = nextCall - SystemClock.elapsedRealtime()
        if (wait > 15000L) return@withLock cached ?: throw Busy(wait)
        delay(wait.coerceAtLeast(0L))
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
                                if (it.code == 503 || it.code == 429) throw Busy(
                                    (it.header("Retry-After")?.toLongOrNull() ?: 5L).coerceIn(2,86400)*1000L)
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
            if (e is Busy) nextCall = SystemClock.elapsedRealtime() + e.cooldown
            return@withLock cached ?: throw e
        }
        val value = JSONObject(raw)
        runCatching {
            dir.mkdirs()
            saved.writeText(raw)
            var bytes = 0L
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.forEachIndexed { i, f ->
                bytes += f.length()
                if (i >= 112 || bytes > 20L * 1024 * 1024) f.delete()
            }
        }
        value
    }
}
