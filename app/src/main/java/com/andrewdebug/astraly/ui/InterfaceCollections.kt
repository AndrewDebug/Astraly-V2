package com.andrewdebug.astraly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.ui.Identity.*

private val standardOrder = listOf("recent", "universe", "personal", "mixes", "because", "weekly", "albums", "artists", "brasil")
internal val Identity.homeOrder: List<String> get() {
    val first = when (this) {
        NEBULA -> return standardOrder
        AURORA -> listOf("recent", "albums", "artists")
        MONOLITH -> listOf("personal", "recent", "because")
        MOSAIC -> listOf("mixes", "recent", "universe")
        CASSETTE -> listOf("recent", "mixes", "albums")
        PIXEL -> listOf("weekly", "personal", "brasil")
        HIFI -> listOf("albums", "recent", "because")
        VAPOR -> listOf("artists", "weekly", "mixes")
    }
    return first + (standardOrder - first.toSet())
}

@Composable
internal fun HomeMasthead(greeting: String, search: () -> Unit, settings: () -> Unit, refresh: () -> Unit) {
    val ui = LocalIdentity.current
    val colors = MaterialTheme.colorScheme
    val tools: @Composable () -> Unit = {
        Row {
            IconButton(search) { Icon(Icons.Rounded.Search, "Buscar") }
            IconButton(refresh) { Icon(Icons.Rounded.Refresh, "Atualizar início") }
            IconButton(settings) { Icon(Icons.Rounded.Settings, "Ajustes") }
        }
    }
    val title: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (ui == PIXEL) PixelStar() else AstralyStar()
            Spacer(Modifier.width(10.dp))
            Text(if (ui == PIXEL || ui == HIFI) greeting.uppercase() else greeting,
                style = MaterialTheme.typography.headlineMedium)
        }
    }
    val base = Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter)
    when (ui) {
        AURORA, VAPOR -> Column(base.background(Brush.linearGradient(listOf(colors.primaryContainer,
            if (ui == VAPOR) Color(0xFF412274) else colors.background)), MaterialTheme.shapes.large).padding(14.dp),
            horizontalAlignment = if (ui == AURORA) Alignment.Start else Alignment.CenterHorizontally) {
            Text("ASTRALY    /    ${ui.title.uppercase()}", style = MaterialTheme.typography.labelLarge, color = colors.primary)
            title()
            tools()
        }
        MOSAIC -> Column(base) {
            title()
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                FilledTonalButton(search, Modifier.weight(1f)) { Text("Buscar") }
                FilledTonalIconButton(refresh) { Icon(Icons.Rounded.Refresh, "Atualizar início") }
                FilledTonalIconButton(settings) { Icon(Icons.Rounded.Settings, "Ajustes") }
            }
        }
        else -> Column(base) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(ui.title.uppercase(), Modifier.weight(1f), color = colors.primary, style = MaterialTheme.typography.labelLarge)
                tools()
            }
            if (ui == MONOLITH) HorizontalDivider()
            title()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RecentCollection(tracks: List<Track>, play: (Track) -> Unit, options: (Track) -> Unit) {
    val ui = LocalIdentity.current
    val gutter = LocalSpacing.current.gutter
    val hero = ui == AURORA || ui == VAPOR || ui == CASSETTE || ui == HIFI
    fun Modifier.playable(track: Track) = combinedClickable(
        onClickLabel = "Reproduzir", onClick = { play(track) },
        onLongClickLabel = "Mais ações", onLongClick = { options(track) })
    if (hero) {
        val first = tracks.first()
        Box(Modifier.padding(horizontal = gutter, vertical = 10.dp).playable(first)) {
            RecordLayout(art = { Cover(first, it.artistLink(first)) }) {
                SongLabel(first.title, first.artist, Modifier.fillMaxWidth(), first)
                Icon(Icons.Rounded.PlayArrow, "Reproduzir", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = gutter)) {
        val columns = when {
            ui == MOSAIC -> (maxWidth / (130.dp * LocalDensity.current.fontScale)).toInt().coerceIn(1,4)
            hero && maxWidth > 328.dp -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            tracks.drop(if (hero) 1 else 0).chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { track ->
                        val slot = Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.surfaceContainer).playable(track)
                        if (ui == MOSAIC) Column(slot.padding(8.dp)) {
                            Cover(track, Modifier.fillMaxWidth().aspectRatio(1f).artistLink(track))
                            Text(track.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        } else Row(slot.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (ui == PIXEL) Text(" > ", color = MaterialTheme.colorScheme.primary)
                            Cover(track, Modifier.size(44.dp).artistLink(track))
                            Text(track.title, Modifier.weight(1f).padding(horizontal = 8.dp),
                                style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (row.size < columns) Spacer(Modifier.weight((columns - row.size).toFloat()))
                }
            }
        }
    }
}

@Composable
internal fun SectionPicker(labels: List<String>, selected: Int, select: (Int) -> Unit) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val gutter = LocalSpacing.current.gutter
    val small = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 560
    if (ui == PIXEL || ui == HIFI || small) {
        var menu by remember { mutableStateOf(false) }
        Box(Modifier.padding(horizontal = gutter)) {
            Row(Modifier.fillMaxWidth().background(c.primaryContainer).clickable { menu = true }
                .heightIn(min = 48.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (ui == HIFI) IconButton({ select(selected - 1) }, enabled = selected > 0) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Seção anterior")
                } else Text(if (ui == PIXEL) "> " else "${selected + 1} / ${labels.size}   ", color = c.primary)
                Text(labels[selected], Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Icon(Icons.Rounded.ExpandMore, "Selecionar seção")
                if (ui == HIFI) IconButton({ select(selected + 1) }, enabled = selected < labels.lastIndex) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Próxima seção")
                }
            }
            DropdownMenu(menu, { menu = false }) {
                labels.forEachIndexed { i, title ->
                    DropdownMenuItem(text = { Text(title) }, onClick = { menu = false; select(i) })
                }
            }
        }
        return
    }
    val twoRows = ui == MOSAIC && labels.size >= 6 && LocalDensity.current.fontScale < 1.5f
    LazyRow(contentPadding = PaddingValues(horizontal = gutter), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(labels.chunked(if (twoRows) 2 else 1)) { group, items ->
            Column {
                items.forEachIndexed { slot, label ->
                    val i = if (twoRows) group * 2 + slot else group
                    val active = selected == i
                    val plain = ui == MONOLITH || ui == AURORA
                    val color = if (active) c.primary else c.surfaceContainer
                    Column(Modifier.heightIn(min = 48.dp).padding(vertical = 2.dp)
                        .background(if (plain) Color.Transparent else color, MaterialTheme.shapes.medium)
                        .selectable(active, role = Role.Tab) { select(i) }.padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.Center) {
                        Text(if (ui == CASSETTE) "${i+1}  $label" else label,
                            color = if (!active) c.onSurfaceVariant else if (plain) c.primary else c.onPrimary,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            style = if (ui == AURORA) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelLarge)
                        if (plain && active) Spacer(Modifier.size(22.dp, 2.dp).background(c.primary))
                    }
                }
            }
        }
    }
}

@Composable
internal fun InterfaceTrack(model: MusicViewModel, track: Track, play: () -> Unit, menu: () -> Unit) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val tools: @Composable () -> Unit = {
        Row {
            FavoriteButton(model, track)
            DownloadButton(model, track)
            IconButton(menu) { Icon(Icons.Rounded.MoreVert, "Mais ações") }
        }
    }
    val label: @Composable (Modifier) -> Unit = { SongLabel(track.title, track.artist, it, track) }
    val art: @Composable () -> Unit = { Cover(track, Modifier.size(ui.artSize.dp).artistLink(track)) }
    val flat = ui == MONOLITH || ui == PIXEL
    val row = Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter,
        vertical = if (flat) 2.dp else 5.dp).clip(MaterialTheme.shapes.medium)
        .background(if (flat) c.background else c.surfaceContainer)
        .clickable(onClickLabel = "Reproduzir", onClick = play).padding(if (flat) 0.dp else 6.dp)
    BoxWithConstraints(row) {
        val stack = maxWidth < 320.dp || LocalDensity.current.fontScale > 1.25f ||
            ui == AURORA || ui == MOSAIC || ui == CASSETTE || ui == VAPOR
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (ui == PIXEL) Text("› ", color = c.primary)
                if (ui != MONOLITH && ui != VAPOR) art()
                label(Modifier.weight(1f).padding(horizontal = 8.dp))
                if (ui == MONOLITH || ui == VAPOR) art()
                if (!stack) tools()
            }
            if (stack) Row(Modifier.fillMaxWidth(), if (ui == CASSETTE) Arrangement.Start else Arrangement.End) { tools() }
            if (flat) HorizontalDivider(color = c.outlineVariant)
        }
    }
}



