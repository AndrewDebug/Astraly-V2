package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import com.andrewdebug.astraly.data.CatalogCard
import com.andrewdebug.astraly.data.CatalogSection
import kotlin.math.roundToInt

// Artwork slot is supplied by the owning catalog/playlist. Album links, pin badges,
// custom covers and offline counts therefore survive the change in composition.
@Composable
internal fun CollectionArt(
    title: String, detail: String?, modifier: Modifier, index: Int = 0, small: Boolean = false,
    byline: (() -> Unit)? = null, extra: (@Composable () -> Unit)? = null,
    picture: @Composable (Modifier) -> Unit
) {
    val c = MaterialTheme.colorScheme
    val ui = LocalIdentity.current
    val type = MaterialTheme.typography
    val caption: @Composable (Modifier) -> Unit = { style ->
        Column(style, Arrangement.spacedBy(3.dp)) {
            Text(title, style = when (ui) {
                AURORA, VAPOR -> type.titleLarge
                HIFI -> type.labelLarge
                else -> type.titleMedium
            }, color = if (ui == HIFI) Phosphor else c.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (!detail.isNullOrBlank()) Text(detail, style = type.bodySmall,
                modifier = if (byline != null) Modifier.clickable(onClick = byline) else Modifier,
                color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    when (ui) {
        LUMEN, DISC -> Column(modifier.padding(vertical = 6.dp)) {
            if (ui == DISC) Jewel(Modifier.widthIn(max = 245.dp).fillMaxWidth(), art = picture)
            else picture(Modifier.widthIn(max = 224.dp).fillMaxWidth().aspectRatio(1.13f).clip(petal()))
            Row(Modifier.padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                caption(Modifier.weight(1f))
                extra?.invoke()
            }
        }
        AURORA -> Column(modifier) {
            picture(Modifier.fillMaxWidth().aspectRatio(if (small) .86f else 1.84f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                caption(Modifier.weight(1f).padding(top = 10.dp, bottom = 14.dp))
                extra?.invoke()
            }
            HorizontalDivider(color = c.outlineVariant)
        }
        MONOLITH -> if (small) Column(modifier) {
            picture(Modifier.fillMaxWidth().aspectRatio(1f))
            caption(Modifier.padding(top = 8.dp))
            extra?.invoke()
        } else Column(modifier) {
            Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                caption(Modifier.weight(1f).padding(end = 12.dp))
                picture(Modifier.size(46.dp))
                extra?.invoke()
            }
            HorizontalDivider()
        }
        MOSAIC -> Column(modifier.clip(MaterialTheme.shapes.large)
            .background(if (index % 3 == 0) c.primaryContainer else c.surfaceContainerHigh).padding(9.dp)) {
            picture(Modifier.fillMaxWidth().aspectRatio(if (small) 1f else 2f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                caption(Modifier.weight(1f).padding(8.dp))
                extra?.invoke()
            }
        }
        CASSETTE -> if (!small) Column(modifier) {
            TapeSpine(title, null, index, Modifier.fillMaxWidth(), selected = true) { picture(Modifier.size(43.dp)) }
            if (extra != null || !detail.isNullOrEmpty()) Row(Modifier.fillMaxWidth().fascia(false)
                .padding(start = 19.dp).heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(detail.orEmpty(), Modifier.weight(1f).then(byline?.let { Modifier.clickable(onClick = it) } ?: Modifier),
                    style = type.bodySmall, color = Manila, maxLines = 2, overflow = TextOverflow.Ellipsis)
                extra?.invoke()
            }
        } else Column(modifier.fascia(false).padding(5.dp)) {
            picture(Modifier.fillMaxWidth().aspectRatio(1f))
            Text(title, Modifier.fillMaxWidth().paperStrip(index).padding(start = 17.dp, top = 6.dp, bottom = 6.dp, end = 14.dp),
                style = type.labelMedium, color = Carbon, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (!detail.isNullOrEmpty()) Text(detail, Modifier.then(byline?.let { Modifier.clickable(onClick = it) } ?: Modifier),
                style = type.bodySmall)
            extra?.invoke()
        }
        PIXEL -> Column(modifier.border(1.dp, Lcd).padding(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DotSymbol(Sprite.CASE, modifier = Modifier.size(18.dp), color = Lcd)
                if (!small) caption(Modifier.weight(1f).padding(horizontal = 10.dp))
                else Spacer(Modifier.weight(1f))
                extra?.invoke()
                if (!small) picture(Modifier.size(54.dp))
            }
            if (small) {
                picture(Modifier.padding(vertical = 6.dp).fillMaxWidth().aspectRatio(1f))
                caption(Modifier.fillMaxWidth())
            }
        }
        HIFI -> if (small) Column(modifier.rack().padding(10.dp)) {
            picture(Modifier.fillMaxWidth().aspectRatio(1f))
            caption(Modifier.fillMaxWidth().inspectionGlass().padding(8.dp))
            extra?.invoke()
        } else Row(modifier.rack().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            picture(Modifier.size(68.dp))
            caption(Modifier.weight(1f).padding(start = 6.dp).inspectionGlass().padding(10.dp))
            extra?.invoke()
        }
        VAPOR -> Column(modifier.windowFrame()) {
            Box(Modifier.fillMaxWidth().loggia(Room.entries[index.mod(5)]).padding(vertical = 10.dp), Alignment.Center) {
                picture(Modifier.fillMaxWidth(if (small) .77f else .45f).aspectRatio(.89f).clip(Portal))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                caption(Modifier.weight(1f).padding(10.dp))
                extra?.invoke()
            }
        }
        NEBULA -> Column(modifier) {
            picture(Modifier.fillMaxWidth().aspectRatio(1f))
            caption(Modifier.fillMaxWidth().padding(top = 8.dp))
            extra?.invoke()
        }
    }
}

// A queue and an editable playlist use the same grips. The caller keeps
// ownership of drag/selection state and of the existing media commands.
@Composable
internal fun RowScope.OrderedTrack(position: Int, song: com.andrewdebug.astraly.data.Track,
    selecting: Boolean = false, controls: @Composable RowScope.() -> Unit = {}) {
    val c = MaterialTheme.colorScheme
    val t = MaterialTheme.typography
    val ui = LocalIdentity.current
    val no = (position + 1).toString().padStart(2, '0')
    val copy: @Composable (Modifier) -> Unit = { bounds ->
        SongLabel(song.title, song.artist, bounds, song.takeUnless { selecting })
    }
    val link = if (selecting) Modifier else Modifier.artistLink(song)
    val length: @Composable () -> Unit = {
        if (song.durationMs > 0) Text(time(song.durationMs), color = c.onSurfaceVariant, style = t.labelMedium)
    }
    when (ui) {
        LUMEN, DISC -> {
            if (ui == DISC) Jewel(Modifier.width(49.dp).then(link)) { Cover(song, it) }
            else Cover(song, Modifier.size(46.dp).clip(petal()).then(link))
            Column(Modifier.weight(1f).padding(horizontal = 9.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text(no, style = t.labelMedium, color = c.primary)
                    length()
                }
                copy(Modifier.fillMaxWidth())
            }
            controls()
        }
        MONOLITH -> {
            Text(no, color = c.onSurfaceVariant, style = t.labelMedium, fontFamily = FontFamily.Monospace)
            copy(Modifier.weight(1f).padding(horizontal = 9.dp))
            controls()
        }
        AURORA -> {
            Cover(song, Modifier.size(65.dp, 94.dp).then(link))
            Column(Modifier.weight(1f).padding(start = 12.dp, top = 7.dp)) {
                Text(song.title, style = t.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(song.artist, link, color = c.primary, style = t.bodyMedium, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { length() }
                    controls()
                }
            }
        }
        PIXEL -> {
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    DotLabel(no, Modifier.background(Lcd).padding(horizontal = 4.dp), LcdInk, 1.45.sp)
                    if (song.durationMs > 0) DotLabel(time(song.durationMs), Modifier.padding(start = 7.dp),
                        color = Lcd, scale = 1.25.sp)
                }
                copy(Modifier.fillMaxWidth().padding(end = 6.dp, top = 3.dp))
            }
            controls()
        }
        CASSETTE -> {
            Column(Modifier.weight(1f).paperStrip(position).padding(start = 18.dp, end = 14.dp, top = 7.dp, bottom = 7.dp)) {
                Text(song.title, color = Carbon, maxLines = 2, overflow = TextOverflow.Ellipsis, style = t.titleMedium)
                HorizontalDivider(color = Carbon.copy(.4f))
                Text(song.artist, link, color = Carbon, style = t.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            controls()
        }
        HIFI -> {
            Column(Modifier.weight(1f).inspectionGlass().padding(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(no, color = Phosphor, style = t.labelMedium, modifier = Modifier.weight(1f))
                    length()
                }
                Text(song.title, color = Phosphor, style = t.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(song.artist, link, style = t.bodySmall, color = c.onSurfaceVariant, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
            }
            controls()
        }
        VAPOR -> {
            Column(Modifier.weight(1f).padding(start = 4.dp, top = 6.dp)) {
                Text(song.title, color = Coral, style = t.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(song.artist, link, color = Lagoon, style = t.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { length() }
                    controls()
                }
            }
            Cover(song, Modifier.padding(horizontal = 5.dp).size(48.dp, 64.dp).clip(Portal).then(link))
        }
        MOSAIC -> {
            Column(Modifier.weight(1f).padding(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Cover(song, Modifier.size(54.dp).then(link))
                    copy(Modifier.weight(1f).padding(start = 10.dp))
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(no, Modifier.weight(1f), color = c.secondary, style = t.labelLarge)
                    controls()
                }
            }
        }
        NEBULA -> Unit
    }
}

// The parent owns paging, attribution and playback. The section shown on the
// front panel is a view into that list, never another catalogue request.
@Composable
internal fun ProgrammeSelector(sections: List<CatalogSection>, page: Int, select: (Int) -> Unit) {
    val labels = sections.map { it.kind.title }
    val title = labels.getOrNull(page) ?: return
    val gutter = LocalSpacing.current.gutter
    val area = Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = 10.dp)
    when (LocalIdentity.current) {
        HIFI -> Column(area.rack().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).inspectionGlass().padding(10.dp), Arrangement.spacedBy(9.dp)) {
                    Text(title.uppercase(), style = MaterialTheme.typography.labelLarge, color = Phosphor)
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                        sections.forEachIndexed { i, _ -> Pilot(i == page) }
                    }
                }
                Spacer(Modifier.width(12.dp))
                val last = sections.lastIndex.coerceAtLeast(1)
                RackDial("Seção do artista", page.toFloat() / last, { "${(it * last).roundToInt() + 1} / ${labels.size}" }) {
                    select((it * last).roundToInt().coerceIn(labels.indices))
                }
            }
            LazyRow(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                itemsIndexed(labels) { i, label ->
                    SelectorButton(i == page, { select(i) }, Modifier.widthIn(min = 70.dp, max = 152.dp), Role.Tab) {
                        Text(label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        CASSETTE -> Column(area.fascia(false).padding(vertical = 7.dp)) {
            SectionPicker(labels, page, select)
        }
        PIXEL -> Column(area.background(LcdInk).padding(4.dp)) {
            SectionPicker(labels, page, select)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(3.dp)) {
                labels.forEachIndexed { i, _ ->
                    Spacer(Modifier.weight(1f).height(4.dp).background(if (i == page) Lcd else Lcd.copy(.25f)))
                }
            }
        }
        VAPOR -> {
            val strip = rememberLazyListState()
            LazyRow(state = strip, contentPadding = PaddingValues(horizontal = gutter, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                itemsIndexed(labels) { i, label ->
                    val active = i == page
                    Column(Modifier.width(108.dp).semantics { selected = active }
                        .clickable(role = Role.Tab) { select(i) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        RoomRelief(Room.entries[i % Room.entries.size], Modifier.size(64.dp))
                        Box(Modifier.fillMaxWidth().background(if (active) Lagoon else Midnight).padding(5.dp),
                            Alignment.Center) {
                            Text(label, style = MaterialTheme.typography.labelLarge,
                                color = if (active) Midnight else Coral, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
        else -> Unit
    }
}

@Composable
internal fun SectionFold(title: String, open: Boolean, change: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter)) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button,
            onClickLabel = if (open) "Recolher" else "Expandir", onClick = change)
            .heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                fontWeight = if (open) FontWeight.Bold else FontWeight.Normal)
            Icon(if (open) Icons.Rounded.Remove else Icons.Rounded.Add, null)
        }
        HorizontalDivider(color = if (open) c.onSurface else c.outlineVariant)
    }
}

@Composable
internal fun Discography(section: CatalogSection, back: () -> Unit,
    open: (CatalogCard) -> Unit, end: @Composable () -> Unit) {
    val ui = LocalIdentity.current
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val units = (maxWidth.value / (168 * scale.coerceAtLeast(1f))).toInt().coerceIn(1, 4)
        val lanes = when (ui) {
            AURORA -> units.coerceAtMost(2)
            MOSAIC -> units
            HIFI, CASSETTE -> if (units >= 3) 2 else 1
            else -> 1
        }
        LazyColumn(contentPadding = PaddingValues(bottom = LocalBottomSpace.current + 20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item { ReturnStrip(section.kind.title, back) }
            releaseRows(section.cards, ui, "wall", lanes, open)
            item { end() }
        }
    }
}

internal fun LazyListScope.releaseRows(
    cards: List<CatalogCard>, ui: Identity, prefix: String, lanes: Int, open: (CatalogCard) -> Unit
) {
    val count = (cards.size + lanes - 1) / lanes
    items(count, key = { "$prefix/${cards[it * lanes].id}" }) { row ->
        val margin = LocalSpacing.current.gutter
        Row(Modifier.fillMaxWidth().padding(horizontal = margin, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            for (lane in 0 until lanes) {
                val index = row * lanes + lane
                val card = cards.getOrNull(index) ?: break
                val wide = lane == row % lanes && (ui == MOSAIC || ui == AURORA)
                val slot = Modifier.weight(if (wide) 1.33f else 1f)
                val tap = Modifier.clickable(onClickLabel = "Abrir ${card.name}") { open(card) }
                val image: @Composable (Modifier) -> Unit = { bounds -> Cover(card.cover, bounds.sharedCover(card.id)) }
                when (ui) {
                    CASSETTE -> TapeSpine(card.name, card.year, index, slot.then(tap)) {
                        image(Modifier.size(55.dp))
                    }
                    VAPOR -> {
                        val left = row % 2 == 0
                        val print: @Composable () -> Unit = { image(Modifier.size(84.dp, 100.dp).clip(Portal)) }
                        Row(slot.padding(start = if (left) 0.dp else 16.dp, end = if (left) 16.dp else 0.dp)
                            .then(tap), verticalAlignment = Alignment.Bottom) {
                            if (left) print()
                            VaporWindow(card.name, Modifier.weight(1f)) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    card.year?.let { Text(it) }
                                    Spacer(Modifier.weight(1f))
                                    Icon(Icons.Rounded.ArrowOutward, null, tint = Lagoon)
                                }
                            }
                            if (!left) print()
                        }
                    }
                    else -> CollectionArt(card.name, card.year, slot.then(tap), index = index,
                        small = ui == AURORA && lanes > 1 || ui == MOSAIC && !wide, picture = image)
                }
            }
        }
    }
}
