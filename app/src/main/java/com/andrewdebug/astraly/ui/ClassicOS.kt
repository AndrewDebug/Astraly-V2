package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import androidx.navigation.toRoute
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.ui.ClassicPage.*

internal enum class ClassicPage(val title: String) {
    HOME("Astraly OS"), NOW("Tocando agora"), FIND("Buscar"), SONGS("Músicas"), ALBUMS("Álbuns"),
    ARTISTS("Artistas"), MIXES("Playlists"), LIKES("Favoritos"), FILES("Downloads"), VERSES("Letras"),
    SETTINGS("Configurações"), UPCOMING("Fila"), MIX("Playlist"), OFFLINE("Álbum"),
    LIBRARY("Biblioteca"), PREFERENCES("Ajustes"), GALLERY("Interfaces"),
    LOOK("Aparência"), STATS("Estatísticas"), ABOUT("Sobre"), LAB("Audio Lab"), MANAGE("Organizar fila"), EDIT("Organizar playlist"), ARCHIVE("Acervo")
}

internal class ClassicNavigation(val controller: NavHostController, val clearFocus: () -> Unit) {
    fun go(page: ClassicPage) {
        if (!controller.readyForInput()) return
        clearFocus()
        if (page == HOME) controller.popBackStack(HOME.name, false)
        else controller.navigate(page.name) { launchSingleTop = true }
    }
    fun back() {
        if (!controller.readyForInput()) return
        clearFocus()
        if (controller.previousBackStackEntry != null) controller.popBackStack()
    }
    fun detail(route: CatalogRoute) {
        if (!controller.readyForInput()) return
        clearFocus()
        val current = controller.currentBackStackEntry ?: return
        if (!current.destination.hasRoute<CatalogRoute>() || current.toRoute<CatalogRoute>().id != route.id)
            controller.navigate(route)
    }
    val favorites: () -> Unit = { go(LIKES) }
}

private enum class ClassicPanel { STUDIO, CONNECT, TRACK, AUDIO, RADIO }

// Independent root with one navigation stack. The same ViewModel and PlaybackRouter
// outlive both this composition and any switch to another Eclipse interface.
@Composable
internal fun ClassicOS(model: MusicViewModel) {
    val style = LocalShelves.current[CLASSIC_ID]?.classic ?: classicDefault
    val f = remember(style) { Finish(style) }
    val nav = rememberNavController()
    val focus = LocalFocusManager.current
    val routes = remember(nav, focus) { ClassicNavigation(nav) { focus.clearFocus() } }
    val desk = remember(model) { DiscDesk(model) }
    val state by model.playback.state.collectAsStateWithLifecycle()
    val track = state.current
    if (state.external) SessionAlbumArt(desk, state)
    val messages = remember { SnackbarHostState() }
    LaunchedEffect(model) { model.messages.collect { messages.showSnackbar(it) } }
    var panel by rememberSaveable { mutableStateOf<ClassicPanel?>(null) }
    val close = { panel = null }
    val studio = { panel = ClassicPanel.STUDIO }
    val connect = { panel = ClassicPanel.CONNECT }
    val artwork = remember(state.remote?.packageName) { PlayerArtworkState() }
    val base = LocalFoundation.current
    val look = remember(base, f) {
        base.copy(theme = ThemeMode.DARK, palette = Palette.CUSTOM, custom = f.signal.toArgb() and 0xffffff,
            glass = Glass(GlassMode.OFF), backdrop = PlayerBackdrop.BLACK)
    }
    val colors = remember(f) {
        tonalScheme(f.signal, light = false, black = false).copy(
            background = f.display, surface = f.display, onBackground = f.text, onSurface = f.text,
            primary = f.signal, onPrimary = f.display, primaryContainer = f.selection, onPrimaryContainer = f.selectionInk,
            surfaceContainer = lerp(f.display, f.text, .06f), surfaceContainerHigh = lerp(f.display, f.text, .1f),
            onSurfaceVariant = lerp(f.display, f.text, .78f), outlineVariant = lerp(f.display, f.text, .17f)
        )
    }
    val family = if (f.monoType) FontFamily.Monospace else FontFamily.SansSerif
    val type = MaterialTheme.typography
    val typography = remember(type, family) {
        type.copy(headlineMedium = type.titleLarge.copy(fontFamily = family, fontWeight = FontWeight.Bold),
            headlineSmall = type.titleMedium.copy(fontFamily = family, fontWeight = FontWeight.Bold),
            titleLarge = type.titleMedium.copy(fontFamily = family, fontWeight = FontWeight.Bold),
            titleMedium = type.titleMedium.copy(fontFamily = family, fontSize = 15.sp),
            bodyLarge = type.bodyMedium.copy(fontFamily = family), bodyMedium = type.bodyMedium.copy(fontFamily = family),
            labelLarge = type.labelLarge.copy(fontFamily = family))
    }
    ImmersiveSystemBars(false, false)
    CompositionLocalProvider(
        LocalClassicOS provides routes, LocalDiscDesk provides desk, LocalCatalog provides routes::detail,
        LocalVersions provides { query -> model.submit(query, Category.ALL); routes.go(FIND) },
        LocalPlayingTrack provides track?.id?.takeIf { state.advancing },
        LocalAppearance provides look, LocalGlass provides look.glass,
        LocalGlassPreview provides remember { mutableStateOf<Glass?>(null) },
        LocalSpacing provides Spacing(12.dp, medium = 8.dp, large = 12.dp, section = 14.dp),
        LocalContentColor provides f.text
    ) {
        MaterialTheme(colorScheme = colors, typography = typography) {
            BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF09090C))
                .windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.mandatorySystemGestures))) {
                val room = if (track == null) null else ListeningRoom(
                    model, state, track, { Cover(track, it) }, playerMotionEnabled(), maxHeight, maxWidth,
                    playerTick(), { routes.go(HOME) }, { routes.go(UPCOMING) }, { routes.go(VERSES) },
                    { panel = ClassicPanel.RADIO }, { panel = ClassicPanel.AUDIO }, { routes.go(LAB) }
                )
                ClassicFace(style, track, room, snapshot = state, home = { routes.go(HOME) }, studio = studio) {
                    ClassicDisplay(model, routes, state, room, f, style, artwork, studio, connect,
                        menu = { panel = ClassicPanel.TRACK }, audio = { panel = ClassicPanel.AUDIO })
                }
                Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (state.external) ConnectNotice(model.playback)
                    SnackbarHost(messages) { data ->
                        Text(data.visuals.message, Modifier.padding(12.dp)
                            .background(colors.surfaceContainerHigh, RoundedCornerShape(9.dp)).padding(12.dp),
                            color = f.text, style = typography.labelLarge)
                    }
                }
                when (panel) {
                    ClassicPanel.STUDIO -> ClassicStudio(model, track, close)
                    ClassicPanel.CONNECT -> ConnectSheet(model.playback, close)
                    ClassicPanel.TRACK -> if (room != null) room.ClassicMenu(close, studio) else LaunchedEffect(Unit) { close() }
                    ClassicPanel.AUDIO -> if (!state.external) AudioCenter(model, close) else LaunchedEffect(Unit) { close() }
                    ClassicPanel.RADIO -> if (track != null && !state.external) RadioDialog(model, RadioSeed(track), close)
                        else LaunchedEffect(Unit) { close() }
                    null -> Unit
                }
            }
        }
        // A physical object is mounted only for an explicit visit. Its original
        // theme and renderer stay isolated from the two-dimensional screen.
        if (desk.current != null) InterfaceTheme(Identity.DISC) { DiscHost(desk) }
    }
}

