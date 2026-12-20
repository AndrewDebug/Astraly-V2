package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.ui.Identity.*
import com.andrewdebug.astraly.data.MusicReport
import com.andrewdebug.astraly.data.Ranked

// Charts and summaries always use the report supplied by the local history.
// Keep legacy/partial information beside the numbers even in the compact editions.
@Composable
internal fun ListeningLedger(data: MusicReport, recap: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val ui = LocalIdentity.current
    val type = MaterialTheme.typography
    val timeLabel = when {
        data.ms == 0L -> "Sem tempo medido"
        data.legacy > 0 -> "Tempo medido · parcial"
        else -> "Tempo ouvido"
    }
    val duration = listeningTime(data.ms)
    val entries = listOf("Músicas" to data.songs, "Artistas" to data.artists, "Álbuns" to data.albums,
        "Reproduções" to data.plays)
    val leads = listOf(data.topSongs, data.topArtists, data.topAlbums)
    val padding = Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter)
    val showTime: @Composable (Color) -> Unit = { ink ->
        Text(timeLabel, color = ink, style = type.labelLarge)
        if (data.ms > 0) Text(duration, color = ink, style = type.displaySmall,
            fontFamily = type.titleLarge.fontFamily, fontWeight = if (ui == MONOLITH) FontWeight.Light else FontWeight.SemiBold)
    }
    val table: @Composable (Color) -> Unit = { ink ->
        for ((label, count) in entries) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), color = ink, style = type.bodyMedium)
                Text(count.toString(), color = ink, style = type.titleMedium)
            }
        }
    }
    val summary: @Composable () -> Unit = {
        if (data.ms > 0) {
            Text("${listeningTime(data.average)} por dia · ${data.streak} dias seguidos", style = type.bodyLarge)
            Text("${data.completed} concluídas · ${data.skipped} puladas", style = type.bodyMedium)
        }
        if (data.legacy > 0) Text("${data.legacy} reproduções anteriores sem medição de tempo ou conclusão. " +
            "Os gráficos usam apenas tempo registrado." + if (data.undated > 0) " ${data.undated} sem data." else "",
            style = type.bodySmall, color = c.onSurfaceVariant)
    }
    val sleeve = data.topSongs.firstOrNull()?.track
    Column(padding, Arrangement.spacedBy(10.dp)) {
        when (ui) {
            AURORA -> {
                if (sleeve != null) Box(Modifier.fillMaxWidth().background(Color.Black)) {
                    Cover(sleeve.cover, Modifier.matchParentSize(), sleeve.id, RectangleShape)
                    Column(Modifier.fillMaxWidth().heightIn(min = 194.dp)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(.12f), Color.Black.copy(.91f))))
                        .padding(17.dp), Arrangement.Bottom) { showTime(Color.White) }
                } else showTime(c.primary)
                table(c.onSurface)
            }
            DISC, MONOLITH -> {
                HorizontalDivider(thickness = 2.dp, color = c.onSurface)
                showTime(c.onSurface)
                table(c.onSurfaceVariant)
                HorizontalDivider()
            }
            LUMEN, MOSAIC -> {
                Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                    .background(c.primary).padding(15.dp)) { showTime(c.onPrimary) }
                for (i in 0..2 step 2) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(7.dp)) {
                    repeat(2) { j ->
                        val (label, count) = entries[i + j]
                        Column(Modifier.weight(if (j == i / 2) 1.16f else 1f)
                            .background(if (j == i / 2) c.primaryContainer else c.surfaceContainerHigh,
                                MaterialTheme.shapes.large).padding(12.dp)) {
                            Text(count.toString(), style = type.headlineMedium)
                            Text(label, style = type.bodyMedium)
                        }
                    }
                }
            }
            CASSETTE -> {
                Column(Modifier.fillMaxWidth().fascia(false).padding(7.dp)) {
                    Column(Modifier.fillMaxWidth().inspectionGlass().padding(12.dp)) { showTime(c.primary) }
                    Column(Modifier.fillMaxWidth().paperStrip(1).padding(horizontal = 22.dp, vertical = 8.dp)) {
                        table(Carbon)
                    }
                }
            }
            PIXEL -> LcdPanel(Modifier.fillMaxWidth()) {
                DotLabel("Escutas", color = LcdInk)
                showTime(LcdInk)
                HorizontalDivider(color = LcdInk)
                table(LcdInk)
            }
            HIFI -> Column(Modifier.fillMaxWidth().rack().padding(16.dp), Arrangement.spacedBy(8.dp)) {
                Column(Modifier.fillMaxWidth().inspectionGlass().padding(10.dp)) { showTime(Phosphor) }
                table(c.onSurface)
            }
            VAPOR -> Box(Modifier.fillMaxWidth().loggia(Room.ARCHIVE).padding(vertical = 18.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (sleeve != null) ReflectedSleeve(Modifier.fillMaxWidth(.52f)) { Cover(sleeve, it) }
                    VaporWindow(timeLabel, Modifier.fillMaxWidth(.9f)) {
                        Column(Modifier.padding(10.dp)) {
                            if (data.ms > 0L) Text(duration, style = type.headlineMedium, color = Lagoon)
                            table(c.onSurface)
                        }
                    }
                }
            }
            NEBULA -> Unit
        }
        summary()
        leads.forEachIndexed { index, rows ->
            rows.firstOrNull()?.let {
                Text(listOf("Música", "Artista", "Álbum")[index] + "  ·  " + it.title(index),
                    maxLines = 2, overflow = TextOverflow.Ellipsis, style = type.bodyMedium)
            }
        }
        when (ui) {
            HIFI -> SelectorButton(false, recap, Modifier.fillMaxWidth()) { Text("Astraly Recap") }
            CASSETTE -> DeckSwitch(Modifier.fillMaxWidth().heightIn(min = 55.dp), false, true, recap) {
                Text("Abrir Astraly Recap", Modifier.padding(10.dp), color = Manila)
            }
            PIXEL -> Box(Modifier.fillMaxWidth().border(2.dp, Lcd).clickable(role = Role.Button, onClick = recap)
                .heightIn(min = 50.dp), Alignment.Center) { DotLabel("Astraly Recap") }
            else -> Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = recap)
                .heightIn(min = 54.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Text("Astraly Recap", Modifier.weight(1f), style = type.titleLarge, color = c.primary)
                Icon(Icons.Rounded.ArrowOutward, "Abrir")
            }
        }
    }
}

