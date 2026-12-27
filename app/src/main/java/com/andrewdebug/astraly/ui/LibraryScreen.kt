package com.andrewdebug.astraly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.rounded.*
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

internal fun Track.matches(query: String) =
    title.contains(query, true) || artist.contains(query, true) || album?.contains(query, true) == true

internal fun List<Track>.sortedByOrder(order: LibraryOrder) = when (order) {
    LibraryOrder.TITLE -> sortedBy { it.title.lowercase() }
    LibraryOrder.ARTIST -> sortedBy { it.artist.lowercase() }
    LibraryOrder.ALBUM -> sortedBy { it.album?.lowercase() ?: "\uffff" }
    LibraryOrder.ADDED -> this
}

@Composable
fun LibraryScreen(model: MusicViewModel, favoritesBack: (() -> Unit)? = null) {
    var flow by rememberSaveable { mutableStateOf(false) }
    if(flow) return CoverFlowBrowser(model) { flow=false }
    val library by model.library.collectAsStateWithLifecycle()
    val albums by model.albums.collectAsStateWithLifecycle()
    val transfers by model.transfers.collectAsStateWithLifecycle()
    val count by remember { derivedStateOf { transfers.size } }
    val tabs = listOf("Baixadas", "Favoritas", "Playlists", "Histórico", "Álbuns", "Downloads")
    val ui = LocalIdentity.current
    val naturalOrder = when (ui) {
        Identity.AURORA -> listOf(4, 1, 2, 3, 0, 5)
        Identity.MONOLITH -> listOf(1, 0, 3, 2, 4, 5)
        Identity.MOSAIC -> listOf(2, 4, 1, 0, 3, 5)
        Identity.CASSETTE -> listOf(2, 0, 4, 1, 3, 5)
        Identity.PIXEL -> listOf(3, 1, 0, 2, 4, 5)
        Identity.HIFI -> listOf(4, 0, 5, 2, 1, 3)
        Identity.LUMEN -> listOf(1, 3, 2, 0, 4, 5)
        Identity.DISC -> listOf(4, 0, 2, 1, 5, 3)
        Identity.VAPOR -> listOf(1, 2, 4, 3, 0, 5)
        Identity.NEBULA -> tabs.indices.toList()
    }
    val priority = LocalDesign.current.firstLibrary
    val orderOfTabs = if (priority in tabs.indices) listOf(priority) + (naturalOrder - priority) else naturalOrder
    var tab by rememberSaveable(priority) { mutableIntStateOf(if (favoritesBack != null) 1 else orderOfTabs.first()) }
    var playlist by rememberSaveable { mutableStateOf<String?>(null) }
    var albumId by rememberSaveable { mutableStateOf<String?>(null) }
    val album = albums.find { it.id == albumId }
    var confirm by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }
    var order by rememberSaveable { mutableStateOf(LibraryOrder.ADDED) }
    var limit by rememberSaveable(filter, order) { mutableIntStateOf(100) }
    val directory = androidx.compose.foundation.lazy.rememberLazyListState()
    var browsing by rememberSaveable { mutableStateOf(favoritesBack != null) }
    val index = ui != Identity.NEBULA && !browsing && playlist == null && albumId == null && !searching
    fun toIndex() {
        if (favoritesBack != null) {
            favoritesBack()
            return
        }
        browsing = false; albumId = null; playlist = null; filter = ""; searching = false
    }
    OnReselect {
        if (ui != Identity.NEBULA) {
            toIndex()
            if (index) directory.scrollToItem(0)
        }
    }
    BackHandler(ui != Identity.NEBULA && LocalTabVisible.current && !index) { toIndex() }
    if (index) {
        RegisterStudioScroll(directory)
        val icons = listOf(Icons.Rounded.OfflinePin, Icons.Rounded.Favorite, Icons.Rounded.LibraryMusic,
            Icons.Rounded.History, Icons.Rounded.Album, Icons.Rounded.Download)
        val offline = library.downloads
        val favorite = library.favorites
        val previews = listOf(offline.firstOrNull(), favorite.firstOrNull(),
            library.playlists.values.firstNotNullOfOrNull { it.firstOrNull() }, library.history.firstOrNull(),
            albums.firstOrNull()?.tracks?.firstOrNull(), transfers.values.firstOrNull()?.track)
        val info = listOf(trackCount(offline.size), trackCount(favorite.size), "${library.playlists.size} pessoais",
            "Reproduções", "${albums.size} salvos", "$count na central")
        val sections = orderOfTabs.map { i ->
            val song = previews[i]
            val picture: (@Composable (Modifier) -> Unit)? = if (song != null) ({ mod -> Cover(song, mod) }) else null
            Destination(tabs[i], icons[i], info[i], picture) { tab = i; browsing = true }
        }
        DestinationIndex("Biblioteca", listOf(Destination("Cover Flow",Icons.Rounded.Album,"Explorar capas") { flow=true })+sections, directory)
        return
    }
    val revision by model.historyRevision.collectAsStateWithLifecycle()
    var events by remember { mutableStateOf(emptyList<PlayEvent>()) }
    val day = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val clock = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }
    val stamp = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    LaunchedEffect(tab, revision, filter, limit, order) {
        if (tab == 3) {
            if (filter.isNotEmpty()) delay(150)
            try { events = model.history(filter, order, limit + 1) }
            catch (_: IOException) { model.messages.tryEmit("Não foi possível ler o histórico") }
        }
    }
    fun root() { playlist = null; albumId = null }
    BackHandler(LocalTabVisible.current && (playlist != null || albumId != null || searching)) {
        if (playlist != null) root() else if (searching) { searching = false; filter = "" } else root()
    }
    val saved = remember(library.downloads) { library.downloads.mapTo(hashSetOf()) { it.id } }
    val history = if (tab == 3) events else emptyList()
    val songs = remember(library, tab, playlist, album, events, filter, order, limit) {
        when (tab) {
            0 -> library.downloads
            1 -> library.favorites
            3 -> events.take(limit).map { it.track }
            4 -> album?.tracks.orEmpty().filter { it.id in saved }
            else -> emptyList()
        }.let { if (tab == 3) it else it.filter { song -> song.matches(filter) }.sortedByOrder(if (tab == 4) LibraryOrder.ADDED else order) }
    }
    val shelfState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val shelf = if (tab == 2) rememberShelf(library) else emptyList()
    if (tab == 2 && playlist != null) {
        PlaylistPage(model, library, shelf.find { it.key == playlist }, { playlist = it }, ::root)
        return
    }
    Column(Modifier.fillMaxSize()) {
        val header: @Composable () -> Unit = {
            val actions: @Composable () -> Unit = {
                IconButton({ flow=true }) { IdentityIcon(Icons.Rounded.Album,"Cover Flow") }
                IconButton({ searching = !searching; filter = "" }) {
                    IdentityIcon(if (searching) Icons.Default.Close else Icons.Default.Search, "Busca local")
                }
                if (tab < 4 && tab != 2) IconButton({ sorting = true }) { IdentityIcon(Icons.AutoMirrored.Filled.Sort, "Ordenar") }
            }
            if (ui == Identity.NEBULA) Heading("Biblioteca", page = true, action = actions)
            else ReturnStrip(tabs[tab], ::toIndex, actions)
            if (searching) CollectionFilter(filter, { filter = it }, "Buscar nesta seção",
                Modifier.padding(horizontal = LocalSpacing.current.gutter))
            if (ui == Identity.NEBULA) Filters(orderOfTabs.map { tabs[it] }, orderOfTabs.indexOf(tab)) { tab = orderOfTabs[it]; root() }
        }
        val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 600 ||
            androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f
        if (!compact) header()
        val columns = trackColumns()
        if (tab == 2) shelfState.SaveableStateProvider("playlists") {
            if (ui == Identity.NEBULA && !compact) YouTubeLibrary(filter)
            PlaylistShelf(model, library, shelf, filter, compact, header = {
                if (compact) header()
                if (ui != Identity.NEBULA || compact) YouTubeLibrary(filter)
            }) { playlist = it }
        }
        else key(tab, albumId, order) {
            // Reset the result position without recreating a focused header on each keystroke.
            val state = key(filter) { rootListState { root() } }
            val jumpScope = rememberCoroutineScope()
            val canIndex = ui == Identity.MONOLITH && tab in 0..1 && songs.size >= 10 && order != LibraryOrder.ADDED
            val initials = remember(canIndex, songs, order) {
                if (!canIndex) emptyMap() else buildMap<String, Int> {
                    songs.forEachIndexed { i, track ->
                        val label = when (order) {
                            LibraryOrder.ALBUM -> track.album
                            LibraryOrder.ARTIST -> track.artist
                            else -> track.title
                        }
                        val char = label?.trim()?.firstOrNull()
                        val token = if (char != null && char.isLetter()) char.uppercase() else "#"
                        if (!containsKey(token)) put(token, i)
                    }
                }
            }
            if (initials.isNotEmpty() && !compact) {
                val before = 1 + (if (tab == 0 && count > 0) 1 else 0)
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp)) {
                    items(initials.keys.toList()) { mark ->
                        Box(Modifier.size(48.dp).clickable {
                            jumpScope.launch { state.scrollToItem(before + initials.getValue(mark)) }
                        }, Alignment.Center) { Text(mark, style = MaterialTheme.typography.titleMedium) }
                    }
                }
            }
            LazyColumn(Modifier.fillMaxSize(), state = state,
                contentPadding = PaddingValues(bottom = LocalBottomSpace.current + 12.dp)) {
                if (compact) item("library-header") { header() }
                if (tab == 0 && count > 0) item {
                    TextButton({ tab = 5; browsing = true }, Modifier.padding(horizontal = 12.dp)) {
                        Text("Abrir downloads ($count)")
                    }
                }
                when {
                    tab == 5 -> {
                        val list = transfers.values.filter { it.track.matches(filter) }
                        if (list.isEmpty()) item { Empty("Nenhuma transferência pendente.") }
                        items(list, key = { it.track.id }) { TransferRow(model, it) }
                    }
                    tab == 4 && album == null -> {
                        val list = albums.filter { it.title.contains(filter, true) || it.tracks.any { t -> t.matches(filter) } }
                        if (list.isEmpty()) item { Empty("Os álbuns salvos aparecerão aqui.") }
                        items(list, key = { it.id }) { record ->
                            val done = record.tracks.count { it.id in saved }
                            val openAlbum = { albumId = record.id; filter = "" }
                            if (ui != Identity.NEBULA) Box(Modifier.fillMaxWidth().clickable(onClick = openAlbum)
                                .padding(horizontal = LocalSpacing.current.gutter, vertical = 8.dp)) {
                                val cover = record.tracks.firstOrNull { it.id in saved } ?: record.tracks.firstOrNull()
                                RecordLayout(art = { Cover(cover?.cover, it, cover?.id) }) {
                                    Text(record.title, style = MaterialTheme.typography.titleLarge)
                                    Text(if (done == record.tracks.size) "Disponível offline" else "$done de ${record.tracks.size} faixas",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                }
                            } else ListItem(
                                headlineContent = { Text(record.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text(if (done == record.tracks.size) "Disponível offline" else "$done de ${record.tracks.size} faixas") },
                                leadingContent = {
                                    val cover = record.tracks.firstOrNull { it.id in saved } ?: record.tracks.first()
                                    Cover(cover, Modifier.size(50.dp))
                                },
                                modifier = Modifier.clickable(onClick = openAlbum)
                            )
                        }
                    }
                    else -> {
                        item {
                            album?.title?.let { title ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton({ root() }) { IdentityIcon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                                    Heading(title)
                                }
                            }
                            if (album != null) AlbumDownload(model, album)
                            if (songs.isNotEmpty()) Heading(trackCount(songs.size)) {
                                if (tab == 3) IconButton({ confirm = true }) { IdentityIcon(Icons.Default.Delete, "Limpar histórico") }
                                PlayAllButton { model.playback.playAll(songs) }
                            }
                        }
                        if (songs.isEmpty()) item { Empty("Nenhuma música nesta seleção.") }
                        if (tab != 3) {
                            programme(ui, model, songs, columns, "library:$tab") { model.playback.playAll(songs, it) }
                        } else itemsIndexed(songs, key = { i, song -> history.getOrNull(i)?.id ?: song.id }) { index, song ->
                            val event = history[index]
                            val play: () -> Unit = { model.playback.playAll(songs, index) }
                            if (ui == Identity.NEBULA) {
                                event.time?.let {
                                    Text(stamp.format(Date(it)), Modifier.padding(start = LocalSpacing.current.gutter, top = 8.dp),
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                TrackRow(model, song, event = event, onPlay = play)
                            } else {
                                val recorded = event.time?.let { Date(it) }
                                val label = recorded?.let { day.format(it) } ?: "Sem data"
                                val previous = history.getOrNull(index - 1)?.time?.let { day.format(Date(it)) } ?: "Sem data"
                                val byDate = order == LibraryOrder.ADDED
                                if (byDate && (index == 0 || previous != label)) Heading(label)
                                val time = if (byDate) recorded?.let { clock.format(it) }
                                    else recorded?.let { stamp.format(it) } ?: label
                                HistoryEntry(model, event, index, time, play)
                            }
                        }
                        if (tab == 3 && events.size > limit) item {
                            TextButton({ limit += 100 }) { Text("Ver mais reproduções") }
                        }
                    }
                }
            }
        }
    }
    if (sorting) ChoiceSheet("Ordenar por", LibraryOrder.entries.map { it.label },
        order.ordinal, { sorting = false }) { order = LibraryOrder.entries[it] }
    if (confirm) {
        GlassDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Limpar todo o histórico?") },
            text = { Text("Todas as reproduções serão removidas, inclusive as ocultas pelo filtro.") },
            confirmButton = {
                TextButton({
                    model.save { removeHistory(null) }
                    confirm = false
                    root()
                }) { Text("Limpar") }
            },
            dismissButton = { TextButton({ confirm = false }) { Text("Cancelar") } }
        )
    }
}