@Composable
internal fun trackColumns(): Int {
    if (LocalIdentity.current != MOSAIC) return 1
    val width = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.coerceAtMost(960)
    return ((width - 24) / (146 * LocalDensity.current.fontScale.coerceAtLeast(1f))).toInt().coerceIn(1, 5)
}

// Keep source indices so playing a tile in the library still starts the original ordered list.
internal fun LazyListScope.trackGrid(model: MusicViewModel, tracks: List<Track>, columns: Int, play: (Int) -> Unit) {
    items((tracks.size + columns - 1) / columns, key = { "tiles:" + tracks[it * columns].id }) { row ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(columns) { column ->
                val index = row * columns + column
                val song = tracks.getOrNull(index)
                if (song == null) Spacer(Modifier.weight(1f))
                else key(song.id) {
                    var more by remember { mutableStateOf(false) }
                    Surface(onClick = { play(index) }, modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.padding(8.dp)) {
                            Cover(song, Modifier.fillMaxWidth().aspectRatio(1f))
                            SongLabel(song.title, song.artist, Modifier.fillMaxWidth().padding(top = 8.dp), song)
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                FavoriteButton(model, song)
                                IconButton({ more = true }) { Icon(Icons.Rounded.MoreVert, "Mais ações") }
                            }
                        }
                    }
                    if (more) TrackActions(model, song, null, { more = false }) { play(index) }
                }
            }
        }
    }
}
