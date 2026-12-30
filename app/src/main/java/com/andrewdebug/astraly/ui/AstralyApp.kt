package com.andrewdebug.astraly.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.andrewdebug.astraly.data.Glass
import com.andrewdebug.astraly.data.Welcome
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.data.PlayerBackdrop
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

internal enum class Page(val label: String, val icon: ImageVector) {
    HOME("Início", Icons.Rounded.Home),
    SEARCH("Busca", Icons.Rounded.Search),
    LIBRARY("Biblioteca", Icons.Rounded.LibraryMusic),
    QUEUE("Fila", Icons.AutoMirrored.Rounded.QueueMusic),
    SETTINGS("Ajustes", Icons.Rounded.Settings),
}

internal val LocalCovers = compositionLocalOf<Map<String, String>> { emptyMap() }

private inline fun Motion.enter(normal: () -> EnterTransition) = when (this) {
    Motion.OFF -> EnterTransition.None
    Motion.REDUCED -> fadeIn(tween(110))
    Motion.NORMAL -> normal()
}

private inline fun Motion.exit(normal: () -> ExitTransition) = when (this) {
    Motion.OFF -> ExitTransition.None
    Motion.REDUCED -> fadeOut(tween(110))
    Motion.NORMAL -> normal()
}

internal val LocalReselect = compositionLocalOf<MutableSharedFlow<Unit>?> { null }
internal val LocalVersions = compositionLocalOf<(String) -> Unit> { error("Missing search") }
internal val LocalTabVisible = compositionLocalOf { true }
internal val LocalTouchExploration = compositionLocalOf { false }

@Composable
private fun touchExploration(): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    val service = remember(context) {
        context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
    }
    var active by remember(service) { mutableStateOf(service?.isTouchExplorationEnabled == true) }
    DisposableEffect(service) {
        val listener = android.view.accessibility.AccessibilityManager.TouchExplorationStateChangeListener { active = it }
        service?.addTouchExplorationStateChangeListener(listener)
        onDispose { service?.removeTouchExplorationStateChangeListener(listener) }
    }
    return active
}

@Composable
internal fun OnReselect(action: suspend () -> Unit) {
    val events = LocalReselect.current
    val latest by rememberUpdatedState(action)
    LaunchedEffect(events) { events?.collect { latest() } }
}

@Composable
internal fun rootListState(onTop: () -> Unit = {}): LazyListState {
    val list = rememberLazyListState()
    RegisterStudioScroll(list)
    OnReselect { onTop(); list.scrollToItem(0) }
    return list
}

// Consume only residual horizontal scroll from nested carousels, including at their ends.
private object CarouselBoundary : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
        Offset(available.x, 0f)
    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = Velocity(available.x, 0f)
}

internal fun NavHostController.readyForInput(): Boolean =
    currentBackStackEntry?.lifecycle?.currentState?.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) == true

private fun NavHostController.openDetail(target: CatalogRoute) {
    if (!readyForInput()) return
    val current = currentBackStackEntry ?: return
    if (!current.destination.hasRoute<CatalogRoute>() || current.toRoute<CatalogRoute>().id != target.id)
        navigate(target)
}

