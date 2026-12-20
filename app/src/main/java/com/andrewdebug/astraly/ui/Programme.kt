package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.ui.Identity.*
import androidx.compose.foundation.selection.selectableGroup
import com.andrewdebug.astraly.data.Track
import kotlin.math.roundToInt

// A presentation unit is never a playlist. Pass the absolute index through to
// the owner, including incomplete albums, appended results and offline albums.
internal fun LazyListScope.programme(
    ui: Identity, model: MusicViewModel, songs: List<Track>, lanes: Int,
    section: String, play: (Int) -> Unit
) {
    if (songs.isEmpty()) return
    if (ui == MOSAIC && lanes > 1) {
        trackGrid(model, songs, lanes, section, play)
        return
    }
    val span = when (ui) {
        HIFI -> 5
        CASSETTE, PIXEL -> 6
        VAPOR -> 2
        AURORA -> 4
        else -> 1
    }
    items((songs.size + span - 1) / span, key = { n ->
        "$section:${ui.id}:${songs[n * span].id}:$n"
    }) { n ->
        val first = n * span
        val end = minOf(first + span, songs.size)
        val indices = first until end
        if (span == 1) {
            CompositionLocalProvider(LocalTrackNumber provides first + 1) {
                TrackRow(model, songs[first]) { play(first) }
            }
            return@items
        }
        var menu by remember { mutableStateOf<Track?>(null) }
        val open: (Int) -> Unit = { menu = songs[it] }
        val bounds = Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter, vertical = 6.dp)
        when (ui) {
            CASSETTE -> Insert(songs, indices, n, bounds, open, play)
            HIFI -> MemoryBank(songs, indices, bounds, open, play)
            PIXEL -> Cartridge(songs, indices, bounds, open, play)
            AURORA -> ProgrammePrint(songs, indices, n, bounds, open, play)
            VAPOR -> ArcadePair(songs, indices, n, bounds, open, play)
            else -> Unit
        }
        menu?.let { target ->
            val index = indices.firstOrNull { songs[it].id == target.id }
            if (index != null) key(target.id) {
                TrackActions(model, songs[index], null, { menu = null }) { play(index) }
            }
        }
    }
}

@Composable
private fun Options(song: Track, i: Int, show: (Int) -> Unit, ink: Color = LocalContentColor.current) {
    IconButton({ show(i) }) { IdentityIcon(Icons.Rounded.MoreVert, "Ações de ${song.title}", tint = ink) }
}

