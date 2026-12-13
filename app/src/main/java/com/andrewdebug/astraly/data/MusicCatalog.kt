package com.andrewdebug.astraly.data

import android.net.Uri
import java.io.IOException
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ServiceList.YouTube
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory as Filters
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeTrendingMusicLinkHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfoItem

data class AudioSource(val url: String, val userAgent: String, val size: Long)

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
                    is PlaylistInfoItem -> CollectionItem(it.name, it.uploaderName.orEmpty(), it.cover(), it.url)
                    is ChannelInfoItem -> CollectionItem(it.name, "Artista", it.cover(), it.url)
                    else -> null
                }
            })
        }

    suspend fun album(url: String): List<Track> = runInterruptible(Dispatchers.IO) {
        val playlist = YouTube.getPlaylistExtractor(url.replace("music.youtube.com", "www.youtube.com"))
        playlist.fetchPage()
        playlist.initialPage.items.toTracks()
    }

    private fun InfoItem.cover() = thumbnails.maxByOrNull { it.height }?.url

    private fun List<*>.toTracks() = filterIsInstance<StreamInfoItem>().mapNotNull { item ->
        val id = Uri.parse(item.url).getQueryParameter("v") ?: return@mapNotNull null
        if (!videoId.matches(id)) return@mapNotNull null
        Track(
            id, item.name, item.uploaderName.orEmpty().removeSuffix(" - Topic"),
            item.cover() ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg",
            item.duration.coerceAtLeast(0) * 1000
        )
    }.distinctBy { it.id }

    // Called only from the Media3 loader thread or the offline worker. Signed URLs expire.
    fun resolve(id: String, bitrate: Int): AudioSource {
        require(videoId.matches(id))
        val extractor = YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$id")
        extractor.fetchPage()
        val streams = extractor.audioStreams.orEmpty().filter {
            it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
                it.content.startsWith("https://")
        }
        val originals = streams.filter { it.audioTrackType == AudioTrackType.ORIGINAL }
        val choices = originals.ifEmpty { streams }
        val selected = if (bitrate == 0) choices.maxByOrNull { it.kbps() }
            else choices.minByOrNull { abs(it.kbps() - bitrate) }
        val audio = selected ?: throw IOException("Áudio indisponível")
        val agent = if (YoutubeParsingHelper.isVisionOsStreamingUrl(audio.content)) {
            YoutubeParsingHelper.getVisionOsUserAgent(null)
        } else PipeDownloader.USER_AGENT
        return AudioSource(audio.content, agent, audio.itagItem?.contentLength ?: -1L)
    }

    private fun AudioStream.kbps() = if (bitrate > 0) bitrate / 1000 else averageBitrate

    companion object {
        val videoId = Regex("[A-Za-z0-9_-]{11}")
    }
}
