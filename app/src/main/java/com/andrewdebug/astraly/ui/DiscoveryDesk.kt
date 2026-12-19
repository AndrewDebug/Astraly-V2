package com.andrewdebug.astraly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.ui.Identity.*
import kotlinx.coroutines.launch
import com.andrewdebug.astraly.data.Mix

// A presentation snapshot, not a second repository. No renderer resolves media,
// schedules a refresh on entry or stores a queue.
internal class DiscoveryDesk(
    val greeting: String, val chapters: List<Chapter>, val search: () -> Unit,
    val settings: () -> Unit, val refresh: () -> Unit, val summary: @Composable () -> Unit
)

internal class Chapter(val id: String, val title: String, val entries: List<Selection>,
    val loading: Boolean = false, val refresh: (() -> Unit)? = null) {
    val short get() = when (id) {
        "recent" -> "Recentes"
        "personal" -> "Para você"
        "mixes" -> "Mixes"
        "weekly" -> "Descobertas"
        "brasil" -> "Em alta"
        "albums" -> "Álbuns"
        "artists" -> "Artistas"
        "because" -> "Relacionadas"
        else -> title
    }
}

internal class Selection(
    val id: String, val title: String, val subtitle: String, val image: String?,
    val trackId: String? = null, val duration: Long = 0L, val mix: Mix? = null,
    val open: () -> Unit, val more: (() -> Unit)? = null, val byline: (() -> Unit)? = null
)

@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.choose(piece: Selection) = combinedClickable(
    onClick = piece.open, onClickLabel = if (piece.trackId != null) "Reproduzir" else "Abrir",
    onLongClick = piece.more, onLongClickLabel = if (piece.more != null) "Mais ações" else null)

@Composable
internal fun Selection.Art(modifier: Modifier, shape: Shape = MaterialTheme.shapes.small) {
    if (mix != null) Box(modifier.clip(shape), Alignment.Center) { MixCover(mix) }
    else Cover(image, modifier, trackId, shape)
}

@Composable
internal fun Selection.Caption(modifier: Modifier, lines: Int = 2) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = lines, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotBlank()) Text(subtitle,
            if (byline == null) Modifier else Modifier.clickable(onClickLabel = "Abrir artista", onClick = byline),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun Selection.Options() {
    more?.let { action -> IconButton(action) { IdentityIcon(Icons.Rounded.MoreVert, "Mais ações de $title") } }
}

@Composable
internal fun Chapter.Refresh() {
    val retry = refresh ?: return
    IconButton(retry, enabled = !loading) { IdentityIcon(Icons.Rounded.Refresh, "Atualizar $title") }
}

@Composable
internal fun Chapter.NoEntries() {
    when {
        loading -> Column { repeat(2) { TrackSkeleton() } }
        id == "recent" -> Empty("Ouça uma faixa para encontrá-la aqui.")
        else -> Empty("Não foi possível carregar ${short.lowercase()}.", refresh)
    }
}

@Composable
internal fun DiscoveryDesk.Shortcuts() {
    Row {
        IconButton(search) { IdentityIcon(Icons.Rounded.Search, "Buscar") }
        IconButton(settings) { IdentityIcon(Icons.Rounded.Settings, "Ajustes") }
    }
}

@Composable
internal fun deskPadding(gutter: Dp = 0.dp, extra: Dp = 20.dp) =
    PaddingValues(start = gutter, end = gutter, top = 10.dp, bottom = LocalBottomSpace.current + extra)

// Select by stable section ID. Late arrivals (mixes, "because") never move an open selection.
@Composable
internal fun DiscoveryDesk.chapter(id: String?): Chapter = chapters.find { it.id == id }
    ?: chapters.firstOrNull { it.entries.isNotEmpty() } ?: chapters.first()
