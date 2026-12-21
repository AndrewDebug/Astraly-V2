package com.andrewdebug.astraly.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import com.andrewdebug.astraly.ui.Identity.*
import kotlinx.coroutines.delay

import com.andrewdebug.astraly.data.Motion

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    model: MusicViewModel,
    search: () -> Unit,
    settings: () -> Unit,
    statistics: (Boolean) -> Unit,
) {
    val ui = LocalIdentity.current
    val open = LocalCatalog.current
    val priority = LocalDesign.current.chapters
    val sequence = remember(ui, priority) {
        val sections = ui.homeOrder
        priority.filter { it in sections } + sections.filterNot { it in priority }
    }
    val home = model.home
    var selected by remember { mutableStateOf<Track?>(null) }
    var selectedArtist by remember { mutableStateOf<CatalogRoute?>(null) }
    val personalized by home.hasTaste.collectAsStateWithLifecycle()
    val becauseOf by home.becauseOf.collectAsStateWithLifecycle()
    val mixes by home.mixes.collectAsStateWithLifecycle()
    val weekly by home.weekly.state.collectAsStateWithLifecycle()
    val because by home.because.state.collectAsStateWithLifecycle()
    val play = model.playback::playNow
    val options: (Track) -> Unit = { selected = it }
    val spacing = LocalSpacing.current
    val personal by home.madeForYou.state.collectAsStateWithLifecycle()
    val charts by home.trending.state.collectAsStateWithLifecycle()
    val albums by home.albums.state.collectAsStateWithLifecycle()
    val artists by home.artists.state.collectAsStateWithLifecycle()
    var pulled by remember { mutableStateOf(false) }
    val refreshing = personal.loading || charts.loading || albums.loading || artists.loading || weekly.loading || because.loading
    LaunchedEffect(pulled, refreshing) {
        if (pulled && !refreshing) {
            delay(350)
            pulled = false
        }
    }
    val greeting = dayGreeting()
    var mix by remember { mutableStateOf<com.andrewdebug.astraly.data.Mix?>(null) }
    mix?.let { MixActions(model, it) { mix = null } }
    PullToRefreshBox(isRefreshing = pulled, onRefresh = { pulled = true; home.refresh() }) {
        if (ui != NEBULA) {
            val recent by home.recent.collectAsStateWithLifecycle()
            val edition = remember(personal, weekly, recent, because, charts, albums, artists, mixes, personalized,
                becauseOf, open, ui, sequence) {
                val chapters = mutableListOf<Chapter>()
                fun songs(id: String, name: String, tracks: List<Track>, loading: Boolean, refresh: (() -> Unit)?) {
                    chapters += Chapter(id, name, tracks.map { song ->
                        Selection(song.id, song.title, song.artist, song.cover, song.id, song.durationMs,
                            open = { play(song) }, more = { options(song) }, byline = { open(song.artistRoute()) })
                    }, loading, refresh)
                }
                songs("recent", "Tocadas recentemente", recent.orEmpty(), recent == null, null)
                songs("personal", "Feito para você", personal.items, personal.loading, home.madeForYou::refresh)
                if (personalized) songs("weekly", "Descobertas da semana", weekly.items, weekly.loading, home.weekly::refresh)
                becauseOf?.let { songs("because", "Porque você ouviu ${it.title}", because.items, because.loading, home.because::refresh) }
                songs("brasil", "Em alta no Brasil", charts.items, charts.loading, home.trending::refresh)
                chapters += Chapter("albums", "Álbuns recomendados", albums.items.map { item ->
                    val route = item.route(true)
                    Selection(item.url, item.title, item.subtitle, item.cover, open = { open(route) },
                        byline = item.artistId?.let { id -> { open(CatalogRoute(id, item.subtitle)) } })
                }, albums.loading, home.albums::refresh)
                chapters += Chapter("artists", if (personalized) "Seus artistas favoritos" else "Artistas recomendados",
                    artists.items.map { item ->
                        val route = item.route(false)
                        Selection(item.url, item.title, item.subtitle, item.cover,
                            open = { open(route) }, more = { selectedArtist = route })
                    }, artists.loading, home.artists::refresh)
                if (mixes.isNotEmpty()) chapters += Chapter("mixes", "Seus mixes", mixes.map { entry ->
                    Selection(entry.name, entry.name, entry.description, null, mix = entry, open = { mix = entry })
                })
                val order = sequence
                chapters.sortedBy { order.indexOf(it.id) }
            }
            val desk = DiscoveryDesk(greeting, edition, search, settings, home::refresh) { WeeklyPreview(model, statistics) }
            key(ui) {
                when (ui) {
                    AURORA -> AuroraEdition(desk)
                    MONOLITH -> MonolithIndex(desk)
                    MOSAIC -> MosaicWall(desk)
                    CASSETTE -> CassetteCase(desk)
                    PIXEL -> PixelDirectory(desk)
                    HIFI -> HiFiReceiver(desk)
                    VAPOR -> VaporAtrium(desk)
                    LUMEN -> ListeningGarden(desk)
                    DISC -> DiscShop(desk, model)
                    else -> Unit
                }
            }
        } else LazyColumn(
            Modifier.fillMaxSize(), state = rootListState(),
            contentPadding = PaddingValues(top = spacing.medium, bottom = spacing.section + LocalBottomSpace.current),
            verticalArrangement = Arrangement.spacedBy(spacing.section)
        ) {
            item("header") { HomeHeader(greeting, search, settings, home::refresh) }
            for (section in sequence) when (section) {
                "recent" -> item("recent") {
                    val tracks by home.recent.collectAsStateWithLifecycle()
                    RecentGrid(tracks, play, options)
                }
                "universe" -> item("universe") { WeeklyPreview(model, statistics) }
                "personal" -> item("personal") {
                    SongShelf("Feito para você", home.madeForYou, play, options)
                }
                "mixes" -> if (mixes.isNotEmpty()) item("mixes") { MixShelf(model, mixes) }
                "because" -> becauseOf?.let { seed ->
                    item("because") { SongShelf("Porque você ouviu ${seed.title}", home.because, play, options) }
                }
                "weekly" -> if (personalized) item("weekly") {
                    SongShelf("Descobertas da semana", home.weekly, play, options)
                }
                "albums" -> item("albums") {
                    Shelf("Álbuns recomendados", home.albums, { it.url }) { album, width ->
                        HomeCard(width, album.title, album.subtitle, album.cover,
                            sharedId = album.route(true).id, onClick = { open(album.route(true)) },
                            subtitleClick = album.artistId?.let { id -> { open(CatalogRoute(id, album.subtitle)) } })
                    }
                }
                "artists" -> item("artists") {
                    Shelf(if (personalized) "Seus artistas favoritos" else "Artistas recomendados", home.artists, { it.url }, round = true) { artist, width ->
                        HomeCard(width, artist.title, null, artist.cover,
                            sharedId = artist.route(false).id, onClick = { open(artist.route(false)) },
                            onLongClick = { selectedArtist = artist.route(false) })
                    }
                }
                "brasil" -> item("brasil") {
                    SongShelf("Em alta no Brasil", home.trending, play, options)
                }
            }
        }
    }
    selectedArtist?.let { ArtistActions(model, it) { selectedArtist = null } }
    selected?.let { track ->
        TrackActions(model, track, null, { selected = null }) { play(track) }
    }
}

