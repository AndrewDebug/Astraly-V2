package com.andrewdebug.astraly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.Category
import com.andrewdebug.astraly.playback.Playback
import com.andrewdebug.astraly.playback.PlaybackState

@Composable
private fun Filters(labels: List<String>, selected: Int, select: (Int) -> Unit) {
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

@Composable
fun SearchScreen(model: MusicViewModel) {
    val state = model.search
    val library by model.library.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    BackHandler(state.collection != null) { model.closeCollection() }
    fun submit() {
        focus.clearFocus()
        model.submit()
    }
    val colors = MaterialTheme.colorScheme
    val spacing = LocalSpacing.current
    Column(Modifier.fillMaxSize().imePadding()) {
        if (state.collection == null) {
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
                leadingIcon = { IconButton(::submit) { Icon(Icons.Default.Search, "Buscar") } },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton({ model.editQuery("") }) { Icon(Icons.Default.Close, "Limpar") }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() })
            )
            Filters(Category.entries.map { it.label }, state.category.ordinal) { index ->
                focus.clearFocus()
                model.submit(category = Category.entries[index])
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(model::closeCollection) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                Heading(state.collection.title)
            }
        }
        if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        val results = state.results
        key(state.query, state.category, state.collection) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = spacing.small)) {
                when {
                    state.error -> item { Empty("Não foi possível consultar o YouTube Music.", model::retry) }
                    state.loading -> items(5) { TrackSkeleton() }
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
                        items(library.searches) { text ->
                            ListItem(
                                headlineContent = { Text(text) },
                                leadingContent = { Icon(Icons.Default.History, null) },
                                modifier = Modifier.clickable { focus.clearFocus(); model.submit(text) }
                            )
                        }
                    }
                    results.tracks.isNotEmpty() -> {
                        if (state.collection != null) {
                            item {
                                Heading(trackCount(results.tracks.size)) {
                                    PlayAllButton { model.playback.playAll(results.tracks) }
                                }
                            }
                        }
                        itemsIndexed(results.tracks, key = { _, track -> track.id }) { index, track ->
                            TrackRow(model, track) {
                                if (state.collection != null) model.playback.playAll(results.tracks, index)
                                else model.playback.playNow(track)
                            }
                        }
                    }
                    results.collections.isNotEmpty() -> items(results.collections) { item ->
                        ListItem(
                            headlineContent = { Text(item.title) },
                            supportingContent = { Text(item.subtitle) },
                            leadingContent = {
                                val shape = if (state.category == Category.ARTISTS) CircleShape else MaterialTheme.shapes.small
                                Cover(item.cover, Modifier.size(52.dp), shape = shape)
                            },
                            modifier = Modifier.clickable { model.openCollection(item) }
                        )
                    }
                    else -> item { Empty("Nenhum resultado encontrado.") }
                }
            }
        }
    }
}