// Consecutive tracks share one folded index insert. The printed numbers are
// global positions, never disc numbers or invented track metadata.
@Composable
private fun Insert(songs: List<Track>, indices: IntRange, slot: Int, bounds: Modifier,
    menu: (Int) -> Unit, play: (Int) -> Unit) {
    val type = MaterialTheme.typography
    Column(bounds.clip(RoundedCornerShape(4.dp)).fascia(false).padding(6.dp)) {
        Column(Modifier.fillMaxWidth().paperStrip(slot).padding(start = 20.dp, end = 13.dp, bottom = 7.dp)) {
            val start = indices.first
            val current = LocalPlayingTrack.current
            Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Cover(songs[start].cover, Modifier.size(52.dp).artistLink(songs[start]), songs[start].id, RectangleShape)
                Column(Modifier.weight(1f)) {
                    Text("${start + 1} — ${indices.last + 1}", style = type.titleLarge, color = Carbon,
                        fontWeight = FontWeight.Black)
                    val duration = indices.sumOf { songs[it].durationMs }
                    if (indices.all { songs[it].durationMs > 0 }) Text(time(duration), style = type.labelMedium,
                        color = Carbon, fontFamily = FontFamily.Monospace)
                }
                DeckSwitch(Modifier.size(52.dp), false, true, { play(start) }) {
                    Icon(Icons.Rounded.PlayArrow, "Tocar a partir de ${songs[start].title}", tint = Manila)
                }
            }
            HorizontalDivider(thickness = 2.dp, color = Carbon)
            indices.forEach { i ->
                val song = songs[i]
                Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Tocar") { play(i) }
                    .heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text((i + 1).toString().padStart(2, '0'),
                        Modifier.background(if (song.id == current) Carbon else Color.Transparent).padding(4.dp),
                        color = if (song.id == current) Manila else Carbon, style = type.labelMedium)
                    Column(Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 5.dp)) {
                        Text(song.title, style = type.titleMedium, color = Carbon,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(song.artist, Modifier.artistLink(song), style = type.bodySmall, color = Carbon.copy(.85f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Options(song, i, menu, Carbon)
                }
                HorizontalDivider(color = Carbon.copy(.26f))
            }
        }
    }
}

// Selecting a memory changes the readout without seeking. The play key and
// the track titles remain direct playback actions, just like the original list.
@Composable
private fun MemoryBank(songs: List<Track>, indices: IntRange, bounds: Modifier,
    menu: (Int) -> Unit, play: (Int) -> Unit) {
    val playing = LocalPlayingTrack.current
    var memory by rememberSaveable { mutableIntStateOf(-1) }
    val chosen = if (memory in indices) memory else indices.firstOrNull { songs[it].id == playing } ?: indices.first
    val song = songs[chosen]
    val range = indices.last - indices.first
    val type = MaterialTheme.typography
    Column(bounds.rack().padding(horizontal = 15.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f).inspectionGlass().clickable(onClickLabel = "Reproduzir") { play(chosen) }
                .padding(9.dp), Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.PlayArrow, "Tocar", tint = Phosphor)
                    Text((chosen + 1).toString().padStart(2, '0'), Modifier.weight(1f),
                        style = type.labelLarge, color = Phosphor)
                    if (song.durationMs > 0L) Text(time(song.durationMs), style = type.labelMedium, color = Phosphor)
                }
                Text(song.title, style = type.titleMedium, color = Phosphor, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(song.artist, Modifier.artistLink(song), style = type.bodySmall, color = Manila,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (range > 0) RackDial("Selecionar faixa", (chosen - indices.first).toFloat() / range,
                { (indices.first + 1 + (it * range).roundToInt()).toString().padStart(2, '0') }) {
                memory = indices.first + (it * range).roundToInt()
            }
        }
        Column(Modifier.fillMaxWidth().selectableGroup().padding(top = 8.dp)) {
            indices.forEach { i ->
                val t = songs[i]
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SelectorButton(chosen == i, { memory = i }, Modifier.width(50.dp), Role.RadioButton) {
                        Text((i + 1).toString(), style = type.labelMedium)
                    }
                    Row(Modifier.weight(1f).clickable(onClickLabel = "Tocar ${t.title}") { play(i) }
                        .heightIn(min = 52.dp).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (playing == t.id) Icon(Icons.Rounded.PlayArrow, "Tocando", tint = Phosphor)
                        Text(t.title, style = type.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = if (chosen == i) Phosphor else Manila)
                    }
                    Options(t, i, menu, Manila)
                }
            }
        }
    }
}