@Composable
private fun dayGreeting(): String {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val visible = LocalTabVisible.current
    val hour by produceState(LocalTime.now().hour, lifecycle, visible) {
        if (visible) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = LocalTime.now()
                value = now.hour
                delay((3600 - now.minute * 60 - now.second) * 1000L)
            }
        }
    }
    return when (hour) {
        in 5..11 -> "Bom dia"
        in 12..17 -> "Boa tarde"
        else -> "Boa noite"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeHeader(greeting: String, search: () -> Unit, settings: () -> Unit, refresh: () -> Unit) {
    val spacing = LocalSpacing.current
    FlowRow(
        Modifier.fillMaxWidth().padding(start = spacing.gutter, end = spacing.small),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            AstralyStar()
            Text(
                greeting, Modifier.padding(start = spacing.small).semantics { heading() },
                style = MaterialTheme.typography.headlineMedium
            )
        }
        Row {
            IconButton(refresh) { IdentityIcon(Icons.Default.Refresh, "Atualizar início") }
            IconButton(search) { IdentityIcon(Icons.Default.Search, "Buscar") }
            IconButton(settings) { IdentityIcon(Icons.Default.Settings, "Ajustes") }
        }
    }
}

@Composable
private fun SectionTitle(title: String, retry: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f).semantics { heading() }, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
        if (retry != null) IconButton(retry) { IdentityIcon(Icons.Default.Refresh, "Atualizar $title") }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentGrid(tracks: List<Track>?, play: (Track) -> Unit, options: (Track) -> Unit) {
    val spacing = LocalSpacing.current
    SectionTitle("Tocadas recentemente")
    if (tracks != null && tracks.isEmpty()) {
        Text(
            "As músicas que você ouvir aparecerão aqui.",
            Modifier.padding(start = spacing.gutter, top = spacing.small, end = spacing.gutter),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
        )
        return
    }
    val count = tracks?.size ?: 6
    BoxWithConstraints(Modifier.padding(start = spacing.gutter, end = spacing.gutter, top = spacing.medium)) {
        val scale = LocalDensity.current.fontScale
        val columns = when {
            LocalDesign.current.arrangement == 1 -> 1
            LocalDesign.current.arrangement == 2 && maxWidth >= 420.dp * scale -> 3
            maxWidth >= 540.dp * scale -> 3
            maxWidth >= 280.dp * scale -> 2
            else -> 1
        }
        val size = if (maxWidth < 320.dp) 52.dp else 60.dp
        Column(Modifier.pulseWhile(tracks == null), verticalArrangement = Arrangement.spacedBy(spacing.small)) {
            repeat((count + columns - 1) / columns) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                    repeat(columns) { column ->
                        val index = row * columns + column
                        val track = tracks?.getOrNull(index)
                        val tile = Modifier.weight(1f).heightIn(min = size).clip(MaterialTheme.shapes.small)
                        when {
                            index >= count -> Spacer(tile)
                            track == null -> Row(
                                tile.background(MaterialTheme.colorScheme.surfaceContainerLow),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Skeleton(Modifier.size(size))
                                Column(Modifier.weight(1f).padding(spacing.small),
                                    verticalArrangement = Arrangement.spacedBy(spacing.small)) {
                                    Skeleton(Modifier.fillMaxWidth().height(12.dp))
                                    Skeleton(Modifier.fillMaxWidth(.6f).height(10.dp))
                                }
                            }
                            else -> Row(
                                tile.background(MaterialTheme.colorScheme.surfaceContainer).combinedClickable(
                                    onClick = { play(track) }, onLongClick = { options(track) },
                                    onLongClickLabel = "Mais ações"
                                ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Cover(track, Modifier.size(size).artistLink(track))
                                Text(track.title, Modifier.padding(horizontal = spacing.small), maxLines = 2,
                                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SongShelf(title: String, shelf: HomeShelf<Track>, play: (Track) -> Unit, options: (Track) -> Unit) {
    val open = LocalCatalog.current
    Shelf(title, shelf, { it.id }) { track, width ->
        HomeCard(width, track.title, track.artist, track.cover, track.id,
            onClick = { play(track) }, onLongClick = { options(track) },
            subtitleClick = { open(track.artistRoute()) })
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
    SectionTitle(title, if (!state.loading && !empty) shelf::refresh else null)
    if (empty && !state.loading) {
        Empty("Não foi possível carregar esta seção.", shelf::refresh)
        return
    }
    val spacing = LocalSpacing.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = spacing.medium)) {
        val width = if (round) (maxWidth * .32f).coerceIn(108.dp, 156.dp)
            else (maxWidth * listOf(.405f, .61f, .315f)[LocalDesign.current.arrangement]).coerceIn(98.dp, 264.dp)
        LazyRow(
            Modifier.fillMaxWidth().pulseWhile(empty),
            contentPadding = PaddingValues(horizontal = spacing.gutter),
            horizontalArrangement = Arrangement.spacedBy(spacing.medium),
            userScrollEnabled = !empty
        ) {
            if (empty) items(5) { HomeCard(width, null, if (round) null else "", null) }
            else items(state.items, key = key) { content(it, width) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeCard(
    width: Dp, title: String?, subtitle: String?, cover: String?, trackId: String? = null,
    onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null,
    sharedId: String? = null, subtitleClick: (() -> Unit)? = null,
) {
    val round = subtitle == null
    val shape = if (round) CircleShape else MaterialTheme.shapes.medium
    val action = if (onClick == null) Modifier else Modifier.combinedClickable(
        onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Mais ações"
    )
    Column(Modifier.width(width).then(action),
        horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start) {
        val image = Modifier.size(width)
        if (title == null) Skeleton(image.clip(shape)) else Cover(cover, image.sharedCover(sharedId), trackId, shape)
        Spacer(Modifier.height(LocalSpacing.current.small))
        if (title == null) {
            Skeleton(Modifier.fillMaxWidth(.8f).height(14.dp))
            Spacer(Modifier.height(6.dp))
            if (!round) Skeleton(Modifier.fillMaxWidth(.6f).height(16.dp))
        } else {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
                textAlign = if (round) TextAlign.Center else TextAlign.Start)
            if (subtitle != null) {
                Text(subtitle, if (subtitleClick == null) Modifier else Modifier.combinedClickable(onClick = subtitleClick, onLongClick = onLongClick), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun TrackSkeleton() {
    val spacing = LocalSpacing.current
    if (LocalIdentity.current != NEBULA) {
        EditionSkeleton(Modifier.fillMaxWidth().padding(horizontal = spacing.gutter, vertical = 4.dp).pulseWhile(true))
        return
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = spacing.gutter).height(68.dp).pulseWhile(true),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.medium)
    ) {
        Skeleton(Modifier.size(48.dp).clip(MaterialTheme.shapes.small))
        Column(verticalArrangement = Arrangement.spacedBy(spacing.small)) {
            Skeleton(Modifier.fillMaxWidth(.65f).height(14.dp))
            Skeleton(Modifier.fillMaxWidth(.4f).height(12.dp))
        }
    }
}

@Composable
private fun Skeleton(modifier: Modifier) {
    Spacer(modifier.background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.extraSmall))
}

@Composable
private fun Modifier.pulseWhile(loading: Boolean): Modifier {
    if (!loading || !playerMotionEnabled()) return this
    val transition = rememberInfiniteTransition(label = "Carregamento")
    val opacity by transition.animateFloat(
        initialValue = .4f, targetValue = .84f,
        animationSpec = infiniteRepeatable(tween(950), RepeatMode.Reverse), label = "Opacidade"
    )
    return graphicsLayer { alpha = opacity }
}
