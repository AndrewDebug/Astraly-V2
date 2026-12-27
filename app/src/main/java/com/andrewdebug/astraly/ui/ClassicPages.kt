package com.andrewdebug.astraly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.ui.ClassicPage.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ClassicRow(title: String, subtitle: String? = null, highlighted: Boolean = false,
                        art: (@Composable (Modifier) -> Unit)? = null, more: (() -> Unit)? = null,
                        enabled: Boolean = true, action: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val ink = if (highlighted) colors.onPrimaryContainer else colors.onSurface
    val line = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    Row(line.background(if (highlighted) colors.primaryContainer else Color.Transparent),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 48.dp)
            .semantics { if (highlighted) selected = true }
            .clickable(enabled = enabled, role = Role.Button, onClick = action)
            .padding(start = 12.dp, end = 7.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            art?.invoke(Modifier.size(40.dp).clip(RoundedCornerShape(5.dp)))
            Column(Modifier.weight(1f)) {
                Text(title, color = ink, fontSize = if (art == null) 15.sp else 14.sp,
                    fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 2, lineHeight = 19.sp, overflow = TextOverflow.Ellipsis)
                if (!subtitle.isNullOrBlank()) Text(subtitle, color = ink.copy(.76f), fontSize = 12.sp,
                    lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (more == null && enabled) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null,
                Modifier.size(16.dp), tint = ink.copy(.7f))
        }
        if (more != null) Box(Modifier.size(48.dp).clickable(role = Role.Button, onClick = more), Alignment.Center) {
            Icon(Icons.Rounded.MoreHoriz, "Ações de $title", tint = ink)
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.onSurface.copy(.065f)))
}

@Composable
internal fun ClassicHome(routes: ClassicNavigation, state: PlaybackState) {
    var last by rememberSaveable { mutableStateOf(NOW) }
    val desk = LocalDiscDesk.current
    val track = state.current
    LazyColumn(Modifier.fillMaxSize()) {
        items(listOf(NOW, FIND, SONGS, ALBUMS, ARTISTS, MIXES, LIKES, FILES, VERSES, SETTINGS, UPCOMING, LIBRARY),
            key = { it.name }) { page ->
            ClassicRow(page.title, highlighted = page == last) { last = page; routes.go(page) }
        }
        if (track != null && desk != null) item {
            ClassicRow("Abrir estojo físico", track.album ?: track.title) {
                desk.go(DiscPage.BOX, desk.playing(track, desk.model.discShelf.value))
            }
        }
    }
}

@Composable
internal fun ClassicSettings(model: MusicViewModel, routes: ClassicNavigation, state: PlaybackState,
                             studio: () -> Unit, connect: () -> Unit, audio: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        item { ClassicRow("Classic Studio", "Acabamento, textura e display", highlighted = true, action = studio) }
        item { ClassicRow("Astraly Connect", state.remote?.via ?: "Reprodução nativa", action = connect) }
        if (!state.external) item { ClassicRow("Áudio e efeitos", action = audio) }
        item { ClassicRow("Usar Disc Experience") { model.selectInterface(Identity.DISC.id) } }
        items(listOf(GALLERY, PREFERENCES, STATS, ABOUT)) { page ->
            ClassicRow(page.title) { routes.go(page) }
        }
    }
}

@Composable
internal fun ClassicEmpty(routes: ClassicNavigation, reason: String) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
        Text(reason, Modifier.padding(14.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        ClassicRow("Buscar música", highlighted = true) { routes.go(FIND) }
        ClassicRow("Biblioteca") { routes.go(LIBRARY) }
    }
}

@Composable
internal fun ClassicSong(model: MusicViewModel, track: Track, play: () -> Unit) {
    var actions by remember(track.id) { mutableStateOf(false) }
    ClassicRow(track.title, track.artist, LocalPlayingTrack.current == track.id,
        art = { Cover(track, it) }, more = { actions = true }, action = play)
    if (actions) TrackActions(model, track, null, { actions = false }, play = play)
}