@Composable
private fun ClassicDisplay(model: MusicViewModel, routes: ClassicNavigation, state: PlaybackState, room: ListeningRoom?,
                           f: Finish, style: ClassicStyle, artwork: PlayerArtworkState, studio: () -> Unit,
                           connect: () -> Unit, menu: () -> Unit, audio: () -> Unit) {
    val nav = routes.controller
    val entry by nav.currentBackStackEntryAsState()
    val page = ClassicPage.entries.find { it.name == entry?.destination?.route }
    val track = state.current
    var playlist by rememberSaveable { mutableStateOf("") }
    var album by rememberSaveable { mutableStateOf("") }
    val motion = playerMotionEnabled() && LocalMotion.current == Motion.NORMAL
    val shelf = if (page == MIXES || page == MIX || page == EDIT) {
        val library by model.library.collectAsStateWithLifecycle()
        rememberShelf(library)
    } else emptyList()
    Column(Modifier.fillMaxSize()) {
        ClassicBar(f, page?.title ?: "Catálogo", state, if (page == HOME) null else routes::back,
            connect, if (track != null) menu else studio)
        NavHost(nav, startDestination = HOME.name, modifier = Modifier.weight(1f).fillMaxWidth(),
            enterTransition = { if (motion) fadeIn(tween(150)) + slideInHorizontally(tween(165)) { it / 8 } else EnterTransition.None },
            exitTransition = { if (motion) fadeOut(tween(100)) else ExitTransition.None },
            popEnterTransition = { if (motion) fadeIn(tween(135)) + slideInHorizontally(tween(145)) { -it / 8 } else EnterTransition.None }) {
            composable(HOME.name) { ClassicHome(routes, state) }
            composable(NOW.name) {
                if (track == null) ClassicEmpty(routes, "Nenhuma faixa em reprodução")
                else ClassicNow(f, style.display, track, room, state)
            }
            composable(FIND.name) { ClassicSearch(model, routes) }
            composable<CatalogRoute> { item -> CatalogScreen(model, item.toRoute<CatalogRoute>(), routes::back) }
            for (section in listOf(SONGS, ALBUMS, ARTISTS, MIXES, FILES, LIKES, OFFLINE)) {
                composable(section.name) {
                    ClassicLibrary(model, routes, section, shelf, album,
                        { album = it; routes.go(OFFLINE) }, { playlist = it; routes.go(MIX) })
                }
            }
            composable(MIX.name) { ClassicMix(model, routes, shelf.find { it.key == playlist }, state.external) }
            composable(EDIT.name) {
                val library by model.library.collectAsStateWithLifecycle()
                PlaylistPage(model, library, shelf.find { it.key == playlist }, { playlist = it }, routes::back)
            }
            composable(UPCOMING.name) { ClassicQueue(model, routes, state) }
            composable(MANAGE.name) { QueueScreen(model, state) }
            composable(VERSES.name) {
                if (track == null) ClassicEmpty(routes, "Escolha uma faixa para ver a letra")
                else LyricsScreen(model, state, track, artwork, routes::back)
            }
            composable(SETTINGS.name) { ClassicSettings(model, routes, state, studio, connect, audio) }
            composable(LIBRARY.name) { ClassicDirectory(routes) }
            composable(ARCHIVE.name) { LibraryScreen(model) }
            composable(PREFERENCES.name) {
                SettingsScreen(model, { routes.go(GALLERY) }, { routes.go(ABOUT) }, { routes.go(STATS) }, { routes.go(LOOK) })
            }
            composable(GALLERY.name) {
                CompositionLocalProvider(LocalClassicOS provides null) { InterfaceGallery(model, routes::back) }
            }
            composable(LOOK.name) { AppearanceScreen(model, routes::back) }
            composable(STATS.name) { StatisticsScreen(model, false, routes::back) }
            composable(ABOUT.name) { AboutScreen(routes::back) }
            composable(LAB.name) {
                if (track != null && !state.external) AudioLab(model, state, track, artwork, routes::back)
                else ClassicEmpty(routes, "Audio Lab requer reprodução nativa")
            }
        }
        if (track != null && page !in listOf(NOW, VERSES, LAB, UPCOMING, MANAGE) &&
            (page != FIND || WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) == 0))
            ClassicMini(model, track, state, f) { routes.go(NOW) }
    }
}

