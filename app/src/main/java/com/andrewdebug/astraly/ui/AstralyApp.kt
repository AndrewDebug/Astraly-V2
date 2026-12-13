package com.andrewdebug.astraly.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController

private enum class Page(val label: String, val icon: ImageVector) {
    HOME("Início", Icons.Rounded.Home),
    SEARCH("Busca", Icons.Rounded.Search),
    LIBRARY("Biblioteca", Icons.Rounded.LibraryMusic),
    QUEUE("Fila", Icons.AutoMirrored.Rounded.QueueMusic),
    SETTINGS("Ajustes", Icons.Rounded.Settings),
}

internal val LocalCovers = compositionLocalOf<Map<String, String>> { emptyMap() }

@Composable
fun AstralyApp(model: MusicViewModel) {
    val covers by model.covers.collectAsStateWithLifecycle()
    val settings by model.settings.collectAsStateWithLifecycle()
    NebulaTheme(settings.amoled) {
        CompositionLocalProvider(LocalCovers provides covers) { AppNavigation(model) }
    }
}

@Composable
private fun AppNavigation(model: MusicViewModel) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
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

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            AnimatedVisibility(
                visible = route != "player",
                enter = fadeIn(tween(150, delayMillis = 65)) + slideInVertically(tween(230)) { it / 3 },
                exit = fadeOut(tween(100)) + slideOutVertically(tween(150)) { it / 4 }
            ) {
                Column(
                    Modifier.fillMaxWidth().windowInsetsPadding(
                        WindowInsets.systemBars.union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (state.current != null) {
                        MiniPlayer(model.playback, state) {
                            if (route != "player") nav.navigate("player") { launchSingleTop = true }
                        }
                    }
                    val active = if (entry?.destination?.hasRoute<HomeCollection>() == true) Page.HOME.name else route
                    BottomNavigation(active, ::navigate)
                }
            }
        }
    ) { padding ->
        // Keep the player's bounds stable while the bottom bar enters or leaves.
        val pageModifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            NavHost(
                nav, startDestination = Page.HOME.name,
                modifier = Modifier.widthIn(max = 960.dp).fillMaxSize(),
                enterTransition = { fadeIn(tween(180)) }, exitTransition = { fadeOut(tween(120)) }
            ) {
                composable(Page.HOME.name) {
                    Box(pageModifier) {
                        HomeScreen(
                            model,
                            search = { navigate(Page.SEARCH) },
                            settings = { navigate(Page.SETTINGS) },
                            open = { nav.navigate(it) { launchSingleTop = true } }
                        )
                    }
                }
                composable<HomeCollection> {
                    val collection = it.toRoute<HomeCollection>()
                    Box(pageModifier) { HomeCollectionScreen(model, collection) { nav.popBackStack() } }
                }
                composable(Page.SEARCH.name) { Box(pageModifier) { SearchScreen(model) } }
                composable(Page.LIBRARY.name) { Box(pageModifier) { LibraryScreen(model) } }
                composable(Page.QUEUE.name) { Box(pageModifier) { QueueScreen(model.playback, state) } }
                composable(Page.SETTINGS.name) { Box(pageModifier) { SettingsScreen(model) } }
                composable(
                    "player",
                    enterTransition = {
                        slideInVertically(tween(330)) { it / 3 } + fadeIn(tween(180)) +
                            scaleIn(tween(330), initialScale = .88f, transformOrigin = TransformOrigin(.5f, 1f))
                    },
                    popExitTransition = {
                        slideOutVertically(tween(245)) { it / 3 } + fadeOut(tween(200)) +
                            scaleOut(tween(245), targetScale = .88f, transformOrigin = TransformOrigin(.5f, 1f))
                    }
                ) { playerEntry ->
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

@Composable
private fun BottomNavigation(active: String?, navigate: (Page) -> Unit) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
        val labels = maxWidth >= 320.dp * LocalDensity.current.fontScale && maxHeight >= 480.dp
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            Page.entries.forEach { page ->
                val selected = page.name == active
                val tint by animateColorAsState(
                    if (selected) colors.primary else colors.onSurfaceVariant, label = "Ícone"
                )
                val indicator by animateColorAsState(
                    if (selected) colors.surfaceContainerHigh else Color.Transparent, label = "Aba"
                )
                Column(
                    Modifier.weight(1f).selectable(
                        selected = selected, role = Role.Tab, onClick = { navigate(page) }
                    ).heightIn(min = 48.dp).padding(vertical = LocalSpacing.current.small),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(Modifier.size(52.dp, 32.dp).background(indicator, CircleShape), Alignment.Center) {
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