@Composable
internal fun ClassicSearch(model: MusicViewModel, routes: ClassicNavigation) {
    val state = model.search
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val library by model.library.collectAsStateWithLifecycle()
    fun submit() { focus.clearFocus(); model.submit() }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(colors.surfaceContainer), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clickable(role = Role.Button, onClick = ::submit), Alignment.Center) {
                Icon(Icons.Rounded.Search, "Buscar", tint = colors.primary)
            }
            BasicTextField(state.query, model::editQuery, Modifier.weight(1f).semantics { contentDescription = "Busca musical" },
                singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }), decorationBox = { input ->
                    Box {
                        if (state.query.isEmpty()) Text("Título, álbum ou artista", color = colors.onSurfaceVariant,
                            fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        input()
                    }
                })
            if (state.query.isNotEmpty()) Box(Modifier.size(48.dp).clickable(role = Role.Button) { model.editQuery("") },
                Alignment.Center) { Icon(Icons.Rounded.Close, "Limpar") }
        }
        LazyRow {
            items(Category.entries) { category ->
                val on = state.category == category
                Box(Modifier.heightIn(min = 48.dp).semantics { selected = on }
                    .background(if (on) colors.primaryContainer else Color.Transparent)
                    .clickable(role = Role.Tab) { focus.clearFocus(); model.submit(category = category) }
                    .padding(horizontal = 12.dp), Alignment.Center) {
                    Text(category.label, color = if (on) colors.onPrimaryContainer else colors.onSurface,
                        fontWeight = FontWeight.Medium, fontSize = 13.sp)
                }
            }
        }
        val result = state.results
        key(state.query, state.category) {
            LazyColumn(Modifier.weight(1f)) {
                if (result != null) {
                    items(result.collections) { entry ->
                        val album = state.category == Category.ALBUMS || state.category == Category.ALL && "list=" in entry.url
                        ClassicRow(entry.title, entry.subtitle, art = { Cover(entry.cover, it) }) {
                            routes.detail(entry.route(album))
                        }
                    }
                    items(result.tracks) { song -> ClassicSong(model, song) { model.playback.playNow(song) } }
                    if (result.collections.isEmpty() && result.tracks.isEmpty() && !state.loading)
                        item { ClassicLabel("Nenhum resultado") }
                } else if (!state.loading && !state.error) {
                    item { ClassicLabel(if (library.searches.isEmpty()) "Busque no YouTube Music" else "Buscas recentes") }
                    items(library.searches) { query -> ClassicRow(query) { focus.clearFocus(); model.submit(query) } }
                    if (library.searches.isNotEmpty()) item {
                        ClassicRow("Limpar buscas recentes") { model.save { clearSearches() } }
                    }
                }
                if (state.loading) item { ClassicLabel("Buscando…") }
                else if (state.error || state.more) item {
                    ClassicRow(if (state.error) "Tentar novamente" else "Ver mais") { model.retry() }
                }
            }
        }
    }
}

@Composable
internal fun ClassicLabel(text: String) {
    Text(text, Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer)
        .padding(horizontal = 12.dp, vertical = 10.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun ClassicLibrary(model: MusicViewModel, routes: ClassicNavigation, page: ClassicPage,
                            shelf: List<ShelfItem>, albumId: String, album: (String) -> Unit, mix: (String) -> Unit) {
    val library by model.library.collectAsStateWithLifecycle()
    val albums by model.albums.collectAsStateWithLifecycle()
    val transfers by model.transfers.collectAsStateWithLifecycle()
    var create by rememberSaveable { mutableStateOf(false) }
    if (create) PlaylistDialog(model) { create = false }
    // Derive a short-lived view of actual library entries. Never persist a second catalog.
    val songs by produceState<List<Track>?>(null, library, albums, page, albumId) {
        value = withContext(Dispatchers.Default) {
            when (page) {
                FILES -> library.downloads
                LIKES -> library.favorites
                OFFLINE -> albums.find { it.id == albumId }?.tracks.orEmpty()
                MIXES -> emptyList()
                else -> {
                    val tracks = (library.downloads + library.favorites + library.playlists.values.flatten() +
                        albums.flatMap { it.tracks } + library.history).distinctBy { it.id }
                    val saved = albums.mapTo(hashSetOf()) { it.id }
                    when (page) {
                        ARTISTS -> tracks.filter { it.artist.isNotBlank() }.distinctBy { it.artistId ?: it.artist }
                            .sortedBy { it.artist.lowercase() }
                        ALBUMS -> tracks.filter { !it.album.isNullOrBlank() && it.albumId !in saved }
                            .distinctBy { it.albumId ?: (it.artist + "/" + it.album) }.sortedBy { it.album?.lowercase() }
                        else -> tracks.sortedBy { it.title.lowercase() }
                    }
                }
            }
        }
    }
    val entries = songs
    LazyColumn(Modifier.fillMaxSize()) {
        when (page) {
            MIXES -> {
                item { ClassicRow("Criar playlist", highlighted = true) { create = true } }
                items(shelf, key = { it.key }) { list ->
                    ClassicRow(list.mix.name, list.status, art = { PlaylistArt(list, it) }) { mix(list.key) }
                }
            }
            ARTISTS -> items(entries.orEmpty()) { song ->
                ClassicRow(song.artist, art = { Cover(song, it) }) { routes.detail(song.artistRoute()) }
            }
            ALBUMS -> {
                items(albums) { record ->
                    ClassicRow(record.title, "Offline · " + trackCount(record.tracks.size),
                        art = { size -> record.tracks.firstOrNull()?.let { Cover(it, size) } }) { album(record.id) }
                }
                items(entries.orEmpty()) { song ->
                    ClassicRow(song.album.orEmpty(), song.artist, art = { Cover(song, it) }) {
                        song.albumRoute(null)?.let(routes::detail)
                    }
                }
            }
            else -> {
                if (page == FILES && transfers.isNotEmpty()) {
                    item { ClassicLabel("Transferências") }
                    items(transfers.values.toList(), key = { it.track.id }) { TransferRow(model, it) }
                }
                if (!entries.isNullOrEmpty()) {
                    item { ClassicLabel(if (page == OFFLINE) entries.first().album ?: trackCount(entries.size) else trackCount(entries.size)) }
                    itemsIndexed(entries) { index, song ->
                        ClassicSong(model, song) { model.playback.playAll(entries, index) }
                    }
                }
            }
        }
        if (entries != null && entries.isEmpty() && page != MIXES && (page != ALBUMS || albums.isEmpty()) &&
            (page != FILES || transfers.isEmpty())) item { ClassicLabel("Nenhum item salvo nesta seção") }
        if (page == ARTISTS || page == ALBUMS || page == SONGS || entries?.isEmpty() == true && page != MIXES)
            item { ClassicRow("Buscar no catálogo") {
                model.submit("", when (page) { ARTISTS -> Category.ARTISTS; ALBUMS -> Category.ALBUMS; else -> Category.SONGS })
                routes.go(FIND)
            } }
    }
}

@Composable
internal fun ClassicDirectory(routes: ClassicNavigation) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(listOf(SONGS, ARTISTS, ALBUMS, MIXES, LIKES, FILES)) { page ->
            ClassicRow(page.title) { routes.go(page) }
        }
        item { ClassicRow("Acervo e histórico", "Filtros, ordenação e gerenciamento") { routes.go(ARCHIVE) } }
    }
}