// One ranking order, also used by the five-entry pages in Recap. Only a ranking
// inside the statistics screen accepts a tap, leaving Recap's page gestures alone.
@Composable
internal fun RankedEntry(index: Int, row: Ranked, category: Int, open: (() -> Unit)? = null) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val number = (index + 1).toString().padStart(2, '0')
    val name = row.title(category)
    val body = buildList {
        if (category != 1) add(row.track.artist)
        add("${row.plays}×")
        if (row.ms > 0) add(listeningTime(row.ms))
        if (row.legacy > 0) add("parcial")
    }.joinToString(" · ")
    val gutter = if (open == null) 0.dp else LocalSpacing.current.gutter
    val item = Modifier.fillMaxWidth().padding(horizontal = gutter)
        .then(if (open == null) Modifier else Modifier.clickable(onClick = open))
    val info: @Composable (Modifier) -> Unit = { bounds ->
        Column(bounds, Arrangement.spacedBy(3.dp)) {
            Text(name, color = if (ui == HIFI) Phosphor else c.onSurface,
                style = if (ui == AURORA || ui == VAPOR) type.titleLarge else type.titleMedium,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(body, style = type.bodySmall, color = c.onSurfaceVariant)
        }
    }
    when (ui) {
        MONOLITH -> Column(item) {
            HorizontalDivider()
            Row(Modifier.heightIn(min = 56.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Text(number, fontFamily = FontFamily.Monospace, color = c.onSurfaceVariant)
                info(Modifier.weight(1f).padding(vertical = 6.dp))
                Cover(row.track, Modifier.size(36.dp))
            }
        }
        PIXEL -> Row(item.background(if (index == 0) LcdInk else Color.Transparent)
            .padding(8.dp).heightIn(min = 48.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
            DotLabel(number)
            if (index == 0) DotSymbol(Sprite.STAR, "Primeiro lugar")
            info(Modifier.weight(1f))
            Cover(row.track, Modifier.size(40.dp).border(1.dp, Lcd))
        }
        CASSETTE -> TapeSpine("$number / $name", body, index, item, selected = index == 0) {
            Cover(row.track, Modifier.size(44.dp))
        }
        AURORA -> if (index == 0) {
            Column(item) {
                Cover(row.track, Modifier.fillMaxWidth().aspectRatio(2.12f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(number, style = type.headlineMedium, color = c.primary)
                    info(Modifier.weight(1f).padding(start = 14.dp, top = 9.dp))
                }
            }
        } else Row(item, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Cover(row.track, Modifier.size(50.dp, 60.dp))
            info(Modifier.weight(1f))
            Text(number, style = type.titleLarge)
        }
        MOSAIC -> Row(item.background(if (index % 3 == 0) c.primaryContainer else c.surfaceContainerHigh,
            MaterialTheme.shapes.large).padding(9.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
            Box {
                Cover(row.track, Modifier.size(if (index % 3 == 0) 80.dp else 52.dp))
                Text(number, Modifier.background(c.primary, MaterialTheme.shapes.small).padding(5.dp),
                    color = c.onPrimary, style = type.labelMedium)
            }
            info(Modifier.weight(1f))
        }
        HIFI -> Row(item.rack().padding(13.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Column(Modifier.inspectionGlass().padding(8.dp)) { Text(number, color = Phosphor, style = type.titleLarge) }
            info(Modifier.weight(1f))
            Cover(row.track, Modifier.size(42.dp))
        }
        VAPOR -> Row(item, verticalAlignment = Alignment.Bottom) {
            val portrait: @Composable () -> Unit = { Cover(row.track, Modifier.size(65.dp, 78.dp).clip(Portal)) }
            if (index % 2 == 0) portrait()
            Column(Modifier.weight(1f).windowFrame().padding(8.dp)) {
                Text(number, style = type.labelMedium, color = Lagoon)
                info(Modifier.fillMaxWidth())
            }
            if (index % 2 != 0) portrait()
        }
        LUMEN, DISC, NEBULA -> Row(item.heightIn(min = 56.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text((index + 1).toString(), color = c.primary, style = type.titleLarge)
            Cover(row.track, Modifier.size(54.dp))
            info(Modifier.weight(1f))
            if (open != null) Icon(if (category == 0) Icons.Rounded.PlayArrow else Icons.Rounded.ChevronRight, null)
        }
    }
}

@Composable
internal fun Modifier.recapScene(page: Int, accent: Color, focus: Offset, radius: Float): Modifier {
    val c = MaterialTheme.colorScheme
    return when (LocalIdentity.current) {
        MONOLITH -> background(Color.Black)
        VAPOR -> loggia(Room.entries[page % Room.entries.size])
        CASSETTE -> fascia(false).padding(horizontal = 9.dp, vertical = 7.dp).background(c.background)
        HIFI -> rack().padding(horizontal = 14.dp, vertical = 10.dp).inspectionGlass()
        PIXEL -> padding(7.dp).border(2.dp, Lcd)
        LUMEN, DISC, MOSAIC -> background(c.background)
        AURORA, NEBULA -> background(Brush.radialGradient(
            listOf(accent.copy(if (c.background == Color.Black) .13f else .24f), Color.Transparent), focus, radius))
    }
}

@Composable
internal fun RecapTitle(period: String, title: String, page: Int) {
    val ui = LocalIdentity.current
    val type = MaterialTheme.typography
    val c = MaterialTheme.colorScheme
    val width = Modifier.fillMaxWidth()
    when (ui) {
        LUMEN, DISC, NEBULA -> {
            Text(period, color = c.primary, style = type.labelLarge)
            Text(title, style = type.headlineLarge, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
        }
        MONOLITH -> Column(width, Arrangement.spacedBy(12.dp)) {
            Text(period, style = type.labelMedium, color = c.onSurfaceVariant)
            HorizontalDivider(thickness = 2.dp, color = c.onSurface)
            Text(title, style = type.headlineMedium.copy(fontWeight = FontWeight.Light, letterSpacing = (-.7).sp))
        }
        AURORA -> Column(width, Arrangement.spacedBy(4.dp)) {
            Text(period.uppercase(), style = type.labelMedium, letterSpacing = 1.2.sp, color = c.primary)
            Text(title, style = type.headlineMedium, fontSize = 33.sp, lineHeight = 37.sp)
        }
        MOSAIC -> Row(width, Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f).background(c.primaryContainer, MaterialTheme.shapes.large).padding(14.dp)) {
                Text(period, style = type.bodySmall)
                Text(title, style = type.headlineSmall)
            }
            Box(Modifier.size(60.dp).background(c.primary, CircleShape), Alignment.Center) {
                Text((page + 1).toString(), style = type.titleLarge, color = c.onPrimary)
            }
        }
        CASSETTE -> Column(width.paperStrip(page).padding(horizontal = 23.dp, vertical = 10.dp)) {
            Text(period, color = Carbon, style = type.labelMedium)
            HorizontalDivider(color = Carbon)
            Text(title, color = Carbon, style = type.headlineSmall)
        }
        PIXEL -> LcdPanel(width) {
            DotLabel(title, color = LcdInk, scale = 2.25.sp)
            Text(period, style = type.labelLarge)
        }
        HIFI -> Column(width, Arrangement.spacedBy(6.dp)) {
            Text(period, color = Phosphor, style = type.titleMedium)
            Text(title, style = type.headlineMedium)
            HorizontalDivider(color = Phosphor)
        }
        VAPOR -> VaporWindow(period, width) {
            Text(title, Modifier.padding(10.dp), style = type.headlineMedium, color = Coral)
        }
    }
}

@Composable
internal fun HighlightSleeves(rows: List<Ranked>) {
    val first = rows.firstOrNull()?.track ?: return
    val primary: @Composable (Modifier) -> Unit = { Cover(first, it) }
    val width = Modifier.fillMaxWidth()
    when (LocalIdentity.current) {
        MONOLITH -> Row(width, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            rows.take(3).forEach { Cover(it.track, Modifier.weight(1f).aspectRatio(1f)) }
        }
        LUMEN, DISC, MOSAIC -> Row(width, Arrangement.spacedBy(7.dp)) {
            primary(Modifier.weight(2f).aspectRatio(1f))
            if (rows.size > 1) Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                rows.drop(1).take(2).forEach { Cover(it.track, width.aspectRatio(1.04f)) }
            }
        }
        AURORA -> {
            primary(width.aspectRatio(1.21f))
            if (rows.size > 1) Row(width, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                rows.drop(1).take(3).forEach { Cover(it.track, Modifier.weight(1f).aspectRatio(1.32f)) }
            }
        }
        HIFI -> Row(width.rack().padding(13.dp).inspectionGlass().padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            rows.take(3).forEach { Cover(it.track, Modifier.weight(1f).aspectRatio(1f)) }
        }
        CASSETTE -> TapeShell(primary) { 0f }
        PIXEL -> Row(width.border(1.dp, Lcd).padding(8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            DotSymbol(Sprite.STAR, modifier = Modifier.size(30.dp))
            primary(Modifier.weight(1f).aspectRatio(1f))
            DotSymbol(Sprite.STAR, modifier = Modifier.size(30.dp))
        }
        VAPOR -> ReflectedSleeve(Modifier.fillMaxWidth(.78f), primary)
        NEBULA -> Unit
    }
}

@Composable
internal fun RecapNumber(value: String) {
    val c = MaterialTheme.colorScheme
    val ui = LocalIdentity.current
    val type = MaterialTheme.typography
    if (ui == PIXEL) {
        DotLabel(value, Modifier.padding(vertical = 10.dp), scale = 4.sp)
        return
    }
    val outfit = when (ui) {
        HIFI, CASSETTE -> Modifier.fillMaxWidth().inspectionGlass().padding(12.dp)
        MOSAIC -> Modifier.background(c.surfaceContainerHigh, MaterialTheme.shapes.large).padding(16.dp)
        VAPOR -> Modifier.windowFrame().padding(10.dp)
        MONOLITH -> Modifier.fillMaxWidth()
        else -> Modifier
    }
    Text(value, outfit, style = type.displayMedium, fontFamily = type.titleLarge.fontFamily,
        fontWeight = if (ui == MONOLITH || ui == AURORA) FontWeight.Light else FontWeight.Black,
        color = if (ui == HIFI) Phosphor else c.primary,
        textAlign = if (ui == MONOLITH) TextAlign.Start else TextAlign.Center)
}

@Composable
internal fun WeekEntry(summary: String, artist: String?, open: (Boolean) -> Unit) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val label = "Seu universo musical"
    val stats = Modifier.clickable(role = Role.Button, onClickLabel = "Abrir estatísticas") { open(false) }
    val recap = { open(true) }
    val area = Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter, vertical = 7.dp)
    val reading: @Composable (Modifier, Color) -> Unit = { bounds, ink ->
        Column(bounds.heightIn(min = 52.dp), Arrangement.spacedBy(5.dp)) {
            Text(summary, color = ink, style = when (ui) {
                MONOLITH, AURORA -> type.headlineSmall
                PIXEL, HIFI -> type.labelLarge
                else -> type.titleMedium
            })
            artist?.let { Text(it, style = type.bodyMedium, color = ink.copy(.86f), maxLines = 2,
                overflow = TextOverflow.Ellipsis) }
        }
    }
    when (ui) {
        LUMEN, DISC, AURORA -> Column(area.then(stats), Arrangement.spacedBy(10.dp)) {
            HorizontalDivider(color = c.primary)
            Text(label.uppercase(), style = type.labelMedium, color = c.primary, letterSpacing = 1.4.sp)
            reading(Modifier.fillMaxWidth(.94f), c.onSurface)
            TextButton(recap, Modifier.align(Alignment.End)) { Text("Astraly Recap  ↗", style = type.titleLarge) }
        }
        MONOLITH -> Column(area) {
            Text(label, style = type.labelMedium, color = c.onSurfaceVariant)
            reading(Modifier.fillMaxWidth().then(stats).padding(vertical = 8.dp), c.onSurface)
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().clickable(onClick = recap).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Astraly Recap", Modifier.weight(1f))
                Icon(Icons.Rounded.ArrowOutward, "Abrir")
            }
        }
        MOSAIC -> Row(area, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1.6f).clip(MaterialTheme.shapes.large).background(c.primary)
                .then(stats).padding(12.dp)) {
                Text(label, style = type.labelMedium, color = c.onPrimary)
                reading(Modifier.padding(top = 7.dp), c.onPrimary)
            }
            Column(Modifier.weight(1f).clip(MaterialTheme.shapes.medium).background(c.secondary)
                .clickable(onClick = recap).padding(10.dp), Arrangement.spacedBy(14.dp)) {
                Icon(Icons.Rounded.ArrowOutward, null, tint = c.background)
                Text("Astraly Recap", color = c.background, style = type.titleMedium)
            }
        }
        CASSETTE -> Column(area.fascia(false).padding(8.dp)) {
            TapeSpine(label, listOfNotNull(summary, artist).joinToString(" • "), 1, Modifier.then(stats), selected = true)
            DeckSwitch(Modifier.fillMaxWidth().heightIn(min = 52.dp), false, true, recap) {
                Text("Astraly Recap", Modifier.padding(8.dp), color = Manila, style = type.labelLarge)
            }
        }
        PIXEL -> Column(area.border(2.dp, Lcd).padding(6.dp)) {
            DotLabel(label, Modifier.fillMaxWidth().background(Lcd).padding(5.dp), LcdInk, 1.62.sp)
            reading(Modifier.fillMaxWidth().then(stats).padding(vertical = 7.dp), Lcd)
            Row(Modifier.fillMaxWidth().clickable(onClick = recap).heightIn(min = 48.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                DotSymbol(Sprite.RIGHT)
                DotLabel("Astraly Recap")
            }
        }
        HIFI -> Column(area.rack().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(label.uppercase(), color = Manila, style = type.labelMedium)
            reading(Modifier.fillMaxWidth().padding(vertical = 6.dp).inspectionGlass().then(stats).padding(10.dp), Phosphor)
            SelectorButton(false, recap, Modifier.fillMaxWidth()) { Text("Astraly Recap") }
        }
        VAPOR -> VaporWindow(label, area) {
            Row(Modifier.fillMaxWidth().then(stats).padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                RoomRelief(Room.ORACLE, Modifier.size(68.dp))
                reading(Modifier.weight(1f).padding(start = 12.dp), Lagoon)
            }
            TextButton(recap, Modifier.align(Alignment.End)) { Text("Astraly Recap  ↗", style = type.titleMedium) }
        }
        NEBULA -> Unit
    }
}