@Composable
fun LibraryScreen(model: MusicViewModel) {
    val library by model.library.collectAsStateWithLifecycle()
    val transfers by model.transfers.collectAsStateWithLifecycle()
    val tabs = listOf("Baixadas", "Favoritas", "Playlists", "Histórico")
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var playlist by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    BackHandler(playlist != null) { playlist = null }
    val songs = when (tab) {
        0 -> library.downloads
        1 -> library.favorites
        2 -> library.playlists[playlist].orEmpty()
        else -> library.history
    }
    Column(Modifier.fillMaxSize()) {
        Heading("Biblioteca", page = true)
        Filters(tabs, tab) { index ->
            tab = index
            playlist = null
        }
        key(tab, playlist) {
            LazyColumn(Modifier.fillMaxSize()) {
                if (tab == 2 && playlist == null) {
                    item {
                        Heading("Playlists") {
                            FilledTonalIconButton({ creating = true }) { Icon(Icons.Default.Add, "Criar playlist") }
                        }
                    }
                    if (library.playlists.isEmpty()) item { Empty("Crie uma playlist para reunir suas músicas.") }
                    items(library.playlists.keys.toList()) { title ->
                        ListItem(
                            headlineContent = { Text(title) },
                            supportingContent = { Text(trackCount(library.playlists[title].orEmpty().size)) },
                            leadingContent = {
                                val first = library.playlists[title]?.firstOrNull()
                                if (first != null) Cover(first, Modifier.size(52.dp))
                                else Box(
                                    Modifier.size(52.dp).background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.small),
                                    Alignment.Center
                                ) { Icon(Icons.Default.LibraryMusic, null, tint = MaterialTheme.colorScheme.primary) }
                            },
                            modifier = Modifier.clickable { playlist = title }
                        )
                    }
                } else {
                    item {
                        playlist?.let { name ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton({ playlist = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                                Heading(name) {
                                    IconButton({ deleting = true }) { Icon(Icons.Default.Delete, "Excluir playlist") }
                                }
                            }
                        }
                        if (songs.isNotEmpty()) {
                            Heading(trackCount(songs.size)) {
                                PlayAllButton { model.playback.playAll(songs) }
                            }
                        }
                    }
                    val active = if (tab == 0) transfers.filterValues { !it.failed } else emptyMap()
                    items(active.keys.toList(), key = { "transfer:$it" }) { id ->
                        val transfer = active.getValue(id)
                        ListItem(
                            headlineContent = { Text(transfer.title) },
                            supportingContent = {
                                if (transfer.percent < 0) Text("Aguardando download…")
                                else Text("Baixando • ${transfer.percent}%")
                            },
                            trailingContent = {
                                IconButton({ model.cancelDownload(id) }) { Icon(Icons.Default.Close, "Cancelar download") }
                            }
                        )
                    }
                    if (songs.isEmpty() && active.isEmpty()) item { Empty("Nenhuma música nesta seção.") }
                    itemsIndexed(songs, key = { _, track -> track.id }) { index, track ->
                        TrackRow(model, track, playlist) { model.playback.playAll(songs, index) }
                    }
                }
            }
        }
    }
    if (creating) PlaylistDialog(model) { creating = false }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Excluir playlist?") },
            text = { Text(playlist.orEmpty()) },
            confirmButton = {
                TextButton({
                    playlist?.let { name -> model.save { deletePlaylist(name) } }
                    deleting = false
                    playlist = null
                }) { Text("Excluir") }
            },
            dismissButton = { TextButton({ deleting = false }) { Text("Cancelar") } }
        )
    }
}

internal fun trackCount(count: Int) = if (count == 1) "1 faixa" else "$count faixas"

@Composable
fun QueueScreen(player: Playback, state: PlaybackState) {
    val spacing = LocalSpacing.current
    val colors = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = spacing.large)) {
        item {
            Heading("Fila", page = true) {
                TextButton(player::clear, enabled = state.current != null) { Text("Limpar fila") }
            }
        }
        val current = state.current
        if (current == null) item { Empty("A fila está vazia.") }
        else {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = spacing.gutter)
                        .background(colors.surfaceContainerHigh, MaterialTheme.shapes.large).padding(spacing.medium),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Cover(current, Modifier.size(64.dp))
                    Column(Modifier.weight(1f).padding(horizontal = spacing.medium)) {
                        Text("Faixa atual", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                        SongLabel(current.title, current.artist, Modifier.fillMaxWidth())
                    }
                    PlayButton(player, state)
                }
                Heading("A seguir") {
                    if (state.upcoming.isNotEmpty()) {
                        Text(trackCount(state.upcoming.size), color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (state.upcoming.isEmpty()) item { Empty("Nenhuma música na sequência.") }
            items(state.upcoming) { (index, track) ->
                Row(
                    Modifier.fillMaxWidth().clickable { player.playIndex(index) }
                        .padding(start = spacing.gutter, end = spacing.small).heightIn(min = 68.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Cover(track, Modifier.size(48.dp))
                    SongLabel(track.title, track.artist, Modifier.weight(1f).padding(horizontal = spacing.medium))
                    IconButton({ player.remove(index) }) { Icon(Icons.Default.Close, "Remover da fila") }
                }
            }
        }
    }
}
