package com.andrewdebug.astraly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
fun LibraryScreen(model: MusicViewModel) {
    val library by model.library.collectAsStateWithLifecycle()
    val albums by model.albums.collectAsStateWithLifecycle()
    val transfers by model.transfers.collectAsStateWithLifecycle()
    val count by remember { derivedStateOf { transfers.size } }
    val tabs = listOf("Baixadas", "Favoritas", "Playlists", "Histórico", "Álbuns", "Downloads")
    val ui = LocalIdentity.current
    val orderOfTabs = when (ui) {
        Identity.AURORA -> listOf(4, 1, 2, 3, 0, 5)
        Identity.MONOLITH -> listOf(1, 0, 3, 2, 4, 5)
        Identity.MOSAIC -> listOf(2, 4, 1, 0, 3, 5)
        Identity.CASSETTE -> listOf(2, 0, 4, 1, 3, 5)
        Identity.PIXEL -> listOf(3, 1, 0, 2, 4, 5)
        Identity.HIFI -> listOf(4, 0, 5, 2, 1, 3)
        Identity.VAPOR -> listOf(1, 2, 4, 3, 0, 5)
        Identity.NEBULA -> tabs.indices.toList()
    }
    var tab by rememberSaveable { mutableIntStateOf(orderOfTabs.first()) }
    var playlist by rememberSaveable { mutableStateOf<String?>(null) }
    var albumId by rememberSaveable { mutableStateOf<String?>(null) }
    val album = albums.find { it.id == albumId }
    var confirm by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }
    var order by rememberSaveable { mutableStateOf(LibraryOrder.ADDED) }
    var limit by rememberSaveable(filter, order) { mutableIntStateOf(100) }
    val revision by model.historyRevision.collectAsStateWithLifecycle()
    var events by remember { mutableStateOf(emptyList<PlayEvent>()) }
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
            Heading("Biblioteca", page = true) {
                IconButton({ searching = !searching; filter = "" }) {
                    Icon(if (searching) Icons.Default.Close else Icons.Default.Search, "Busca local")
                }
                if (tab < 4 && tab != 2) IconButton({ sorting = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Ordenar") }
            }
            if (searching) OutlinedTextField(filter, { filter = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter),
                placeholder = { Text("Buscar nesta seção") }, shape = MaterialTheme.shapes.large)
            Filters(orderOfTabs.map { tabs[it] }, orderOfTabs.indexOf(tab)) { tab = orderOfTabs[it]; root() }
        }
        val compact = ui != Identity.NEBULA &&
            (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 600 ||
                androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f)
        if (!compact) header()
        val columns = trackColumns()
        if (tab == 2) shelfState.SaveableStateProvider("playlists") {
            if (ui == Identity.NEBULA) YouTubeLibrary(filter)
            PlaylistShelf(model, library, shelf, filter, header = {
                if (compact) header()
                if (ui != Identity.NEBULA) YouTubeLibrary(filter)
            }) { playlist = it }
        }
        else key(tab, albumId, order) {
            // Reset the result position without recreating a focused header on each keystroke.
            val state = key(filter) { rootListState { root() } }
            LazyColumn(Modifier.fillMaxSize(), state = state,
                contentPadding = PaddingValues(bottom = LocalBottomSpace.current + 12.dp)) {
                if (compact) item("library-header") { header() }
                if (tab == 0 && count > 0) item {
                    TextButton({ tab = 5 }, Modifier.padding(horizontal = 12.dp)) {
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
                                    IconButton({ root() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                                    Heading(title)
                                }
                            }
                            if (album != null) AlbumDownload(model, album)
                            if (songs.isNotEmpty()) Heading(trackCount(songs.size)) {
                                if (tab == 3) IconButton({ confirm = true }) { Icon(Icons.Default.Delete, "Limpar histórico") }
                                PlayAllButton { model.playback.playAll(songs) }
                            }
                        }
                        if (songs.isEmpty()) item { Empty("Nenhuma música nesta seleção.") }
                        if (columns > 1 && tab != 3) {
                            trackGrid(model, songs, columns) { model.playback.playAll(songs, it) }
                        } else itemsIndexed(songs, key = { i, song -> history.getOrNull(i)?.id ?: song.id }) { index, song ->
                            val event = history.getOrNull(index)
                            event?.time?.let {
                                Text(stamp.format(Date(it)), Modifier.padding(start = LocalSpacing.current.gutter, top = 8.dp),
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            CompositionLocalProvider(LocalTrackNumber provides index + 1) {
                                TrackRow(model, song, event = event) { model.playback.playAll(songs, index) }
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
    if (sorting) GlassSheet({ sorting = false }) {
        Heading("Ordenar por")
        LibraryOrder.entries.forEach { choice ->
            DropdownMenuItem(text = { Text(choice.label) }, leadingIcon = {
                RadioButton(order == choice, null)
            }, onClick = { order = choice; sorting = false })
        }
    }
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
