package com.andrewdebug.astraly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.andrewdebug.astraly.data.*
import kotlin.math.abs
import kotlinx.coroutines.launch

private enum class PlaylistTool { ACTIONS, EDIT, DELETE, ADD, COPY, SORT }

@Composable
internal fun PlaylistPage(model: MusicViewModel, library: Library, row: ShelfItem?, rename: (String) -> Unit, back: () -> Unit) {
    OnReselect { back() }
    if (row == null) {
        TextButton(back) { Text("Voltar à Biblioteca") }
        return
    }
    val tracks = row.mix.tracks
    val name = row.mix.name
    var tool by remember { mutableStateOf<PlaylistTool?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var search by rememberSaveable { mutableStateOf("") }
    var order by rememberSaveable { mutableStateOf<LibraryOrder?>(null) }
    val list = rememberLazyListState()
    val spacing = LocalSpacing.current
    val filtered = remember(row, order, search) {
        val matches = tracks.filter { it.matches(search) }
        when (val sort = order) {
            null -> matches
            LibraryOrder.ADDED -> matches.sortedByDescending { row.info?.added?.get(it.id) ?: 0L }
            else -> matches.sortedByOrder(sort)
        }
    }
    val manual = !row.smart && order == null && search.isEmpty() && !selecting
    var rows by remember(filtered, manual) { mutableStateOf(filtered) }
    val chosen = remember(selected, tracks) { tracks.filter { it.id in selected } }
    fun finish() { selecting = false; selected = emptySet() }
    fun toggle(song: Track) {
        selected = if (song.id in selected) selected - song.id else selected + song.id
    }
    fun enqueue(songs: List<Track>) {
        val state = model.playback.state.value
        val used = state.upcoming.mapTo(hashSetOf()) { it.track.id }
        state.current?.let { used.add(it.id) }
        val added = songs.filter { used.add(it.id) }
        added.forEach { model.playback.enqueue(it) }
        model.messages.tryEmit(if (added.isEmpty()) "Já está na fila" else "Na fila • " + trackCount(added.size))
    }
    BackHandler(LocalTabVisible.current && selecting) { finish() }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (selecting) finish() else back() }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar")
            }
            Text(if (selecting) "${chosen.size}" else if (row.smart) "Inteligente" else "Playlist",
                Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (selecting) {
                IconButton({ selected = selected + rows.map { it.id } }) { Icon(Icons.Rounded.SelectAll, "Selecionar visíveis") }
                IconButton({ enqueue(chosen); finish() }, enabled = chosen.isNotEmpty()) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Adicionar à fila")
                }
                IconButton({ tool = PlaylistTool.COPY }, enabled = chosen.isNotEmpty()) {
                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, "Adicionar a outra playlist")
                }
                if (!row.smart) IconButton({
                    val ids = selected
                    model.save { removeSongs(name, ids) }
                    finish()
                }, enabled = chosen.isNotEmpty()) { Icon(Icons.Rounded.RemoveCircleOutline, "Remover selecionadas") }
            } else {
                IconButton({ selecting = true }, enabled = tracks.isNotEmpty()) { Icon(Icons.Rounded.Checklist, "Selecionar músicas") }
                if (!row.smart) IconButton({ tool = PlaylistTool.ADD }) { Icon(Icons.Rounded.Add, "Adicionar músicas") }
                IconButton({ tool = PlaylistTool.ACTIONS }) { Icon(Icons.Rounded.MoreVert, "Ações da playlist") }
            }
        }
        val scope = rememberCoroutineScope()
        var held by remember(filtered, manual) { mutableStateOf<String?>(null) }
        var shift by remember { mutableFloatStateOf(0f) }
        LazyColumn(state = list, modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = LocalBottomSpace.current + 20.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = spacing.gutter), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val metadata: @Composable ColumnScope.() -> Unit = {
                        Text(name, style = MaterialTheme.typography.headlineMedium)
                        if (row.mix.description.isNotBlank()) Text(row.mix.description, style = MaterialTheme.typography.bodyMedium)
                        val duration = remember(tracks) { tracks.sumOf { it.durationMs.coerceAtLeast(0) } }
                        val summary = when {
                            duration == 0L -> null
                            tracks.any { it.durationMs <= 0 } -> "Duração parcial • ${time(duration)}"
                            else -> time(duration)
                        }
                        Text(listOfNotNull(row.status, summary).joinToString(" • "),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    RecordLayout(art = { PlaylistArt(row, it) }, info = metadata)
                    if (tracks.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                        PlayAllButton { model.playback.playAll(tracks) }
                        IconButton({ model.playback.playAll(tracks.shuffled()) }) { Icon(Icons.Rounded.Shuffle, "Aleatória") }
                        IconButton({ enqueue(tracks) }) { Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Adicionar à fila") }
                    }
                    OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text("Buscar na playlist") }, shape = MaterialTheme.shapes.large,
                        trailingIcon = { IconButton({ tool = PlaylistTool.SORT }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Ordenar") } })
                    if (order != null) TextButton({ order = null }) { Text("${order?.label} • Restaurar ordem") }
                }
            }
            if (rows.isEmpty()) item { Empty(when {
                search.isNotBlank() -> "Nenhuma faixa encontrada."
                row.smart -> "Esta seleção acompanha a sua biblioteca."
                else -> "Use + para escolher músicas da Biblioteca."
            }) }
            itemsIndexed(rows, key = { _, track -> track.id }) { i, song ->
                val dragging = held == song.id
                var menu by remember { mutableStateOf(false) }
                fun play() = model.playback.playAll(rows, i)
                Row(Modifier.fillMaxWidth().zIndex(if (dragging) 1f else 0f)
                    .graphicsLayer { translationY = if (dragging) shift else 0f }
                    .clickable { if (selecting) toggle(song) else play() }
                    .heightIn(min = 68.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (selecting) Checkbox(song.id in selected, null, Modifier.padding(end = 12.dp))
                    Cover(song, Modifier.size(46.dp))
                    SongLabel(song.title, song.artist, Modifier.weight(1f).padding(horizontal = 10.dp), song.takeUnless { selecting })
                    if (!selecting) IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Ações da música") }
                    if (manual) Box(Modifier.size(48.dp).semantics {
                        fun step(delta: Int): Boolean {
                            val ids = rows.map { it.id }.toMutableList()
                            ids.add(i + delta, ids.removeAt(i))
                            model.save { reorder(name, ids) }
                            return true
                        }
                        customActions = buildList {
                            if (i > 0) add(CustomAccessibilityAction("Mover para cima") { step(-1) })
                            if (i < rows.lastIndex) add(CustomAccessibilityAction("Mover para baixo") { step(1) })
                        }
                    }.pointerInput(song.id, filtered, name) {
                        detectVerticalDragGestures(
                            onDragStart = { held = song.id; shift = 0f },
                            onDragCancel = { held = null; rows = filtered },
                            onDragEnd = {
                                val ids = rows.map { it.id }
                                held = null
                                model.save { reorder(name, ids) }
                            }
                        ) { change, dy ->
                            change.consume()
                            shift += dy
                            val from = rows.indexOf(song)
                            val to = from + if (shift > 0) 1 else -1
                            val visible = list.layoutInfo.visibleItemsInfo
                            val height = visible.find { it.key == song.id }?.size ?: 68.dp.roundToPx()
                            if (from >= 0 && to in rows.indices && abs(shift) > height * .55f) {
                                rows = rows.toMutableList().apply { add(to, removeAt(from)) }
                                val delta = (to - from) * height.toFloat()
                                shift -= delta
                                if (visible.none { it.index == to + 1 }) scope.launch {
                                    // Scroll only one row and retain the pointer anchor.
                                    val moved = list.scrollBy(delta)
                                    if (held == song.id) shift += moved
                                }
                            }
                        }
                    }, Alignment.Center) { Icon(Icons.Rounded.DragHandle, "Reordenar") }
                }
                if (menu) TrackActions(model, song, name.takeUnless { row.smart }, { menu = false }) { play() }
            }
        }
    }
    fun dismiss() { tool = null }
    when (tool) {
        PlaylistTool.ACTIONS -> GlassSheet(::dismiss) {
            Heading(name)
            if (row.smart) DropdownMenuItem({ Text("Salvar como playlist") }, {
                model.save {
                    val saved = saveMix(name, tracks)
                    model.messages.tryEmit("Playlist salva • $saved")
                }
                dismiss()
            }, enabled = tracks.isNotEmpty()) else {
                DropdownMenuItem({ Text("Editar playlist") }, { tool = PlaylistTool.EDIT })
                DropdownMenuItem({ Text(if (row.info?.pinned == true) "Desafixar" else "Fixar no início") },
                    { model.save { pinPlaylist(name) }; dismiss() })
                DropdownMenuItem({ Text("Duplicar playlist") }, { model.save { duplicatePlaylist(name) }; dismiss() })
                DropdownMenuItem({ Text("Excluir playlist") }, { tool = PlaylistTool.DELETE })
            }
        }
        PlaylistTool.EDIT -> PlaylistEditor(model, library, name, ::dismiss) { dismiss(); rename("p$it") }
        PlaylistTool.DELETE -> GlassDialog(::dismiss, title = { Text("Excluir playlist?") },
            text = { Text(name) }, confirmButton = {
                TextButton({ model.save { deletePlaylist(name) }; back() }) { Text("Excluir") }
            }, dismissButton = { TextButton(::dismiss) { Text("Cancelar") } })
        PlaylistTool.COPY -> PlaylistDialog(model, batch = chosen) { dismiss(); finish() }
        PlaylistTool.ADD -> AddSongs(model, library, name, ::dismiss)
        PlaylistTool.SORT -> GlassSheet(::dismiss) {
            Heading("Ordenar por")
            DropdownMenuItem({ Text(if (row.smart) "Original" else "Manual") }, { order = null; dismiss() })
            LibraryOrder.entries.filter { !row.smart || it != LibraryOrder.ADDED }.forEach { item ->
                DropdownMenuItem({ Text(item.label) }, { order = item; dismiss() })
            }
        }
        null -> Unit
    }
}

