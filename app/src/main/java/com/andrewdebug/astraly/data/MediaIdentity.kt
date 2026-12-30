package com.andrewdebug.astraly.data

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

// Normalize only a complete qualifier at the end. In particular never strip
// arbitrary parenthetical text, recording dates, venues, mixes or "live".
private const val qualifier = """(?:(?:(?:19|20)\d{2}\s+)?(?:digital(?:ly)?\s+)?remaster(?:ed|izad[oa])?(?:\s+(?:19|20)\d{2})?|(?:\d{1,3}(?:st|nd|rd|th)?\s+)?anniversary(?:\s+edition)?|(?:super\s+)?deluxe(?:\s+(?:edition|box set))?|expanded(?:\s+edition)?|special edition|collector['’]?s edition|bonus track version|official (?:audio|(?:music )?video))"""
private val suffix = Regex("""(?i)\s*(?:\(\s*$qualifier\s*\)|\[\s*$qualifier\s*]|\s+[-–—:]\s*$qualifier|\s+$qualifier)\s*$""")
private val space = Regex("""\s+""")
private val topic = Regex("""(?i)\s+[-–—]\s+(?:topic|tópico)$""")
private val featuring = Regex("""(?i)\s+(?:feat\.?|ft\.?|featuring)\s+""")

internal fun String.canonicalTitle(): String {
    var name = trim()
    while (true) {
        val next = name.replace(suffix,"").trimEnd()
        if (next.isEmpty() || next == name) return name
        name = next
    }
}
internal fun String.mediaKey() = Normalizer.normalize(trim(), Normalizer.Form.NFC)
    .lowercase(Locale.ROOT).replace(space, " ").replace('’','\'').replace('–','-').replace('—','-')
internal fun String.creditKey() = trim().replace(topic,"").mediaKey()
internal fun String.editionTag() = trim().removePrefix(canonicalTitle()).mediaKey()
    .replace(Regex("""[^\p{L}\p{N}]+""")," ").trim().replace("remastered","remaster")
    .replace(Regex("""\bofficial (?:audio|(?:music )?video)\b"""),"").trim()

// Artwork uses canonicalTitle. Transport never discards a musical qualifier.
// Punctuation and localized presentation wrappers may differ across catalogues.
private val presentation = Regex("""(?i)\s*(?:[-–—:]\s*)?[\[(]?official (?:audio|(?:music )?video)[\])]?$""")
private val versionWords = Regex("""(?i)\b(?:alternate (?:lyrics|take)|original (?:lyrics|version)|demo|live|acoustic|instrumental|remix|radio edit|extended version|remaster(?:ed)?|deluxe|anniversary)\b""")
private fun String.playbackKey() = mediaKey().replace(presentation,"").replace("…","...")
    .replace(Regex("""\bremastered\b"""),"remaster")
    .replace(Regex("""[\[\](){}]|\s+-\s+""")," ").replace(space," ").trim()
private fun String.releaseKey() = canonicalTitle().playbackKey()+"|"+editionTag()

internal enum class Evidence(val label: String) {
    CONFLICT("Incompatível"), UNKNOWN("Dados insuficientes"), METADATA("Metadados compatíveis"),
    RELEASE("Faixa e álbum compatíveis"), IDENTIFIED("Identificador e metadados compatíveis");
    val accepted get() = this!=CONFLICT && this!=UNKNOWN
}

internal enum class Subject { TRACK, ALBUM, ARTIST }

