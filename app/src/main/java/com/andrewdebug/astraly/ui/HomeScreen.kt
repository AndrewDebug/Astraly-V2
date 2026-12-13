package com.andrewdebug.astraly.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.andrewdebug.astraly.data.HomeShelf
import com.andrewdebug.astraly.data.Track
import java.time.LocalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable

@Serializable
data class HomeCollection(val title: String, val url: String, val album: Boolean)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    model: MusicViewModel,
    search: () -> Unit,
    settings: () -> Unit,
    open: (HomeCollection) -> Unit,
) {
    val home = model.home
    var selected by remember { mutableStateOf<Track?>(null) }
    val play = model.playback::playNow
    val options: (Track) -> Unit = { selected = it }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        item("header") { HomeHeader(search, settings, home::refresh) }
        item("recent") {
            val tracks by home.recent.collectAsStateWithLifecycle()
            RecentGrid(tracks, play, options)
        }
        item("personal") {
            SongShelf("Feito para você", home.madeForYou, play, options)
        }
        item("brasil") {
            SongShelf("Em alta no Brasil", home.trending, play, options)
        }
        item("albums") {
            Shelf("Álbuns recomendados", home.albums, { it.url }) { album, width ->
                HomeCard(width, album.title, album.subtitle, album.cover,
                    onClick = { open(HomeCollection(album.title, album.url, true)) })
            }
        }
        item("artists") {
            Shelf("Artistas recomendados", home.artists, { it.url }, round = true) { artist, width ->
                HomeCard(width, artist.title, null, artist.cover,
                    onClick = { open(HomeCollection(artist.title, artist.url, false)) })
            }
        }
    }
    selected?.let { track ->
        ModalBottomSheet(onDismissRequest = { selected = null }) {
            TrackRow(model, track) { selected = null; play(track) }
        }
    }
}

@Composable
private fun HomeHeader(search: () -> Unit, settings: () -> Unit, refresh: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val hour by produceState(LocalTime.now().hour, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = LocalTime.now()
                value = now.hour
                delay((60 - now.second) * 1000L)
            }
        }
    }
    val greeting = when (hour) {
        in 5..11 -> "Bom dia"
        in 12..17 -> "Boa tarde"
        else -> "Boa noite"
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(greeting, Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold)
        IconButton(refresh) { Icon(Icons.Default.Refresh, "Atualizar início") }
        IconButton(search) { Icon(Icons.Default.Search, "Buscar") }
        IconButton(settings) { Icon(Icons.Default.Settings, "Ajustes") }
    }
}

