package com.andrewdebug.astraly.data

import org.json.JSONObject

private val artistIdPattern = Regex("UC[A-Za-z0-9_-]{22}")
internal fun channelId(url: String?): String? = url?.substringBefore('?')?.trimEnd('/')
    ?.substringAfterLast('/')?.takeIf(artistIdPattern::matches)

internal data class BrowsePage(
    val id: String, val params: String? = null, val token: String? = null, val visitor: String? = null
)
internal data class CatalogCard(val id: String, val name: String, val cover: String?, val year: String?)
internal data class Credit(val name: String, val id: String)
internal enum class SectionKind(val title: String) {
    TOP("Mais tocadas"), SONGS("Músicas"), ALBUMS("Álbuns"), STUDIO("Álbuns de estúdio"),
    SINGLES("Singles e EPs"), LIVE("Ao vivo"), COMPILATIONS("Coletâneas"),
    RELATED("Artistas semelhantes"), TRACKS("Faixas")
}

internal data class CatalogSection(
    val kind: SectionKind,
    val cards: List<CatalogCard> = emptyList(),
    val tracks: List<Track> = emptyList(),
    val next: BrowsePage? = null,
    val visited: Set<BrowsePage> = emptySet()
) {
    fun append(page: CatalogSection): CatalogSection {
        val used = visited + requireNotNull(next)
        return copy(
            cards = (cards + page.cards).distinctBy { it.id },
            tracks = (tracks + page.tracks).distinctBy { it.id },
            next = page.next?.takeUnless { it in used },
            visited = used
        )
    }
}

internal data class CatalogDetail(
    val name: String, val cover: String?, val year: String?, val artists: List<Credit>,
    val sections: List<CatalogSection>, val expectedTracks: Int? = null, val canonicalAlbum: String? = null
)

// Only follow navigation endpoints attached to the requested release or artist.
// Menus and recommendations can contain unrelated browse IDs.
internal object CatalogMetadata {
    private fun JSONObject.child(vararg path: String): JSONObject? =
        path.fold(this as JSONObject?) { node, key -> node?.optJSONObject(key) }

    private fun JSONObject.entries(key: String): List<JSONObject> {
        val items = optJSONArray(key) ?: return emptyList()
        return (0 until items.length()).mapNotNull { items.optJSONObject(it) }
    }

    private fun JSONObject.value(key: String) = optString(key).takeIf { it.isNotBlank() && it != "null" }
    private fun JSONObject.runs(key: String) = optJSONObject(key)?.entries("runs").orEmpty()
    private fun JSONObject.label(key: String): String? = child(key)?.value("simpleText")
        ?: runs(key).joinToString("") { it.value("text").orEmpty() }.trim().ifEmpty { null }

    private fun JSONObject.endpoint() = child("navigationEndpoint", "browseEndpoint")
    private fun JSONObject.browseId() = endpoint()?.value("browseId")
    private fun JSONObject.credit(): Credit? {
        val id = channelId(browseId()) ?: return null
        return Credit(value("text") ?: return null, id)
    }

    private fun JSONObject.image(): String? {
        val wrapper = child("thumbnailRenderer") ?: child("thumbnail") ?: return null
        val list = wrapper.child("musicThumbnailRenderer", "thumbnail")
            ?: wrapper.child("croppedSquareThumbnailRenderer", "thumbnail") ?: wrapper
        return list.entries("thumbnails").maxByOrNull { it.optInt("width") }?.value("url")
    }

    private val yearPattern = Regex("""(?:19|20)\d{2}""")
    private fun JSONObject.year() = runs("subtitle").mapNotNull { it.value("text") }.firstOrNull(yearPattern::matches)

    private fun JSONObject.sections(): List<JSONObject> {
        val renderer = child("contents", "singleColumnBrowseResultsRenderer")
            ?: child("contents", "twoColumnBrowseResultsRenderer") ?: return emptyList()
        val primary = renderer.entries("tabs").firstOrNull()?.child("tabRenderer", "content", "sectionListRenderer")
        val secondary = renderer.child("secondaryContents", "sectionListRenderer")
        return listOfNotNull(primary, secondary).flatMap { it.entries("contents") }
    }

    private fun JSONObject.card(related: Boolean): CatalogCard? {
        val item = child("musicTwoRowItemRenderer") ?: return null
        val id = item.browseId() ?: item.runs("title").firstOrNull()?.browseId() ?: return null
        if (if (related) channelId(id) == null else !id.startsWith("MPRE")) return null
        return CatalogCard(id, item.label("title") ?: return null, item.image(), item.year())
    }

