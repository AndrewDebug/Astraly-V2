package com.andrewdebug.astraly.data

import android.net.Uri
import android.util.LruCache
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

internal class CatalogRepository(private val http: OkHttpClient, private val catalog: MusicCatalog) {
    // Retain parsed pages, never responses, images, signed URLs or playback state.
    private val details = LruCache<String, CatalogDetail>(18)
    private val credits = LruCache<String, String>(96)

    fun cached(id: String): CatalogDetail? = details.get(credits.get(id) ?: id)

    suspend fun load(id: String, album: Boolean, title: String, artist: Credit?): CatalogDetail {
        cached(id)?.let { return it }
        val key = if (id.startsWith("video:")) {
            val video = id.removePrefix("video:")
            require(MusicCatalog.videoId.matches(video))
            val resolved = CatalogMetadata.videoArtist(request(video = video), video)
                ?: throw MissingArtist()
            credits.put(id, resolved)
            resolved
        } else id
        cached(key)?.let { return it }
        val detail = withContext(Dispatchers.Default) {
            if (!album) {
                if (channelId(key) == null) throw MissingArtist()
                CatalogMetadata.artist(request(BrowsePage(key)), key)
            } else {
                require(key.startsWith("MPRE") || key.startsWith("VL"))
                try {
                    CatalogMetadata.album(request(BrowsePage(key)), key, artist, title).also {
                        if (it.sections.single().tracks.isEmpty()) throw IOException("Empty release")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Older search entries contain only a YouTube Music playlist ID.
                    if (!key.startsWith("VL")) throw e
                    val songs = catalog.album("https://www.youtube.com/playlist?list=" + key.removePrefix("VL"))
                    if (songs.isEmpty()) throw e
                    CatalogDetail(title, songs.first().cover, null, listOfNotNull(artist),
                        listOf(CatalogSection(SectionKind.TRACKS, tracks = songs)))
                }
            }
        }
        details.put(key, detail)
        return detail
    }

    // Search exposes a playlist ID. Its rows often link to a canonical album
    // with year and credits. Preserve the exact playlist order and track IDs.
    suspend fun enrichAlbum(id: String, canonical: String): CatalogDetail? {
        val header = load(canonical, true, "Álbum", null)
        val latest = details.get(id) ?: return null
        val merged = latest.copy(
            name = header.name, year = header.year, cover = header.cover ?: latest.cover,
            artists = header.artists.ifEmpty { latest.artists }, expectedTracks = header.expectedTracks ?: latest.expectedTracks,
            canonicalAlbum = null
        )
        details.put(id, merged)
        return merged
    }

    // Different sections can finish concurrently. Merge into the latest cached
    // version on Main, without replacing another section's progress.
    suspend fun more(id: String, detail: CatalogDetail, index: Int): CatalogDetail {
        val key = credits.get(id) ?: id
        val previous = detail.sections[index]
        val page = previous.next ?: return detail
        val updated = withContext(Dispatchers.Default) {
            CatalogMetadata.more(request(page), previous, detail)
        }
        val latest = details.get(key) ?: detail
        if (latest.sections.getOrNull(index)?.next != page) return latest
        val merged = latest.copy(sections = latest.sections.toMutableList().apply { set(index, updated) })
        details.put(key, merged)
        return merged
    }

    suspend fun recommendations(videoId: String): List<Track> = withContext(Dispatchers.Default) {
        require(MusicCatalog.videoId.matches(videoId))
        val root = request(video = videoId)
        CatalogMetadata.videoArtist(root, videoId)?.let { credits.put("video:$videoId", it) }
        CatalogMetadata.recommendations(root, videoId)
    }

    // Same WEB_REMIX client and locale as NewPipe's YouTube Music extractor.
    // Only metadata endpoints are used here. No player or stream requests.
    private suspend fun request(page: BrowsePage? = null, video: String? = null): JSONObject {
        val version = runInterruptible(Dispatchers.IO) { YoutubeParsingHelper.getYoutubeMusicClientVersion() }
        val client = JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", version)
            .put("hl", "en-GB").put("gl", "BR").put("platform", "DESKTOP")
        val body = JSONObject().put("context", JSONObject().put("client", client))
        val path = if (video == null) "browse" else "next"
        val url = "https://music.youtube.com/youtubei/v1/$path".toHttpUrl().newBuilder()
            .addQueryParameter("prettyPrint", "false")
        if (page != null) {
            body.put("browseId", page.id).put("params", page.params)
            // Tokens from WEB_REMIX can already contain percent escapes.
            page.token?.let {
                val token = Uri.decode(it)
                url.addQueryParameter("ctoken", token).addQueryParameter("continuation", token)
            }
            page.visitor?.let { client.put("visitorData", it) }
        } else body.put("videoId", video).put("isAudioOnly", true)
        val builder = Request.Builder().url(url.build()).post(body.toString().toRequestBody())
            .header("Content-Type", "application/json").header("User-Agent", PipeDownloader.USER_AGENT)
        // The anonymous visitor context binds the continuation to its initial response.
        page?.visitor?.let { builder.header("X-Goog-Visitor-Id", it) }
        YoutubeParsingHelper.getYoutubeMusicHeaders().forEach { (name, values) ->
            values.forEach { builder.addHeader(name, it) }
        }
        return suspendCancellableCoroutine { pending ->
            val call = http.newCall(builder.build())
            pending.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = pending.resumeWithException(e)

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val json = response.use {
                            if (!it.isSuccessful) throw IOException("Catalog HTTP ${it.code}")
                            JSONObject(it.body?.string().orEmpty())
                        }
                        pending.resume(json)
                    } catch (e: Exception) {
                        pending.resumeWithException(e)
                    }
                }
            })
        }
    }

    class MissingArtist : IOException()
}
