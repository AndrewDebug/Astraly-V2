package com.andrewdebug.astraly.data

import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import kotlin.math.roundToLong
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

internal enum class LyricSource(val title: String) {
    LOCAL("Arquivo local"), AMLL("AMLL TTML DB"), LRCLIB("LRCLIB")
}

internal data class LyricSources(
    val order: List<LyricSource> = listOf(LyricSource.AMLL, LyricSource.LOCAL, LyricSource.LRCLIB),
    val enabled: Set<LyricSource> = LyricSource.entries.toSet()
)

// Read the absolute clock times used by music TTML. Unsupported timing is never interpolated.
internal object TimedText {
    private fun clock(raw: String?): Long? {
        val value = raw?.trim() ?: return null
        val ms = when {
            value.endsWith("ms") -> value.dropLast(2).toDoubleOrNull()
            value.endsWith("s") -> value.dropLast(1).toDoubleOrNull()?.times(1000)
            else -> {
                val parts = value.split(':')
                if (parts.size !in 1..3) return null
                parts.fold(0.0) { t, part -> t * 60 + (part.toDoubleOrNull() ?: return null) } * 1000
            }
        }
        return ms?.takeIf { it in 0.0..86400000.0 }?.roundToLong()
    }

    private class Span(val name: String, val attrs: Map<String, String>) {
        val children = mutableListOf<Span>()
        val text = StringBuilder()
        val role = attrs["role"].orEmpty().substringAfterLast(':')
        val at = clock(attrs["begin"])
        val end = clock(attrs["end"]) ?: at?.let { start -> clock(attrs["dur"])?.plus(start) }
        fun body(): String {
            if (children.isNotEmpty()) return children.joinToString("") { it.body() }
            val raw = text.toString()
            return if (name != "br" && raw.isBlank() && ('\n' in raw || '\r' in raw)) "" else raw
        }

        fun verse(limit: Long, opposite: Boolean, vocal: Boolean = false): Verse? {
            val main = StringBuilder()
            val cues = mutableListOf<WordCue>()
            val voices = mutableListOf<Verse>()
            val translation = mutableListOf<String>()
            val roman = mutableListOf<String>()
            fun append(node: Span) {
                when (node.role) {
                    "x-bg", "background" -> if (!vocal) node.verse(limit, opposite, true)?.let(voices::add)
                    "x-translation", "translation" -> translation += node.body().trim()
                    "x-roman", "x-romanization", "transliteration" -> roman += node.body().trim()
                    else -> {
                        val before = main.length
                        val count = cues.size
                        if (node.children.isEmpty()) main.append(node.body()) else node.children.forEach(::append)
                        val start = node.at
                        if (start != null && count == cues.size && main.length > before &&
                            main.substring(before).isNotBlank()) {
                            val syllable = node.role in setOf("syllable", "x-syllable") ||
                                node.attrs["unit"] == "syllable" || node.attrs.containsKey("syllable")
                            cues += WordCue(start, main.length, node.end, syllable, before)
                        }
                    }
                }
            }
            children.forEach(::append)
            if (main.isBlank() || main.length > 4096) return null
            val start = at ?: cues.firstOrNull()?.at
            val until = end ?: cues.lastOrNull()?.end
            if (start != null) require(start <= limit && (until == null || until in (start + 1)..limit))
            val valid = cues.zipWithNext().all { (a, b) -> a.at <= b.at } &&
                cues.all { it.at in (start ?: 0)..(until ?: limit) && (it.end == null || it.end in (it.at + 1)..limit) }
            val line = main.toString().trimEnd()
            return Verse(line, start, until, if (valid) cues.map {
                it.copy(through = it.through.coerceAtMost(line.length))
            } else emptyList(), voices, opposite, translation.joinToString("\n").ifBlank { null },
                roman.joinToString("\n").ifBlank { null })
        }
    }