@Composable
private fun AddSongs(model: MusicViewModel, library: Library, name: String, dismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var ids by remember { mutableStateOf(emptySet<String>()) }
    val candidates = remember(library, name) {
        val current = library.playlists[name].orEmpty().mapTo(hashSetOf()) { it.id }
        (library.favorites + library.downloads + library.history + library.playlists.values.flatten())
            .filter { current.add(it.id) }
    }
    val matches = remember(candidates, query) { candidates.filter { it.matches(query) } }
    GlassSheet(dismiss) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, { query = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Biblioteca") })
            TextButton({
                val songs = candidates.filter { it.id in ids }
                model.save { addSongs(name, songs) }
                dismiss()
            }, enabled = ids.isNotEmpty()) { Text("Adicionar (${ids.size})") }
        }
        LazyColumn(Modifier.heightIn(max = 480.dp)) {
            if (matches.isEmpty()) item { Empty("Nenhuma outra música aqui. Você também pode adicionar pela Busca.") }
            items(matches, key = { it.id }) { song ->
                ListItem(headlineContent = { Text(song.title) }, supportingContent = { Text(song.artist) },
                    leadingContent = { Checkbox(song.id in ids, null) },
                    modifier = Modifier.clickable { ids = if (song.id in ids) ids - song.id else ids + song.id })
            }
        }
    }
}
