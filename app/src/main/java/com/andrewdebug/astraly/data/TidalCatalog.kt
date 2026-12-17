package com.andrewdebug.astraly.data

import java.time.Duration
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject

interface CatalogProvider<T> {
    fun pages(query: String, category: Category): CatalogPages<T>
}

interface CatalogPages<T> {
    val hasMore: Boolean
    val firstPages: Int
    suspend fun next(): T
    fun deferFailedPage()
}

internal enum class MusicSource(val label: String) {
    YOUTUBE("YouTube Music"), TIDAL("TIDAL"), BOTH("Todas as fontes")
}

internal val tidalId = Regex("""tidal:[0-9]{1,20}""")
internal val Track.isTidal get() = tidalId.matches(id)

internal data class TidalItem(
    val kind: String, val id: String, val title: String, val artist: String, val cover: String?,
    val artistId: String?, val album: String?, val albumId: String?, val duration: Long,
    val isrc: String?, val tags: Set<String>, val year: String?
) {
    val link get() = "https://tidal.com/browse/${kind.dropLast(1)}/$id"
    val lossless get() = "LOSSLESS" in tags || "HIRES_LOSSLESS" in tags
    fun track() = Track("tidal:$id", title, artist, cover, duration, artistId?.let { "tidal:$it" },
        albumId?.let { "tidal:$it" }, album)
}

private fun JSONArray?.objects() = (0 until (this?.length() ?: 0)).mapNotNull { this?.optJSONObject(it) }
private fun JSONObject.attrs() = optJSONObject("attributes") ?: JSONObject()
private fun JSONObject.key() = optString("type") + ":" + optString("id")
private fun JSONObject.relation(key: String) = optJSONObject("relationships")?.optJSONObject(key)
private fun JSONObject?.links() = this?.optJSONArray("data").objects()
private fun JSONObject.text(key: String) = optString(key).takeUnless { it.isBlank() || it == "null" }
private fun JSONObject.name(): String {
    val title = text("title") ?: text("name") ?: return ""
    val version = text("version") ?: return title
    return if (title.contains(version, true)) title else "$title ($version)"
}

private val live = Regex("""(?i)\b(live|ao vivo|en vivo|concert)\b""")
private val acoustic = Regex("""(?i)\b(acoustic|ac[uú]stic[oa]|unplugged)\b""")
private val remaster = Regex("""(?i)\bremaster\w*""")
private fun String.normal() = Normalizer.normalize(lowercase(), Normalizer.Form.NFD)
    .replace(Regex("""\p{M}+"""), "").replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()

internal fun TidalItem.score(reference: Track, sourceIsrc: String? = null): Int {
    if (kind != "tracks") return -1
    if (sourceIsrc != null && isrc != null) return if (sourceIsrc.equals(isrc, true)) 100 else -1
    if (listOf(live, acoustic, remaster).any { it.containsMatchIn(title) != it.containsMatchIn(reference.title) }) return -1
    var score = if (title.normal() == reference.title.normal()) 35 else 0
    if (artist.normal() == reference.artist.normal()) score += 30
    if (album != null && reference.album != null && album.normal() == reference.album.normal()) score += 15
    if (duration > 0 && reference.durationMs > 0) {
        if (kotlin.math.abs(duration - reference.durationMs) > 2500L) return -1
        score += 15
    }
    return score
}

private fun include(type: String) = when (type) {
    "artists" -> "artists.profileArt"
    "albums" -> "albums.coverArt,albums.artists"
    "items" -> "items.artists"
    else -> "tracks.artists,tracks.albums.coverArt"
}

