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
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.ui.Identity.*
import kotlinx.coroutines.launch

// A vertical magazine. Each story opens with one photograph. The strip below
// changes the lead in place, or opens the work when it is already in focus.
@Composable
internal fun AuroraEdition(desk: DiscoveryDesk) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val gutter = LocalSpacing.current.gutter
    val edition = LocalDesign.current.arrangement
    val issue = desk.chapters.sortedBy { if (it.entries.isEmpty()) 1 else 0 }
    LazyColumn(state = rootListState(), contentPadding = deskPadding(),
        verticalArrangement = Arrangement.spacedBy(22.dp)) {
        item("edition") {
            Row(Modifier.fillMaxWidth().padding(horizontal = gutter), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("A S T R A L Y", style = type.labelMedium, color = colors.primary)
                    Text(desk.greeting, style = type.headlineMedium)
                }
                desk.Shortcuts()
            }
        }
        issue.forEachIndexed { i, chapter ->
            item(chapter.id) {
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = gutter), verticalAlignment = Alignment.CenterVertically) {
                        Text(chapter.title, Modifier.weight(1f).semantics { heading() }, style = type.titleLarge)
                        chapter.Refresh()
                    }
                    when {
                        chapter.entries.isEmpty() -> chapter.NoEntries()
                        chapter.entries.size == 1 || edition == 2 -> AuroraStory(chapter)
                        edition == 1 -> ContactPrints(chapter)
                        i == 0 -> AuroraStory(chapter)
                        chapter.id == "artists" || chapter.id == "albums" || chapter.id == "mixes" ->
                            ContactPrints(chapter)
                        chapter.id == "weekly" || chapter.id == "because" -> AuroraStory(chapter)
                        else -> AuroraProgramme(chapter)
                    }
                }
            }
            if (i == 1) item("universe") { desk.summary() }
        }
    }
}

