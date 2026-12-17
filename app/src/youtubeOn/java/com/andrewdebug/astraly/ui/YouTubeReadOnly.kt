package com.andrewdebug.astraly.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

internal data class Channel(val id: String, val name: String, val avatar: String?)
internal data class ChannelPlaylist(val id: String, val title: String, val count: Int)
internal data class YouTubeVideo(val id: String, val title: String)
internal data class PlaylistPage(val entries: List<ChannelPlaylist>, val next: String?)

internal object YouTubeReadOnly {
    private val http = OkHttpClient.Builder()
        .followRedirects(false)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    private suspend fun fetch(token: String, resource: String, fields: String, page: String? = null, playlist: String? = null) =
        withContext(Dispatchers.IO) {
            val url = "https://www.googleapis.com/youtube/v3/$resource".toHttpUrl().newBuilder()
                .addQueryParameter("part", if (resource == "channels") "snippet" else "snippet,contentDetails")
                .apply {
                    if (playlist == null) addQueryParameter("mine", "true")
                    else addQueryParameter("playlistId", playlist)
                }
                .addQueryParameter("maxResults", "50")
                .addQueryParameter("fields", fields)
                .apply { if (page != null) addQueryParameter("pageToken", page) }
                .build()
            val request = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
            http.newCall(request).execute().use {
                if (!it.isSuccessful) throw IOException()
                JSONObject(it.body?.string() ?: throw IOException())
            }
        }

    suspend fun channel(token: String): Channel? {
        val item = fetch(token, "channels", "items(id,snippet(title,thumbnails(default(url))))")
            .optJSONArray("items")?.optJSONObject(0) ?: return null
        val snippet = item.getJSONObject("snippet")
        val avatar = snippet.optJSONObject("thumbnails")?.optJSONObject("default")?.optString("url")
        return Channel(item.getString("id"), snippet.getString("title"), avatar?.takeIf { it.startsWith("https://") })
    }

    suspend fun playlists(token: String, page: String?): PlaylistPage {
        val result = fetch(token, "playlists",
            "nextPageToken,items(id,snippet(title),contentDetails(itemCount))", page)
        val items = result.optJSONArray("items")
        val entries = List(items?.length() ?: 0) { index ->
            val item = requireNotNull(items).getJSONObject(index)
            ChannelPlaylist(item.getString("id"), item.getJSONObject("snippet").getString("title"),
                item.getJSONObject("contentDetails").getInt("itemCount"))
        }
        return PlaylistPage(entries, result.optString("nextPageToken").takeIf { it.isNotBlank() })
    }

    suspend fun items(token: String, playlist: String): List<YouTubeVideo> = withContext(Dispatchers.IO) {
        val videos = linkedMapOf<String, YouTubeVideo>()
        val cursors = mutableSetOf<String>()
        var page: String? = null
        do {
            val result = fetch(token, "playlistItems",
                "nextPageToken,items(id,snippet(title),contentDetails(videoId))", page, playlist)
            val entries = result.optJSONArray("items")
            for (index in 0 until (entries?.length() ?: 0)) {
                val entry = requireNotNull(entries).getJSONObject(index)
                // Playlist item IDs preserve intentional repeats of the same video.
                videos[entry.getString("id")] = YouTubeVideo(
                    entry.getJSONObject("contentDetails").getString("videoId"),
                    entry.getJSONObject("snippet").getString("title")
                )
            }
            page = result.optString("nextPageToken").takeIf { it.isNotBlank() }
            check(page == null || (cursors.size < 100 && cursors.add(page)))
        } while (page != null)
        videos.values.toList()
    }

    suspend fun revoke(token: String) = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("https://oauth2.googleapis.com/revoke")
            .post(FormBody.Builder().add("token", token).build()).build()
        http.newCall(request).execute().use { if (!it.isSuccessful) throw IOException() }
    }
}
