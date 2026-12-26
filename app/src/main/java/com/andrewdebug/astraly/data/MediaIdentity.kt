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

// Playback evidence only. Keep catalogue resolution, physical editions
// and the lookup of transport IDs on their stricter matching rules.
private val remasterYear = Regex("""\b(?:19|20)\d{2}\b""")
private fun String.playbackKey() = mediaKey().replace("…","...").replace(" - ", "-")
private fun compatibleEdition(left: String, right: String): Boolean {
    if (left == right || left.isEmpty() || right.isEmpty()) return true
    if ("remaster" !in left || "remaster" !in right) return false
    val a = remasterYear.find(left)?.value
    val b = remasterYear.find(right)?.value
    return a == null || b == null || a == b
}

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

    fun confirmsPlayback(actual: MediaIdentity): Boolean {
        if (!valid || !actual.valid || actual.kind != Subject.TRACK) return false
        val credit = primary.creditKey()
        if (credit.isBlank()) return false
        if (kind == Subject.ARTIST) return credit == actual.primary.creditKey()
        if (kind == Subject.ALBUM) {
            val release = actual.album ?: return false
            return credit == (actual.albumArtist ?: actual.primary).creditKey() &&
                canonical.playbackKey() == release.canonicalTitle().playbackKey() &&
                compatibleEdition(variant,release.editionTag())
        }

        // Only compare provider IDs within their own namespace. A strong ID
        // can explain missing context, never a conflicting title or artist.
        val sameProvider = provider != null && provider == actual.provider
        val compareIds = sameProvider && externalId != null && actual.externalId != null
        val compareIsrc = isrc != null && actual.isrc != null
        if (compareIsrc && isrc != actual.isrc) return false
        if (compareIds && externalId != actual.externalId && !compareIsrc) return false
        if (credit != actual.primary.creditKey() || canonical.playbackKey() != actual.canonical.playbackKey() ||
            !compatibleEdition(variant,actual.variant)) return false
        val difference = if (duration != null && actual.duration != null) abs(duration - actual.duration) else null
        if (difference != null && difference > 4000L) return false
        val sameId = compareIds || compareIsrc
        val sameAlbum = album != null && actual.album != null &&
            album.canonicalTitle().playbackKey() == actual.album.canonicalTitle().playbackKey() &&
            compatibleEdition(album.editionTag(),actual.album.editionTag())
        if (!sameId && album != null && actual.album != null && !sameAlbum) return false
        if (guests.isNotEmpty() && actual.guests.isNotEmpty() &&
            guests.map { it.creditKey() }.toSet() != actual.guests.map { it.creditKey() }.toSet()) return false
        return guests.isEmpty() == actual.guests.isEmpty() || difference != null || sameId || sameAlbum
    }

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
