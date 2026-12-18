package com.andrewdebug.astraly.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.ui.Identity.*

internal val Identity.topMenu get() = this == AURORA || this == PIXEL || this == HIFI

private fun Modifier.destination(page: Page, active: Page, navigate: ((Page) -> Unit)?) =
    if (navigate == null) this else selectable(page == active, role = Role.Tab) { navigate(page) }

@Composable
internal fun InterfaceRail(active: Page, navigate: (Page) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))
        .width(60.dp).fillMaxHeight().verticalScroll(rememberScrollState()).selectableGroup(),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Page.entries.forEach { page ->
            val selected = page == active
            Column(Modifier.fillMaxWidth().destination(page, active, navigate).heightIn(min = 56.dp)
                .background(if (selected) c.primaryContainer else c.background, MaterialTheme.shapes.medium),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                if (LocalIdentity.current == MONOLITH) Text("0${page.ordinal + 1}", style = MaterialTheme.typography.labelSmall)
                Icon(page.icon, page.label, tint = if (selected) c.primary else c.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun InterfaceMenu(active: Page, navigate: ((Page) -> Unit)?) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val bar = Modifier.widthIn(max = 720.dp).fillMaxWidth().selectableGroup()
    when (ui) {
        NEBULA -> BottomNavigation(active.name, navigate)
        PIXEL -> {
            var menu by remember { mutableStateOf(false) }
            Box {
                Row(bar.background(c.primaryContainer)
                    .then(if (navigate == null) Modifier else Modifier.clickable { menu = true })
                    .padding(horizontal = 16.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    PixelStar()
                    Text("  ${active.ordinal + 1} / ${active.label.uppercase()}", Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge)
                    Icon(Icons.Rounded.Menu, "Menu")
                }
                DropdownMenu(menu, { menu = false }) {
                    Page.entries.forEach { page ->
                        DropdownMenuItem(text = { Text("${page.ordinal + 1}  ${page.label.uppercase()}") },
                            leadingIcon = { Icon(page.icon, null) }, onClick = { menu = false; navigate?.invoke(page) })
                    }
                }
            }
        }
        MONOLITH, AURORA -> {
            val list = rememberLazyListState()
            val motion = LocalMotion.current
            LaunchedEffect(active) {
                val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == active.ordinal }
                if (item == null || item.offset < 0 || item.offset + item.size > list.layoutInfo.viewportEndOffset) {
                    if (motion == Motion.NORMAL) list.animateScrollToItem(active.ordinal)
                    else list.scrollToItem(active.ordinal)
                }
            }
            LazyRow(bar, state = list, horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically) {
                items(Page.entries, key = { it.name }) { page ->
                    val selected = active == page
                    val tint = if (selected) c.primary else c.onSurfaceVariant
                    val tab = Modifier.heightIn(min = 48.dp).destination(page, active, navigate).padding(horizontal = 10.dp)
                    if (ui == AURORA) Column(tab, horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center) {
                        Text(page.label, style = MaterialTheme.typography.titleLarge, color = tint)
                        Spacer(Modifier.size(18.dp, 2.dp).background(if (selected) tint else Color.Transparent))
                    } else Row(tab, verticalAlignment = Alignment.CenterVertically) {
                        Text("0${page.ordinal + 1}", style = MaterialTheme.typography.labelSmall, color = tint)
                        if (selected) Text("  ${page.label}", style = MaterialTheme.typography.titleMedium)
                        else Icon(page.icon, page.label, Modifier.padding(start = 4.dp), tint)
                    }
                }
            }
        }
        HIFI -> Row(bar.background(c.surfaceContainer), verticalAlignment = Alignment.CenterVertically) {
            Page.entries.forEach { page ->
                val tint = if (page == active) c.primary else c.onSurfaceVariant
                Column(Modifier.weight(1f).destination(page, active, navigate).heightIn(min = 52.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Spacer(Modifier.size(18.dp, 3.dp).background(if (page == active) tint else c.outlineVariant))
                    Icon(page.icon, page.label, Modifier.padding(top = 6.dp), tint)
                }
            }
        }
        MOSAIC -> {
            var launcher by remember { mutableStateOf(false) }
            Row(bar.padding(horizontal = 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                listOf(Page.HOME, Page.SEARCH, Page.LIBRARY).forEach { page ->
                    Box(Modifier.size(48.dp).background(if (active == page) c.primary else c.surfaceContainerHigh,
                        MaterialTheme.shapes.medium).destination(page, active, navigate), Alignment.Center) {
                        Icon(page.icon, page.label, tint = if (active == page) c.onPrimary else c.primary)
                    }
                }
                Row(Modifier.weight(1f).background(c.primaryContainer, MaterialTheme.shapes.medium)
                    .then(if (navigate == null) Modifier else Modifier.clickable { launcher = true })
                    .padding(horizontal = 8.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(active.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Rounded.GridView, "Todos os destinos")
                }
            }
            if (launcher) GlassSheet({ launcher = false }) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Page.entries.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { page ->
                                Surface(onClick = { launcher = false; navigate?.invoke(page) },
                                    modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.large,
                                    color = if (page == active) c.primaryContainer else c.surfaceContainerHigh) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(page.icon, null, tint = c.primary)
                                        Text(page.label)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        CASSETTE -> Row(bar.padding(horizontal = 8.dp).background(Color.Black).padding(3.dp),
            Arrangement.spacedBy(3.dp)) {
            Page.entries.forEach { page ->
                val down = page == active
                Box(Modifier.weight(1f).height(48.dp).destination(page, active, navigate)
                    .padding(top = if (down) 4.dp else 0.dp).background(c.outlineVariant)
                    .padding(bottom = if (down) 1.dp else 5.dp)
                    .background(if (down) c.primary else c.surfaceContainerHighest), Alignment.Center) {
                    Icon(page.icon, page.label, tint = if (down) c.onPrimary else c.onSurface)
                }
            }
        }
        VAPOR -> Row(bar.background(Brush.horizontalGradient(listOf(Color(0xFF341638), Color(0xFF152448)))),
            verticalAlignment = Alignment.CenterVertically) {
            Page.entries.forEach { page ->
                val selected = active == page
                Box(Modifier.weight(if (selected) 1.7f else 1f).heightIn(min = 52.dp)
                    .destination(page, active, navigate), Alignment.Center) {
                    if (selected) Text(page.label, Modifier.semantics { contentDescription = page.label }
                        .rotate(-4f).background(c.primary, MaterialTheme.shapes.medium)
                        .padding(6.dp), color = c.onPrimary, style = MaterialTheme.typography.labelMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    else Icon(page.icon, page.label, tint = Color(0xFF9DEFFF))
                }
            }
        }
    }
}
