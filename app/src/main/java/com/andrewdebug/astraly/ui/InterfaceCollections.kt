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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeMasthead(
    greeting: String, search: () -> Unit, settings: () -> Unit, refresh: () -> Unit,
    featured: Track?, play: (Track) -> Unit, options: (Track) -> Unit, sections: List<String>,
    jump: (String) -> Unit
) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val mast = Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter)
    val tools: @Composable () -> Unit = {
        Row {
            IconButton(search) { Icon(Icons.Rounded.Search, "Buscar") }
            IconButton(refresh) { Icon(Icons.Rounded.Refresh, "Atualizar início") }
            IconButton(settings) { Icon(Icons.Rounded.Settings, "Ajustes") }
        }
    }
    val index = listOf("recent" to "Recentes", "mixes" to "Mixes", "albums" to "Álbuns",
        "artists" to "Artistas", "universe" to "Estatísticas").filter { it.first in sections }
    when (ui) {
        AURORA -> {
            val art = remember(featured?.id) { PlayerArtworkState() }
            Column(Modifier.fillMaxWidth().playerBackground(art, false, playerMotionEnabled())) {
                Row(mast, verticalAlignment = Alignment.CenterVertically) {
                    Text(greeting, Modifier.weight(1f), style = type.headlineSmall)
                    tools()
                }
                if (featured != null) Box(Modifier.fillMaxWidth().combinedClickable(
                    onClick = { play(featured) }, onLongClick = { options(featured) },
                    onClickLabel = "Reproduzir", onLongClickLabel = "Mais ações")) {
                    RecordLayout(art = { size ->
                        Cover(featured.cover, size, featured.id) { bitmap, _ ->
                            art.tint = cachedArtworkTint(featured.cover ?: featured.id, bitmap, c.primary)
                        }
                    }) {
                        Text("EM DESTAQUE", style = type.labelSmall, letterSpacing = 3.sp, color = c.primary)
                        Text(featured.title, style = type.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(featured.artist, Modifier.weight(1f).artistLink(featured), style = type.titleMedium)
                            Icon(Icons.Rounded.PlayCircle, null, Modifier.size(44.dp), tint = c.primary)
                        }
                    }
                }
            }
        }
        MONOLITH -> Column(mast) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ASTRALY", Modifier.weight(1f), style = type.labelLarge, letterSpacing = 3.sp)
                tools()
            }
            Text(greeting, fontSize = 48.sp, lineHeight = 51.sp, fontWeight = FontWeight.Black, letterSpacing = (-2).sp)
            HorizontalDivider(thickness = 2.dp, color = c.onSurface)
            LazyRow {
                itemsIndexed(index) { i, entry ->
                    Text("0${i + 1}   ${entry.second}", Modifier.clickable { jump(entry.first) }.padding(end = 24.dp, top = 15.dp, bottom = 15.dp),
                        style = type.labelLarge)
                }
            }
        }
        MOSAIC -> Column(mast, Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(Modifier.weight(1.6f).background(c.primaryContainer, MaterialTheme.shapes.large).padding(14.dp)) {
                    AstralyStar()
                    Text(greeting, style = type.headlineMedium)
                }
                Column(Modifier.weight(1f).background(c.primary, MaterialTheme.shapes.large).clickable(onClick = search)
                    .padding(14.dp)) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(32.dp), tint = c.onPrimary)
                    Text("Buscar", color = c.onPrimary, style = type.titleMedium)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton({ jump("universe") }, Modifier.weight(1f)) { Text("Minha semana") }
                FilledTonalIconButton(refresh) { Icon(Icons.Rounded.Refresh, "Atualizar início") }
                FilledTonalIconButton(settings) { Icon(Icons.Rounded.Settings, "Ajustes") }
            }
        }
        CASSETTE -> Column(mast.clip(MaterialTheme.shapes.large).fascia(false).padding(10.dp), Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(greeting, Modifier.weight(1f), style = type.titleLarge)
                tools()
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("A" to "Recentes", "B" to "Álbuns").forEach { (side, name) ->
                    DeckSwitch(Modifier.weight(1f).heightIn(min = 58.dp), false, true,
                        { jump(if (side == "A") "recent" else "albums") }) {
                        Text("$side  /  $name", Modifier.padding(8.dp), style = type.labelLarge)
                    }
                }
            }
        }
        PIXEL -> Column(mast.border(2.dp, c.primary).padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PixelStar()
                Text(greeting.uppercase(), Modifier.weight(1f).padding(start = 8.dp), style = type.titleMedium)
                tools()
            }
            index.take(3).forEachIndexed { i, entry ->
                Row(Modifier.fillMaxWidth().clickable { jump(entry.first) }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("0${i+1}  ${entry.second.uppercase()}", Modifier.weight(1f), color = c.primary, style = type.labelLarge)
                    DigitalMark(Mark.PLAY, c.primary, Modifier.size(14.dp))
                }
            }
        }
        HIFI -> Column(mast.fascia(true).padding(12.dp)) {
            Row(Modifier.background(Color(0xFF12100C)).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(greeting.uppercase(), Modifier.weight(1f), color = c.primary, style = type.labelLarge)
                tools()
            }
            LazyRow(Modifier.padding(top = 8.dp)) {
                itemsIndexed(index) { _, entry ->
                    Text(entry.second, Modifier.clickable { jump(entry.first) }.padding(14.dp), style = type.labelLarge)
                }
            }
        }
        VAPOR -> Column(Modifier.fillMaxWidth().sunset().padding(horizontal = 20.dp, vertical = 14.dp)) {
            Text("ASTRALY", letterSpacing = 5.sp, style = type.labelLarge, color = Color(0xFF87F8FF))
            Text(greeting, Modifier.fillMaxWidth(.68f).rotate(-5f).padding(vertical = 18.dp),
                style = type.headlineMedium, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Black)
            Box(Modifier.background(Color(0xCF171435), MaterialTheme.shapes.large)) { tools() }
        }
        NEBULA -> Unit
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RecentCollection(tracks: List<Track>, play: (Track) -> Unit, options: (Track) -> Unit) {
    val ui = LocalIdentity.current
    val gutter = LocalSpacing.current.gutter
    val hero = ui == VAPOR || ui == CASSETTE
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
            tracks.drop(if (hero) 1 else 0).chunked(columns).forEachIndexed { group, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEachIndexed { i, track ->
                        val large = ui == MOSAIC && row.size > 1 && i == group % row.size
                        val slot = Modifier.weight(if (large) 1.45f else 1f).clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.surfaceContainer).playable(track)
                        if (ui == MOSAIC) Column(slot.padding(8.dp)) {
                            Cover(track, Modifier.fillMaxWidth().aspectRatio(if (large) 1.1f else .8f).artistLink(track))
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

internal val LocalTrackNumber = compositionLocalOf<Int?> { null }

@Composable
internal fun InterfaceTrack(model: MusicViewModel, track: Track, play: () -> Unit, menu: () -> Unit) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val number = LocalTrackNumber.current?.toString()?.padStart(2, '0')
    val more: @Composable () -> Unit = { IconButton(menu) { Icon(Icons.Rounded.MoreVert, "Mais ações") } }
    val label: @Composable (Modifier) -> Unit = { SongLabel(track.title, track.artist, it, track) }
    val row = Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter, vertical = 4.dp)
        .clickable(onClickLabel = "Reproduzir", onClick = play)
    when (ui) {
        MONOLITH -> Column(row) {
            Row(Modifier.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                if (number != null) Text(number, Modifier.padding(end = 12.dp), style = type.labelMedium,
                    color = c.onSurfaceVariant, fontFamily = FontFamily.Monospace)
                label(Modifier.weight(1f))
                if (track.durationMs > 0L) Text(time(track.durationMs), style = type.labelMedium)
                more()
            }
            HorizontalDivider(color = c.outlineVariant)
        }
        AURORA -> Row(row, verticalAlignment = Alignment.CenterVertically) {
            Cover(track, Modifier.size(92.dp).artistLink(track))
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(track.title, style = type.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(track.artist, Modifier.artistLink(track), color = c.onSurfaceVariant,
                    style = type.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            more()
        }
        CASSETTE -> Row(row.clip(MaterialTheme.shapes.small).fascia(false).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(42.dp).background(c.primary).padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (number != null) Text(number, color = c.onPrimary, style = type.labelLarge)
                else Icon(Icons.Rounded.PlayArrow, null, tint = c.onPrimary)
            }
            label(Modifier.weight(1f).background(Color(0xFF211C18)).padding(10.dp))
            Cover(track, Modifier.size(44.dp).artistLink(track))
            more()
        }
        PIXEL -> Row(row.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            DigitalMark(Mark.PLAY, c.primary, Modifier.size(14.dp))
            if (number != null) Text(" $number", style = type.labelLarge, color = c.primary)
            label(Modifier.weight(1f).padding(horizontal = 10.dp))
            Cover(track, Modifier.size(40.dp).artistLink(track))
            more()
        }
        HIFI -> Row(row.fascia(true).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(track, Modifier.size(58.dp).artistLink(track))
            Column(Modifier.weight(1f).padding(start = 6.dp).background(Color(0xFF120F0B)).padding(8.dp)) {
                Text(track.title, color = c.primary, style = type.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(track.artist, Modifier.artistLink(track), style = type.bodyMedium,
                    color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            more()
        }
        VAPOR -> Row(row.background(Brush.horizontalGradient(listOf(Color(0xFF411848), Color(0xFF171836))),
            MaterialTheme.shapes.large).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            label(Modifier.weight(1f).padding(start = 8.dp, end = 14.dp))
            Cover(track, Modifier.size(64.dp).rotate(6f).artistLink(track))
            more()
        }
        MOSAIC -> Column(row.background(c.surfaceContainer, MaterialTheme.shapes.medium).padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(track, Modifier.size(68.dp).artistLink(track))
                label(Modifier.weight(1f).padding(start = 10.dp))
            }
            Row(Modifier.fillMaxWidth(), Arrangement.End) {
                FavoriteButton(model, track)
                DownloadButton(model, track)
                more()
            }
        }
        NEBULA -> Unit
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
                    val feature = column == row % columns && tracks.size - row * columns >= 2
                    Surface(onClick = { play(index) }, modifier = Modifier.weight(if (feature) 1.3f else 1f),
                        color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.padding(8.dp)) {
                            Cover(song, Modifier.fillMaxWidth().aspectRatio(if (feature) 1.24f else .93f))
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
