package com.andrewdebug.astraly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.Category
import com.andrewdebug.astraly.playback.Playback
import com.andrewdebug.astraly.playback.PlaybackState

@Composable
fun HomeScreen(model: MusicViewModel) {
    val feed = model.feed
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Heading("Em alta no Brasil") {
                IconButton(model::refresh, enabled = !feed.loading) { Icon(Icons.Default.Refresh, "Atualizar") }
            }
        }
        if (feed.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (!feed.loading && feed.trending.isEmpty()) {
            item { Empty("Não foi possível carregar as faixas em alta.", model::refresh) }
        }
        items(feed.trending, key = { "top:${it.id}" }) { TrackRow(model, it) }
        if (feed.recommendations.isNotEmpty()) {
            item { Heading("Recomendações") }
            items(feed.recommendations, key = { "rec:${it.id}" }) { TrackRow(model, it) }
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
    Column(Modifier.fillMaxSize()) {
        if (state.collection == null) {
            OutlinedTextField(
                value = state.query,
                onValueChange = model::editQuery,
                label = { Text("Buscar no YouTube Music") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                leadingIcon = { IconButton(::submit) { Icon(Icons.Default.Search, "Buscar") } },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton({ model.editQuery("") }) { Icon(Icons.Default.Close, "Limpar") }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() })
            )
            TabRow(state.category.ordinal) {
                Category.entries.forEach { category ->
                    Tab(
                        selected = category == state.category,
                        onClick = { focus.clearFocus(); model.submit(category = category) },
                        text = { Text(category.label) }
                    )
                }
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
            LazyColumn(Modifier.fillMaxSize()) {
                when {
                    state.error -> item { Empty("Não foi possível consultar o YouTube Music.", model::retry) }
                    state.loading -> Unit
                    results == null -> {
                        if (library.searches.isNotEmpty()) {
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
                                TextButton({ model.playback.playAll(results.tracks) }, Modifier.padding(start = 12.dp)) {
                                    Text("Tocar tudo")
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
                            leadingContent = { Cover(item.cover, Modifier.size(48.dp)) },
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
        ScrollableTabRow(tab, edgePadding = 0.dp) {
            tabs.forEachIndexed { index, title ->
                Tab(tab == index, { tab = index; playlist = null }, text = { Text(title) })
            }
        }
        key(tab, playlist) {
            LazyColumn(Modifier.fillMaxSize()) {
                if (tab == 2 && playlist == null) {
                    item {
                        Heading("Playlists") {
                            IconButton({ creating = true }) { Icon(Icons.Default.Add, "Criar playlist") }
                        }
                    }
                    items(library.playlists.keys.toList()) { title ->
                        ListItem(
                            headlineContent = { Text(title) },
                            supportingContent = { Text("${library.playlists[title]?.size ?: 0} faixas") },
                            modifier = Modifier.clickable { playlist = title }
                        )
                    }
                } else {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (playlist != null) {
                                IconButton({ playlist = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                            }
                            Heading(playlist ?: tabs[tab]) {
                                if (songs.isNotEmpty()) {
                                    TextButton({ model.playback.playAll(songs) }) { Text("Tocar tudo") }
                                }
                                if (playlist != null) {
                                    IconButton({ deleting = true }) { Icon(Icons.Default.Delete, "Excluir playlist") }
                                }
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

@Composable
fun QueueScreen(player: Playback, state: PlaybackState) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Heading("Fila") {
                TextButton(player::clear, enabled = state.current != null) { Text("Limpar fila") }
            }
        }
        val current = state.current
        if (current == null) item { Empty("A fila está vazia.") }
        else {
            item {
                ListItem(
                    overlineContent = { Text("Faixa atual") },
                    headlineContent = { Text(current.title) },
                    supportingContent = { Text(current.artist) },
                    leadingContent = { Cover(current.cover, Modifier.size(52.dp)) },
                    trailingContent = { PlayButton(player, state) }
                )
                Heading("A seguir")
            }
            if (state.upcoming.isEmpty()) item { Empty("Nenhuma música na sequência.") }
            items(state.upcoming) { (index, track) ->
                ListItem(
                    modifier = Modifier.clickable { player.playIndex(index) },
                    leadingContent = { Cover(track.cover, Modifier.size(44.dp)) },
                    headlineContent = { Text(track.title) },
                    supportingContent = { Text(track.artist) },
                    trailingContent = {
                        IconButton({ player.remove(index) }) { Icon(Icons.Default.Close, "Remover da fila") }
                    }
                )
            }
        }
    }
}