@Composable
private fun SectionTitle(title: String, retry: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (retry != null) IconButton(retry) { Icon(Icons.Default.Refresh, "Atualizar $title") }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentGrid(tracks: List<Track>?, play: (Track) -> Unit, options: (Track) -> Unit) {
    SectionTitle("Tocados recentemente")
    if (tracks != null && tracks.isEmpty()) {
        Text(
            "As músicas que você ouvir aparecerão aqui.",
            Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
        )
        return
    }
    val count = tracks?.size ?: 6
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).pulseWhile(tracks == null),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        repeat((count + 1) / 2) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(2) { column ->
                    val index = row * 2 + column
                    val track = tracks?.getOrNull(index)
                    val tile = Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(8.dp))
                    when {
                        index >= count -> Spacer(tile)
                        track == null -> Row(tile.background(MaterialTheme.colorScheme.surfaceContainer),
                            verticalAlignment = Alignment.CenterVertically) {
                            Skeleton(Modifier.size(60.dp))
                            Column(Modifier.weight(1f).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Skeleton(Modifier.fillMaxWidth().height(12.dp))
                                Skeleton(Modifier.fillMaxWidth(.6f).height(12.dp))
                            }
                        }
                        else -> Row(
                            tile.background(MaterialTheme.colorScheme.surfaceContainerHigh).combinedClickable(
                                onClick = { play(track) }, onLongClick = { options(track) }, onLongClickLabel = "Mais ações"
                            ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Cover(track, Modifier.size(60.dp))
                            Text(track.title, Modifier.padding(horizontal = 8.dp), maxLines = 2,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SongShelf(title: String, shelf: HomeShelf<Track>, play: (Track) -> Unit, options: (Track) -> Unit) {
    Shelf(title, shelf, { it.id }) { track, width ->
        HomeCard(width, track.title, track.artist, track.cover, track.id,
            onClick = { play(track) }, onLongClick = { options(track) })
    }
}

@Composable
private fun <T> Shelf(
    title: String,
    shelf: HomeShelf<T>,
    key: (T) -> String,
    round: Boolean = false,
    content: @Composable (T, Dp) -> Unit,
) {
    val state by shelf.state.collectAsStateWithLifecycle()
    val empty = state.items.isEmpty()
    SectionTitle(title, if (state.failed && !empty) shelf::refresh else null)
    if (empty && !state.loading) {
        Empty("Não foi possível carregar esta seção.", shelf::refresh)
        return
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        val width = if (round) (maxWidth * .32f).coerceIn(108.dp, 144.dp)
            else (maxWidth * .39f).coerceIn(128.dp, 176.dp)
        LazyRow(
            Modifier.fillMaxWidth().pulseWhile(empty),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            userScrollEnabled = !empty
        ) {
            if (empty) {
                items(8) { HomeCard(width, null, if (round) null else "", null) }
            } else {
                items(state.items, key = key) { content(it, width) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeCard(
    width: Dp, title: String?, subtitle: String?, cover: String?, trackId: String? = null,
    onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null,
) {
    val round = subtitle == null
    val shape = if (round) CircleShape else RoundedCornerShape(10.dp)
    val action = if (onClick == null) Modifier else Modifier.combinedClickable(
        onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Mais ações"
    )
    Column(Modifier.width(width).then(action),
        horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start) {
        val image = Modifier.size(width).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        if (title == null) Skeleton(image) else Cover(cover, image, trackId)
        Spacer(Modifier.height(8.dp))
        if (title == null) {
            Skeleton(Modifier.fillMaxWidth(.8f).height(14.dp))
            Spacer(Modifier.height(6.dp))
            if (!round) Skeleton(Modifier.fillMaxWidth(.6f).height(16.dp))
        } else {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
                textAlign = if (round) TextAlign.Center else TextAlign.Start)
            if (subtitle != null) {
                Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Skeleton(modifier: Modifier) {
    Spacer(modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp)))
}

@Composable
private fun Modifier.pulseWhile(loading: Boolean): Modifier {
    if (!loading) return this
    val transition = rememberInfiniteTransition(label = "Carregamento")
    val opacity by transition.animateFloat(
        initialValue = .45f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "Opacidade"
    )
    return graphicsLayer { alpha = opacity }
}

@Composable
fun HomeCollectionScreen(model: MusicViewModel, collection: HomeCollection, back: () -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    val tracks by produceState<List<Track>?>(null, collection, attempt) {
        value = null
        value = try {
            model.collectionTracks(collection.title, collection.url, collection.album)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
    val songs = tracks.orEmpty()
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                Heading(collection.title)
            }
        }
        when {
            tracks == null -> items(6) {
                Skeleton(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).height(56.dp).pulseWhile(true))
            }
            songs.isEmpty() -> item { Empty("Não foi possível carregar as músicas.") { attempt++ } }
            else -> {
                item {
                    TextButton({ model.playback.playAll(songs) }, Modifier.padding(start = 12.dp)) {
                        Text("Tocar tudo")
                    }
                }
                itemsIndexed(songs, key = { _, track -> track.id }) { index, track ->
                    TrackRow(model, track) { model.playback.playAll(songs, index) }
                }
            }
        }
    }
}