@Composable
internal fun ClassicMix(model: MusicViewModel, routes: ClassicNavigation, row: ShelfItem?, external: Boolean) {
    if (row == null) {
        ClassicRow("Voltar às playlists", action = routes::back)
        return
    }
    val tracks = row.mix.tracks
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            ClassicRow(row.mix.name, row.status, art = { PlaylistArt(row, it) }, enabled = false) {}
            if (row.mix.description.isNotBlank()) ClassicLabel(row.mix.description)
            ClassicRow("Organizar playlist") { routes.go(EDIT) }
            if (tracks.isNotEmpty()) ClassicRow(if (external) "Ouvir primeira faixa" else "Tocar playlist",
                highlighted = true) { model.playback.playAll(tracks) }
        }
        itemsIndexed(tracks) { i, song -> ClassicSong(model, song) { model.playback.playAll(tracks, i) } }
    }
}

@Composable
internal fun ClassicQueue(model: MusicViewModel, routes: ClassicNavigation, state: PlaybackState) {
    val remote = state.remote
    val queue = remote?.queue.orEmpty()
    val ids = remember(queue) { queue.groupingBy { it.id }.eachCount() }
    LazyColumn(Modifier.fillMaxSize()) {
        state.current?.let { song ->
            item { ClassicRow(song.title, song.artist, highlighted = true, art = { Cover(song, it) }) { routes.go(NOW) } }
        }
        if (remote != null) {
            item { ClassicLabel(if (queue.isEmpty()) "Fila não disponibilizada por ${remote.label}" else remote.via) }
            items(queue) { entry ->
                val active = entry.id == remote.activeItem
                val canSelect = remote.actions.queue && entry.id != android.media.session.MediaSession.QueueItem.UNKNOWN_ID.toLong() &&
                    ids[entry.id] == 1 && !active
                ClassicRow(entry.title ?: "—", entry.artist, highlighted = active, enabled = canSelect) {
                    model.playback.select(entry, remote)
                }
            }
        } else {
            if (state.current != null) item { ClassicRow("Organizar fila") { routes.go(MANAGE) } }
            if (state.upcoming.isEmpty()) item { ClassicLabel("Nenhuma faixa a seguir") }
            items(state.upcoming, key = { it.index }) { entry ->
                ClassicSong(model, entry.track) {
                    if (model.playback.state.value.upcoming.any { it == entry }) model.playback.playIndex(entry.index)
                }
            }
        }
    }
}

@Composable
internal fun ClassicRecord(route: CatalogRoute, page: CatalogDetail?, tracks: List<Track>) {
    val open = LocalCatalog.current
    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Cover(page?.cover ?: route.cover, Modifier.size(80.dp), shape = RoundedCornerShape(8.dp))
        Column(Modifier.weight(1f)) {
            Text(page?.name ?: route.name, lineHeight = 21.sp, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            val subtitle = listOfNotNull(page?.year, page?.expectedTracks?.let(::trackCount)).joinToString(" · ")
            if (subtitle.isNotEmpty()) Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (route.album) {
        val credits = page?.artists.orEmpty()
        credits.forEach { artist -> ClassicRow(artist.name) { open(CatalogRoute(artist.id, artist.name)) } }
        if (credits.isEmpty()) tracks.firstOrNull()?.let { song -> ClassicRow(song.artist) { open(song.artistRoute()) } }
    }
}
