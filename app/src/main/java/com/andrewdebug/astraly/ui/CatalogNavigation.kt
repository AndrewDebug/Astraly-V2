package com.andrewdebug.astraly.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import com.andrewdebug.astraly.data.CollectionItem
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.data.identity
import com.andrewdebug.astraly.data.channelId
import kotlinx.serialization.Serializable

@Serializable
internal data class CatalogRoute(
    val id: String, val name: String, val album: Boolean = false, val cover: String? = null,
    val artist: String? = null, val artistId: String? = null,
    val evidenceTitle: String? = null, val evidenceAlbum: String? = null, val evidenceDuration: Long = 0L,
)

internal fun CollectionItem.route(album: Boolean): CatalogRoute {
    val id = if (album && url.startsWith("MPRE")) url else if (album) "VL" + url.substringAfter("list=").substringBefore('&')
        else channelId(url) ?: "unavailable"
    return CatalogRoute(id, title, album, cover, subtitle.takeIf { album }, artistId)
}

internal fun Track.artistRoute() = if (id.startsWith("connect:"))
    CatalogRoute("resolve:artist:$id",identity().primary,evidenceTitle=title,evidenceAlbum=album,evidenceDuration=durationMs)
    else CatalogRoute(artistId ?: "video:$id", artist)

internal fun Track.albumRoute(credit: String?) = album?.let {
    CatalogRoute(albumId ?: "resolve:album:$id",it,true,cover,credit ?: identity().primary,artistId,
        evidenceTitle=title,evidenceAlbum=it,evidenceDuration=durationMs)
}
internal val LocalCatalog = compositionLocalOf<(CatalogRoute) -> Unit> { error("Missing navigation") }

@Composable
internal fun Modifier.artistLink(track: Track): Modifier {
    val open = LocalCatalog.current
    return clickable(onClickLabel = "Abrir artista") { open(track.artistRoute()) }
}

@OptIn(ExperimentalSharedTransitionApi::class)
internal val LocalSharedCovers = compositionLocalOf<SharedTransitionScope?> { null }
internal val LocalCoverVisibility = compositionLocalOf<AnimatedVisibilityScope?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.sharedCover(id: String?): Modifier {
    val scope = LocalSharedCovers.current ?: return this
    val visibility = LocalCoverVisibility.current ?: return this
    if (id.isNullOrBlank()) return this
    return with(scope) {
        this@sharedCover.sharedElement(rememberSharedContentState("art:$id"), visibility)
    }
}