@Composable
internal fun ClassicBar(f: Finish, title: String, state: PlaybackState?, back: (() -> Unit)?,
                        connect: (() -> Unit)?, menu: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().background(lerp(f.display, f.text, .085f)).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (back != null) Box(Modifier.size(48.dp).clickable(role = Role.Button, onClick = back), Alignment.Center) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar", Modifier.size(20.dp), tint = f.text)
        } else Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(if (f.monoType) title.uppercase() else title, color = f.text, fontSize = 14.sp,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (title == NOW.title && state?.current != null) {
                val label = when {
                    state.failed -> "Falha ao tocar"
                    state.buffering -> "Carregando"
                    state.advancing -> "Reproduzindo"
                    else -> "Em pausa"
                }
                Text(label, color = f.signal, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.widthIn(max = 110.dp).heightIn(min = 48.dp).clickable(enabled = connect != null,
            role = Role.Button, onClickLabel = "Escolher fonte") { connect?.invoke() },
            verticalAlignment = Alignment.CenterVertically) {
            Text(state?.remote?.via ?: "Astraly", Modifier.weight(1f, fill = false), color = f.signal,
                fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(16.dp), tint = f.signal)
        }
        Box(Modifier.size(48.dp).clickable(enabled = menu != null, role = Role.Button) { menu?.invoke() }, Alignment.Center) {
            Icon(Icons.Rounded.MoreHoriz, if (state?.current != null) "Menu da faixa" else "Classic Studio", tint = f.text)
        }
    }
}

@Composable
private fun ClassicMini(model: MusicViewModel, track: Track, state: PlaybackState, f: Finish, open: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(lerp(f.display, f.text, .09f))) {
        val player = model.playback
        key(track.id, state.remote?.identity) {
            val position by player.position.collectAsStateWithLifecycle(player.positionMs)
            Canvas(Modifier.fillMaxWidth().height(2.dp)) {
                if (state.duration > 0 && state.remote?.positionKnown != false) {
                    val fraction = (position.toFloat() / state.duration).coerceIn(0f, 1f)
                    drawRect(f.signal, size = size.copy(width = size.width * fraction))
                }
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Tocando agora", onClick = open)
                .padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(track, Modifier.size(39.dp))
                Column(Modifier.padding(start = 10.dp)) {
                    Text(track.title, color = f.text, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, color = f.text.copy(.75f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Box(Modifier.size(48.dp).clickable(enabled = state.canToggle, role = Role.Button) {
                val live = player.state.value
                if (live.current?.id == track.id && live.remote?.identity == state.remote?.identity && live.canToggle)
                    player.toggle()
            }, Alignment.Center) {
                Icon(if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    if (state.playing) "Pausar" else "Reproduzir", tint = f.signal)
            }
        }
    }
}