    private fun JSONObject.song(defaultArtist: Credit?, cover: String?, albumId: String?): Track? {
        val row = child("musicResponsiveListItemRenderer")
        val tile = child("musicTwoRowItemRenderer")
        val cols = row?.entries("flexColumns").orEmpty().mapNotNull { it.child("musicResponsiveListItemFlexColumnRenderer") }
        val title = cols.firstOrNull() ?: tile ?: return null
        val id = row?.child("playlistItemData")?.value("videoId")
            ?: title.runs(if (tile == null) "text" else "title").firstOrNull()
                ?.child("navigationEndpoint", "watchEndpoint")?.value("videoId")
            ?: tile?.child("navigationEndpoint", "watchEndpoint")?.value("videoId") ?: return null
        if (!MusicCatalog.videoId.matches(id)) return null
        val metadata = cols.drop(1).flatMap { it.runs("text") } + tile?.runs("subtitle").orEmpty()
        val artist = metadata.firstNotNullOfOrNull { it.credit() } ?: defaultArtist
        val albumCredit = metadata.firstOrNull { it.browseId()?.startsWith("MPRE") == true }
        val release = albumCredit?.browseId() ?: albumId
        val clock = row?.entries("fixedColumns")?.firstOrNull()
            ?.child("musicResponsiveListItemFixedColumnRenderer")?.label("text")
            ?: metadata.lastOrNull()?.value("text")
        val duration = clock?.takeIf { it.matches(Regex("""\d{1,3}(:\d{2}){1,2}""")) }
            ?.split(':')?.fold(0L) { total, part -> total * 60 + part.toLong() }?.times(1000) ?: 0L
        return Track(id, title.label(if (tile == null) "text" else "title") ?: return null,
            artist?.name.orEmpty(), row?.image() ?: tile?.image() ?: cover, duration, artist?.id, release,
            albumCredit?.value("text")?.takeIf { it.isNotBlank() })
    }

    private fun JSONObject.page(): BrowsePage? = value("browseId")?.let { BrowsePage(it, value("params")) }

    private fun JSONObject.continuation(items: List<JSONObject>): String? =
        entries("continuations").firstOrNull()?.child("nextContinuationData")?.value("continuation")
            ?: items.firstNotNullOfOrNull {
                it.child("continuationItemRenderer", "continuationEndpoint", "continuationCommand")?.value("token")
            }

    private fun section(
        kind: SectionKind, list: JSONObject, source: BrowsePage, artist: Credit?,
        cover: String? = null, more: BrowsePage? = null
    ): CatalogSection {
        val items = list.entries("items").ifEmpty { list.entries("contents") }
        val cards = items.mapNotNull { it.card(kind == SectionKind.RELATED) }.distinctBy { it.id }
        val tracks = if (kind in listOf(SectionKind.TOP, SectionKind.SONGS, SectionKind.TRACKS, SectionKind.LIVE)) {
            items.mapNotNull { it.song(artist, cover, source.id.takeIf { kind == SectionKind.TRACKS }) }.distinctBy { it.id }
        } else emptyList()
        val next = list.continuation(items)?.let { source.copy(token = it) } ?: more
        return CatalogSection(kind, cards, tracks, next)
    }

    fun artist(root: JSONObject, id: String): CatalogDetail {
        val header = root.child("header", "musicImmersiveHeaderRenderer")
            ?: root.child("header", "musicVisualHeaderRenderer") ?: root.child("header", "musicHeaderRenderer")
            ?: error("Missing artist header")
        val name = header.label("title") ?: error("Missing artist name")
        val visitor = root.child("responseContext")?.value("visitorData")
        val sections = root.sections().mapNotNull { block ->
            val list = block.child("musicCarouselShelfRenderer") ?: block.child("musicShelfRenderer")
                ?: return@mapNotNull null
            val title = list.child("header", "musicCarouselShelfBasicHeaderRenderer") ?: list
            val more = title.runs("title").firstOrNull()?.endpoint()?.page()
                ?: title.child("moreContentButton", "buttonRenderer")?.endpoint()?.page()
                ?: list.child("bottomEndpoint", "browseEndpoint")?.page()
            val kind = when (title.label("title")?.lowercase()) {
                "top songs" -> SectionKind.TOP
                "songs" -> SectionKind.SONGS
                "albums" -> SectionKind.ALBUMS
                "studio albums" -> SectionKind.STUDIO
                "singles", "eps", "singles & eps", "singles and eps" -> SectionKind.SINGLES
                "compilations", "compilation albums" -> SectionKind.COMPILATIONS
                "live", "live albums", "live performances" -> SectionKind.LIVE
                "fans might also like", "similar artists", "related artists" -> SectionKind.RELATED
                else -> if (more?.id?.startsWith("MPAD") == true) SectionKind.ALBUMS else return@mapNotNull null
            }
            section(kind, list, BrowsePage(id, visitor = visitor), Credit(name, id), more = more?.copy(visitor = visitor))
                .takeIf { it.cards.isNotEmpty() || it.tracks.isNotEmpty() || it.next != null }
        }
        return CatalogDetail(name, header.image(), null, listOf(Credit(name, id)), sections)
    }

