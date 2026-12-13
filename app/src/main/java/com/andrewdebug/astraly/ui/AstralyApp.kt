package com.andrewdebug.astraly.ui

import android.app.Activity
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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.andrewdebug.astraly.data.Glass
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.data.PlayerBackdrop

private enum class Page(val label: String, val icon: ImageVector) {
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

@Composable
fun AstralyApp(model: MusicViewModel) {
    val covers by model.covers.collectAsStateWithLifecycle()
    val appearance by model.appearance.collectAsStateWithLifecycle()
    NebulaTheme(appearance) {
        CompositionLocalProvider(LocalCovers provides covers) { AppNavigation(model) }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun AppNavigation(model: MusicViewModel) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val motion = LocalMotion.current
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

    fun navigate(page: Page) {
        if (route == "player") nav.popBackStack()
        nav.navigate(page.name) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val source = if (route == "player") null else rememberGlassSource()
    val openCatalog: (CatalogRoute) -> Unit = { target ->
        val current = nav.currentBackStackEntry
        if (current?.destination?.hasRoute<CatalogRoute>() != true || current.toRoute<CatalogRoute>().id != target.id) {
            nav.navigate(target)
        }
    }
    CompositionLocalProvider(
        LocalGlassSource provides source, LocalCatalog provides openCatalog,
        LocalGlassPreview provides preview
    ) {
        Scaffold(
            containerColor = if (blackPlayer) Color.Black else MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                AnimatedVisibility(
                    visible = route != "player",
                    enter = motion.enter {
                        fadeIn(tween(150, delayMillis = 65)) + slideInVertically(tween(230)) { it / 3 }
                    },
                    exit = motion.exit { fadeOut(tween(100)) + slideOutVertically(tween(150)) { it / 4 } }
                ) {
                    Column(
                        Modifier.fillMaxWidth().windowInsetsPadding(
                            WindowInsets.systemBars.union(WindowInsets.displayCutout)
                                .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                        ).padding(bottom = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (state.current != null) {
                            MiniPlayer(model.playback, state) {
                                if (route != "player") nav.navigate("player") { launchSingleTop = true }
                            }
                        }
                        BottomNavigation(if (route == "appearance") Page.SETTINGS.name else route, ::navigate)
                    }
                }
            }
        ) { padding ->
            val pageModifier = Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
            val bottom = padding.calculateBottomPadding()
            Box(Modifier.fillMaxSize().glassSource(source, MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.TopCenter) {
                SharedTransitionLayout(Modifier.widthIn(max = 960.dp).fillMaxSize()) {
                    CompositionLocalProvider(LocalSharedCovers provides (if (full) this else null), LocalBottomSpace provides bottom) {
                        NavHost(
                            nav, startDestination = Page.HOME.name, modifier = Modifier.fillMaxSize(),
                            enterTransition = {
                                motion.enter { fadeIn(tween(210)) + slideInVertically(tween(245)) { it / 38 } }
                            },
                            exitTransition = { motion.exit { fadeOut(tween(135)) } },
                            popEnterTransition = { motion.enter { fadeIn(tween(185)) } },
                            popExitTransition = {
                                motion.exit { fadeOut(tween(145)) + slideOutVertically(tween(195)) { it / 42 } }
                            }
                        ) {
                            composable(Page.HOME.name) {
                                CompositionLocalProvider(LocalCoverVisibility provides this) {
                                    Box(pageModifier) {
                                        HomeScreen(model, search = { navigate(Page.SEARCH) }, settings = { navigate(Page.SETTINGS) })
                                    }
                                }
                            }
                            composable<CatalogRoute> { destination ->
                                val detail = destination.toRoute<CatalogRoute>()
                                CompositionLocalProvider(LocalCoverVisibility provides this) {
                                    Box(pageModifier) { CatalogScreen(model, detail) { nav.popBackStack() } }
                                }
                            }
                            composable(Page.SEARCH.name) {
                                CompositionLocalProvider(LocalCoverVisibility provides this) {
                                    Box(pageModifier) { SearchScreen(model) }
                                }
                            }
                            composable(Page.LIBRARY.name) { Box(pageModifier) { LibraryScreen(model) } }
                            composable(Page.QUEUE.name) { Box(pageModifier) { QueueScreen(model.playback, state) } }
                            composable(Page.SETTINGS.name) {
                                Box(pageModifier) {
                                    SettingsScreen(model) { nav.navigate("appearance") { launchSingleTop = true } }
                                }
                            }
                            composable("appearance") {
                                Box(pageModifier) {
                                    AppearanceScreen(model) { nav.popBackStack() }
                                }
                            }
                            composable(
                                "player",
                                enterTransition = {
                                    motion.enter {
                                        slideInVertically(spring(dampingRatio = .92f, stiffness = 420f)) { it / 3 } +
                                            fadeIn(tween(180)) + scaleIn(tween(330), initialScale = .88f,
                                                transformOrigin = TransformOrigin(.5f, 1f))
                                    }
                                },
                                popExitTransition = {
                                    motion.exit {
                                        slideOutVertically(tween(245)) { it / 3 } + fadeOut(tween(200)) +
                                            scaleOut(tween(245), targetScale = .88f,
                                                transformOrigin = TransformOrigin(.5f, 1f))
                                    }
                                }
                            ) { playerEntry ->
                                val appearance = LocalAppearance.current
                                val colors = if (appearance.backdrop == PlayerBackdrop.BLACK)
                                    appearanceScheme(appearance, forceBlack = true) else MaterialTheme.colorScheme
                                MaterialTheme(colorScheme = colors) {
                                    Surface(color = colors.background) {
                                        PlayerScreen(
                                            model, state,
                                            back = { if (nav.currentBackStackEntry == playerEntry) nav.popBackStack() },
                                            queue = { if (nav.currentBackStackEntry == playerEntry) navigate(Page.QUEUE) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomNavigation(active: String?, navigate: (Page) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val motion = LocalMotion.current
    GlassPanel(
        Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = LocalSpacing.current.medium, vertical = 4.dp),
        MaterialTheme.shapes.extraLarge
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val labels = maxWidth >= 320.dp * LocalDensity.current.fontScale && maxHeight >= 480.dp
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                Page.entries.forEach { page ->
                    val selected = page.name == active
                    val tint by animateColorAsState(
                        if (selected) colors.primary else colors.onSurfaceVariant, tween(if (motion == Motion.OFF) 0 else 180), label = "Ícone"
                    )
                    val indicator by animateColorAsState(
                        if (selected) colors.primary.copy(alpha = .15f) else Color.Transparent, tween(if (motion == Motion.OFF) 0 else 180), label = "Aba"
                    )
                    val scale by animateFloatAsState(
                        if (selected || motion != Motion.NORMAL) 1f else .9f, spring(dampingRatio = .75f, stiffness = 520f), label = "Seleção"
                    )
                    Column(
                        Modifier.weight(1f).selectable(
                            selected = selected, role = Role.Tab, onClick = { navigate(page) }
                        ).heightIn(min = 48.dp).padding(vertical = LocalSpacing.current.small),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(Modifier.size(52.dp, 32.dp).graphicsLayer { scaleX = scale; scaleY = scale }.background(indicator, CircleShape), Alignment.Center) {
                            Icon(page.icon, if (labels) null else page.label, tint = tint)
                        }
                        if (labels) {
                            Text(page.label, style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
