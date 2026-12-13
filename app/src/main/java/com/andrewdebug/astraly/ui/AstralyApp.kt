package com.andrewdebug.astraly.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController

private enum class Page(val label: String, val icon: ImageVector) {
    HOME("Início", Icons.Default.Home),
    SEARCH("Busca", Icons.Default.Search),
    LIBRARY("Biblioteca", Icons.Default.LibraryMusic),
    QUEUE("Fila", Icons.AutoMirrored.Filled.QueueMusic),
    SETTINGS("Ajustes", Icons.Default.Settings),
}

internal val LocalCovers = compositionLocalOf<Map<String, String>> { emptyMap() }

@Composable
fun AstralyApp(model: MusicViewModel) {
    val covers by model.covers.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalCovers provides covers) { AppNavigation(model) }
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
            if (route != "player") {
                Column {
                    if (state.current != null) {
                        MiniPlayer(model.playback, state) {
                            nav.navigate("player") { launchSingleTop = true }
                        }
                    }
                    NavigationBar {
                        Page.entries.forEach { page ->
                            NavigationBarItem(
                                selected = route == page.name ||
                                    (page == Page.HOME && entry?.destination?.hasRoute<HomeCollection>() == true),
                                onClick = { navigate(page) },
                                icon = { Icon(page.icon, page.label) },
                                label = { Text(page.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            NavHost(nav, startDestination = Page.HOME.name) {
                composable(Page.HOME.name) {
                    HomeScreen(
                        model,
                        search = { navigate(Page.SEARCH) },
                        settings = { navigate(Page.SETTINGS) },
                        open = { nav.navigate(it) { launchSingleTop = true } }
                    )
                }
                composable<HomeCollection> {
                    HomeCollectionScreen(model, it.toRoute<HomeCollection>()) { nav.popBackStack() }
                }
                composable(Page.SEARCH.name) { SearchScreen(model) }
                composable(Page.LIBRARY.name) { LibraryScreen(model) }
                composable(Page.QUEUE.name) { QueueScreen(model.playback, state) }
                composable(Page.SETTINGS.name) { SettingsScreen(model) }
                composable("player") {
                    PlayerScreen(model, state, { nav.popBackStack() }, { navigate(Page.QUEUE) })
                }
            }
        }
    }
}
