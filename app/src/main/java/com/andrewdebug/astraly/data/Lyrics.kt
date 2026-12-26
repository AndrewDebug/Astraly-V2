package com.andrewdebug.astraly.data

import java.text.Normalizer
import kotlin.math.abs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class WordCue(val at: Long, val through: Int, val end: Long? = null, val syllable: Boolean = false, val from: Int? = null)

@Serializable
internal data class Verse(
    val text: String, val at: Long? = null, val end: Long? = null,
    val words: List<WordCue> = emptyList(),
    val backing: List<Verse> = emptyList(), val opposite: Boolean = false,
    val translation: String? = null, val romanization: String? = null
)

@Serializable
internal data class Lyrics(val lines: List<Verse>, val sourceId: Long = 0,
    val source: LyricSource = LyricSource.LRCLIB, val credits: List<String> = emptyList()
) {
    val detail: Int get() = when {
        lines.any { it.words.any { cue -> cue.syllable } || it.backing.any { b -> b.words.any { cue -> cue.syllable } } } -> 3
        lines.any { it.words.isNotEmpty() || it.backing.any { b -> b.words.isNotEmpty() } } -> 2
        synced -> 1
        else -> 0
    }
    fun badge(estimated: Boolean): String {
        val provider = if (source == LyricSource.AMLL) "AMLL TTML" else source.title
        val timing = if (estimated) "Sincronização estimada" else syncLabel(detail)
        return "$provider · $timing"
    }

    // The same LRCLIB record can be edited. Include both text and all original cues.
    fun revision(): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(Json.encodeToString(serializer(), this).toByteArray())
        .joinToString("") { "%02x".format(it) }

    val synced get() = lines.firstOrNull()?.at != null

    // Upper bound also works before the first line and after a backward seek.
    fun previousAt(ms: Long): Int {
        if (!synced) return -1
        var low = 0
        var high = lines.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (requireNotNull(lines[mid].at) <= ms) low = mid + 1 else high = mid
        }
        return low - 1
    }

    fun indexAt(ms: Long): Int {
        val index = previousAt(ms)
        val end = lines.getOrNull(index)?.end
        return if (end != null && ms >= end) -1 else index
    }
}

internal fun syncLabel(detail: Int) = when (detail) {
    3 -> "Sílaba"
    2 -> "Palavra"
    1 -> "Linha"
    else -> "Sem sincronização"
}

private val token = Regex("""\S+""")

// Presentation only. Neither the cache nor the calibration hash sees inferred cues.
internal fun Lyrics.estimateWords(durationMs: Long): Lyrics {
    if (source != LyricSource.LRCLIB || !synced || detail != 1) return this
    var changed = false
    val rendered = lines.mapIndexed { index, line ->
        val start = line.at ?: return@mapIndexed line
        val stop = minOf(line.end ?: durationMs, lines.getOrNull(index + 1)?.at ?: durationMs, durationMs)
        if (stop <= start) return@mapIndexed line
        val tokens = token.findAll(line.text).toList()
        if (tokens.isEmpty() || stop - start < tokens.size) return@mapIndexed line
        // Keep short words audible, leave space after punctuation and allow sustained vowels.
        // Units are relative. Only unusually long unmarked gaps get a silent tail.
        val weights = IntArray(tokens.size)
        val pauses = IntArray(tokens.size)
        var units = 0L
        for ((i, match) in tokens.withIndex()) {
            val word = match.value.trimEnd('"', '\'', '”', '’', ')', ']')
            val length = word.count { it.isLetterOrDigit() }.coerceIn(1, 20)
            weights[i] = 3 + length + if (word.endsWith('…') || word.endsWith("...")) 4 else 0
            if (i < tokens.lastIndex) pauses[i] = when (word.lastOrNull()) {
                '.', '!', '?', '…' -> 5
                ',', ':', ';', '–', '—' -> 3
                else -> 0
            }
            units += weights[i] + pauses[i]
        }
        val span = stop - start
        val limit = (units * 105L + 1400L).coerceAtLeast(4200L)
        val sung = if (line.end == null && span - limit >= 2500L) limit else span
        val stretch = ((sung - units * 58L).coerceAtLeast(0) / 3).coerceAtMost(1600L)
        val flexible = (sung - tokens.size - stretch).coerceAtLeast(0)
        var elapsed = 0L
        var cursor = start
        val cues = tokens.mapIndexed { i, match ->
            elapsed += weights[i]
            val end = if (i == tokens.lastIndex) start + sung
                else start + i + 1 + flexible * elapsed / units
            val cue = WordCue(cursor, match.range.last + 1, end, from = match.range.first)
            elapsed += pauses[i]
            cursor = start + i + 1 + flexible * elapsed / units
            cue
        }
        changed = true
        line.copy(words = cues, end = if (sung < span) start + sung else line.end)
    }
    return if (changed) copy(lines = rendered) else this
}

