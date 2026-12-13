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
)

class MusicCatalog {
    suspend fun trending(): List<Track> = runInterruptible(Dispatchers.IO) {
        val charts = YouTube.kioskList.getExtractorById(YoutubeTrendingMusicLinkHandlerFactory.KIOSK_ID, null)
        charts.fetchPage()
        charts.initialPage.items.toTracks().take(25)
    }

    suspend fun search(query: String, category: Category = Category.SONGS): Results =
        runInterruptible(Dispatchers.IO) {
            val filter = when (category) {
                Category.SONGS -> Filters.MUSIC_SONGS
                Category.ALBUMS -> Filters.MUSIC_ALBUMS
                Category.ARTISTS -> Filters.MUSIC_ARTISTS
            }
            val extractor = YouTube.getSearchExtractor(query, listOf(filter), "")
            extractor.fetchPage()
            val items = extractor.initialPage.items
            Results(items.toTracks(), items.mapNotNull {
                when (it) {
                    is PlaylistInfoItem -> CollectionItem(it.name, it.uploaderName.orEmpty(), it.cover(), it.url, channelId(it.uploaderUrl))
                    is ChannelInfoItem -> CollectionItem(it.name, "Artista", it.cover(), it.url)
                    else -> null
                }
            })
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
                ?: choices.firstOrNull { it.isOpus }
                ?: choices.firstOrNull { it.format == MediaFormat.M4A }
                ?: choices.firstOrNull()
            AudioQuality.HIGH -> choices.firstOrNull { it.format == MediaFormat.M4A } ?: choices.firstOrNull()
            AudioQuality.ECONOMY -> choices.firstOrNull()
        } ?: throw IOException("Áudio indisponível até ${quality.kbps} kbps")
        val cover = Artwork.largest(info.thumbnails.orEmpty())
        // After the preferred Opus stream, try a different container before lower Opus rates.
        val alternate = choices.firstOrNull { it.format == MediaFormat.M4A && preferred.isOpus }
        return (listOfNotNull(preferred, alternate) + choices).distinctBy { it.itag }.map { audio ->
            AudioSource(
                audio.content, audio.itag, audio.itagItem?.contentLength ?: -1L,
                requireNotNull(audio.extension), audio.kbps, cover
            )
        }
    }

    // NewPipe's averageBitrate is in kbps; bitrate is in bits/s and can be a VBR peak.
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
