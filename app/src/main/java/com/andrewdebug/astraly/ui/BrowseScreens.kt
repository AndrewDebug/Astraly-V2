package com.andrewdebug.astraly.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.Category
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.playback.QueueItem
import kotlin.math.abs
import kotlinx.coroutines.launch

@Composable
internal fun Filters(labels: List<String>, selected: Int, select: (Int) -> Unit) {
    if (LocalIdentity.current != Identity.NEBULA) {
        SectionPicker(labels, selected, select)
        return
    }
    val spacing = LocalSpacing.current
    val colors = MaterialTheme.colorScheme
    LazyRow(
        contentPadding = PaddingValues(horizontal = spacing.gutter),
        horizontalArrangement = Arrangement.spacedBy(spacing.small)
    ) {
        itemsIndexed(labels) { index, label ->
            FilterChip(
                selected = selected == index, onClick = { select(index) }, label = { Text(label) },
                shape = CircleShape, border = null,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = colors.surfaceContainer, labelColor = colors.onSurfaceVariant,
                    selectedContainerColor = colors.primary, selectedLabelColor = colors.onPrimary
                )
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(model: MusicViewModel) {
    val state = model.search
    var artist by remember { mutableStateOf<CatalogRoute?>(null) }
    artist?.let { ArtistActions(model, it) { artist = null } }
    val library by model.library.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val open = LocalCatalog.current
    fun submit() {
        focus.clearFocus()
        model.submit()
    }
    val colors = MaterialTheme.colorScheme
    val spacing = LocalSpacing.current
    Column(Modifier.fillMaxSize().imePadding()) {
        val ui = LocalIdentity.current
        val picker: @Composable () -> Unit = {
            Filters(Category.entries.map { it.label }, state.category.ordinal) { index ->
                focus.clearFocus()
                model.submit(category = Category.entries[index])
            }
        }
        if (ui != Identity.NEBULA) SearchConsole(state.query, model::editQuery, ::submit, picker)
        else {
            TextField(
                value = state.query,
                onValueChange = model::editQuery,
                placeholder = { Text("Buscar no YouTube Music", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                shape = CircleShape,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = colors.surfaceContainerHigh,
                    unfocusedContainerColor = colors.surfaceContainer,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.gutter, vertical = spacing.medium),
                leadingIcon = { IconButton(::submit) { IdentityIcon(Icons.Default.Search, "Buscar") } },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton({ model.editQuery("") }) { IdentityIcon(Icons.Default.Close, "Limpar") }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() })
            )
            picker()
        }
        if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        val results = state.results
        val columns = trackColumns()
        val historyColumns = if (ui == Identity.MOSAIC)
            (LocalConfiguration.current.screenWidthDp / (158 * LocalDensity.current.fontScale)).toInt().coerceIn(1, 3)
        else 1
        key(state.query, state.category) {
            LazyColumn(Modifier.fillMaxSize(), state = rootListState(), contentPadding = PaddingValues(top = spacing.small, bottom = LocalBottomSpace.current + spacing.small)) {
                when {
                    state.error && results == null -> item { Empty("Não foi possível consultar o YouTube Music.", model::retry) }
                    state.loading && results == null -> items(5) { TrackSkeleton() }
                    results == null -> {
                        if (library.searches.isEmpty()) {
                            item { Empty("Busque músicas, álbuns e artistas.") }
                        } else {
                            item {
                                Heading("Buscas recentes") {
                                    TextButton({ model.save { clearSearches() } }) { Text("Limpar") }
                                }
                            }
                        }
                        recentQueries(ui, library.searches, historyColumns) { text ->
                            focus.clearFocus()
                            model.submit(text)
                        }
                    }
                    else -> {
                        if (state.category in listOf(Category.LIVE, Category.ACOUSTIC, Category.REMASTER)) {
                            item {
                                Text("Filtro pelo título. Inclua ano, show ou local na busca.",
                                    Modifier.padding(horizontal = spacing.gutter, vertical = spacing.small),
                                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                        if (state.category == Category.ALL && results.collections.isNotEmpty()) {
                            item("collections") {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = spacing.gutter, vertical = spacing.small),
                                    horizontalArrangement = Arrangement.spacedBy(spacing.medium)
                                ) {
                                    itemsIndexed(results.collections, key = { _, it -> it.url }) { index, item ->
                                        val album = "list=" in item.url
                                        val destination = item.route(album)
                                        if (ui != Identity.NEBULA) CollectionArt(item.title, item.subtitle,
                                            Modifier.width(if (ui == Identity.AURORA) 174.dp else 144.dp).combinedClickable(
                                                onClick = { open(destination) },
                                                onLongClick = if (album) null else ({ artist = destination })),
                                            index = index, small = true) { bounds ->
                                            Cover(item.cover, bounds.sharedCover(destination.id))
                                        } else Column(Modifier.width(114.dp).combinedClickable(
                                            onClick = { open(destination) },
                                            onLongClick = if (album) null else ({ artist = destination })
                                        ),
                                            horizontalAlignment = Alignment.CenterHorizontally) {
                                            Cover(item.cover, Modifier.size(102.dp).sharedCover(destination.id),
                                                shape = if (album) MaterialTheme.shapes.medium else CircleShape)
                                            Text(item.title, Modifier.padding(top = spacing.tiny), maxLines = 2,
                                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                }
                            }
                        } else {
                            itemsIndexed(results.collections, key = { _, it -> it.url }) { index, item ->
                                val album = state.category == Category.ALBUMS
                                val destination = item.route(album)
                                if (ui != Identity.NEBULA) CollectionArt(item.title, item.subtitle,
                                    Modifier.fillMaxWidth().padding(horizontal = spacing.gutter, vertical = spacing.small)
                                        .clickable { open(destination) }, index,
                                    byline = item.artistId?.let { id -> { open(CatalogRoute(id, item.subtitle)) } },
                                    extra = if (album) null else ({
                                        IconButton({ artist = destination }) { IdentityIcon(Icons.Default.MoreVert, "Ações do artista") }
                                    })
                                ) { bounds -> Cover(item.cover, bounds.sharedCover(destination.id)) }
                                else ListItem(
                                    headlineContent = { Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                    supportingContent = {
                                        val link = item.artistId?.let { id ->
                                            Modifier.clickable { open(CatalogRoute(id, item.subtitle)) }
                                        } ?: Modifier
                                        Text(item.subtitle, link, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },
                                    leadingContent = {
                                        val shape = if (album) MaterialTheme.shapes.small else CircleShape
                                        Cover(item.cover, Modifier.size(52.dp).sharedCover(destination.id), shape = shape)
                                    },
                                    trailingContent = if (album) null else ({
                                        IconButton({ artist = destination }) { IdentityIcon(Icons.Default.MoreVert, "Ações do artista") }
                                    }),
                                    modifier = Modifier.clickable { open(destination) }
                                )
                            }
                        }
                        programme(ui, model, results.tracks, columns, "search") { i ->
                            model.playback.playNow(results.tracks[i])
                        }
                        if (!state.loading && results.tracks.isEmpty() && results.collections.isEmpty()) {
                            item { Empty("Nenhum resultado nesta seleção.") }
                        }
                        if (state.more && !state.loading) item {
                            Box(Modifier.fillMaxWidth(), Alignment.Center) {
                                FilledTonalButton(model::retry) {
                                    Text(if (state.error) "Tentar novamente" else "Ver mais")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun trackCount(count: Int) = if (count == 1) "1 faixa" else "$count faixas"

@Composable
fun QueueScreen(model: MusicViewModel, state: PlaybackState) {
    state.remote?.let {
        ExternalQueue(model.playback, state, it)
        return
    }
    val player = model.playback
    val list = rootListState()
    val scope = rememberCoroutineScope()
    var currentActions by remember { mutableStateOf(false) }
    val original = state.upcoming
    var rows by remember(original) { mutableStateOf(original) }
    var dragging by remember(original) { mutableIntStateOf(-1) }
    var shift by remember(original) { mutableFloatStateOf(0f) }
    var actions by remember { mutableStateOf<QueueItem?>(null) }
    val spacing = LocalSpacing.current
    val colors = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = spacing.large + LocalBottomSpace.current)) {
        item {
            Heading("Fila", page = true) {
                TextButton(player::clear, enabled = state.current != null) { Text("Limpar fila") }
            }
        }
        state.radio?.let { seed ->
            item("station") {
                Row(Modifier.fillMaxWidth().padding(horizontal = spacing.gutter),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Rádio • $seed", Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    TextButton(player::stopRadio) { Text("Encerrar rádio") }
                }
            }
        }
        val current = state.current
        if (current == null) item { Empty("A fila está vazia.") }
        else {
            item {
                if (LocalIdentity.current != Identity.NEBULA) {
                    Box(Modifier.padding(horizontal = spacing.gutter)) {
                        RecordLayout(art = { Cover(current, it.artistLink(current)) }) {
                            Text("Faixa atual", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                            SongLabel(current.title, current.artist, Modifier.fillMaxWidth(), current)
                            Row {
                                PlayButton(player, state)
                                IconButton({ currentActions = true }) { IdentityIcon(Icons.Default.MoreVert, "Mais ações") }
                            }
                        }
                    }
                } else Row(
                    Modifier.fillMaxWidth().padding(horizontal = spacing.gutter)
                        .background(colors.surfaceContainerHigh, MaterialTheme.shapes.large).padding(spacing.medium),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Cover(current, Modifier.size(56.dp).artistLink(current))
                    Column(Modifier.weight(1f).padding(horizontal = spacing.medium)) {
                        Text("Faixa atual", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                        SongLabel(current.title, current.artist, Modifier.fillMaxWidth(), current)
                    }
                    PlayButton(player, state)
                    IconButton({ currentActions = true }) { IdentityIcon(Icons.Default.MoreVert, "Mais ações") }
                }
                Heading("A seguir") {
                    if (state.upcoming.isNotEmpty()) {
                        Text(trackCount(state.upcoming.size), color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (state.upcoming.isEmpty()) item { Empty("Nenhuma música na sequência.") }
            itemsIndexed(rows, key = { _, item -> item.index }) { position, item ->
                val (index, track) = item
                val held = dragging == index
                val ui = LocalIdentity.current
                Row(
                    Modifier.fillMaxWidth().zIndex(if (held) 1f else 0f)
                        .graphicsLayer { translationY = if (held) shift else 0f }
                        .background(if (held) colors.surfaceContainerHigh else colors.background)
                        .then(queueSurface(ui, position))
                        .then(if (held) Modifier.border(1.dp, colors.primary) else Modifier)
                        .clickable { player.playIndex(index) }
                        .heightIn(min = if (ui == Identity.MONOLITH || ui == Identity.PIXEL) 56.dp else 68.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(48.dp).semantics {
                            customActions = buildList {
                                if (position > 0) add(CustomAccessibilityAction("Mover para cima") {
                                    model.moveUpcoming(position, position - 1, original)
                                    true
                                })
                                if (position < rows.lastIndex) add(CustomAccessibilityAction("Mover para baixo") {
                                    model.moveUpcoming(position, position + 1, original)
                                    true
                                })
                            }
                        }.pointerInput(index, original) {
                            detectVerticalDragGestures(
                                onDragStart = { dragging = index; shift = 0f },
                                onDragCancel = { dragging = -1; rows = original },
                                onDragEnd = {
                                    val from = original.indexOf(item)
                                    val to = rows.indexOf(item)
                                    dragging = -1
                                    rows = original
                                    model.moveUpcoming(from, to, original)
                                }
                            ) { change, dy ->
                                change.consume()
                                shift += dy
                                val visible = list.layoutInfo.visibleItemsInfo
                                val from = rows.indexOf(item)
                                val to = from + if (shift > 0) 1 else -1
                                val beside = rows.getOrNull(to)
                                val next = visible.firstOrNull { it.key == beside?.index }
                                val height = next?.size ?: visible.firstOrNull { it.key == index }?.size
                                    ?: 68.dp.roundToPx()
                                if (from >= 0 && beside != null && abs(shift) > height * .55f) {
                                    rows = rows.toMutableList().apply { add(to, removeAt(from)) }
                                    val delta = (to - from) * height.toFloat()
                                    shift -= delta
                                    if (next == null) scope.launch {
                                        val moved = list.scrollBy(delta)
                                        if (dragging == index) shift += moved
                                    }
                                }
                            }
                        }, Alignment.Center
                    ) { IdentityIcon(Icons.Default.DragHandle, "Reordenar") }
                    val controls: @Composable RowScope.() -> Unit = {
                        IconButton({ actions = item }) { IdentityIcon(Icons.Default.MoreVert, "Mais ações") }
                        IconButton({ player.remove(index) }) { IdentityIcon(Icons.Default.Close, "Remover da fila") }
                    }
                    if (ui == Identity.NEBULA) {
                        Cover(track, Modifier.size(42.dp).artistLink(track))
                        SongLabel(track.title, track.artist, Modifier.weight(1f).padding(horizontal = spacing.small), track)
                        controls()
                    } else OrderedTrack(position, track, controls = controls)
                }
            }
        }
    }
    if (currentActions) state.current?.let { track ->
        TrackActions(model, track, null, { currentActions = false }) { player.toggle() }
    }
    actions?.let { item ->
        TrackActions(model, item.track, null, { actions = null }) {
            if (item in state.upcoming) player.playIndex(item.index)
        }
    }
}

@Composable
internal fun queueSurface(ui: Identity, position: Int): Modifier {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    return when (ui) {
        Identity.NEBULA, Identity.MONOLITH -> Modifier
        Identity.AURORA -> Modifier.padding(vertical = 3.dp)
            .background(Brush.horizontalGradient(listOf(colors.surfaceContainerHigh, colors.background)))
        Identity.CASSETTE -> Modifier.padding(vertical = 2.dp).clip(shape).fascia(false)
        Identity.HIFI -> Modifier.padding(vertical = 2.dp).rack().padding(horizontal = 6.dp)
        Identity.LUMEN, Identity.DISC, Identity.MOSAIC -> Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            .background(if (position % 3 == 0) colors.primaryContainer else colors.surfaceContainerHigh, shape)
        Identity.PIXEL -> Modifier.background(if (position % 2 == 0) Color(0xFF102419) else colors.background)
        Identity.VAPOR -> Modifier.padding(vertical = 3.dp, horizontal = 5.dp).windowFrame()
    }
}

private fun LazyListScope.recentQueries(
    ui: Identity, searches: List<String>, columns: Int, submit: (String) -> Unit
) {
    items((searches.size + columns - 1) / columns) { line ->
        val colors = MaterialTheme.colorScheme
        val type = MaterialTheme.typography
        val gutter = LocalSpacing.current.gutter
        val text = searches[line * columns]
        val number = (line + 1).toString().padStart(2, '0')
        val row = Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = 3.dp)
        val action = Modifier.clickable { submit(text) }.heightIn(min = 48.dp)
        when (ui) {
            Identity.NEBULA -> ListItem(
                headlineContent = { Text(text) },
                leadingContent = { IdentityIcon(Icons.Default.History, null) },
                modifier = Modifier.clickable { submit(text) }
            )
            Identity.AURORA -> Column(row.then(action), verticalArrangement = Arrangement.Center) {
                Text(text, style = if (line == 0) type.headlineMedium else type.titleLarge,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 10.dp))
                HorizontalDivider(color = colors.primary.copy(.25f))
            }
            Identity.LUMEN, Identity.DISC, Identity.MONOLITH -> Row(row.then(action), verticalAlignment = Alignment.CenterVertically) {
                Text(text, Modifier.weight(1f).padding(vertical = 8.dp), style = type.titleMedium)
                IdentityIcon(Icons.Default.Search, null)
            }
            Identity.MOSAIC -> Row(row, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(columns) { col ->
                    val query = searches.getOrNull(line * columns + col)
                    val accent = col == line % columns
                    val slot = Modifier.weight(if (accent) 1.2f else 1f)
                    if (query == null) Spacer(slot)
                    else Surface(onClick = { submit(query) }, modifier = slot, shape = MaterialTheme.shapes.large,
                        color = if (accent) colors.primaryContainer else colors.surfaceContainerHigh) {
                        Column(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp)) {
                            IdentityIcon(Icons.Default.History, null)
                            Text(query, style = type.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Identity.CASSETTE -> TapeSpine(text, null, line, row.then(action)) {
                IdentityIcon(Icons.Default.History, null, tint = Carbon)
            }
            Identity.PIXEL -> Row(row.then(action), verticalAlignment = Alignment.CenterVertically) {
                DotLabel(number, scale = 1.6.sp)
                Text(text, Modifier.weight(1f).padding(horizontal = 10.dp), style = type.labelLarge)
                DotSymbol(Sprite.RIGHT)
            }
            Identity.HIFI -> Row(row.rack().then(action).padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("M$number", style = type.labelLarge)
                Text(text, Modifier.weight(1f).padding(start = 12.dp).inspectionGlass().padding(8.dp),
                    color = Phosphor, style = type.labelLarge)
            }
            Identity.VAPOR -> {
                val offset = if (line % 2 == 0) 0.dp else 20.dp
                Row(row.padding(start = offset, end = 20.dp - offset).windowFrame().then(action).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IdentityIcon(Icons.Default.History, null, tint = Lagoon)
                    Text(text, Modifier.weight(1f).padding(start = 12.dp), color = Coral, style = type.titleLarge,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