@Composable
fun AstralyApp(model: MusicViewModel) {
    val covers by model.covers.collectAsStateWithLifecycle()
    val shelves by model.studio.collectAsStateWithLifecycle()
    val appearance by model.appearance.collectAsStateWithLifecycle()
    NebulaTheme(appearance) {
        val rootPreview = remember { mutableStateOf<Glass?>(null) }
        CompositionLocalProvider(LocalTouchExploration provides touchExploration(), LocalGlassPreview provides rootPreview, LocalPowerSaving provides rememberPowerSaving(), LocalCovers provides covers, LocalShelves provides shelves.orEmpty(), LocalFoundation provides appearance) {
            Box(Modifier.fillMaxSize()) {
                var downloads by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                val welcome = model.welcome
                if (welcome == null) {
                    Surface(Modifier.fillMaxSize()) { Box(contentAlignment = Alignment.Center) { AstralyStar() } }
                } else {
                    if (welcome != Welcome.NEW) {
                        val selected = model.interfaceId
                        val identity = Identity.from(selected)
                        val retro = RetroKind.entries.find { it.id == selected }
                        val wheel = WheelKind.entries.find { it.id == selected }
                        if (selected.startsWith("pack:")) key(selected) { ImportedInterface(model,selected) }
                        else if (retro != null) key(retro) { RetroExperience(model,retro) }
                        else if (wheel != null) key(wheel) { WheelExperience(model, wheel) }
                        else if (selected == CLASSIC_ID) ClassicOS(model)
                        else InterfaceTheme(identity) { IdentityReveal(identity) { key(selected) { AppNavigation(model) } } }
                        LaunchedEffect(selected) {
                            if (selected.startsWith("pack:")) return@LaunchedEffect
                            if (retro == null && wheel == null && identity.id != selected && selected != CLASSIC_ID) model.selectInterface(Identity.NEBULA.id)
                            else if (retro != null || wheel != null || selected == CLASSIC_ID || identity != Identity.NEBULA) {
                                repeat(2) { withFrameNanos { } }
                                model.save { confirmInterface(selected) }
                            }
                        }
                    }
                    if (welcome != Welcome.DONE || model.reviewingWelcome) {
                        StarlightTour(model, update = welcome == Welcome.UPDATE) { downloads = true }
                    } else if (downloads) {
                        FirstDownloads(model) { downloads = false }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun AppNavigation(model: MusicViewModel) {
    val identity = LocalIdentity.current
    val pager = rememberPagerState { Page.entries.size }
    val controllers = Page.entries.map { key(it) { rememberNavController() } }
    val reselections = remember { Page.entries.map { MutableSharedFlow<Unit>(extraBufferCapacity = 1) } }
    val active = Page.entries[pager.currentPage]
    val nav = controllers[active.ordinal]
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val motion = if (LocalPowerSaving.current) Motion.OFF else LocalMotion.current
    val full = motion == Motion.NORMAL
    val blackPlayer = route == "player" && LocalAppearance.current.backdrop == PlayerBackdrop.BLACK
    val lightBars = !blackPlayer && MaterialTheme.colorScheme.background.luminance() > .5f
    val view = LocalView.current
    DisposableEffect(view, lightBars) {
        (view.context as? Activity)?.window?.let { window ->
            val bars = WindowCompat.getInsetsController(window, view)
            bars.isAppearanceLightStatusBars = lightBars
            bars.isAppearanceLightNavigationBars = lightBars
        }
        onDispose {}
    }
    val preview = remember { mutableStateOf<Glass?>(null) }
    val state by model.playback.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(model) { model.messages.collect { snackbar.showSnackbar(it) } }

    var navigation by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun navigate(page: Page, root: Boolean = false) {
        if (!nav.readyForInput()) return
        navigation?.cancel()
        focus.clearFocus()
        val same = active == page
        if (nav.currentDestination?.route == "player") nav.popBackStack()
        navigation = scope.launch {
            if (!same || pager.isScrollInProgress) {
                if (motion == Motion.OFF) pager.scrollToPage(page.ordinal)
                else pager.animateScrollToPage(page.ordinal, animationSpec = tween(if (full) 265 else 140))
            }
            if (same || root) {
                val target = controllers[page.ordinal]
                if (target.currentDestination?.route == page.name) reselections[page.ordinal].tryEmit(Unit)
                else if (target.currentDestination != null) target.popBackStack(page.name, false)
            }
        }
    }

    val window = LocalConfiguration.current
    val railLayout = LocalDesign.current.navigation == 0 && identity != Identity.NEBULA && (
        window.screenWidthDp >= 540 && window.screenHeightDp < 500 ||
        identity == Identity.MONOLITH && window.screenWidthDp >= 388)
    val rail = railLayout && route != "player"
    val topMenu = identity.menuAtTop(LocalDesign.current) && !rail && route != "player"
    val start = if (rail) identity.railWidth else 0.dp
    val source = if (route == "player" || identity != Identity.NEBULA) null else rememberGlassSource()
    val viewport = remember { GlassViewport() }
    val observer = if (source == null) Modifier else Modifier.nestedScroll(viewport)
        .onGloballyPositioned { viewport.topLeft = it.positionInRoot() }
    val safe = discInsets()
    val typing = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    val desk = remember(model) { DiscDesk(model) }
    val discs = desk.takeIf { identity == Identity.DISC }
    if (state.external) SessionAlbumArt(desk, state)
    CompositionLocalProvider(
        LocalDiscDesk provides discs,
        LocalGlassOrigin provides remember(viewport) { viewport::origin },
        LocalPlayingTrack provides state.current?.id?.takeIf { state.advancing },
        LocalGlassSource provides source, LocalCatalog provides { nav.openDetail(it) },
        LocalVersions provides { query ->
            model.submit(query, com.andrewdebug.astraly.data.Category.ALL)
            navigate(Page.SEARCH, root = true)
        },
        LocalGlassPreview provides preview
    ) {
        Scaffold(
            containerColor = if (blackPlayer) Color.Black else MaterialTheme.colorScheme.background,
            snackbarHost = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (state.external) ConnectNotice(model.playback)
                    SnackbarHost(snackbar) { data ->
                        if (identity == Identity.NEBULA) Snackbar(data)
                        else Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            .background(MaterialTheme.colorScheme.background, MaterialTheme.shapes.medium).housing().padding(12.dp)) {
                            Text(data.visuals.message, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            },
            topBar = {
                if (topMenu) {
                    Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing
                        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)), Alignment.Center) {
                        InterfaceMenu(active) { navigate(it) }
                    }
                }
            },
            bottomBar = {
                if (!typing) AnimatedVisibility(
                    visible = route != "player",
                    enter = motion.enter {
                        fadeIn(tween(150, delayMillis = 65)) + slideInVertically(tween(230)) { it / 3 }
                    },
                    exit = motion.exit { fadeOut(tween(100)) + slideOutVertically(tween(150)) { it / 4 } }
                ) {
                    Column(
                        Modifier.fillMaxWidth().windowInsetsPadding(
                            safe.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                        ).padding(start = start, bottom = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (state.current != null) {
                            MiniPlayer(model.playback, state) {
                                if (nav.currentDestination?.route != "player" && nav.readyForInput()) nav.navigate("player") { launchSingleTop = true }
                            }
                        } else if (state.external) {
                            val source by model.playback.connect.status.collectAsStateWithLifecycle()
                            ConnectButton(model.playback, "${source.label} · ${source.reason}")
                        }
                        if (!identity.menuAtTop(LocalDesign.current) && !railLayout) InterfaceMenu(active) { navigate(it) }
                    }
                }
            }
        ) { padding ->
            val top = if (topMenu) padding.calculateTopPadding() else 0.dp
            val pageModifier = Modifier.fillMaxSize()
                .padding(top = top, start = start)
                .consumeWindowInsets(PaddingValues(top = top))
                .windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
            val bottom = (if (typing) safe.asPaddingValues().calculateBottomPadding() else padding.calculateBottomPadding()) + 8.dp
            Box(Modifier.fillMaxSize().then(observer).glassSource(source, MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.TopCenter) {
                BackHandler(active != Page.HOME && route == active.name) { navigate(Page.HOME) }
                HorizontalPager(
                    state = pager, modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = route != "player", pageNestedScrollConnection = CarouselBoundary
                ) { index ->
                    val page = Page.entries[index]
                    val tabNav = controllers[index]
                    CompositionLocalProvider(
                        LocalTabVisible provides (page == active),
                        LocalCatalog provides { tabNav.openDetail(it) },
                        LocalReselect provides reselections[index]
                    ) {
                        SharedTransitionLayout(Modifier.widthIn(max = 960.dp).fillMaxSize()) {
                            CompositionLocalProvider(LocalSharedCovers provides (if (full) this else null), LocalBottomSpace provides bottom) {
                                NavHost(
                                    tabNav, startDestination = page.name, modifier = Modifier.fillMaxSize(),
                                    enterTransition = {
                                        motion.enter {
                                            when (identity) {
                                                Identity.NEBULA -> fadeIn(tween(210)) + slideInVertically(tween(245)) { it / 38 }
                                                Identity.AURORA -> fadeIn(tween(300)) + scaleIn(tween(380), initialScale = 1.045f)
                                                Identity.MONOLITH -> fadeIn(tween(110))
                                                Identity.MOSAIC -> fadeIn(tween(180)) + scaleIn(tween(245), initialScale = .93f)
                                                Identity.CASSETTE -> fadeIn(tween(155)) + slideInVertically(tween(220)) { -it / 9 }
                                                Identity.PIXEL -> EnterTransition.None
                                                Identity.HIFI -> fadeIn(tween(195))
                                                Identity.DISC -> fadeIn(tween(160)) + slideInHorizontally(tween(310)) { it / 3 }
                                                Identity.LUMEN -> fadeIn(tween(270)) + scaleIn(tween(330), initialScale = .96f)
                                                Identity.VAPOR -> fadeIn(tween(190)) + slideInHorizontally(tween(265)) { it / 6 }
                                            }
                                        }
                                    },
                                    exitTransition = { motion.exit { if (identity == Identity.PIXEL) ExitTransition.None else fadeOut(tween(135)) } },
                                    popEnterTransition = { motion.enter { if (identity == Identity.PIXEL) EnterTransition.None else fadeIn(tween(185)) } },
                                    popExitTransition = {
                                        motion.exit {
                                            when (identity) {
                                                Identity.PIXEL -> ExitTransition.None
                                                Identity.MONOLITH -> fadeOut(tween(95))
                                                Identity.MOSAIC -> fadeOut(tween(160)) + scaleOut(tween(185), targetScale = .93f)
                                                else -> fadeOut(tween(145)) + slideOutVertically(tween(195)) { it / 42 }
                                            }
                                        }
                                    }
                                ) {
                                    composable(Page.HOME.name) {
                                        CompositionLocalProvider(LocalCoverVisibility provides this) {
                                            Box(pageModifier) {
                                                HomeScreen(model, search = { navigate(Page.SEARCH, root = true) }, settings = { navigate(Page.SETTINGS, root = true) }) { recap ->
                                                    tabNav.navigate("universe/$recap") { launchSingleTop = true }
                                                }
                                            }
                                        }
                                    }
                                    composable<CatalogRoute> { destination ->
                                        val detail = destination.toRoute<CatalogRoute>()
                                        CompositionLocalProvider(LocalCoverVisibility provides this) {
                                            Box(pageModifier) { CatalogScreen(model, detail) { tabNav.popBackStack() } }
                                        }
                                    }
                                    composable(Page.SEARCH.name) {
                                        CompositionLocalProvider(LocalCoverVisibility provides this) {
                                            Box(pageModifier) { SearchScreen(model) }
                                        }
                                    }
                                    composable(Page.LIBRARY.name) { Box(pageModifier) { LibraryScreen(model) } }
                                    composable(Page.QUEUE.name) { Box(pageModifier) { QueueScreen(model, state) } }
                                    composable(Page.SETTINGS.name) {
                                        Box(pageModifier) {
                                            SettingsScreen(model, gallery = { tabNav.navigate("interfaces") { launchSingleTop = true } }, statistics = { tabNav.navigate("universe/false") { launchSingleTop = true } }, about = { tabNav.navigate("about") { launchSingleTop = true } }) {
                                                tabNav.navigate("appearance") { launchSingleTop = true }
                                            }
                                        }
                                    }
                                    composable("universe/{recap}") { destination ->
                                        Box(pageModifier) {
                                            StatisticsScreen(model, destination.arguments?.getString("recap") == "true") {
                                                tabNav.popBackStack()
                                            }
                                        }
                                    }
                                    composable("about") { Box(pageModifier) { AboutScreen { tabNav.popBackStack() } } }
                                    composable("interfaces") {
                                        Box(pageModifier) { InterfaceGallery(model) { tabNav.popBackStack() } }
                                    }
                                    composable("appearance") {
                                        Box(pageModifier) {
                                            AppearanceScreen(model) { tabNav.popBackStack() }
                                        }
                                    }
                                    composable(
                                        "player",
                                        enterTransition = {
                                            motion.enter {
                                                when (identity) {
                                                    Identity.AURORA -> fadeIn(tween(360)) + scaleIn(tween(425), initialScale = 1.075f)
                                                    Identity.MONOLITH -> fadeIn(tween(130))
                                                    Identity.MOSAIC -> scaleIn(tween(240), initialScale = .82f,
                                                        transformOrigin = TransformOrigin(.18f, .94f)) + fadeIn(tween(190))
                                                    Identity.PIXEL -> EnterTransition.None
                                                    Identity.HIFI -> fadeIn(tween(245))
                                                    Identity.CASSETTE -> slideInVertically(tween(270)) { -it / 5 } + fadeIn(tween(150))
                                                    Identity.DISC -> fadeIn(tween(155)) + slideInVertically(tween(300)) { it / 4 }
                                                    Identity.LUMEN -> fadeIn(tween(210)) + scaleIn(tween(310), initialScale = .93f)
                                                    Identity.VAPOR -> slideInHorizontally(tween(270)) { it / 4 } +
                                                        scaleIn(tween(330), initialScale = 1.10f) + fadeIn(tween(180))
                                                    Identity.NEBULA -> slideInVertically(spring(dampingRatio = .92f, stiffness = 420f)) { it / 3 } +
                                                        fadeIn(tween(180)) + scaleIn(tween(330), initialScale = .88f,
                                                            transformOrigin = TransformOrigin(.5f, 1f))
                                                }
                                            }
                                        },
                                        popExitTransition = {
                                            motion.exit {
                                                when (identity) {
                                                    Identity.PIXEL -> ExitTransition.None
                                                    Identity.MONOLITH, Identity.HIFI -> fadeOut(tween(120))
                                                    Identity.AURORA, Identity.VAPOR -> fadeOut(tween(205)) + scaleOut(tween(250), targetScale = 1.05f)
                                                    Identity.CASSETTE -> slideOutVertically(tween(220)) { -it / 6 } + fadeOut(tween(160))
                                                    else -> slideOutVertically(tween(245)) { it / 3 } + fadeOut(tween(200)) +
                                                        scaleOut(tween(245), targetScale = .88f,
                                                            transformOrigin = TransformOrigin(.5f, 1f))
                                                }
                                            }
                                        }
                                    ) { playerEntry ->
                                        val colors = playerColors()
                                        MaterialTheme(colorScheme = colors) {
                                            Surface(color = colors.background) {
                                                PlayerScreen(
                                                    model, state,
                                                    back = { if (tabNav.currentBackStackEntry == playerEntry) tabNav.popBackStack() },
                                                    queue = { if (tabNav.currentBackStackEntry == playerEntry) navigate(Page.QUEUE, root = true) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (rail) Box(Modifier.align(Alignment.CenterStart)) {
                    InterfaceRail(active) { navigate(it) }
                }
            }
        }
        discs?.let { DiscHost(it) }
    }
}

@Composable
internal fun BottomNavigation(active: String?, navigate: ((Page) -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val motion = if (LocalPowerSaving.current) Motion.OFF else LocalMotion.current
    val glass = LocalGlassPreview.current.value ?: LocalGlass.current
    val clear = glass.mode != com.andrewdebug.astraly.data.GlassMode.OFF
    val paper = if (colors.background.luminance() > .5f) Color.Black else Color.White
    NavigationGlass(
        Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = LocalSpacing.current.medium, vertical = 4.dp),
        MaterialTheme.shapes.extraLarge
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val labels = maxWidth >= 320.dp * LocalDensity.current.fontScale && maxHeight >= 480.dp
            val slot = maxWidth / Page.entries.size
            val label = MaterialTheme.typography.labelMedium
            val labelInk = if (!clear) label else with(LocalDensity.current) {
                val shade = if (paper == Color.White) Color.Black else Color.White
                label.copy(shadow = Shadow(shade.copy(.83f), Offset(0f, .5.dp.toPx()), 2.dp.toPx()))
            }
            val selectedIndex = Page.entries.indexOfFirst { it.name == active }.coerceAtLeast(0)
            val light = animateFloatAsState(selectedIndex.toFloat(),
                tween(if (motion == Motion.NORMAL) 270 else 0), label = "Lente")
            val density = LocalDensity.current
            Box(Modifier.matchParentSize()) {
                Box(Modifier.width(slot).fillMaxHeight().offset {
                    androidx.compose.ui.unit.IntOffset(with(density) { (slot * light.value).roundToPx() }, 0)
                }.padding(horizontal = 4.dp, vertical = 5.dp)
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(
                        colors.primary.copy(if (clear) .15f else .21f), colors.primary.copy(.055f))), CircleShape)
                    .border(.75.dp, colors.primary.copy(if (clear) .30f else .18f), CircleShape))
            }
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                Page.entries.forEach { page ->
                    val selected = page.name == active
                    val tint by animateColorAsState(
                        when {
                            !clear -> if (selected) colors.primary else colors.onSurfaceVariant
                            selected -> lerp(colors.primary, paper, .65f)
                            else -> lerp(colors.onSurface, paper, .50f)
                        }, tween(if (motion == Motion.OFF) 0 else 180), label = "Ícone"
                    )
                    val scale by animateFloatAsState(
                        if (selected || motion != Motion.NORMAL) 1f else .9f, spring(dampingRatio = .75f, stiffness = 520f), label = "Seleção"
                    )
                    Column(
                        Modifier.weight(1f).selectable(
                            selected = selected, enabled = navigate != null, role = Role.Tab, onClick = { navigate?.invoke(page) }
                        ).heightIn(min = 48.dp).padding(vertical = LocalSpacing.current.small),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(Modifier.size(52.dp, 32.dp).graphicsLayer { scaleX = scale; scaleY = scale }, Alignment.Center) {
                            Icon(page.icon, if (labels) null else page.label, tint = tint)
                        }
                        if (labels) {
                            Text(page.label, style = labelInk, color = tint, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun playerColors(): androidx.compose.material3.ColorScheme {
    val appearance = LocalAppearance.current
    return when {
        appearance.backdrop != PlayerBackdrop.BLACK -> MaterialTheme.colorScheme
        LocalIdentity.current == Identity.LUMEN -> tonalScheme(MaterialTheme.colorScheme.primary, false, true)
        LocalIdentity.current == Identity.NEBULA -> appearanceScheme(appearance, forceBlack = true)
        else -> MaterialTheme.colorScheme.copy(background = Color.Black)
    }
}
