package com.andrewdebug.astraly.playback

import android.content.pm.PackageManager
import android.net.Uri
import com.andrewdebug.astraly.data.Subject

// Only public catalog links. An opaque MediaSession ID is never a cross-service
// identifier. No query survives except an explicitly validated track selector.
internal enum class ConnectProvider(val pkg: String, val label: String, val accent: Long) {
    TIDAL("com.aspiro.tidal", "TIDAL", 0xff61e6dd),
    SPOTIFY("com.spotify.music", "Spotify", 0xff42d580),
    AMAZON("com.amazon.mp3", "Amazon Music", 0xff60c8ff),
    APPLE("com.apple.android.music", "Apple Music", 0xffff7087);

    fun installed(pm: PackageManager): Boolean = try {
        pm.getApplicationInfo(pkg, 0).enabled
    } catch (_: PackageManager.NameNotFoundException) { false }
      catch (_: SecurityException) { false }

    fun catalogLink(value: String?, subject: Subject): Uri? {
        if (value.isNullOrBlank() || value.length > 512) return null
        val type = subject.name.lowercase()
        if (this == SPOTIFY && value.matches(Regex("spotify:$type:[A-Za-z0-9]{22}")))
            return Uri.parse("https://open.spotify.com/$type/"+value.substringAfterLast(':'))
        val u = Uri.parse(value)
        if (u.scheme != "https" || !u.isHierarchical) return null
        val host = u.authority ?: return null
        val path = u.pathSegments
        val id = path.lastOrNull() ?: return null
        val clean = u.buildUpon().clearQuery().fragment(null)
        return when (this) {
            TIDAL -> {
                if (host !in setOf("tidal.com","www.tidal.com","listen.tidal.com") || !numeric.matches(id)) return null
                val parts = path.dropWhile { it == "browse" }
                if (parts.size !in 2..3 || parts.first()!=type) return null
                Uri.parse("https://tidal.com/$type/$id")
            }
            SPOTIFY -> {
                if (host!="open.spotify.com" || !id.matches(Regex("[A-Za-z0-9]{22}"))) return null
                if (path.dropWhile { it.matches(Regex("intl-[a-z]{2}")) } != listOf(type,id)) return null
                Uri.parse("https://open.spotify.com/$type/$id")
            }
            AMAZON -> {
                if (host !in amazonHosts || path.size!=2 || !asin.matches(id)) return null
                val track = u.getQueryParameter("trackAsin")
                when {
                    subject==Subject.TRACK && path.first()=="albums" && track!=null && asin.matches(track) ->
                        clean.appendQueryParameter("trackAsin",track).build()
                    path.first()==(if(subject==Subject.TRACK) "tracks" else type+"s") && track==null -> clean.build()
                    else -> null
                }
            }
            APPLE -> {
                if (host!="music.apple.com" || path.size !in 3..4 || !numeric.matches(id) ||
                    !path[0].matches(Regex("[a-z]{2}"))) return null
                val track = u.getQueryParameter("i")
                when {
                    subject==Subject.TRACK && path[1]=="album" && track!=null && numeric.matches(track) ->
                        clean.appendQueryParameter("i",track).build()
                    path[1]==(if(subject==Subject.TRACK) "song" else type) && track==null -> clean.build()
                    else -> null
                }
            }
        }
    }

    companion object {
        private val numeric = Regex("[1-9][0-9]{0,18}")
        private val asin = Regex("[A-Z0-9]{10}")
        private val amazonHosts = setOf("music.amazon.com","music.amazon.com.br","music.amazon.co.uk",
            "music.amazon.de","music.amazon.fr","music.amazon.it","music.amazon.es","music.amazon.co.jp",
            "music.amazon.ca","music.amazon.com.mx","music.amazon.in","music.amazon.com.au")
    }
}

internal object ProviderRegistry {
    private val providers = ConnectProvider.entries.associateBy { it.pkg }
    operator fun get(pkg: String?) = pkg?.let { providers[it] }
    fun link(pkg: String, value: String?, kind: Subject) = get(pkg)?.catalogLink(value,kind)
}