@Composable
private fun Cartridge(songs: List<Track>, indices: IntRange, bounds: Modifier,
    menu: (Int) -> Unit, play: (Int) -> Unit) {
    val current = LocalPlayingTrack.current
    var pointer by rememberSaveable { mutableIntStateOf(-1) }
    val cursor = if (pointer in indices) pointer else indices.firstOrNull { songs[it].id == current } ?: indices.first
    val focus = songs[cursor]
    val type = MaterialTheme.typography
    val tick = playerTick()
    Column(bounds.border(2.dp, Lcd).padding(5.dp)) {
        Row(Modifier.fillMaxWidth().lcdFrame().padding(6.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
            Cover(focus.cover, Modifier.size(50.dp).artistLink(focus).border(2.dp, LcdInk).padding(3.dp),
                focus.id, RectangleShape)
            Column(Modifier.weight(1f)) {
                DotLabel("${cursor + 1}/${songs.size}", color = LcdInk, scale = 1.5.sp)
                Text(focus.artist, Modifier.artistLink(focus), color = LcdInk, style = type.labelLarge, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
            }
            IconButton({ tick(); play(cursor) }) { DotSymbol(Sprite.PLAY, "Tocar ${focus.title}", color = LcdInk) }
        }
        indices.forEach { i ->
            val t = songs[i]
            val selected = i == cursor
            val color = if (selected) LcdInk else Lcd
            Row(Modifier.fillMaxWidth().background(if (selected) Lcd else LcdInk),
                verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clickable(onClickLabel = "Reproduzir") { tick(); pointer = i; play(i) }
                    .heightIn(min = 48.dp).padding(start = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (current == t.id) DotSymbol(Sprite.SOUND, "Tocando", color = color)
                    else if (selected) DotSymbol(Sprite.RIGHT, "Selecionada", color = color)
                    else DotLabel((i + 1).toString().padStart(2, '0'), color = color, scale = 1.45.sp)
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Text(t.title, style = type.labelLarge, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(t.artist, Modifier.artistLink(t), color = color, style = type.labelSmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Options(t, i, menu, color)
            }
        }
        if (indices.first != indices.last) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ tick(); pointer = if (cursor == indices.first) indices.last else cursor - 1 }) {
                DotSymbol(Sprite.UP, "Faixa acima")
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                indices.forEach { i -> Spacer(Modifier.weight(1f).height(6.dp).background(Lcd.copy(if (cursor == i) 1f else .25f))) }
            }
            IconButton({ tick(); pointer = if (cursor == indices.last) indices.first else cursor + 1 }) {
                DotSymbol(Sprite.DOWN, "Faixa abaixo")
            }
        }
    }
}

@Composable
private fun ProgrammePrint(songs: List<Track>, indices: IntRange, page: Int, bounds: Modifier,
    menu: (Int) -> Unit, play: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val lead = songs[indices.first]
    val current = LocalPlayingTrack.current
    BoxWithConstraints(bounds) {
        val stillHeight = (maxWidth * .55f).coerceIn(190.dp, 300.dp)
        val spread = maxWidth >= 588.dp * LocalDensity.current.fontScale
        val still: @Composable (Modifier) -> Unit = { area ->
            Box(area.clickable(onClickLabel = "Reproduzir") { play(indices.first) }) {
                Cover(lead.cover, Modifier.matchParentSize(), lead.id, RectangleShape)
                Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                    Color.Transparent, Color.Black.copy(.58f), Color.Black.copy(.94f)))))
                Column(Modifier.fillMaxWidth().align(Alignment.BottomStart).padding(14.dp)) {
                    Text((indices.first + 1).toString().padStart(2, '0'), style = type.labelLarge,
                        color = Color.White, modifier = Modifier.background(Color.Black.copy(.56f)).padding(4.dp))
                    Text(lead.title, style = type.headlineMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        color = Color.White)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(lead.artist, Modifier.weight(1f).artistLink(lead), style = type.bodyMedium,
                            color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Options(lead, indices.first, menu, Color.White)
                    }
                }
            }
        }
        val credits: @Composable (Modifier) -> Unit = { area ->
            Column(area) {
                for (i in indices.drop(1)) {
                    val song = songs[i]
                    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Tocar") { play(i) }
                        .padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cover(song.cover, Modifier.size(49.dp, 66.dp).artistLink(song), song.id, RectangleShape)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(song.title, style = type.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(song.artist, Modifier.artistLink(song), style = type.bodyMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, color = c.primary)
                        }
                        if (song.durationMs > 0L && LocalDensity.current.fontScale < 1.35f)
                            Text(time(song.durationMs), style = type.labelMedium, color = c.onSurfaceVariant)
                        Options(song, i, menu)
                    }
                    HorizontalDivider(color = if (current == song.id) c.primary else c.outlineVariant)
                }
            }
        }
        if (spread && indices.first != indices.last) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
            val photo = Modifier.weight(.43f).heightIn(min = 284.dp)
            if (page % 2 == 0) still(photo)
            credits(Modifier.weight(.57f))
            if (page % 2 == 1) still(photo)
        } else Column {
            still(Modifier.fillMaxWidth().heightIn(min = stillHeight))
            credits(Modifier.fillMaxWidth())
        }
    }
}

