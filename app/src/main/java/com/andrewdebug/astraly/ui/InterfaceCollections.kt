package com.andrewdebug.astraly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontFamily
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
        LUMEN -> listOf("personal", "recent", "artists")
        DISC -> listOf("albums", "mixes", "recent")
        VAPOR -> listOf("artists", "weekly", "mixes")
    }
    return first + (standardOrder - first.toSet())
}

internal val LocalPlayingTrack = compositionLocalOf<String?> { null }
internal val LocalTrackNumber = compositionLocalOf<Int?> { null }

@Composable
internal fun InterfaceTrack(model: MusicViewModel, track: Track, play: () -> Unit, menu: () -> Unit) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val index = LocalTrackNumber.current
    val number = index?.toString()?.padStart(2, '0')
    val running = track.id == LocalPlayingTrack.current
    val more: @Composable () -> Unit = { IconButton(menu) { IdentityIcon(Icons.Rounded.MoreVert, "Mais ações") } }
    val label: @Composable (Modifier) -> Unit = { SongLabel(track.title, track.artist, it, track) }
    val row = Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter, vertical = listOf(4, 1, 9)[LocalDesign.current.density].dp)
        .clickable(onClickLabel = "Reproduzir", onClick = play)
    when (ui) {
        LUMEN -> Row(row.heightIn(min = 66.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(track.cover, Modifier.size(54.dp).artistLink(track), track.id, petal())
            label(Modifier.weight(1f).padding(horizontal = 12.dp))
            if (running) Bloom(Modifier.size(19.dp))
            more()
        }
        DISC -> Row(row.housing().padding(start = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.padding(end = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (number != null) Text(number, style = type.labelLarge, color = c.primary)
                if (track.durationMs > 0) Text(time(track.durationMs), style = type.labelSmall)
            }
            Jewel(Modifier.width(49.dp).artistLink(track)) { Cover(track, it) }
            label(Modifier.weight(1f).padding(9.dp))
            more()
        }
        MONOLITH -> Column(row) {
            Row(Modifier.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                if (running) Icon(Icons.AutoMirrored.Rounded.VolumeUp, "Tocando", Modifier.padding(end = 8.dp).size(18.dp))
                else if (number != null) Text(number, Modifier.padding(end = 12.dp), style = type.labelMedium,
                    color = c.onSurfaceVariant, fontFamily = FontFamily.Monospace)
                label(Modifier.weight(1f))
                if (track.durationMs > 0L) Text(time(track.durationMs), style = type.labelMedium)
                more()
            }
            HorizontalDivider(color = c.outlineVariant)
        }
        AURORA -> if (index == 1) {
            Column(row) {
                Box(Modifier.fillMaxWidth().heightIn(min = 136.dp)) {
                    Cover(track.cover, Modifier.matchParentSize(), track.id, androidx.compose.ui.graphics.RectangleShape)
                    Spacer(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(
                        Color.Black.copy(.89f), Color.Black.copy(.59f), Color.Black.copy(.1f)))))
                    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(.78f).padding(16.dp)) {
                        Text(track.title, style = type.headlineSmall, color = Color.White,
                            maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(track.artist, Modifier.artistLink(track), color = Color.White, style = type.bodyMedium)
                    }
                    Box(Modifier.align(Alignment.TopEnd).background(Color.Black.copy(.56f))) { more() }
                }
            }
        } else Row(row, verticalAlignment = Alignment.CenterVertically) {
            Cover(track.cover, Modifier.size(68.dp, 78.dp).artistLink(track), track.id)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(track.title, style = type.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(track.artist, Modifier.artistLink(track), color = c.onSurfaceVariant,
                    style = type.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            more()
        }
        CASSETTE -> Row(row.clip(MaterialTheme.shapes.small).fascia(false).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).paperStrip(index ?: 0).padding(start = 15.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (number != null) Text(number, Modifier.padding(end = 8.dp), color = Carbon, style = type.labelLarge)
                Column(Modifier.weight(1f)) {
                    Text(track.title, style = type.titleMedium, color = Carbon, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.fillMaxWidth().height(1.dp).background(Carbon.copy(.36f)))
                    Text(track.artist, Modifier.artistLink(track), color = Carbon, style = type.bodySmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Cover(track, Modifier.padding(start = 7.dp).size(37.dp).artistLink(track))
            }
            more()
        }
        PIXEL -> Row(row.heightIn(min = 56.dp).background(if (running) LcdInk else Color.Transparent),
            verticalAlignment = Alignment.CenterVertically) {
            if (running) DotSymbol(Sprite.SOUND, "Tocando")
            else if (number != null) DotLabel(number, scale = 1.55.sp)
            else DotSymbol(Sprite.NOTE)
            label(Modifier.weight(1f).padding(horizontal = 10.dp))
            Cover(track, Modifier.size(36.dp).artistLink(track).border(1.dp, Lcd).padding(3.dp))
            more()
        }
        HIFI -> Row(row.rack().padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.padding(end = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Pilot(running)
                if (number != null) Text(number, style = type.labelSmall)
            }
            Row(Modifier.weight(1f).inspectionGlass().padding(7.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(track, Modifier.size(43.dp).artistLink(track))
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(track.title, color = Phosphor, style = type.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, Modifier.artistLink(track), style = type.bodySmall,
                        color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            more()
        }
        VAPOR -> Row(row.padding(top = 3.dp), verticalAlignment = Alignment.Bottom) {
            val alternate = index != null && index % 2 == 0
            val sleeve = Modifier.size(67.dp, 86.dp).clip(Portal).artistLink(track)
            if (!alternate) Cover(track, sleeve)
            Row(Modifier.weight(1f).windowFrame(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = 9.dp, horizontal = 10.dp)) {
                    Text(track.artist, Modifier.artistLink(track), color = Lagoon, style = type.labelMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.title, style = type.titleLarge, color = Coral, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                more()
            }
            if (alternate) Cover(track, sleeve)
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
internal fun LazyListScope.trackGrid(model: MusicViewModel, tracks: List<Track>, columns: Int, section: String = "tiles", play: (Int) -> Unit) {
    items((tracks.size + columns - 1) / columns, key = { "$section:$it:" + tracks[it * columns].id }) { row ->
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
                                IconButton({ more = true }) { IdentityIcon(Icons.Rounded.MoreVert, "Mais ações") }
                            }
                        }
                    }
                    if (more) TrackActions(model, song, null, { more = false }) { play(index) }
                }
            }
        }
    }
}