// IDs are scoped. The synthetic connect: key is for the UI and local lyric
// calibration only. Never promote it to either provider's content ID.
internal data class MediaIdentity(
    val kind: Subject, val title: String, val artist: String, val album: String? = null,
    val albumArtist: String? = null, val duration: Long? = null, val number: Long? = null,
    val year: String? = null, val provider: String? = null, val externalId: String? = null,
    val nativeId: String? = null, val isrc: String? = null, val group: String? = null,
    val pressing: String? = null, val disc: Long? = null, val nativeAlbum: String? = null
) {
    val canonical = if (kind == Subject.ARTIST) title else title.canonicalTitle()
    val variant = if (kind == Subject.ARTIST) "" else title.editionTag()
    private val credits = artist.split(featuring)
    val primary = credits.first().trim()
    val guests = credits.drop(1)
    val label get() = if (kind == Subject.ARTIST) title else "$title · $artist"
    val query get() = when(kind) {
        Subject.ARTIST -> artist
        Subject.ALBUM -> "$title $artist".trim()
        Subject.TRACK -> listOfNotNull(title,artist,album?.takeUnless { it.isBlank() || it==title }).joinToString(" ")
    }
    val recording get() = title.playbackKey()
    val composition get() = canonical.substringBefore(" (").substringBefore(" [").substringBefore(" - ").playbackKey()
    val version get() = title.takeIf { versionWords.containsMatchIn(it) } ?: variant.ifBlank { null }
    val release get() = album?.releaseKey()
    val summary get() = listOfNotNull(label,album?.takeIf { kind==Subject.TRACK },year).joinToString(" · ")
    val valid get() = title.isNotBlank() && primary.isNotBlank()

    // Missing fields, new artwork and edition suffixes are not track changes.
    fun differentContent(actual: MediaIdentity): Boolean {
        if (!valid || !actual.valid) return false
        return when (kind) {
            Subject.ARTIST -> primary.creditKey() != actual.primary.creditKey()
            Subject.ALBUM -> actual.album?.canonicalTitle()?.playbackKey()?.let { it != canonical.playbackKey() } == true
            Subject.TRACK -> canonical.playbackKey() != actual.canonical.playbackKey() ||
                primary.creditKey() != actual.primary.creditKey()
        }
    }

    fun evidence(actual: MediaIdentity): Evidence {
        if (!valid || !actual.valid || actual.kind!=Subject.TRACK) return Evidence.UNKNOWN
        if (provider!=null && actual.provider!=null && provider!=actual.provider) return Evidence.CONFLICT
        val credit=primary.creditKey()
        if (kind==Subject.ALBUM) {
            if (credit!=(actual.albumArtist ?: actual.primary).creditKey()) return Evidence.CONFLICT
            val name=actual.album ?: return Evidence.UNKNOWN
            return if (title.releaseKey()==name.releaseKey()) Evidence.RELEASE else Evidence.CONFLICT
        }
        if (credit!=actual.primary.creditKey()) return Evidence.CONFLICT
        if (kind==Subject.ARTIST) return Evidence.METADATA
        val comparable=provider!=null && provider==actual.provider && externalId!=null && actual.externalId!=null
        val codes=isrc!=null && actual.isrc!=null
        if (comparable && externalId!=actual.externalId || codes && isrc!=actual.isrc) return Evidence.CONFLICT
        if (recording!=actual.recording || variant!=actual.variant) return Evidence.CONFLICT
        if (release!=null && actual.release!=null && release!=actual.release) return Evidence.CONFLICT
        if (number!=null && actual.number!=null && number!=actual.number ||
            disc!=null && actual.disc!=null && disc!=actual.disc ||
            year!=null && actual.year!=null && year!=actual.year) return Evidence.CONFLICT
        val timed=duration!=null && actual.duration!=null
        if (duration!=null && actual.duration!=null && abs(duration-actual.duration)>4000) return Evidence.CONFLICT
        if (guests.isNotEmpty() && actual.guests.isNotEmpty() &&
            guests.map { it.creditKey() }.toSet()!=actual.guests.map { it.creditKey() }.toSet()) return Evidence.CONFLICT
        if (album!=null && actual.album==null || albumArtist!=null && actual.albumArtist!=null &&
            albumArtist.creditKey()!=actual.albumArtist.creditKey()) return Evidence.UNKNOWN
        if (comparable || codes) return Evidence.IDENTIFIED
        if (album!=null && actual.album!=null) return Evidence.RELEASE
        return if (timed) Evidence.METADATA else Evidence.UNKNOWN
    }

    fun confirmsPlayback(actual: MediaIdentity) = evidence(actual).accepted

    // A reusable transport reference requires stronger evidence than a status update.
    fun matches(actual: MediaIdentity): Boolean = confirmsPlayback(actual) &&
        (kind!=Subject.TRACK || (album!=null || isrc!=null && actual.isrc==isrc ||
            provider!=null && provider==actual.provider && externalId!=null && externalId==actual.externalId) &&
            guests.map { it.creditKey() }==actual.guests.map { it.creditKey() })
}

internal fun Track.identity() = MediaIdentity(Subject.TRACK,title,artist,album,
    duration=durationMs.takeIf { it > 0 },nativeAlbum=albumId,nativeId=id.takeUnless { it.startsWith("connect:") })
internal fun DiscRecord.identity(edition: DiscEdition? = null) =
    MediaIdentity(Subject.ALBUM,title,artist,album=title,albumArtist=artist,
        year=year.ifBlank { null },nativeId=route,group=edition?.pressing?.groupId,pressing=edition?.pressing?.id)