    fun album(root: JSONObject, id: String, fallback: Credit?, title: String = "Álbum"): CatalogDetail {
        val blocks = root.sections()
        val header = blocks.firstNotNullOfOrNull { it.child("musicResponsiveHeaderRenderer") }
            ?: root.child("header", "musicDetailHeaderRenderer") ?: JSONObject()
        val list = blocks.firstNotNullOfOrNull { it.child("musicShelfRenderer") ?: it.child("musicPlaylistShelfRenderer") }
            ?: error("Missing album tracks")
        val credits = (header.runs("straplineTextOne") + header.runs("subtitle"))
            .mapNotNull { it.credit() }.distinctBy { it.id }.ifEmpty { listOfNotNull(fallback) }
        val source = BrowsePage(id, visitor = root.child("responseContext")?.value("visitorData"))
        val songs = section(SectionKind.TRACKS, list, source, credits.firstOrNull(), header.image())
        val canonical = if (id.startsWith("VL")) songs.tracks.mapNotNull { it.albumId }
            .filter { it.startsWith("MPRE") }.distinct().singleOrNull() else null
        val count = header.runs("secondSubtitle").firstOrNull()?.value("text")
            ?.let { Regex("""([0-9,]+) (?:songs?|tracks?)""").matchEntire(it)?.groupValues?.get(1) }
            ?.replace(",", "")?.toIntOrNull()
        return CatalogDetail(header.label("title") ?: title, header.image() ?: songs.tracks.firstOrNull()?.cover,
            header.year(), credits, listOf(songs), count, canonical)
    }

    fun more(root: JSONObject, previous: CatalogSection, detail: CatalogDetail): CatalogSection {
        val request = requireNotNull(previous.next)
        val continuation = root.child("continuationContents")
        val actions = root.entries("onResponseReceivedActions") + root.entries("onResponseReceivedEndpoints")
        val list = continuation?.child("gridContinuation") ?: continuation?.child("musicShelfContinuation")
            ?: continuation?.child("musicPlaylistShelfContinuation")
            ?: actions.firstNotNullOfOrNull { it.child("appendContinuationItemsAction") }
                ?.let { JSONObject().put("items", it.getJSONArray("continuationItems")) }
            ?: root.sections().firstNotNullOfOrNull {
                it.child("gridRenderer") ?: it.child("musicShelfRenderer") ?: it.child("musicPlaylistShelfRenderer") ?: it.child("musicCarouselShelfRenderer")
            } ?: error("Missing continuation")
        val album = previous.kind == SectionKind.TRACKS
        val source = request.copy(visitor = request.visitor ?: root.child("responseContext")?.value("visitorData"))
        return previous.append(section(previous.kind, list, source, detail.artists.firstOrNull(),
            detail.cover.takeIf { album }))
    }

    private fun panel(root: JSONObject): List<JSONObject> {
        val tabs = root.child("contents", "singleColumnMusicWatchNextResultsRenderer", "tabbedRenderer",
            "watchNextTabbedResultsRenderer")?.entries("tabs").orEmpty()
        val panel = tabs.firstOrNull()?.child("tabRenderer", "content", "musicQueueRenderer", "content",
            "playlistPanelRenderer") ?: return emptyList()
        return panel.entries("contents").mapNotNull { it.child("playlistPanelVideoRenderer") }
    }

    fun recommendations(root: JSONObject, videoId: String): List<Track> {
        val queue = panel(root)
        if (queue.none { it.value("videoId") == videoId }) return emptyList()
        return queue.mapNotNull { item ->
            val id = item.value("videoId")?.takeIf { it != videoId && MusicCatalog.videoId.matches(it) }
                ?: return@mapNotNull null
            val credits = item.runs("longBylineText")
            val artist = credits.firstNotNullOfOrNull { it.credit() } ?: return@mapNotNull null
            val album = credits.firstOrNull { it.browseId()?.startsWith("MPRE") == true }
            val duration = item.label("lengthText")?.takeIf { it.matches(Regex("""\d{1,3}(:\d{2}){1,2}""")) }
                ?.split(':')?.fold(0L) { n, part -> n * 60 + part.toLong() }?.times(1000) ?: 0L
            Track(id, item.label("title") ?: return@mapNotNull null, artist.name, item.image(), duration,
                artist.id, album?.browseId(), album?.value("text"))
        }.distinctBy { it.id }
    }

    fun videoArtist(root: JSONObject, videoId: String): String? {
        val song = panel(root).firstOrNull { it.value("videoId") == videoId } ?: return null
        return song.runs("longBylineText").firstNotNullOfOrNull { channelId(it.browseId()) }
    }
}
