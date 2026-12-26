package com.andrewdebug.astraly.data

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import kotlinx.serialization.Serializable
import org.json.JSONException
import kotlin.coroutines.resumeWithException
import kotlin.math.abs

@Serializable
internal data class Pressing(
    val id: String, val name: String, val year: String, val country: String,
    val format: String, val packageName: String, val note: String, val barcode: String,
    val groupId: String = "", val official: Boolean = false, val tracks: Int = 0,
    val groupTitle: String = "", val groupType: String = "",
    val formats: List<String> = emptyList()
) {
    val description get() = listOf(format, packageName, year, country, note, barcode)
        .filter { it.isNotBlank() }.joinToString(" · ")
}

@Serializable
internal data class PrintScan(val faces: List<String>, val url: String, val large: String = url, val caption: String = "",
    val original: String = large, val personal: Boolean = false, val discNumber: Int? = null, val designed: Boolean = false, val box: Int? = null, val material: Int? = null,
    val sourceEdition: String = "", val sourceLabel: String = "", val reported: List<String> = emptyList())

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
    val unavailable: Boolean = false, val packaging: String = "", val barcode: String = "",
    val detailsPending: Boolean = false, val artChecked: Long = 0
)

private val cdTypes = setOf("CD","ENHANCED CD","CD-R","HDCD","8CM CD","HYBRID SACD")
private val incompatible = Regex("""(?i)\b(vinyl|vinil|lp|gatefold|cassette|dvd|blu-ray|keep case|12 inch|7 inch)\b""")
private val oversized = Regex("""(?i)\b(box(?:ed)?(?: set)?|super deluxe|expanded|bonus disc|collector['’]?s edition)\b""")
private fun String.cdType() = trim().uppercase(Locale.ROOT) in cdTypes

// Old manifests only recorded the optical subset. Check the saved surfaces,
// detailed media and packaging too. Manual choices bypass this automatic policy.
internal fun Pressing.cdFor(album: String): Boolean {
    if (!formats.ifEmpty { format.split(" / ") }.all { it.cdType() }) return false
    if (incompatible.containsMatchIn("$packageName $note")) return false
    val variant = album.editionTag()
    val special = "$packageName $name $note"
    if (oversized.containsMatchIn(special) && !oversized.containsMatchIn(variant) && "deluxe" !in variant) return false
    if (Regex("""(?i)\bdeluxe\b""").containsMatchIn(special) && "deluxe" !in variant) return false
    return true
}

internal fun DiscEdition.cdFor(title: String) = pressing.cdFor(title) &&
    archive.media.all { it.format.cdType() } && !incompatible.containsMatchIn(archive.packaging) &&
    archive.scans.none { !it.personal && !it.designed && incompatible.containsMatchIn(it.caption) }

// Metadata only. The transport, credentials and caches for playable media are never used.
internal object PhysicalEditions {
    private const val releases = "https://musicbrainz.org/ws/2/release"
    private val brain = ArtRequests(false)
    internal val artwork = ArtRequests(true)
    const val NEGATIVE_TTL = 12*60*60*1000L
    private const val AGENT = "Astraly/0.0.6 (https://github.com/AndrewDebug/Astraly-V2)"
    internal class Lookup(val trace: ArtTrace, val force: Boolean = false, val waiting: (String) -> Unit = {}) {
        var sample: (suspend (PrintScan,String) -> ScanFit?)? = null
    }
    private val weights = linkedMapOf("Medium" to 32,"Back" to 48,"Booklet" to 26,"Front" to 18,
        "Liner" to 9,"Left" to 5,"Right" to 5,"Tray" to 8)

