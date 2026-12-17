package com.andrewdebug.astraly.data

import android.net.Uri
import org.schabi.newpipe.extractor.Image

object Artwork {
    private val size = Regex("""=(?:w\d+-h\d+|s\d+)(?:-[^/?#]*)?(?=[?#]|$)""")

    fun largest(thumbnails: List<Image>): String? =
        thumbnails.maxByOrNull { it.width.toLong() * it.height }?.url?.let(::highResolution)

    fun highResolution(url: String): String {
        val uri = Uri.parse(url)
        val host = uri.host?.lowercase() ?: return url
        if (host == "googleusercontent.com" || host.endsWith(".googleusercontent.com") ||
            host == "ggpht.com" || host.endsWith(".ggpht.com")
        ) {
            return size.replace(url, "=w1080-h1080-l90-rj")
        }
        if (host == "i.ytimg.com") {
            val path = uri.pathSegments
            if (path.size >= 3 && path[0] in listOf("vi", "vi_webp") && MusicCatalog.videoId.matches(path[1])) {
                return maximum(path[1])
            }
        }
        return url
    }

    fun maximum(id: String) = "https://i.ytimg.com/vi/$id/maxresdefault.jpg"

    // Both Coil and the offline worker try these URLs in the same order.
    fun candidates(url: String?, id: String? = null, streamCover: String? = null): List<String> {
        val originals = listOfNotNull(url, streamCover, id?.takeIf { MusicCatalog.videoId.matches(it) }?.let(::maximum))
            .filter { it.isNotBlank() }.map(::highResolution).distinct()
        val fallbacks = originals.filter {
            it.startsWith("https://i.ytimg.com/vi/") && it.endsWith("/maxresdefault.jpg")
        }.map { it.replace("/maxresdefault.jpg", "/hqdefault.jpg") }
        return originals + fallbacks
    }
}