// Alternate long reads, upright portraits, square sleeves and a compact
// programme. Reuse the very same catalogue entries and secondary actions.
@Composable
private fun ContactPrints(chapter: Chapter) {
    val artists = chapter.id == "artists"
    val gutter = LocalSpacing.current.gutter
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = minOf(maxWidth * if (artists) .46f else .58f, 238.dp)
        LazyRow(contentPadding = PaddingValues(horizontal = gutter), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(chapter.entries) { i, piece ->
                val y = if (artists && i % 2 == 1) 25.dp else 0.dp
                Column(Modifier.width(width).padding(top = y).choose(piece)) {
                    piece.Art(Modifier.fillMaxWidth().aspectRatio(if (artists) .76f else 1f), RectangleShape)
                    Row(Modifier.fillMaxWidth().padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(piece.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        piece.Options()
                    }
                    if (piece.subtitle.isNotBlank()) {
                        Text(piece.subtitle, piece.byline?.let { Modifier.clickable(onClick = it) } ?: Modifier,
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun AuroraProgramme(chapter: Chapter) {
    val gutter = LocalSpacing.current.gutter
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = minOf(maxWidth * .91f, 420.dp)
        val columns = remember(chapter) { chapter.entries.chunked(3) }
        LazyRow(contentPadding = PaddingValues(horizontal = gutter), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(columns) { trio ->
                Column(Modifier.width(width)) {
                    trio.forEachIndexed { i, piece ->
                        if (i != 0) HorizontalDivider(Modifier.padding(start = 78.dp))
                        Row(Modifier.fillMaxWidth().choose(piece).padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            piece.Art(Modifier.size(62.dp), RectangleShape)
                            piece.Caption(Modifier.weight(1f).padding(horizontal = 14.dp))
                            piece.Options()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuroraStory(chapter: Chapter) {
    val pieces = chapter.entries
    var selected by rememberSaveable(chapter.id) { mutableStateOf<String?>(null) }
    val lead = pieces.firstOrNull { it.id == selected } ?: pieces.first()
    val ink = Color(0xFFFFFAEF)
    val gutter = LocalSpacing.current.gutter
    val animate = playerMotionEnabled() && LocalMotion.current == Motion.NORMAL
    val colors = MaterialTheme.colorScheme
    val tint = remember(chapter.id) { PlayerArtworkState() }
    val activeImage by rememberUpdatedState(lead.id)
    LaunchedEffect(lead.id, lead.image) {
        if (lead.image == null || lead.mix != null) tint.tint = null
    }
    BoxWithConstraints(Modifier.fillMaxWidth().playerBackground(tint, false, animate)) {
        val design = LocalDesign.current
        val frameHeight = (maxWidth * listOf(.69f, 1f, .47f)[design.detail]).coerceIn(138.dp, 412.dp)
        val wide = maxWidth >= 580.dp && LocalDensity.current.fontScale < 1.5f
        val photo: @Composable (Modifier) -> Unit = { bounds ->
            Box(bounds.choose(lead)) {
                Crossfade(lead.id, Modifier.matchParentSize(), tween(if (animate) 340 else 0), label = "Fotografia") { id ->
                    val page = pieces.firstOrNull { it.id == id } ?: lead
                    if (page.mix != null) page.Art(Modifier.fillMaxSize())
                    else Cover(page.image, Modifier.fillMaxSize(), page.trackId, RectangleShape) { bitmap, _ ->
                        if (id == activeImage) tint.tint = cachedArtworkTint(page.image ?: id, bitmap, colors.primary)
                    }
                }
                AuroraLight(Modifier.matchParentSize())
                if (!wide) Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to Color.Transparent, .62f to Color.Transparent, 1f to Color.Black.copy(.84f))))
            }
        }
        val copy: @Composable () -> Unit = {
            Column(Modifier.clickable(onClick = lead.open).padding(horizontal = gutter, vertical = 12.dp)) {
                Text(lead.title, style = MaterialTheme.typography.headlineSmall, color = ink,
                    maxLines = 3, overflow = TextOverflow.Ellipsis, fontFamily = FontFamily.Serif)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(lead.subtitle, Modifier.weight(1f).then(
                        lead.byline?.let { Modifier.clickable(onClick = it) } ?: Modifier),
                        color = ink.copy(.84f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    lead.Options()
                    IconButton(lead.open) {
                        Icon(if (lead.trackId == null) Icons.Rounded.ArrowOutward else Icons.Rounded.PlayArrow,
                            if (lead.trackId == null) "Abrir" else "Reproduzir", tint = ink)
                    }
                }
            }
        }
        val strip: @Composable () -> Unit = {
            if (pieces.size > 1) LazyRow(contentPadding = PaddingValues(start = gutter, end = gutter, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                items(pieces) { piece ->
                    val active = piece.id == lead.id
                    val width by animateDpAsState(if (active) 78.dp else 53.dp,
                        tween(if (animate) 260 else 0), label = "Fotograma")
                    piece.Art(Modifier.size(width, 54.dp).semantics {
                        contentDescription = piece.title
                        this.selected = active
                    }.clickable(onClickLabel = if (active) "Abrir" else "Destacar") {
                        if (active) piece.open() else selected = piece.id
                    }.then(if (active) Modifier.border(2.dp, ink) else Modifier.alpha(.65f)), RectangleShape)
                }
            }
        }
        if (wide) Row(verticalAlignment = Alignment.CenterVertically) {
            photo(Modifier.weight(1.15f).aspectRatio(1.25f))
            Column(Modifier.weight(1f)) { copy(); strip() }
        } else Column {
            photo(Modifier.fillMaxWidth().height(frameHeight))
            copy()
            strip()
        }
    }
}

// A compact contents page with exactly one unfolded section. Entry numbers are
// deliberately absent here: only durations and actual counts are useful.
@Composable
internal fun MonolithIndex(desk: DiscoveryDesk) {
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val current = if (opened == "") null else desk.chapter(opened)
    val colors = MaterialTheme.colorScheme
    val index = rootListState { opened = "" }
    val scope = rememberCoroutineScope()
    val smooth = LocalMotion.current == Motion.NORMAL
    // Separate index and reading surface when the width allows a permanent
    // table of contents. The active chapter survives rotation by stable ID.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 608.dp && LocalDensity.current.fontScale < 1.45f) {
            val selected = current ?: desk.chapter(null)
            Row(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.weight(.82f), state = index, contentPadding = deskPadding(17.dp)) {
                    item { Text(desk.greeting, Modifier.padding(bottom = 14.dp),
                        style = MaterialTheme.typography.titleLarge) }
                    items(desk.chapters, key = { it.id }) { entry ->
                        val on = selected == entry
                        Row(Modifier.fillMaxWidth().semantics { this.selected = on }.clickable {
                            opened = entry.id
                        }.heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(entry.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                                fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                                color = if (on) colors.onSurface else colors.onSurfaceVariant)
                            if (on) Icon(Icons.Rounded.ArrowOutward, null, Modifier.size(18.dp))
                        }
                        HorizontalDivider(color = if (on) colors.onSurface else colors.outlineVariant)
                    }
                    item { desk.Shortcuts() }
                }
                VerticalDivider()
                key(selected.id) {
                    LazyColumn(Modifier.weight(1.3f), state = rootListState(), contentPadding = deskPadding(18.dp)) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(selected.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                                selected.Refresh()
                            }
                            HorizontalDivider(color = colors.onSurface, thickness = 2.dp)
                        }
                        scoreEntries(selected)
                        item { Spacer(Modifier.height(18.dp)); desk.summary() }
                    }
                }
            }
        } else LazyColumn(state = index, contentPadding = deskPadding(18.dp)) {
            item("mast") {
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(desk.greeting, Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                    desk.Shortcuts()
                }
                HorizontalDivider(thickness = 2.dp, color = colors.onSurface)
            }
            desk.chapters.forEachIndexed { chapterIndex, chapter ->
                val open = current == chapter
                item("index:" + chapter.id) {
                    Row(Modifier.fillMaxWidth().clickable {
                        opened = if (open) "" else chapter.id
                        scope.launch {
                            withFrameNanos { }
                            if (smooth) index.animateScrollToItem(chapterIndex + 1)
                            else index.scrollToItem(chapterIndex + 1)
                        }
                    }.heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(chapter.title, Modifier.weight(1f).padding(end = 10.dp).semantics { heading() },
                            fontWeight = if (open) FontWeight.Bold else FontWeight.Normal, fontSize = 18.sp)
                        if (open) chapter.Refresh()
                        if (!chapter.loading || chapter.entries.isNotEmpty()) Text("${chapter.entries.size}",
                            style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                        Icon(if (open) Icons.Rounded.Remove else Icons.Rounded.Add,
                            if (open) "Recolher" else "Expandir", Modifier.padding(start = 14.dp).size(18.dp))
                    }
                    HorizontalDivider(color = if (open) colors.onSurface else colors.outlineVariant)
                }
                if (open) scoreEntries(chapter)
            }
            item("summary") { Spacer(Modifier.height(20.dp)); desk.summary() }
        }
    }
}

private fun LazyListScope.scoreEntries(chapter: Chapter) {
    if (chapter.entries.isEmpty()) item { chapter.NoEntries() }
    itemsIndexed(chapter.entries, key = { i, _ -> "${chapter.id}/$i" }) { position, piece ->
        val active = piece.trackId != null && LocalPlayingTrack.current == piece.trackId
        val design = LocalDesign.current
        Row(Modifier.fillMaxWidth().choose(piece).heightIn(min = listOf(57, 48, 74)[design.density].dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (design.detail == 2) {
                Text((position + 1).toString().padStart(2, '0'), Modifier.widthIn(min = 42.dp),
                    style = MaterialTheme.typography.labelLarge, fontFamily = FontFamily.Monospace,
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (design.detail == 1 || piece.trackId == null || piece.duration <= 0 || LocalDensity.current.fontScale > 1.35f) {
                piece.Art(Modifier.size(42.dp))
            } else if (active) {
                Box(Modifier.width(48.dp)) { Icon(Icons.AutoMirrored.Rounded.VolumeUp, "Tocando") }
            } else Text(time(piece.duration), Modifier.widthIn(min = 48.dp), fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            piece.Caption(Modifier.weight(1f).padding(start = 8.dp, top = 9.dp, bottom = 9.dp), 1)
            piece.Options()
        }
    }
    item { HorizontalDivider() }
}

@Composable
internal fun MosaicWall(desk: DiscoveryDesk) {
    val c = MaterialTheme.colorScheme
    var focus by rememberSaveable { mutableStateOf<String?>(null) }
    val opened = desk.chapters.find { it.id == focus }
    val library = rootListState { focus = null }
    val design = LocalDesign.current
    BackHandler(opened != null && LocalTabVisible.current) { focus = null }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val narrow = maxWidth < 320.dp || LocalDensity.current.fontScale > 1.38f
        val large = maxWidth >= 640.dp
        if (opened != null) {
            key(opened.id) {
                LazyColumn(state = rememberLazyListState(), contentPadding = deskPadding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ focus = null }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar ao mural") }
                            Text(opened.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                            opened.Refresh()
                        }
                    }
                    if (opened.entries.isEmpty()) item { opened.NoEntries() }
                    val columns = if (narrow) 1 else if (large) 3 else 2
                    itemsIndexed(opened.entries.chunked(columns)) { index, group ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            group.forEachIndexed { i, piece ->
                                val featured = i == index % columns
                                Column(Modifier.weight(if (featured) 1.2f else 1f)
                                    .clip(MaterialTheme.shapes.large).background(c.surfaceContainer).choose(piece)) {
                                    piece.Art(Modifier.fillMaxWidth().aspectRatio(if (featured) 1.25f else 1f))
                                    piece.Caption(Modifier.padding(10.dp))
                                    piece.Options()
                                }
                            }
                        }
                    }
                }
            }
        } else LazyColumn(state = library, contentPadding = deskPadding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            item("head") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AstralyStar()
                    Text(desk.greeting, Modifier.weight(1f).padding(10.dp), style = MaterialTheme.typography.headlineSmall)
                    desk.Shortcuts()
                }
            }
            val sheets = desk.chapters.chunked(if (narrow) 1 else if (design.arrangement == 2) 2 else if (large) 5 else 3)
            sheets.forEachIndexed { row, chapters ->
                item("cells:$row") {
                    MosaicSection(chapters, row, narrow) { focus = it.id }
                }
                if (row == 0) item("summary") { desk.summary() }
            }
        }
    }
}

// One master tile and one or two pairs of adjoining tiles. The inner radii
// interlock. The large sleeve has a direct action, its caption opens the set.
@Composable
private fun MosaicSection(entries: List<Chapter>, row: Int, narrow: Boolean, enter: (Chapter) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val design = LocalDesign.current
    val right = design.arrangement != 1 && row % 2 != 0
    val proportion = listOf(1.42f, 1f, 1.82f)[design.detail]
    val outside = listOf(25, 5, 36)[design.finish].dp
    val tile = if (right) colors.secondary else colors.primary
    val ink = colors.background
    val master = entries.first()
    val sidecars = entries.drop(1).chunked(2)
    val height = if (narrow || sidecars.isEmpty()) 194.dp else 252.dp
    val cell = (height * LocalDensity.current.fontScale.coerceIn(1f, 1.38f))
    val hero: @Composable (Modifier) -> Unit = { space ->
        val choice = master.entries.firstOrNull()
        val inside = if (sidecars.isEmpty()) outside else minOf(outside, 7.dp)
        val shape = if (right) RoundedCornerShape(inside, outside, outside, inside)
            else RoundedCornerShape(25.dp, inside, inside, 25.dp)
        Column(space.clip(shape).background(tile)
            .clickable(onClickLabel = "Ver ${master.title}") { enter(master) }.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(master.short, Modifier.weight(1f), style = type.titleMedium, color = ink,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Rounded.ArrowOutward, null, Modifier.size(19.dp), ink)
            }
            if (choice != null) {
                Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(13.dp)).choose(choice)) {
                    choice.Art(Modifier.matchParentSize(), RectangleShape)
                    Box(Modifier.align(Alignment.BottomEnd).padding(6.dp)
                        .background(tile, CircleShape).padding(9.dp), Alignment.Center) {
                        Icon(if (choice.trackId != null) Icons.Rounded.PlayArrow else Icons.Rounded.ArrowOutward,
                            choice.title, tint = ink)
                    }
                }
                Text(choice.title, color = ink, style = type.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            } else {
                Spacer(Modifier.weight(1f))
                Icon(if (master.loading) Icons.Rounded.HourglassEmpty else Icons.Rounded.LibraryMusic, null,
                    Modifier.size(40.dp), ink)
                Text(if (master.loading) "Carregando…" else "Abrir seção", color = ink, style = type.labelLarge)
            }
        }
    }
    Row(Modifier.fillMaxWidth().height(cell), Arrangement.spacedBy(6.dp)) {
        if (!right) hero(Modifier.weight(proportion).fillMaxHeight())
        sidecars.forEach { sections ->
            Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(6.dp)) {
                sections.forEachIndexed { index, entry ->
                    val bg = if (index == 0) colors.surfaceContainerHigh else colors.primaryContainer
                    val shape = RoundedCornerShape(7.dp, if (index == 0) outside else 7.dp, if (index == 0) 7.dp else 26.dp, 7.dp)
                    Column(Modifier.fillMaxWidth().weight(1f).clip(shape).background(bg)
                        .clickable(onClickLabel = "Ver ${entry.title}") { enter(entry) }
                        .padding(10.dp), Arrangement.spacedBy(6.dp)) {
                        Text(entry.short, style = type.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val plates = entry.entries.take(if (sections.size == 1) 1 else 2)
                        Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
                            if (plates.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.CenterStart) {
                                Icon(if (entry.loading) Icons.Rounded.HourglassEmpty else Icons.Rounded.ArrowOutward,
                                    null, tint = colors.secondary)
                            } else plates.forEachIndexed { pos, piece ->
                                piece.Art(Modifier.fillMaxHeight().weight(if (pos == 0) 1.35f else 1f),
                                    if (entry.id == "artists") CircleShape else RoundedCornerShape(7.dp))
                            }
                        }
                        if (sections.size == 1) entry.entries.firstOrNull()?.let { piece ->
                            Text(piece.title, maxLines = 2, style = type.bodyMedium, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        if (right) hero(Modifier.weight(proportion).fillMaxHeight())
    }
}


@Composable
internal fun AuroraLight(modifier: Modifier) {
    val light = when (LocalDesign.current.finish) {
        1 -> listOf(Color(0x14FFC978), Color(0x42B04413))
        2 -> listOf(Color(0x463C529B), Color(0x1D68E7F1))
        else -> return
    }
    Spacer(modifier.background(Brush.verticalGradient(light)))
}