    // A tag is only a lead. A validated scan earns the full weight, a
    // rejected crop earns nothing. Temporary failures stay undecided.
    suspend fun quality(context: Context, scans: List<PrintScan>, lookup: Lookup? = null): Int =
        withContext(Dispatchers.IO) {
            var score=0
            for ((role,weight) in weights) {
                var best=0
                for (scan in scans.filter { role in it.roles() }.sortedBy { it.faces.size }.take(4)) {
                    ensureActive()
                    val known = ScanNormalizer.known(context,scan,role)
                    val result = if (known!=null && lookup?.force!=true) known
                        else lookup?.sample?.invoke(scan,role) ?: known
                    val value = when {
                        result==null -> if ("Medium" in scan.faces && scan.roles().size>1) weight/4 else weight*2/3
                        !result.accepted -> 0
                        else -> weight + if (minOf(result.w,result.h)>=700) 2 else 0
                    }
                    best=maxOf(best,value)
                    if (best>=weight) break
                }
                score+=best
            }
            score
        }

    private val validId = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
    private val marks = Regex("\\p{M}+")
    private val punctuation = Regex("[^\\p{L}\\p{N}]+")
    private val editions = Regex("""\b(remaster(?:ed|izad[oa])?|deluxe(?: box set)?|anniversary|expanded|special edition|bonus track version|collector ?s edition)\b""")
    private fun String.variants() = editions.findAll(key()).map {
        when {
            it.value.startsWith("remaster") -> "remaster"
            it.value.startsWith("deluxe") -> "deluxe"
            it.value.startsWith("collector") -> "collector"
            else -> it.value
        }
    }.toSet()
    private val versions = Regex("\\b(live|ao vivo|acoustic|acustic[oa]|remix|unplugged)\\b")
    private fun String.key() = Normalizer.normalize(this, Normalizer.Form.NFD)
        .lowercase(Locale.ROOT).replace(marks, "").replace(punctuation, " ").trim()
    private fun String.tags() = versions.findAll(key()).map { it.value }.toSet() + variants()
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
    private fun String.baseTitle() = canonicalTitle().key()
    private fun JSONObject.credits() = objects("relations").mapNotNull {
        val party = (it.optJSONObject("artist") ?: it.optJSONObject("place"))?.field("name")
            ?.takeIf(String::isNotBlank) ?: return@mapNotNull null
        val attrs = it.optJSONArray("attributes")
        val roles = if (attrs == null) "" else (0 until attrs.length()).joinToString { i -> attrs.optString(i) }
        listOf(it.field("type"), roles, party).filter(String::isNotBlank).joinToString(" · ")
    }.distinct()

    private val mediaSuffix = Regex("""\s*(?:\(|\[)(?:official\s+)?(?:audio|music video|video|lyric video|lyrics?|visuali[sz]er)(?:\)|\])\s*$""",RegexOption.IGNORE_CASE)
    private fun String.artistKey() = replace(Regex("""(?i)\s*[-–—]\s*(topic|tópico)\s*$"""),"").key()
    fun reusable(record: DiscRecord, vault: DiscVault): DiscEdition? {
        val name = record.reference()?.album?.takeIf { it.isNotBlank() } ?: return null
        val identity = record.identity()
        val artist = identity.primary.creditKey().takeIf { it.isNotBlank() } ?: return null
        val album = name.canonicalTitle().mediaKey()
        if (album.isEmpty()) return null
        val variants = name.editionTag()
        val candidates = vault.selections.filter { (id,item) ->
            id != record.key && id !in vault.personal && id !in vault.manualOnly &&
                !(record.key.startsWith("album:") && id.startsWith("album:")) &&
                item.artist.creditKey() == artist && item.album.canonicalTitle().mediaKey() == album &&
                item.pressing.official && item.pressing.groupId.matches(validId) && item.cdFor(name) &&
                item.archive.scans.isNotEmpty() && item.archive.artChecked > 0 &&
                (item.album.editionTag() == variants ||
                    item.album.editionTag().isEmpty() && item.pressing.name.editionTag().isEmpty() &&
                        (item.pressing.name+" "+item.pressing.note).variants().isEmpty())
        }
        // Never cross an ambiguous release-group boundary offline.
        if (candidates.values.map { it.pressing.groupId }.distinct().size != 1) return null
        val exact = candidates.filterValues { it.album.editionTag() == variants }
        val pool = exact.ifEmpty { candidates }
        val manual = pool.filterKeys { it !in vault.automatic }
        val pick = manual.ifEmpty { pool }.values.distinctBy { it.pressing.id }.singleOrNull() ?: return null
        return pick.copy(artist=record.artist,album=name,conventional=pick.conventional || exact.isEmpty(),
            archive=pick.archive.copy(matches=false,media=pick.archive.media.map { medium ->
                medium.copy(tracks=medium.tracks.map { it.copy(playableId=null) })
            }))
    }