internal class TidalPages(
    private val client: TidalClient, private val query: String, category: Category,
    private val parent: TidalItem? = null
) : CatalogPages<List<TidalItem>> {
    private val relations = when {
        parent?.kind == "albums" -> listOf("items")
        parent != null -> listOf("tracks", "albums")
        category == Category.ALL -> listOf("tracks", "artists", "albums")
        category == Category.ARTISTS -> listOf("artists")
        category == Category.ALBUMS -> listOf("albums")
        else -> listOf("tracks")
    }
    private val filter = when (category) {
        Category.LIVE -> live to "live"
        Category.ACOUSTIC -> acoustic to "acoustic"
        Category.REMASTER -> remaster to "remastered"
        else -> null
    }
    private val pending = ArrayDeque<Pair<String, String?>>()
    private val seen = mutableSetOf<Pair<String, String>>()
    private var resource: String? = parent?.id
    private var initial = true
    override val firstPages = 1
    override val hasMore get() = initial || pending.isNotEmpty()
    override fun deferFailedPage() { if (pending.size > 1) pending.addLast(pending.removeFirst()) }

    override suspend fun next(): List<TidalItem> = runInterruptible(Dispatchers.IO) {
        val base = client.endpoint().addPathSegment(parent?.kind ?: "searchResults")
        val top = initial && parent == null
        val types = if (initial) relations else listOf(pending.first().first)
        if (top) {
            val term = if (filter != null && !filter.first.containsMatchIn(query)) "$query ${filter.second}" else query
            base.addQueryParameter("filter[query]", term)
        } else if (initial) {
            base.addPathSegment(requireNotNull(resource))
        } else {
            base.addPathSegment(requireNotNull(resource)).addPathSegment("relationships").addPathSegment(types.first())
            pending.first().second?.let { base.addQueryParameter("page[cursor]", it) }
        }
        val country = Locale.getDefault().country.takeIf { it.length == 2 } ?: "BR"
        val doc = client.get(base.addQueryParameter("countryCode", country)
            .addQueryParameter("include", types.joinToString(",", transform = ::include)).build())
        val root = if (top) doc.getJSONArray("data").getJSONObject(0) else if (initial) doc.getJSONObject("data") else doc
        if (top) resource = root.getString("id")
        val included = doc.optJSONArray("included").objects().associateBy { it.key() }
        fun related(o: JSONObject, key: String) = o.relation(key).links().mapNotNull { included[it.key()] }
        fun cover(o: JSONObject, key: String) = related(o, key).flatMap { it.attrs().optJSONArray("files").objects() }
            .filter { it.optString("href").startsWith("https://") && it.optString("type").startsWith("image/") }
            .minByOrNull { kotlin.math.abs((it.optJSONObject("meta")?.optInt("width") ?: 0) - 640) }?.text("href")
        val more = mutableListOf<Pair<String, String>>()
        val rows = types.flatMap { type ->
            val rel = if (initial) root.relation(type) else root
            val next = rel?.optJSONObject("links")?.text("next")
            if (next != null) {
                val cursor = "https://openapi.tidal.com/".toHttpUrlOrNull()?.resolve(next)?.queryParameter("page[cursor]")
                if (!cursor.isNullOrBlank() && (type to cursor) !in seen) more.add(type to cursor)
            }
            rel.links().mapNotNull { ref ->
                val o = included[ref.key()] ?: return@mapNotNull null
                val kind = o.getString("type")
                val id = o.getString("id")
                val a = o.attrs()
                val title = a.name()
                if (kind !in listOf("artists", "albums", "tracks") || !tidalId.matches("tidal:$id") || title.isBlank() ||
                    filter?.first?.containsMatchIn(title) == false) return@mapNotNull null
                val artists = related(o, "artists")
                val disc = related(o, "albums").firstOrNull()
                val album = parent?.takeIf { it.kind == "albums" }
                val tags = a.optJSONArray("mediaTags")
                TidalItem(kind, id, title,
                    artists.joinToString(", ") { it.attrs().name() }.ifBlank { album?.artist ?: parent?.title.orEmpty() },
                    when (kind) {
                        "artists" -> cover(o, "profileArt")
                        "albums" -> cover(o, "coverArt")
                        else -> disc?.let { cover(it, "coverArt") } ?: album?.cover
                    },
                    artists.firstOrNull()?.text("id") ?: album?.artistId ?: parent?.takeIf { it.kind == "artists" }?.id,
                    disc?.attrs()?.name() ?: album?.title, disc?.text("id") ?: album?.id,
                    runCatching { Duration.parse(a.getString("duration")).toMillis() }.getOrDefault(0),
                    a.text("isrc"), (0 until (tags?.length() ?: 0)).map { tags!!.optString(it) }.toSet(),
                    a.text("releaseDate")?.take(4))
            }
        }
        if (!initial) pending.removeFirst()
        initial = false
        pending.addAll(more)
        seen.addAll(more)
        rows
    }
}