    fun parse(xml: String, seconds: Int, query: LyricsQuery? = null): Lyrics? {
        require(xml.length <= 524288 && !xml.contains("<!DOCTYPE", true) && !xml.contains("<!ENTITY", true))
        val lines = mutableListOf<Verse>()
        val credits = linkedSetOf<String>()
        val titles = mutableListOf<String>()
        val artists = mutableListOf<String>()
        val stack = ArrayList<Span>()
        // Apple-style auxiliary tracks are linked to itunes:key, never by line order.
        val extras = mutableMapOf<String, MutableList<Pair<String, Span>>>()
        fun attach(key: String?, verse: Verse): Verse {
            val tracks = extras.remove(key ?: return verse) ?: return verse
            fun text(kind: String, voice: Int? = null): String? = tracks.filter { it.first == kind }
                .map { (_, block) ->
                    if (voice == null) block.children.filterNot { it.role == "x-bg" }.joinToString("") { it.body() }
                    else block.children.filter { it.role == "x-bg" }.getOrNull(voice)?.body().orEmpty()
                }.map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString("\n").ifBlank { null }
            return verse.copy(translation = text("translation") ?: verse.translation,
                romanization = text("transliteration") ?: verse.romanization,
                backing = verse.backing.mapIndexed { index, v -> v.copy(
                    translation = text("translation", index) ?: v.translation,
                    romanization = text("transliteration", index) ?: v.romanization) })
        }
        var firstAgent: String? = null
        var nodes = 0
        val handler = object : DefaultHandler() {
            override fun resolveEntity(publicId: String?, systemId: String?): InputSource = error("Entidade externa")
            override fun startElement(uri: String, local: String, q: String, a: Attributes) {
                require(++nodes <= 18000 && stack.size < 32)
                val attrs = (0 until a.length).associate { a.getLocalName(it) to a.getValue(it) }
                if (stack.isEmpty()) require(local == "tt")
                val node = Span(local, attrs)
                if (local == "meta") attrs["value"]?.let { value ->
                    when (attrs["key"]) {
                        "musicName" -> titles.add(value)
                        "artistName" -> artists.add(value)
                    }
                }
                if (local == "meta" && attrs["key"] in setOf("ttmlAuthorGithubLogin", "ttmlAuthorName", "lyricist"))
                    attrs["value"]?.let(credits::add)
                if (local == "br") node.text.append('\n')
                stack.lastOrNull()?.children?.add(node)
                stack.add(node)
            }
            override fun characters(ch: CharArray, start: Int, length: Int) {
                val parent = stack.lastOrNull() ?: return
                if (parent.name !in setOf("span", "p", "text", "songwriter")) return
                val leaf = parent.children.lastOrNull()?.takeIf { it.name == "#text" }
                    ?: Span("#text", emptyMap()).also { parent.children += it }
                leaf.text.append(ch, start, length)
            }
            override fun endElement(uri: String, local: String, q: String) {
                val node = stack.removeAt(stack.lastIndex)
                if (local == "songwriter") node.body().trim().takeIf { it.isNotEmpty() }?.let(credits::add)
                if (local == "text") {
                    val kind = stack.lastOrNull()?.name ?: return
                    val key = node.attrs["for"] ?: return
                    if (kind == "translation" || kind == "transliteration")
                        extras.getOrPut(key) { mutableListOf() }.add(kind to node)
                }
                if (local != "p") return
                val agent = node.attrs["agent"]
                if (firstAgent == null) firstAgent = agent
                node.verse(seconds * 1000L + 2000, agent != null && agent != firstAgent)?.let { lines.add(attach(node.attrs["key"], it)) }
                require(lines.size <= 4000)
            }
        }
        SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser()
            .parse(InputSource(StringReader(xml)), handler)
        if (query != null && !query.acceptsLabels(titles, artists)) return null
        if (lines.isEmpty() || lines.any { it.at == null } && lines.any { it.at != null }) return null
        return Lyrics(lines.sortedBy { it.at }, source = LyricSource.LOCAL, credits = credits.toList())
    }
}