    private fun String.trackKey() = replace(mediaSuffix,"").canonicalTitle().replace('×','x').key()
    private fun JSONObject.sameTrack(song: Track): Boolean {
        val recording = optJSONObject("recording") ?: this
        val title = field("title").ifBlank { recording.field("title") }
        val ms = optLong("length").takeIf { it > 0 } ?: recording.optLong("length")
        return (title.trackKey() == song.title.trackKey() || title.trackKey() == song.title.trackKey().removePrefix(song.artist.artistKey() + " ")) && (credit(song.artist.artistKey()) || recording.credit(song.artist.artistKey())) &&
            (song.durationMs <= 0 || ms <= 0 || abs(ms - song.durationMs) <= 4000L) &&
            song.title.canonicalTitle().tags() == (recording.field("title").canonicalTitle() + " " +
                recording.field("disambiguation")).let { it.tags() - it.variants() }
    }

    private fun JSONObject.pressing(groupId: String = ""): Pressing? {
        val discs = discs()
        if (discs.isEmpty() || !field("id").matches(validId) || field("title").isBlank()) return null
        return Pressing(field("id"),field("title"),field("date").take(4),field("country"),
            discs.map { it.field("format") }.distinct().joinToString(" / "), field("packaging"),
            field("disambiguation"),field("barcode"),optJSONObject("release-group")?.field("id") ?: groupId,
            field("status").equals("Official",true),discs.sumOf { it.optInt("track-count") },
            optJSONObject("release-group")?.field("title").orEmpty(),
            optJSONObject("release-group")?.field("primary-type").orEmpty(),
            objects("media").map { it.field("format") })
    }

    private suspend fun query(context: Context, type: String, term: String, offset: Int, count: Int, lookup: Lookup?) =
        read(context,"https://musicbrainz.org/ws/2/$type/".toHttpUrl().newBuilder()
            .addQueryParameter("fmt","json").addQueryParameter("query",term)
            .addQueryParameter("limit",count.toString()).addQueryParameter("offset",offset.toString()).build(), lookup, "MusicBrainz · $type · $offset")

    // A recording search can return only a handful of nested releases, often digital.
    // Use it to establish a release group. Look up the physical pressings separately.
    private suspend fun groupsFor(context: Context, song: Track, lookup: Lookup?): List<Pair<String,String>> {
        val artist = song.artist.artistKey()
        val track = song.title.trackKey().removePrefix("$artist ")
        if (track.isBlank() || artist.isBlank()) return emptyList()
        val base = "recording:\"$track\" AND artist:\"$artist\""
        val ms = song.durationMs
        val terms = buildList {
            if (ms > 0) add("$base AND dur:[${(ms-6000).coerceAtLeast(0)} TO ${ms+6000}]")
            add("$base AND primarytype:album AND format:cd AND status:official")
        }
        for (term in terms) {
            val results = query(context,"recording",term,0,36,lookup).objects("recordings")
                .filter { it.sameTrack(song) }
                .flatMap { it.objects("releases") }
                .filter { it.field("status").equals("Official",true) }
                .mapNotNull { it.optJSONObject("release-group") }
                .filter { it.field("primary-type") == "Album" && validId.matches(it.field("id")) }
                .filter {
                    val extra = it.optJSONArray("secondary-types")?.toString()?.key().orEmpty()
                    "compilation" !in extra && ("live" !in extra || song.title.tags().any { tag -> tag=="live" || tag=="ao vivo" })
                }
                .map { it.field("id") to it.field("title") }
                .distinctBy { it.first }
            if (results.isNotEmpty()) return results
        }
        return emptyList()
    }