// LRCLIB uses positive ids. Imports use a negative 60-bit digest. AMLL has 53-bit ids.
internal const val MAX_AMLL_ID = 9_007_199_254_740_991L
internal val Long.amllId: Long? get() =
    if (this > Long.MIN_VALUE && this <= Long.MIN_VALUE + MAX_AMLL_ID) this - Long.MIN_VALUE else null
internal val Long.isImport: Boolean get() = this < 0 && amllId == null

internal data class LyricOption(
    val record: LyricsRecord, val source: LyricSource, val detail: Int, val compatible: Boolean
) {
    val selection get() = if (source == LyricSource.AMLL) Long.MIN_VALUE + record.id else record.id
}

@Serializable
internal data class LyricsRecord(
    val trackName: String, val artistName: String, val albumName: String = "",
    val duration: Double, val instrumental: Boolean = false,
    val syncedLyrics: String? = null, val plainLyrics: String? = null,
    val hasWordSync: Boolean = false, val lyricsfile: String? = null,
    val id: Long = 0, val hasSyncedLyrics: Boolean = false, val hasPlainLyrics: Boolean = false
)

private val separators = Regex("""[^\p{L}\p{N}]+""")
private val mediaLabel = Regex("""(?i)\s*[\[(](?:official\s+)?(?:music video|audio|video|lyric video|lyrics|visualizer)[\])]\s*$""")
private val version = Regex("""\b(live|ao vivo|en vivo|acoustic|acustic[oa]|remaster\w*|unplugged|demo|remix|edit|karaoke|instrumental)\b""")
private val marks = Regex("""\p{M}+""")
private fun String.unaccented() = Normalizer.normalize(this, Normalizer.Form.NFD).replace(marks, "")
private fun String.normal() = lowercase().unaccented().replace(separators, " ").trim()
private fun String.artistName() = removeSuffix(" - Topic").trim()
private fun String.songName(artist: String): String {
    val name = replace(mediaLabel, "").trim()
    val prefix = name.substringBefore(" - ")
    return if (" - " in name && prefix.normal() == artist.artistName().normal()) name.substringAfter(" - ").trim() else name
}

internal data class LyricsQuery(val id: String, val title: String, val artist: String, val album: String, val seconds: Int, val selection: Long = 0) {
    // Always send the original identity first. Strip only presentation labels for the retry.
    fun cleaned() = copy(title = title.songName(artist), artist = artist.artistName())
    fun supplemental() = cleaned().let { clean ->
        val canonical = clean.copy(title = clean.title.canonicalTitle(), album = album.canonicalTitle())
        if (canonical != clean) canonical else clean.copy(
            title = clean.title.unaccented(), artist = clean.artist.unaccented(), album = album.unaccented())
    }.takeIf { it != this && it.title.isNotBlank() && it.artist.isNotBlank() }

    fun exact(record: LyricsRecord) = artist.artistName().equals(record.artistName.artistName(), true) &&
        title.songName(artist).equals(record.trackName.songName(record.artistName), true) &&
        (album.isBlank() || album.trim().equals(record.albumName.trim(), true))

    // Duration metadata is often rounded to whole seconds. Prefer the same second
    // before considering a more detailed but less certain recording.
    fun distance(record: LyricsRecord) = abs(record.duration - seconds)
    fun near(record: LyricsRecord) = distance(record) <= 1.0

    fun matches(record: LyricsRecord): Boolean {
        if (!record.duration.isFinite() || record.duration <= 0 || distance(record) > 2 || seconds < 60 && !near(record)) return false
        return matchesMetadata(record)
    }

    fun acceptsLabels(titles: List<String>, artists: List<String>): Boolean =
        (titles.isEmpty() || titles.any { it.songName(artist).canonicalTitle().normal() == title.songName(artist).canonicalTitle().normal() }) &&
            (artists.isEmpty() || artists.any { it.artistName().normal() == artist.artistName().normal() })

