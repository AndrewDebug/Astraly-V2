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

internal enum class Subject { TRACK, ALBUM, ARTIST }

// IDs are scoped. The synthetic connect: key is for the UI and local lyric
// calibration only. Never promote it to either provider's content ID.
internal data class MediaIdentity(
    val kind: Subject, val title: String, val artist: String, val album: String? = null,
    val albumArtist: String? = null, val duration: Long? = null, val number: Long? = null,
    val year: String? = null, val provider: String? = null, val externalId: String? = null,
    val nativeId: String? = null, val isrc: String? = null, val group: String? = null,
    val pressing: String? = null
) {
    val canonical = if (kind == Subject.ARTIST) title else title.canonicalTitle()
    val variant = if (kind == Subject.ARTIST) "" else title.editionTag()
    private val credits = artist.split(featuring)
    val primary = credits.first().trim()
    val guests = credits.drop(1)
    val label get() = if (kind == Subject.ARTIST) title else "$title · $artist"
    val query get() = if (kind == Subject.ARTIST) artist else "$title $artist".trim()
    val valid get() = title.isNotBlank() && primary.isNotBlank()
    fun matches(actual: MediaIdentity): Boolean {
        if (!valid || !actual.valid) return false
        if (kind == Subject.ARTIST) return primary.creditKey() == actual.primary.creditKey()
        if (kind == Subject.ALBUM) return primary.creditKey() == (actual.albumArtist ?: actual.primary).creditKey() &&
            actual.album?.canonicalTitle()?.mediaKey() == canonical.mediaKey() && variant == actual.album?.editionTag()
        if (isrc != null && actual.isrc != null && isrc != actual.isrc) return false
        if (primary.creditKey() != actual.primary.creditKey() || guests.map { it.creditKey() } != actual.guests.map { it.creditKey() } ||
            canonical.mediaKey() != actual.canonical.mediaKey() || variant != actual.variant) return false
        if (duration != null && actual.duration != null && abs(duration - actual.duration) > 4000L) return false
        if (album != null && (actual.album?.canonicalTitle()?.mediaKey() != album.canonicalTitle().mediaKey() ||
                album.editionTag() != actual.album?.editionTag())) return false
        return true
    }
}

internal fun Track.identity() = MediaIdentity(Subject.TRACK,title,artist,album,
    duration=durationMs.takeIf { it > 0 },nativeId=id.takeUnless { it.startsWith("connect:") })
internal fun DiscRecord.identity(edition: DiscEdition? = null) =
    MediaIdentity(Subject.ALBUM,title,artist,album=title,albumArtist=artist,
        year=year.ifBlank { null },nativeId=route,group=edition?.pressing?.groupId,pressing=edition?.pressing?.id)