// An arcade of paired arches. Art and titles are live hit targets. Long titles
// expand below the print, with no overlap between the two elevations.
@Composable
private fun ArcadePair(songs: List<Track>, indices: IntRange, page: Int, bounds: Modifier,
    menu: (Int) -> Unit, play: (Int) -> Unit) {
    val type = MaterialTheme.typography
    val playing = LocalPlayingTrack.current
    BoxWithConstraints(bounds) {
        val span = maxWidth
        val pair = indices.last != indices.first && span >= 275.dp * LocalDensity.current.fontScale
        val arch: @Composable (Int, Modifier) -> Unit = { i, area ->
            val track = songs[i]
            val high = (i + page) % 2 == 0
            val ink = if (high) Lagoon else Coral
            Column(area.padding(top = if (high || !pair) 0.dp else 36.dp)
                .clickable(onClickLabel = "Tocar") { play(i) }) {
                val height = if (pair) (span * if (high) .58f else .46f).coerceAtMost(242.dp)
                    else (span * .52f).coerceAtMost(182.dp)
                Box(Modifier.fillMaxWidth().height(height)
                    .clip(Portal).background(Midnight).border(if (playing == track.id) 3.dp else 1.dp, ink, Portal)
                    .padding(5.dp), Alignment.BottomCenter) {
                    Cover(track.cover, Modifier.matchParentSize(), track.id, Portal)
                    Box(Modifier.background(Midnight).padding(horizontal = 9.dp, vertical = 3.dp)) {
                        Text((i + 1).toString().padStart(2, '0'), color = ink, style = type.labelMedium)
                    }
                }
                Column(Modifier.fillMaxWidth().windowFrame().padding(start = 10.dp, end = 4.dp, top = 7.dp)) {
                    Text(track.title, color = ink, style = type.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(track.artist, Modifier.weight(1f).artistLink(track), color = Color.White,
                            style = type.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Options(track, i, menu, ink)
                    }
                }
            }
        }
        if (pair) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            indices.forEach { i -> arch(i, Modifier.weight(1f)) }
        } else Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            indices.forEach { i -> arch(i, Modifier.fillMaxWidth()) }
        }
    }
}


// History rows are keyed by the event in the caller. Two plays of one recording
// can have distinct times and must never share their remove action.
@Composable
internal fun HistoryEntry(model: MusicViewModel, event: com.andrewdebug.astraly.data.PlayEvent,
    index: Int, clock: String?, play: () -> Unit) {
    val ui = LocalIdentity.current
    val song = event.track
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var actions by remember(event.id) { mutableStateOf(false) }
    val more: @Composable () -> Unit = {
        IconButton({ actions = true }) { IdentityIcon(Icons.Rounded.MoreVert, "Ações de ${song.title}") }
    }
    val tap = Modifier.clickable(onClickLabel = "Reproduzir", onClick = play)
    val line = Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter, vertical = 4.dp)
    val label: @Composable (Modifier) -> Unit = { area -> SongLabel(song.title, song.artist, area, song) }
    when (ui) {
        MONOLITH -> {
            Row(line.then(tap).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                clock?.let { Text(it, Modifier.widthIn(max = 94.dp).padding(end = 9.dp),
                    style = type.labelMedium, fontFamily = FontFamily.Monospace, color = c.onSurfaceVariant) }
                label(Modifier.weight(1f))
                more()
            }
            HorizontalDivider()
        }
        DISC, LUMEN, MOSAIC -> Row(line.then(tap), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Cover(song, Modifier.size(60.dp).artistLink(song))
            Column(Modifier.weight(1f).housing().padding(11.dp)) {
                if (clock != null) Text(clock, style = type.labelMedium, color = c.secondary)
                label(Modifier.fillMaxWidth())
            }
            more()
        }
        AURORA -> Row(line.then(tap), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Cover(song.cover, Modifier.size(72.dp, 96.dp).artistLink(song), song.id, RectangleShape)
            Column(Modifier.weight(1f)) {
                if (clock != null) Text(clock, style = type.labelSmall, color = c.primary)
                Text(song.title, style = type.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(song.artist, Modifier.artistLink(song), style = type.bodyMedium)
            }
            more()
        }
        PIXEL -> Column(line.then(tap).border(1.dp, Lcd.copy(.48f)).padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DotSymbol(Sprite.CLOCK, modifier = Modifier.padding(end = 7.dp))
                if (clock != null) DotLabel(clock, Modifier.weight(1f), scale = 1.54.sp)
                else Spacer(Modifier.weight(1f))
                more()
            }
            label(Modifier.fillMaxWidth())
        }
        CASSETTE -> TapeSpine(song.title, listOfNotNull(clock, song.artist).joinToString(" · "),
            index, line.then(tap)) { more() }
        HIFI -> Row(line.rack().then(tap).padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).inspectionGlass().padding(10.dp)) {
                if (clock != null) Text(clock, color = Phosphor, style = type.labelMedium)
                label(Modifier.fillMaxWidth())
            }
            more()
        }
        VAPOR -> Row(line.then(tap), verticalAlignment = Alignment.Bottom) {
            Cover(song.cover, Modifier.size(62.dp, 90.dp).artistLink(song), song.id, Portal)
            VaporWindow(clock ?: song.artist, Modifier.weight(1f)) {
                Row(Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    label(Modifier.weight(1f))
                    more()
                }
            }
        }
        NEBULA -> Unit
    }
    if (actions) TrackActions(model, song, null, { actions = false }, event, play)
}