    fun matchesMetadata(record: LyricsRecord): Boolean {
        // A canonical retry still requires the recorded title and matching version evidence.
        if (!acceptsLabels(listOf(record.trackName), listOf(record.artistName))) return false
        val candidate = record.trackName.editionTag()
        if (candidate.isNotEmpty() && candidate != title.editionTag()) return false
        if (selection > 0 && record.id != selection) return false
        if (album.isNotBlank()) {
            if (album.normal() == record.albumName.normal()) return true
            if (album.canonicalTitle().normal() == record.albumName.canonicalTitle().normal() &&
                (record.albumName.editionTag().isEmpty() || record.albumName.editionTag() == album.editionTag())) return true
            // Manual selection may cross releases of a studio recording, never editions.
            if (selection == 0L || version.containsMatchIn((title.songName(artist) + " " + album + " " + record.albumName).normal())) return false
        }
        val tags = version.findAll(title.songName(artist).normal()).map { it.value }.toSet()
        if (version.findAll(record.albumName.normal()).any { it.value !in tags }) return false
        val years = Regex("""\b(?:19|20)\d{2}\b""")
        return tags.isEmpty() || years.findAll(record.albumName).all { it.value in title }
    }

    companion object {
        fun from(track: Track, duration: Long): LyricsQuery? {
            val artist = track.artist.trim()
            val title = track.title.trim()
            val seconds = (duration + 500L) / 1000
            if (artist.normal().isEmpty() || title.normal().isEmpty() || seconds !in 1L..3600L) return null
            return LyricsQuery(track.id, title, artist, track.album.orEmpty().trim(), seconds.toInt())
        }
    }
}

internal object LyricsParser {
    private val time = Regex("""\[(\d{1,3}):([0-5]\d)(?:[.:](\d{1,3}))?]""")
    private val wordTime = Regex("""<(\d{1,3}):([0-5]\d)(?:[.:](\d{1,3}))?>""")
    private val shift = Regex("""(?i)\[offset:\s*([+-]?\d+)\s*]""")
    private fun millis(tag: MatchResult, offset: Long): Long {
        val (_, minutes, seconds, fraction) = tag.groupValues
        return ((minutes.toLong() * 60 + seconds.toLong()) * 1000 +
            fraction.padEnd(3, '0').toLong() - offset).coerceAtLeast(0)
    }

    fun parseLocal(text: String, query: LyricsQuery): Lyrics? {
        val labels = Regex("""(?im)^\s*\[(ti|ar):([^\]]+)]""").findAll(text)
            .groupBy({ it.groupValues[1].lowercase() }, { it.groupValues[2] })
        require(query.acceptsLabels(labels["ti"].orEmpty(), labels["ar"].orEmpty()))
        return parse(LyricsRecord(query.title, query.artist, duration = query.seconds.toDouble(), syncedLyrics = text),
            keepEnd = true)
    }

