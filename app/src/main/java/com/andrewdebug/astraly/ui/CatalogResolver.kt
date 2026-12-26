package com.andrewdebug.astraly.ui

import android.content.Context
import com.andrewdebug.astraly.Astraly
import com.andrewdebug.astraly.data.*
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Only verified public catalogue IDs are stored. A source's mediaId is never
// a browse endpoint. The caller owns the lookup and cancels it upon navigation.
internal class CatalogResolver(private val app: Astraly) {
    private val cache = app.getSharedPreferences("catalog_links", Context.MODE_PRIVATE)
    private val locks = List(12) { Mutex() }

    suspend fun resolve(route: CatalogRoute): CatalogRoute? {
        val artist = (if (route.album) route.artist else route.name)?.trim().orEmpty()
        if (artist.isBlank() || route.name.isBlank()) return null
        val key = UUID.nameUUIDFromBytes(listOf(route.album,artist.creditKey(),route.name.mediaKey(),
            route.evidenceAlbum?.mediaKey()).joinToString("\u0000").toByteArray()).toString()
        return locks[Math.floorMod(key.hashCode(),locks.size)].withLock {
            val id = cache.getString(key,null)
            val cached = id?.let { route.copy(id=it) }
            if (cached != null && verify(cached,route,artist)) return@withLock cached
            val result = if (route.album) album(route,artist) else resolveArtist(route,artist)
            currentCoroutineContext().ensureActive()
            if (result != null) cache.edit().putString(key,result.id).apply()
            else cache.edit().remove(key).apply()
            result
        }
    }

    private suspend fun verify(candidate: CatalogRoute, request: CatalogRoute, artist: String): Boolean {
        if (candidate.album && !candidate.id.startsWith("MPRE") && !candidate.id.startsWith("VL")) return false
        if (!candidate.album && channelId(candidate.id) == null) return false
        val page = try {
            app.metadata.load(candidate.id,candidate.album,candidate.name,null)
        } catch (cancel: CancellationException) { throw cancel }
          catch (_: Exception) { return false }
        if (!candidate.album) return page.name.creditKey() == artist.creditKey() && page.sections.isNotEmpty()
        if (page.name.canonicalTitle().mediaKey() != request.name.canonicalTitle().mediaKey()) return false
        if (page.name.editionTag().let { it.isNotEmpty() && it != request.name.editionTag() }) return false
        val songs = page.sections.flatMap { it.tracks }
        if (songs.isEmpty()) return false
        return page.artists.any { it.name.creditKey() == artist.creditKey() } ||
            (page.artists.isEmpty() && songs.any { it.artist.creditKey() == artist.creditKey() })
    }

    private suspend fun resolveArtist(route: CatalogRoute, name: String): CatalogRoute? {
        val exact = app.catalog.search(name,Category.ARTISTS).collections
            .filter { it.title.creditKey() == name.creditKey() && channelId(it.url) != null }
            .map { it.route(false) }.distinctBy { it.id }
        val matches = exact.take(3).filter { verify(it,route,name) }
        if (matches.size == 1 && exact.size == 1) return matches.single()
        val release = route.evidenceAlbum ?: return null
        val linked = album(route.copy(album=true,name=release,artist=name),name) ?: return null
        val artistId = app.metadata.cached(linked.id)?.artists?.singleOrNull { it.name.creditKey() == name.creditKey() }?.id
            ?: return null
        return CatalogRoute(artistId,name).takeIf { verify(it,route,name) }
    }

    private suspend fun album(route: CatalogRoute, name: String): CatalogRoute? {
        val base = route.name.canonicalTitle()
        val variants = route.name.editionTag()
        var conventional: CatalogRoute? = null
        val verified = mutableMapOf<String,Boolean>()
        for (term in listOf(route.name,base).distinct()) {
            val results = app.catalog.search("$name $term",Category.ALBUMS).collections
                .filter { it.title.canonicalTitle().mediaKey() == base.mediaKey() &&
                    (it.title.editionTag().isEmpty() || it.title.editionTag() == variants) }
                .sortedByDescending { it.title.editionTag() == variants }
                .map { it.route(true) }.distinctBy { it.id }
            val valid = results.take(4).filter { verified.getOrPut(it.id) { verify(it,route,name) } }
            val exact = valid.filter { it.name.editionTag() == variants }
            val preferred = exact.ifEmpty { valid }
            if (preferred.size == 1) {
                val item = preferred.single().copy(artist=name)
                if (exact.isNotEmpty()) return item
                conventional = item
                continue
            }
            val song = route.evidenceTitle?.canonicalTitle()?.mediaKey() ?: continue
            val matched = preferred.singleOrNull { item ->
                app.metadata.cached(item.id)?.sections?.any { section ->
                    section.tracks.any { track -> track.title.canonicalTitle().mediaKey() == song &&
                        (route.evidenceDuration <= 0 || track.durationMs <= 0 ||
                            kotlin.math.abs(track.durationMs-route.evidenceDuration) <= 4000) }
                } == true
            }
            if (matched != null) {
                if (exact.isNotEmpty()) return matched.copy(artist=name)
                conventional = matched.copy(artist=name)
            }
        }
        return conventional
    }
}