    suspend fun search(context: Context, song: Track, offset: Int = 0, barcode: String = "", lookup: Lookup? = null): Pair<List<Pressing>, Boolean> = withContext(Dispatchers.IO) {
        val album = song.album?.baseTitle().orEmpty()
        val artist = song.artist.artistKey()
        val code = barcode.takeIf { it.matches(Regex("[0-9]{8,14}")) }
        if (artist.isBlank() && code == null) return@withContext emptyList<Pressing>() to false
        val groups = if (code == null && album.isBlank()) groupsFor(context,song,lookup) else emptyList()
        if (code == null && album.isBlank() && groups.isEmpty()) return@withContext emptyList<Pressing>() to false
        val clause = when {
            code != null -> "barcode:$code"
            groups.isNotEmpty() -> groups.take(3).joinToString(" OR ","(",")") { "rgid:${it.first}" }
            else -> "release:\"$album\" AND artist:\"$artist\""
        }
        val formats = " AND (format:CD OR format:DVD OR format:\"DVD-Video\" OR format:\"DVD-Audio\" OR format:\"Enhanced CD\" OR format:SACD)"
        val json = query(context,"release",if (code != null) clause else clause + formats,offset,60,lookup)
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

    // A shortened name alone never authorizes a match. Require independent
    // recording evidence and an unambiguous official album group.
    private suspend fun resolveGroup(context: Context, record: DiscRecord, song: Track, lookup: Lookup): String? {
        val title = song.album?.baseTitle().orEmpty()
        val artist = song.artist.artistKey()
        if (artist.isEmpty()) return null
        val exact = if (title.isEmpty()) emptyList() else search(context,song,lookup=lookup).first
            .filter { it.official && it.groupId.matches(validId) && it.groupType=="Album" && it.groupTitle.baseTitle()==title }
            .map { it.groupId }.distinct()
        exact.singleOrNull()?.let { return it }
        val direct = if (title.isEmpty()) emptyList() else query(context,"release-group",
            "releasegroup:\"$title\" AND artist:\"$artist\" AND primarytype:album",0,24,lookup)
            .objects("release-groups").filter { it.credit(artist) && it.field("title").baseTitle()==title &&
                validId.matches(it.field("id")) && it.field("primary-type")=="Album" }
            .map { it.field("id") }.distinct()
        if (exact.isEmpty()) direct.singleOrNull()?.let { return it }
        // Punctuation such as a hyphen may be indexed as one word or two.
        // Only exact token agreement with the credited artist can resolve it.
        if (direct.isEmpty() && exact.isEmpty() && title.length>=6 && ' ' in title) {
            val words = title.split(' ').filter { it.length>2 }.distinct().take(5)
            if (words.size>=2) {
                val terms = words.joinToString(" AND ") { "releasegroup:$it" }
                val broad = query(context,"release-group","$terms AND artist:\"$artist\" AND primarytype:album",0,32,lookup)
                val same = broad.objects("release-groups").filter { it.credit(artist) &&
                    it.field("primary-type")=="Album" && it.field("id").matches(validId) &&
                    it.field("title").baseTitle().replace(" ","")==title.replace(" ","") }
                if (broad.optInt("count")<=32) same.singleOrNull()?.let { return it.field("id") }
            }
        }
        val votes = mutableMapOf<String,Int>()
        var supported=false
        val originals = (listOf(song)+record.songs).distinctBy { it.id }.take(3)
        for (track in originals) {
            if (track.artist.artistKey()!=artist) continue
            val matches = groupsFor(context,track,lookup).filter { (id,name) ->
                val base = name.baseTitle()
                val shortened = title.length>=8 && title.contains(' ') &&
                    (base.startsWith("$title ") || (base.length>=8 && title.startsWith("$base ")))
                val repeated = title==track.title.trackKey() && track.albumId.isNullOrBlank()
                (title.isBlank() || base==title || shortened || repeated) &&
                    (exact.isEmpty() || id in exact) && (direct.isEmpty() || id in direct)
            }
            for ((id,_) in matches) votes[id]=(votes[id] ?: 0)+1
            if (matches.size==1 && (track.durationMs>0 || title.isEmpty() || matches.first().second.baseTitle()==title)) supported=true
            if (matches.size==1 && (track.durationMs>0 || matches.first().second.baseTitle()==title ||
                    title.isEmpty() || votes.getValue(matches.first().first)>=2)) {
                if (votes.size==1 || votes.getValue(matches.first().first)>=2) break
            }
        }
        val most = votes.values.maxOrNull() ?: return null
        if (!supported && most<2) return null
        return votes.filterValues { it==most }.keys.singleOrNull()
    }

    suspend fun discover(context: Context, record: DiscRecord, lookup: Lookup,
        failedBacks: Set<String> = emptySet(), pinned: Pressing? = null,
        alternatives: MutableList<DiscEdition> = mutableListOf(),
        provisional: suspend (DiscEdition) -> Unit = {}): DiscEdition? = withContext(Dispatchers.IO) {
        val song = record.reference() ?: return@withContext null
        val trace = lookup.trace
        trace.note("Consulta","${song.artist} · ${song.album ?: "pela faixa " + song.title}")
        val started = SystemClock.elapsedRealtime()
        val group = pinned?.groupId?.takeIf { it.matches(validId) } ?: resolveGroup(context,record,song,lookup)
        trace.note("Identificação","%d ms".format(SystemClock.elapsedRealtime()-started))
        trace.note("releaseGroupId",group ?: "Grupo não confirmado")
        if (group==null) return@withContext null
        val artist = song.artist.artistKey()
        val expected = (song.title+" "+song.album.orEmpty()).tags()
        val requested = song.album.orEmpty()
        val variants = requested.editionTag().variants()
        val required = requested.canonicalTitle().tags() - requested.variants()
        data class Candidate(val pressing: Pressing, val tier: Int, val rank: Int)
        val ranked = mutableListOf<Candidate>()
        var offset = 0
        var total = 0
        var backs = 0
        val passed = IntArray(5)
        val fields = listOf("id","title","media[].format","artist-credit[].name / artist.name","status Official")
        do {
            val batch = read(context, "$releases?release-group=$group&limit=100&fmt=json&inc=media+artist-credits&offset=$offset".toHttpUrl(),
                lookup, "MusicBrainz · grupo · $offset")
            val rows = batch.objects("releases")
            for (row in rows) {
                total++
                val art = row.optJSONObject("cover-art-archive")
                val back = art?.optBoolean("back") == true
                if (back) backs++
                val credit = row.credit(artist)
                val checks = booleanArrayOf(validId.matches(row.field("id")),row.field("title").isNotBlank(),
                    row.discs().isNotEmpty(),credit,row.field("status").equals("Official",true))
                checks.forEachIndexed { i, ok -> if (ok) passed[i]++ }
                val p = row.pressing(group) ?: continue
                if (!credit || !p.official || art?.optBoolean("artwork") != true) continue
                if (!p.cdFor(requested)) continue
                val tags = (p.name+" "+p.note).tags()
                val kind = (p.name+" "+p.note).variants()
                // A conventional jacket is allowed only inside the confirmed group,
                // never across live/studio, acoustic, remix or different album titles.
                if (p.groupId != group || !(tags-kind).containsAll(required) || !expected.containsAll(tags-kind)) continue
                val tier = when {
                    requested.isNotBlank() && p.name.baseTitle() != requested.baseTitle() -> continue
                    variants.isEmpty() && kind.isEmpty() -> 0
                    variants.isEmpty() && kind == setOf("remaster") -> 1
                    variants.isEmpty() -> continue
                    kind == variants && p.name.key() == requested.key() -> 0
                    kind == variants -> 1
                    kind.isEmpty() && pinned == null -> 2
                    else -> continue
                }
                if (pinned!=null && tags!=(pinned.name+" "+pinned.note).tags()) continue
                if (pinned != null && (p.format != pinned.format ||
                        (pinned.tracks>0 && p.tracks>0 && p.tracks!=pinned.tracks))) continue
                val score = (if (p.packageName.contains("jewel",true)) 24 else 0) +
                    (if (p.formats.size == 1) 22 else -12 * p.formats.size) +
                    (if (p.year.isNotBlank() && p.year in requested.editionTag()) 20 else 0) +
                    (if (p.packageName.isNotBlank() && !p.packageName.equals("Other",true)) 3 else 0) +
                    (if (back) 60 else 0) + (if (art.optBoolean("front")) 35 else 0) +
                    art.optInt("count").coerceIn(0,8) +
                    (if (p.year == record.year && p.year.isNotBlank()) 12 else 0) +
                    (if (p.tracks == record.songs.size && record.ordered) 25 else 0)
                ranked += Candidate(p,tier,score)
            }
            trace.note("Edições", "$total de ${batch.optInt("release-count",total)} · $backs com back · ${ranked.size} compatíveis com arte")
            trace.note("pressing() / credit()", fields.mapIndexed { i,f -> "$f   ✓ ${passed[i]}   × ${total-passed[i]}" }.joinToString("\n"))
            offset += rows.size
        } while (rows.isNotEmpty() && offset < minOf(300,batch.optInt("release-count")))
        trace.note("Catálogo","%d ms · %d candidatas".format(SystemClock.elapsedRealtime()-started,ranked.size))
        val ordered = ranked.sortedWith(compareBy<Candidate> { it.tier }.thenByDescending { it.rank }
            .thenBy { it.pressing.year.ifEmpty { "9999" } }).distinctBy { it.pressing.id }
        var best: DiscEdition? = null
        var transient: IOException? = null
        var top = Int.MIN_VALUE
        var acceptedTier = Int.MAX_VALUE
        val attempts = IntArray(3)
        for ((p,tier,_) in ordered) {
            ensureActive()
            if (tier > acceptedTier) break
            if (p.id in failedBacks || attempts[tier]++ >= 6) continue
            val archive = try { art(context,p,lookup) }
            catch (busy: ArtBusy) {
                trace.note("Espera", "${busy.provider} · ${busy.waitMs} ms")
                if (best == null) throw busy
                transient = busy
                break
            } catch (error: IOException) {
                transient = error
                continue
            }
            if (archive.scans.none { it.roles().isNotEmpty() }) continue
            val option = DiscEdition(p,archive,record.artist,record.title,conventional=tier == 2)
            if (!option.cdFor(requested)) continue
            if (alternatives.isEmpty()) trace.note("Primeiro manifesto","%d ms".format(SystemClock.elapsedRealtime()-started))
            alternatives += option
            val quality = quality(context,archive.scans,lookup)
            if (quality == 0) continue
            val score = quality +
                (if (p.year==record.year && p.year.isNotBlank()) 4 else 0) +
                (if (record.ordered && p.tracks==record.songs.size) 9 else 0)
            // Rank before publication. Once visible, keep the pressing and
            // its packaging stable even if a later scan has a higher score.
            if (pinned==null && best==null || pinned?.id==p.id) {
                best = option
                if (pinned == null) provisional(option)
                acceptedTier = tier
                top = score
            }
            trace.note("Compatibilidade · ${p.id}","$score pontos · ${archive.scans.flatMap { it.roles() }.distinct().joinToString()}")
            if (pinned == null && best != null && (top>=78 || alternatives.size>=3)) break
            if (alternatives.size>=6 && top>=78) break
        }
        if (best == null && transient != null) throw transient
        if (transient != null) best = best?.let { it.copy(archive=it.archive.copy(artChecked=0)) }
        trace.note("Comparação", "${alternatives.size} manifestos com arte · melhor pontuação ${top.coerceAtLeast(0)}")
        best
    }

    // The release manifest is independently displayable, even when track verification is offline.
    suspend fun details(context: Context, edition: Pressing, record: DiscRecord, art: SleeveArchive,
        lookup: Lookup): SleeveArchive = withContext(Dispatchers.IO) {
        require(edition.id.matches(validId))
        val include = "recordings+artist-credits+release-groups+labels+genres+artist-rels+place-rels+url-rels+recording-level-rels"
        val release = read(context, "$releases/${edition.id}?inc=$include&fmt=json".toHttpUrl(),lookup,"MusicBrainz · detalhes")
        if (release.field("id") != edition.id || release.field("title").key() != edition.name.key())
            return@withContext art
        val group = release.optJSONObject("release-group")
        val note = release.field("disambiguation")
        val actual = (edition.name + " " + note + " " + group?.optJSONArray("secondary-types").toString().orEmpty()).tags()
        val songs = record.songs
        val song = record.reference() ?: return@withContext art
        val expected = (song.album.orEmpty() + " " + song.title).tags()
        val compatible = (song.album.isNullOrBlank() || song.album.baseTitle() == edition.name.baseTitle() ||
            (edition.groupId.isNotBlank() && group?.field("id")==edition.groupId)) &&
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
        // A release-group suggestion supplies artwork only. Track mapping and manual
        // adoption still require confirmation against the actual recordings.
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
        art.copy(matches=verified,media=media,labels=labels,credits=release.credits(),genres=genres,
            date=release.field("date"),group=group?.field("title").orEmpty(),packaging=release.field("packaging"),
            barcode=release.field("barcode"),detailsPending=false)
    }

    suspend fun art(context: Context, edition: Pressing, lookup: Lookup): SleeveArchive = withContext(Dispatchers.IO) {
        require(edition.id.matches(validId))
        val archive = "https://coverartarchive.org/release/${edition.id}"
        val key = "CAA · ${edition.id}"
        val art = read(context,archive.toHttpUrl(),lookup,key,edition.id)
        val scans = art.objects("images").mapNotNull { photo ->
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
                val candidate = try { value.toHttpUrl() } catch (_: IllegalArgumentException) { return null }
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
        lookup.trace.note("Artes · ${edition.id}",scans.flatMap { it.faces }.distinct().joinToString().ifEmpty { "Nenhuma aprovada" })
        SleeveArchive(false,scans,detailsPending=true,artChecked=art.optLong("_checked",System.currentTimeMillis()))
    }

    private const val JSON_LIMIT = 3L*1024*1024
    private fun parse(raw: String, id: String?): JSONObject {
        val obj = try { JSONObject(raw) } catch (bad: JSONException) { throw IOException("JSON inválido",bad) }
        if (id != null && (obj.field("release").trimEnd('/').substringAfterLast('/') != id ||
            obj.optJSONArray("images") == null)) throw IOException("Manifesto incompatível")
        return obj
    }

    private fun JSONObject.hasBack() = objects("images").any {
        it.optBoolean("approved") && (it.optBoolean("back") ||
            it.optJSONArray("types")?.let { a -> (0 until a.length()).any { i -> a.optString(i)=="Back" } } == true)
    }

    private suspend fun read(context: Context, url: HttpUrl, lookup: Lookup?, key: String, id: String? = null): JSONObject {
        val provider = if (id != null) artwork else brain
        return provider.forUrl(url) { readOnce(context,url,lookup,key,id,provider) }
    }

    private suspend fun readOnce(context: Context, url: HttpUrl, lookup: Lookup?, key: String,
        id: String?, provider: ArtRequests): JSONObject {
        val dir = File(context.cacheDir, "disc-editions")
        val saved = File(dir, UUID.nameUUIDFromBytes(url.toString().toByteArray()).toString())
        val cached = if (lookup?.force == true || !saved.isFile) null else try {
            parse(saved.readText(),id)
        } catch (_: IOException) { null }
        val negative = id != null && cached != null && !cached.hasBack()
        val incomplete = id != null && cached != null && !cached.objects("images").any {
            it.optBoolean("approved") && it.optJSONArray("types")?.toString()?.contains("Medium")==true
        }
        val emptySearch = id == null && cached!=null && (cached.optInt("count",-1)==0 ||
            cached.optInt("release-count",-1)==0)
        val ttl = if (negative || incomplete || emptySearch) NEGATIVE_TTL else 604800000L
        val stamp = saved.lastModified()
        if (cached != null && System.currentTimeMillis() - stamp in 0 until ttl) {
            val status = if (negative) "HIT_NEG" else "HIT_POS"
            lookup?.trace?.note(key,"$status · ${saved.length()} B · ${cached.optString("_status","200")} no cache")
            return cached.put("_checked",stamp)
        }
        val probe = ArtProbe(lookup?.trace,key)
        val request = Request.Builder().url(url).header("Accept","application/json").header("User-Agent",AGENT)
            .tag(ArtProbe::class.java,probe).build()
        val raw: String
        val value: JSONObject
        try {
            raw = resumeArt(lookup?.trace,key,lookup?.waiting ?: {}) { provider.serial {
                suspendCancellableCoroutine { waiting ->
                    val call = provider.client.newCall(request)
                    waiting.invokeOnCancellation { call.cancel() }
                    call.enqueue(object : Callback {
                        override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(e)
                        override fun onResponse(call: Call, response: Response) {
                            try {
                                val text = response.use {
                                    if (id != null && it.code == 404)
                                        return@use """{"release":"$id","images":[],"_status":404}"""
                                    if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                                    val body = it.body ?: throw IOException("Sem conteúdo")
                                    if (body.source().request(JSON_LIMIT+1)) throw IOException("JSON acima de 3 MiB")
                                    body.string()
                                }
                                waiting.resumeWith(Result.success(text))
                            } catch (cancel: CancellationException) { waiting.cancel(cancel) }
                            catch (error: Exception) { waiting.resumeWithException(error) }
                        }
                    })
                }
            } }
            currentCoroutineContext().ensureActive()
            value = parse(raw,id)
        } catch (cancel: CancellationException) {
            probe.finish("SKIPPED_TRANSIENT · cancelada")
            throw cancel
        } catch (error: IOException) {
            val reason = if (error is ArtBusy) "${error.provider} · ${error.waitMs} ms" else error.javaClass.simpleName
            val offline = cached != null && (!negative || cached.objects("images").isNotEmpty())
            probe.finish("SKIPPED_TRANSIENT · $reason" + if (offline) " · cópia anterior" else "")
            if (offline) return requireNotNull(cached).put("_checked",stamp)
            throw error
        }
        probe.finish("MISS")
        currentCoroutineContext().ensureActive()
        try {
            dir.mkdirs()
            val tmp = File.createTempFile("art-",".part",dir)
            try {
                tmp.writeText(raw)
                currentCoroutineContext().ensureActive()
                tmp.renameTo(saved)
            } finally { tmp.delete() }
            var bytes = 0L
            dir.listFiles()?.filterNot { it.name.endsWith(".part") }?.sortedByDescending { it.lastModified() }?.forEachIndexed { i,f ->
                bytes += f.length()
                if (i >= 112 || bytes > 20L*1024*1024) f.delete()
            }
        } catch (_: IOException) { lookup?.trace?.note("Armazenamento","Sem espaço para o cache ou erro de gravação") }
        return value
    }
}
