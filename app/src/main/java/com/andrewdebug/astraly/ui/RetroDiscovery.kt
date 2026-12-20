package com.andrewdebug.astraly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.ui.Identity.*
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun CassetteCase(desk: DiscoveryDesk) {
    var inserted by rememberSaveable { mutableStateOf<String?>(null) }
    val tape = desk.chapters.find { it.id == inserted }
    val box = rootListState { inserted = null }
    val tick = playerTick()
    val duration = if (LocalMotion.current == Motion.NORMAL) 185 else 0
    BackHandler(tape != null && LocalTabVisible.current) { inserted = null }
    AnimatedContent(tape?.id, transitionSpec = {
        (slideInVertically(tween(duration)) { if (targetState != null) -it / 9 else it / 12 } + fadeIn(tween(duration)))
            .togetherWith(fadeOut(tween(duration / 2)))
    }, label = "Estojo") { tapeId ->
        val chapter = desk.chapters.find { it.id == tapeId }
        if (chapter == null) LazyColumn(state = box, contentPadding = deskPadding(12.dp)) {
            item {
                Column(Modifier.fillMaxWidth().fascia(false).padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("ASTRALY", letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
                            Text("Caixa de fitas", style = MaterialTheme.typography.titleLarge)
                        }
                        desk.Shortcuts()
                    }
                    HorizontalDivider(color = Color.Black, thickness = 4.dp)
                }
            }
            itemsIndexed(desk.chapters, key = { _, c -> c.id }) { index, entry ->
                TapeSpine(entry.short, entry.entries.firstOrNull()?.title,
                    index, Modifier.fillMaxWidth().clickable(onClickLabel = "Abrir encarte") { tick(); inserted = entry.id }) {
                    entry.entries.firstOrNull()?.Art(Modifier.size(39.dp))
                }
            }
            item { Spacer(Modifier.height(14.dp)); desk.summary() }
        } else LazyColumn(contentPadding = deskPadding(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth().fascia(false).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    DeckSwitch(Modifier.size(56.dp), false, true, { tick(); inserted = null }) {
                        Icon(Icons.Rounded.Eject, "Voltar à caixa")
                    }
                    Text(chapter.title, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
                    chapter.Refresh()
                }
                if (chapter.entries.isEmpty()) chapter.NoEntries()
            }
            val split = (chapter.entries.size + 1) / 2
            itemsIndexed(chapter.entries) { pos, piece ->
                if (pos == 0 || pos == split) Row(Modifier.fillMaxWidth().background(Manila).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(if (pos == 0) "LADO A" else "LADO B",
                        Modifier.background(Carbon).padding(6.dp), color = Manila, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.weight(1f).height(5.dp).background(Color(0xFFB14B25)))
                }
                Row(Modifier.fillMaxWidth().background(Manila).choose(piece).padding(start = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text((1 + pos % split).toString().padStart(2, '0'), color = Carbon, fontFamily = FontFamily.Monospace)
                    piece.Art(Modifier.padding(horizontal = 8.dp).size(42.dp))
                    Column(Modifier.weight(1f)) {
                        Text(piece.title, color = Carbon, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(piece.subtitle, Modifier.then(piece.byline?.let { Modifier.clickable(onClick = it) } ?: Modifier),
                            color = Carbon.copy(.8f), style = MaterialTheme.typography.bodySmall)
                        HorizontalDivider(color = Carbon.copy(.38f))
                    }
                    CompositionLocalProvider(LocalContentColor provides Carbon) { piece.Options() }
                }
            }
        }
    }
}

@Composable
internal fun PixelDirectory(desk: DiscoveryDesk) {
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = desk.chapters.find { it.id == folder }
    val files = selected?.entries.orEmpty()
    var offset by rememberSaveable(folder) { mutableIntStateOf(0) }
    val pageSize = listOf(6, 4, 8)[LocalDesign.current.arrangement]
    val count = (files.size + pageSize - 1) / pageSize
    val page = offset.coerceIn(0, (count - 1).coerceAtLeast(0))
    val menu = rootListState { folder = null }
    BackHandler(selected != null && LocalTabVisible.current) { folder = null }
    val state = if (selected == null) menu else key(folder, page) { rememberLazyListState() }
    LazyColumn(state = state, contentPadding = deskPadding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            LcdPanel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (selected != null) IconButton({ folder = null }) { DotSymbol(Sprite.BACK, "Diretório") }
                    else DotSymbol(Sprite.FACE)
                    DotLabel(selected?.short ?: desk.greeting, Modifier.weight(1f).padding(horizontal = 8.dp))
                    if (selected == null) desk.Shortcuts() else selected.Refresh()
                }
                HorizontalDivider(color = LcdInk, thickness = 2.dp)
                if (selected == null) DotLabel("SELECIONE UMA PASTA", scale = 1.55.sp)
                else Text(selected.title, fontWeight = FontWeight.Bold)
            }
            if (selected != null && files.isEmpty()) selected.NoEntries()
        }
        if (selected == null) {
            items(desk.chapters, key = { it.id }) { entry ->
                Row(Modifier.fillMaxWidth().clickable { folder = entry.id }
                    .heightIn(min = 50.dp).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    DotSymbol(if (entry.loading) Sprite.HOUR else Sprite.CASE, color = Lcd)
                    DotLabel(entry.short, Modifier.weight(1f).padding(horizontal = 12.dp))
                    if (!entry.loading) Text(entry.entries.size.toString().padStart(2, '0'), color = Lcd)
                    DotSymbol(Sprite.RIGHT)
                }
                HorizontalDivider(color = Lcd.copy(.24f))
            }
            item { desk.summary() }
        } else {
            items(files.drop(page * pageSize).take(pageSize)) { piece ->
                Row(Modifier.fillMaxWidth().choose(piece).heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    DotSymbol(if (piece.trackId == null) Sprite.ALBUM else Sprite.NOTE, color = Lcd)
                    piece.Caption(Modifier.weight(1f).padding(horizontal = 10.dp))
                    piece.Art(Modifier.size(42.dp))
                    piece.Options()
                }
            }
            if (count > 1) item {
                Row(Modifier.fillMaxWidth().background(LcdInk), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    IconButton({ offset = page - 1 }, enabled = page > 0) { DotSymbol(Sprite.BACK, "Anterior") }
                    DotLabel("${page + 1} / $count")
                    IconButton({ offset = page + 1 }, enabled = page + 1 < count) { DotSymbol(Sprite.RIGHT, "Próxima") }
                }
            }
        }
    }
}

