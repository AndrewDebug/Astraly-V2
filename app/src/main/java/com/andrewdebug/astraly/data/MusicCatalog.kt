package com.andrewdebug.astraly.data

import android.net.Uri
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.ServiceList.YouTube
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory as Filters
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeTrendingMusicLinkHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

data class AudioSource(
    val url: String,
    val itag: Int,
    val size: Long,
    val extension: String,
    val averageKbps: Int,
    val cover: String?,
    val revision: Long = -1,
    val audioTrackId: String? = null,
    val reportedBps: Int = 0,
    val sampleRate: Int = 0,
    val nominalKbps: Int = 0,
)

class MusicCatalog : CatalogProvider<Results> {
    override fun pages(query: String, category: Category) = SearchPages(query, category)
    suspend fun trending(): List<Track> = runInterruptible(Dispatchers.IO) {
        val charts = YouTube.kioskList.getExtractorById(YoutubeTrendingMusicLinkHandlerFactory.KIOSK_ID, null)
        charts.fetchPage()
        charts.initialPage.items.toTracks().take(25)
    }

    suspend fun search(query: String, category: Category = Category.SONGS): Results =
        SearchPages(query, category).next()

    // NewPipe exposes songs and videos separately. Version labels require title evidence.
    inner class SearchPages(query: String, private val category: Category) : CatalogPages<Results> {
        private val evidence = when (category) {
            Category.LIVE -> Regex("""\b(live|ao vivo|en vivo|concert|concerto|konzert)\b""", RegexOption.IGNORE_CASE)
            Category.ACOUSTIC -> Regex("""\b(acoustic|ac[uú]stic[oa]|unplugged)\b""", RegexOption.IGNORE_CASE)
            Category.REMASTER -> Regex("""\bremaster\w*""", RegexOption.IGNORE_CASE)
            else -> null
        }
        private val term = when (category) {
            Category.LIVE -> "live"
            Category.ACOUSTIC -> "acoustic"
            Category.REMASTER -> "remastered"
            else -> ""
        }
        private val text = if (evidence?.containsMatchIn(query) == true) query else "$query $term".trim()
        private val pending = ArrayDeque<Pair<String, org.schabi.newpipe.extractor.Page?>>()
        private val visited = mutableSetOf<String>()
        private var accumulated = Results()
        override val hasMore get() = pending.isNotEmpty()

        init {
            val filters = when (category) {
                Category.ALL -> listOf(Filters.MUSIC_SONGS, Filters.MUSIC_VIDEOS, Filters.MUSIC_ALBUMS, Filters.MUSIC_ARTISTS)
                Category.SONGS -> listOf(Filters.MUSIC_SONGS)
                Category.ARTISTS -> listOf(Filters.MUSIC_ARTISTS)
                Category.ALBUMS -> listOf(Filters.MUSIC_ALBUMS)
                else -> listOf(Filters.MUSIC_VIDEOS, Filters.MUSIC_SONGS)
            }
            filters.forEach { pending.addLast(it to null) }
        }

        override val firstPages get() = pending.count { it.second == null }

        override suspend fun next(): Results = runInterruptible(Dispatchers.IO) {
            val (filter, cursor) = pending.first()
            val extractor = YouTube.getSearchExtractor(text, listOf(filter), "")
            val page = if (cursor == null) {
                extractor.fetchPage()
                extractor.initialPage
            } else extractor.getPage(cursor)
            val tracks = page.items.toTracks().filter { evidence?.containsMatchIn(it.title) != false }
            val collections = page.items.mapNotNull {
                when (it) {
                    is PlaylistInfoItem -> CollectionItem(it.name, it.uploaderName.orEmpty(), it.cover(), it.url, channelId(it.uploaderUrl))
                    is ChannelInfoItem -> CollectionItem(it.name, "Artista", it.cover(), it.url)
                    else -> null
                }
            }
            accumulated = Results(
                (accumulated.tracks + tracks).distinctBy { it.id },
                (accumulated.collections + collections).distinctBy { it.url }
            )
            pending.removeFirst()
            page.nextPage?.let {
                if (page.hasNextPage() && visited.add(filter + it.url)) pending.addLast(filter to it)
            }
            accumulated
        }

        override fun deferFailedPage() { pending.addLast(pending.removeFirst()) }
    }