    fun parse(record: LyricsRecord, keepEnd: Boolean = false): Lyrics? {
        if (record.instrumental) return null
        val limit = (record.duration * 1000).toLong() + 2000
        val lrc = record.syncedLyrics.orEmpty()
        val offset = shift.find(lrc)?.groupValues?.get(1)?.toIntOrNull()?.toLong() ?: 0
        val lines = mutableListOf<Verse>()
        for (raw in lrc.lineSequence()) {
            val line = raw.trim().removePrefix("\uFEFF")
            var pos = 0
            val tags = mutableListOf<Long>()
            while (pos < line.length) {
                val tag = time.matchAt(line, pos) ?: break
                tags += millis(tag, offset)
                pos = tag.range.last + 1
                if (tags.size > 64) return null
            }
            if (tags.isEmpty()) continue
            val body = line.substring(pos).trim()
            val text = wordTime.replace(body, "").trimEnd()
            val words = mutableListOf<WordCue>()
            var removed = 0
            var start: Long? = null
            for (tag in wordTime.findAll(body)) {
                val through = (tag.range.first - removed).coerceAtMost(text.length)
                val next = millis(tag, offset)
                if (start != null && through > (words.lastOrNull()?.through ?: 0)) {
                    val end = if (keepEnd && next > start && next <= limit) next else null
                    words += WordCue(start, through, end)
                }
                start = next
                removed += tag.value.length
            }
            if (start != null && text.length > (words.lastOrNull()?.through ?: 0)) words += WordCue(start, text.length)
            if (keepEnd && tags.any { it > limit }) return null
            tags.forEach { at ->
                if (at <= limit) lines += Verse(text, at, words = words.takeIf {
                    tags.size == 1 && valid(it, at, limit)
                }.orEmpty())
            }
            if (lines.size > 4000) return null
        }
        // Lyricsfile words use absolute milliseconds. Only accept words that reconstruct
        // the exact line; unsupported YAML falls back to the provider's LRC.
        if (record.hasWordSync && !record.lyricsfile.isNullOrBlank()) {
            val detailed = wordLines(record.lyricsfile, limit)
            if (lines.isEmpty()) lines.addAll(detailed)
            else {
                val byText = detailed.groupBy { it.text }
                for ((i, line) in lines.withIndex()) {
                    val matching = byText[line.text]?.singleOrNull { abs(it.at!! - line.at!!) <= 10 }
                    if (matching != null) lines[i] = matching
                }
            }
        }
        if (lines.any { it.text.isNotBlank() }) {
            val ordered = lines.sortedBy { it.at }
            val verses = mutableListOf<Verse>()
            for (line in ordered) {
                if (line.text.isBlank()) {
                    val last = verses.lastOrNull() ?: continue
                    if (last.end == null && last.at!! < line.at!!) verses[verses.lastIndex] = last.copy(end = line.at)
                } else verses += line
            }
            return Lyrics(verses)
        }
        val plain = record.plainLyrics.orEmpty().trim().lineSequence().take(4001).map { Verse(it.trim()) }.toList()
        return if (plain.size <= 4000 && plain.any { it.text.isNotEmpty() }) Lyrics(plain) else null
    }

    private fun valid(words: List<WordCue>, at: Long, limit: Long) =
        words.isNotEmpty() && words.first().at >= at && words.last().at <= limit &&
            words.zipWithNext().all { (a, b) -> a.at <= b.at && a.through < b.through }

    // Read only flat text/time scalars in the Lyricsfile 1.0 block sequences.
    // No object construction, aliases, custom YAML tags or external references.
    private fun wordLines(yaml: String, limit: Long): List<Verse> {
        val result = mutableListOf<Verse>()
        var lineIndent = -1
        var inWords = false
        var text = ""
        var start: Long? = null
        var end: Long? = null
        var word = ""
        var wordStart: Long? = null
        val joined = StringBuilder()
        val words = mutableListOf<WordCue>()
        fun finishWord() {
            if (word.isNotEmpty()) {
                joined.append(word)
                words += WordCue(wordStart ?: -1, joined.length)
            }
            word = ""
            wordStart = null
        }
        fun finishLine() {
            finishWord()
            val at = start
            val until = end?.takeIf { at != null && it > at && it <= limit }
            if (at != null && at in 0..limit && text.isNotBlank() && text == joined.toString() &&
                valid(words, at, until ?: limit)) result += Verse(text, at, until, words.toList())
            text = ""
            start = null
            end = null
            inWords = false
            words.clear()
            joined.clear()
        }
        for (raw in yaml.lineSequence().dropWhile { it.trimEnd() != "lines:" }.drop(1)) {
            val row = raw.trim()
            if (row.isEmpty() || row.startsWith('#')) continue
            val indent = raw.indexOfFirst { !it.isWhitespace() }
            if (indent == 0 && !row.startsWith("- ")) break
            if (row.startsWith("- ")) {
                if (lineIndent < 0) lineIndent = indent
                if (indent == lineIndent) finishLine() else if (inWords) finishWord()
            }
            val key = row.removePrefix("- ").substringBefore(':')
            val value = row.substringAfter(':', "").trim()
            when (key) {
                "words" -> inWords = true
                "start_ms" -> if (inWords) wordStart = value.toLongOrNull() else start = value.toLongOrNull()
                "end_ms" -> if (!inWords) end = value.toLongOrNull()
                "text" -> {
                    val decoded = when {
                        value.startsWith("'") -> value.removeSurrounding("'").replace("''", "'")
                        value.startsWith('"') -> runCatching { Json.decodeFromString<String>(value) }.getOrDefault("")
                        else -> value
                    }
                    if (inWords) word = decoded else text = decoded
                }
            }
            if (result.size > 4000) return emptyList()
        }
        finishLine()
        return result
    }
}