@Composable
internal fun HiFiReceiver(desk: DiscoveryDesk) {
    var tuned by rememberSaveable { mutableStateOf<String?>(null) }
    val chapter = desk.chapter(tuned)
    val channel = desk.chapters.indexOf(chapter)
    val channels = desk.chapters.lastIndex
    val tone = playerTick()
    val list = rootListState()
    val scope = rememberCoroutineScope()
    fun tune(i: Int) {
        if (i in 0..channels && channel != i) {
            tuned = desk.chapters[i].id
            scope.launch { list.scrollToItem(0) }
        }
    }
    LazyColumn(state = list, contentPadding = deskPadding(7.dp)) {
        item("rack") {
            Column(Modifier.rack().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("ASTRALY", Modifier.weight(1f), fontFamily = FontFamily.Serif,
                        fontSize = 20.sp, letterSpacing = 3.sp, color = Manila)
                    desk.Shortcuts()
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).inspectionGlass().padding(11.dp), Arrangement.spacedBy(8.dp)) {
                        Text("SELEÇÃO", style = MaterialTheme.typography.labelSmall, color = Phosphor.copy(.8f))
                        Text(chapter.short, style = MaterialTheme.typography.titleMedium, color = Phosphor)
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                            desk.chapters.forEachIndexed { index, _ -> Pilot(index == channel) }
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    RackDial("Selecionar fonte", channel.toFloat() / channels,
                        label = { "${(it * channels).roundToInt() + 1} / ${channels + 1}" }) {
                        tone()
                        tune((it * channels).roundToInt())
                    }
                }
                LazyRow(contentPadding = PaddingValues(vertical = 5.dp)) {
                    itemsIndexed(desk.chapters) { i, input ->
                        SelectorButton(i == channel, { tune(i) }, Modifier.widthIn(min = 82.dp, max = 144.dp), Role.Tab) {
                            Text(input.short, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        item("source") {
            Row(Modifier.padding(start = 14.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(chapter.title.uppercase(), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Phosphor)
                chapter.Refresh()
            }
            if (chapter.entries.isEmpty()) chapter.NoEntries()
        }
        itemsIndexed(chapter.entries, key = { i, _ -> "${chapter.id}/$i" }) { i, piece ->
            Row(Modifier.padding(bottom = 3.dp).fillMaxWidth().inspectionGlass().choose(piece)
                .padding(start = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                piece.Art(Modifier.size(if (i == 0) 80.dp else 50.dp))
                piece.Caption(Modifier.weight(1f).padding(horizontal = 10.dp))
                if (piece.duration > 0) Text(time(piece.duration), color = Phosphor, style = MaterialTheme.typography.labelMedium)
                piece.Options()
            }
        }
        item("summary") { Spacer(Modifier.height(16.dp)); desk.summary() }
    }
}

@Composable
internal fun VaporAtrium(desk: DiscoveryDesk) {
    var room by rememberSaveable { mutableStateOf<String?>(null) }
    val gallery = desk.chapters.find { it.id == room }
    val entrance = rootListState { room = null }
    val motion = playerMotionEnabled() && LocalMotion.current == Motion.NORMAL
    BackHandler(gallery != null && LocalTabVisible.current) { room = null }
    Box(Modifier.fillMaxSize().loggia(if (gallery == null) Room.ATRIUM else Room.POOL, dim = true)) {
        if (gallery == null) LazyColumn(state = entrance, contentPadding = deskPadding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(desk.greeting, color = Lagoon, style = MaterialTheme.typography.labelLarge)
                        Text("Átrio", fontFamily = FontFamily.Serif, fontSize = 32.sp, lineHeight = 38.sp)
                    }
                    desk.Shortcuts()
                }
            }
            itemsIndexed(desk.chapters, key = { _, c -> c.id }) { index, chapter ->
                val right = index % 2 == 1
                val portal = chapter.entries.firstOrNull()
                BoxWithConstraints(Modifier.fillMaxWidth().clickable { room = chapter.id }) {
                    val size = minOf(maxWidth * .44f, 184.dp)
                    val inset = size * .84f
                    Box(Modifier.align(if (right) Alignment.CenterEnd else Alignment.CenterStart)
                        .width(size).height(size * 1.16f).graphicsLayer {
                            if (motion) {
                                val layout = entrance.layoutInfo
                                val item = layout.visibleItemsInfo.find { it.key == chapter.id }
                                if (item != null) {
                                    val height = layout.viewportEndOffset.coerceAtLeast(1)
                                    rotationY = ((item.offset + item.size / 2f) / height - .5f) * (if (right) 14f else -14f)
                                    cameraDistance = 16f * density
                                }
                            }
                        }.clip(Portal).loggia(Room.entries[index % Room.entries.size]), Alignment.Center) {
                        if (portal != null) portal.Art(Modifier.fillMaxSize(.84f), Portal)
                        else Box(Modifier.fillMaxSize(.84f).clip(Portal).background(Midnight), Alignment.Center) {
                            RoomRelief(Room.entries[index % Room.entries.size], Modifier.fillMaxSize(.84f))
                        }
                    }
                    Column(Modifier.align(if (right) Alignment.CenterStart else Alignment.CenterEnd)
                        .padding(start = if (right) 0.dp else inset, end = if (right) inset else 0.dp)
                        .fillMaxWidth().windowFrame().padding(10.dp)) {
                        Text(chapter.short, color = Lagoon, style = MaterialTheme.typography.titleLarge)
                        if (portal != null) Text(portal.title, style = MaterialTheme.typography.bodySmall,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Rounded.ArrowOutward, "Entrar", Modifier.padding(top = 6.dp), Coral)
                    }
                }
            }
            item { desk.summary() }
        } else key(gallery.id) {
            LazyColumn(contentPadding = deskPadding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val index = desk.chapters.indexOf(gallery)
                        RoomRelief(Room.entries[index.mod(Room.entries.size)], Modifier.size(84.dp))
                        VaporWindow(gallery.title, Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton({ room = null }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null); Text("Átrio") }
                                Spacer(Modifier.weight(1f))
                                gallery.Refresh()
                            }
                        }
                    }
                    if (gallery.entries.isEmpty()) gallery.NoEntries()
                }
                itemsIndexed(gallery.entries) { i, piece ->
                    val step = (i % 3 * 12).dp
                    Row(Modifier.fillMaxWidth().padding(start = step, end = 24.dp - step).windowFrame().choose(piece),
                        verticalAlignment = Alignment.CenterVertically) {
                        piece.Art(Modifier.size(88.dp), RectangleShape)
                        piece.Caption(Modifier.weight(1f).padding(8.dp))
                        piece.Options()
                    }
                }
            }
        }
    }
}