    suspend fun album(url: String): List<Track> = runInterruptible(Dispatchers.IO) {
        val playlist = YouTube.getPlaylistExtractor(url.replace("music.youtube.com", "www.youtube.com"))
        playlist.fetchPage()
        val songs = mutableListOf<Track>()
        var page = playlist.initialPage
        val seen = mutableSetOf<String>()
        while (true) {
            songs += page.items.toTracks()
            val next = page.nextPage ?: break
            if (!page.hasNextPage() || !seen.add(next.url + next.id + next.body.contentHashCode())) break
            if (Thread.interrupted()) throw InterruptedException()
            page = playlist.getPage(next)
        }
        songs.distinctBy { it.id }
    }

    private fun InfoItem.cover() = Artwork.largest(thumbnails)

    private fun List<*>.toTracks() = filterIsInstance<StreamInfoItem>().mapNotNull { item ->
        val id = Uri.parse(item.url).getQueryParameter("v") ?: return@mapNotNull null
        if (!videoId.matches(id)) return@mapNotNull null
        Track(
            id, item.name, item.uploaderName.orEmpty().removeSuffix(" - Topic"),
            item.cover() ?: Artwork.maximum(id),
            item.duration.coerceAtLeast(0) * 1000, channelId(item.uploaderUrl)
        )
    }.distinctBy { it.id }

    // Keep playback ordering independent of the offline fallback policy. NewPipe 0.27.1
    // fetches visionOS streams internally and exposes no iOS client toggle.
    internal fun downloadSources(id: String, quality: AudioQuality): List<AudioSource> =
        sources(id, quality).sortedBy { source ->
            when (source.itag) {
                251 -> 0
                140 -> 1
                else -> 2
            }
        }

    // Called only from the Media3 loader thread or the offline worker. Signed URLs expire.
    fun sources(id: String, quality: AudioQuality): List<AudioSource> {
        require(videoId.matches(id))
        val info = StreamInfo.getInfo(YouTube, "https://www.youtube.com/watch?v=$id")
        val streams = info.audioStreams.orEmpty().filter {
            it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
                it.content.startsWith("https://") && it.extension != null &&
                it.kbps in 1..quality.kbps
        }
        val originals = streams.filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }
        val choices = originals.ifEmpty { streams }.sortedByDescending { it.kbps }
        val preferred = when (quality) {
            AudioQuality.MAXIMUM -> choices.firstOrNull { it.itag == 251 }
                ?: choices.maxWithOrNull(compareBy<AudioStream> { it.kbps }.thenBy { it.isOpus })
            AudioQuality.HIGH -> choices.firstOrNull { it.format == MediaFormat.M4A } ?: choices.firstOrNull()
            AudioQuality.ECONOMY -> choices.firstOrNull()
        } ?: throw IOException("Áudio indisponível até ${quality.kbps} kbps")
        val cover = Artwork.largest(info.thumbnails.orEmpty())
        // After the preferred Opus stream, try a different container before lower Opus rates.
        val alternate = choices.firstOrNull { it.format == MediaFormat.M4A && preferred.isOpus }
        return (listOfNotNull(preferred, alternate) + choices).distinctBy { it.itag }.map { audio ->
            AudioSource(
                audio.content, audio.itag, audio.itagItem?.contentLength ?: -1L,
                requireNotNull(audio.extension), audio.kbps, cover,
                audio.itagItem?.lastModified ?: -1L, audio.audioTrackId,
                audio.bitrate.coerceAtLeast(0), audio.itagItem?.sampleRate ?: 0,
                audio.averageBitrate.coerceAtLeast(0)
            )
        }
    }

    // NewPipe's averageBitrate is in kbps; bitrate is in bits/s reported separately by the provider.
    private val AudioStream.kbps: Int
        get() = averageBitrate.takeIf { it > 0 } ?: (bitrate / 1000.0).roundToInt()

    private val AudioStream.isOpus: Boolean
        get() = itag == 251 || format == MediaFormat.WEBMA_OPUS || format == MediaFormat.OPUS

    private val AudioStream.extension: String?
        get() = when {
            format == MediaFormat.OPUS -> "opus"
            isOpus || format == MediaFormat.WEBMA -> "webm"
            format == MediaFormat.M4A -> "m4a"
            else -> null
        }

    companion object {
        val videoId = Regex("[A-Za-z0-9_-]{11}")
    }
}
