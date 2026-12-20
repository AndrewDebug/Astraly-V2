package com.andrewdebug.astraly.ui

import androidx.compose.animation.core.tween
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.ui.Identity.*

internal val Identity.topMenu get() = this == AURORA || this == PIXEL || this == HIFI || this == DISC

internal fun Identity.menuAtTop(look: com.andrewdebug.astraly.data.StudioDesign) = when (look.navigation) {
    1 -> true
    2 -> false
    else -> topMenu
}

private fun Modifier.destination(page: Page, active: Page, navigate: ((Page) -> Unit)?) =
    if (navigate == null) this else selectable(page == active, role = Role.Tab) { navigate(page) }

internal val Identity.railWidth get() = when (this) {
    MONOLITH -> 56.dp
    MOSAIC, CASSETTE -> 64.dp
    HIFI, VAPOR -> 72.dp
    else -> 62.dp
}

// A short landscape window keeps the selected control in reach, even with a cutout.
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun InterfaceRail(active: Page, navigate: (Page) -> Unit) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val track = when (ui) {
        HIFI -> Modifier.rack().padding(horizontal = 9.dp)
        PIXEL -> Modifier.lcdFrame()
        CASSETTE -> Modifier.background(Color.Black).padding(4.dp)
        VAPOR -> Modifier.background(Midnight).padding(horizontal = 4.dp)
        MONOLITH -> Modifier.background(c.outlineVariant).padding(end = 1.dp).background(c.background)
        else -> Modifier.background(c.background)
    }
    val scroll = rememberScrollState()
    val lift = remember { BringIntoViewRequester() }
    val motion = LocalMotion.current
    val clipped by remember(scroll) { derivedStateOf { scroll.maxValue in 1 until Int.MAX_VALUE } }
    LaunchedEffect(active, ui, clipped) {
        if (clipped) lift.bringIntoView()
    }
    Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))
        .width(ui.railWidth).fillMaxHeight().then(track).verticalScroll(scroll).selectableGroup(),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Page.entries.forEach { page ->
            val on = page == active
            val slot = Modifier.fillMaxWidth().then(if (on) Modifier.bringIntoViewRequester(lift) else Modifier)
            val link = slot.destination(page, active, navigate)
            val ink = if (on) c.primary else c.onSurfaceVariant
            when (ui) {
                HIFI -> SelectorButton(on, { navigate(page) }, slot, Role.Tab) {
                    Icon(page.icon, page.label, Modifier.size(20.dp))
                }
                CASSETTE -> DeckSwitch(slot.padding(vertical = 2.dp).height(50.dp).semantics { selected = on },
                    on, true, { navigate(page) }, Role.Tab) {
                    Icon(page.icon, page.label, tint = if (on) Carbon else Manila)
                }
                PIXEL -> Box(link.height(48.dp).background(if (on) LcdInk else Lcd), Alignment.Center) {
                    IdentityIcon(page.icon, page.label, tint = if (on) Lcd else LcdInk)
                    if (on) DotSymbol(Sprite.RIGHT, null, Modifier.align(Alignment.CenterStart).size(9.dp), Lcd)
                }
                VAPOR -> Box(link.height(64.dp).semantics { contentDescription = page.label }
                    .padding(3.dp).clip(Portal).background(if (on) c.primaryContainer else Midnight), Alignment.Center) {
                    RoomRelief(Room.entries[page.ordinal], Modifier.size(if (on) 49.dp else 34.dp))
                    if (on) Spacer(Modifier.align(Alignment.BottomCenter).size(48.dp, 3.dp).background(Lagoon))
                }
                AURORA -> Column(link.heightIn(min = 56.dp).padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(page.icon, page.label, tint = ink)
                    if (on) {
                        Text((page.ordinal + 1).toString().padStart(2, '0'), Modifier.clearAndSetSemantics {},
                            style = MaterialTheme.typography.labelLarge, color = ink, letterSpacing = 2.sp)
                        Spacer(Modifier.size(20.dp, 1.dp).background(ink))
                    }
                }
                MOSAIC -> {
                    val height by animateDpAsState(if (on) 78.dp else 52.dp,
                        tween(if (motion == Motion.NORMAL) 156 else 0), label = "Expandir módulo")
                    Box(link.height(height).padding(2.dp)
                        .background(if (on) c.primary else c.surfaceContainerHigh,
                            RoundedCornerShape(14.dp, 14.dp, if (page.ordinal % 2 == 0) 2.dp else 14.dp, 14.dp)),
                        Alignment.Center) {
                        Icon(page.icon, page.label, tint = if (on) c.onPrimary else c.secondary)
                        if (on) Spacer(Modifier.align(Alignment.BottomCenter).padding(bottom = 7.dp)
                            .size(5.dp).background(c.onPrimary, RoundedCornerShape(50)))
                    }
                }
                LUMEN, DISC, MONOLITH, NEBULA -> Box(link.height(60.dp), Alignment.Center) {
                    Icon(page.icon, page.label, Modifier.size(if (on) 24.dp else 20.dp), tint = ink)
                    if (on) Spacer(Modifier.align(Alignment.CenterEnd).size(3.dp, 26.dp).background(c.primary))
                }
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
        NEBULA -> CompositionLocalProvider(LocalLightAnchor provides ((active.ordinal + .5f) / Page.entries.size)) {
            BottomNavigation(active.name, navigate)
        }
        LUMEN -> Row(bar.background(c.background).padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Page.entries.forEach { page ->
                val on = page == active
                Column(Modifier.weight(if (on) 1.6f else 1f).destination(page, active, navigate)
                    .heightIn(min = 54.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    if (on) {
                        Bloom(Modifier.size(22.dp))
                        Text(page.label, color = c.primary, style = MaterialTheme.typography.labelLarge)
                    } else Icon(page.icon, page.label, tint = c.onSurfaceVariant)
                }
            }
        }
        DISC -> Column(bar.background(c.background)) {
            Row(Modifier.padding(horizontal = 6.dp), Arrangement.spacedBy(3.dp)) {
                Page.entries.forEach { page ->
                    val on = active == page
                    Column(Modifier.weight(if (on) 2f else 1f).destination(page, active, navigate)
                        .heightIn(min = 52.dp).background(if (on) c.surfaceContainerHighest else c.surfaceContainerLow),
                        Arrangement.Center, Alignment.CenterHorizontally) {
                        if (on) Text(page.label, color = c.primary, style = MaterialTheme.typography.labelLarge)
                        else Icon(page.icon, page.label, tint = c.onSurfaceVariant)
                        Spacer(Modifier.padding(top = 4.dp).size(if (on) 34.dp else 9.dp, 2.dp)
                            .background(if (on) c.primary else c.outline))
                    }
                }
            }
            HorizontalDivider()
        }
        PIXEL -> {
            var menu by remember(active) { mutableStateOf(false) }
            Box {
                Row(bar.background(LcdInk).padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    IdentityIcon(active.icon, null, tint = Lcd)
                    DotLabel(active.label, Modifier.weight(1f).destination(active, active, navigate)
                        .heightIn(min = 48.dp).padding(start = 10.dp, top = 13.dp, bottom = 13.dp))
                    Row(Modifier.then(if (navigate == null) Modifier else Modifier.clickable { menu = true })
                        .heightIn(min = 48.dp).padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        DotLabel("MENU", color = Lcd, scale = 1.55.sp)
                        DotSymbol(Sprite.DOWN, "Navegar", color = Lcd)
                    }
                }
                // Keep the five entries in one scrollable LCD, including at large font scales.
                if (menu) androidx.compose.ui.window.Dialog(onDismissRequest = { menu = false }) {
                    Column(Modifier.widthIn(max = 320.dp).fillMaxWidth().lcdFrame()
                        .background(LcdInk).verticalScroll(rememberScrollState()).selectableGroup()) {
                        Row(Modifier.fillMaxWidth().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            DotLabel("MENU", Modifier.weight(1f), Lcd)
                            IconButton({ menu = false }) { Icon(Icons.Rounded.Close, "Fechar menu", tint = Lcd) }
                        }
                        Page.entries.forEachIndexed { index, page ->
                            val current = active == page
                            val ink = if (current) LcdInk else Lcd
                            Row(Modifier.fillMaxWidth().background(if (current) Lcd else LcdInk)
                                .selectable(current, role = Role.Tab) { menu = false; navigate?.invoke(page) }
                                .heightIn(min = 54.dp).padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text("0${index + 1}", color = ink, style = MaterialTheme.typography.labelMedium)
                                IdentityIcon(page.icon, null, Modifier.padding(start = 10.dp), tint = ink)
                                DotLabel(page.label, Modifier.weight(1f).padding(start = 12.dp), color = ink)
                                if (current) DotSymbol(Sprite.RIGHT, "Atual", color = ink)
                            }
                        }
                    }
                }
            }
        }
        MONOLITH -> Row(bar.background(c.background).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Page.entries.forEach { page ->
                val selected = active == page
                Box(Modifier.weight(if (selected) 2.25f else 1f).destination(page, active, navigate)
                    .heightIn(min = 50.dp), Alignment.Center) {
                    if (selected) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(page.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.padding(top = 3.dp).size(28.dp, 1.dp).background(c.onSurface))
                    } else Icon(page.icon, page.label, Modifier.size(21.dp), tint = c.onSurfaceVariant)
                }
            }
        }
        AURORA -> {
            var open by remember { mutableStateOf(false) }
            Row(bar.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).then(if (navigate == null) Modifier else Modifier.clickable { open = true }),
                    Alignment.Center) { Icon(Icons.Rounded.Menu, "Abrir sumário") }
                Text(active.label, Modifier.weight(1f).destination(active, active, navigate)
                    .padding(vertical = 12.dp), style = MaterialTheme.typography.titleLarge)
                Page.entries.filter { it != active && (it == Page.SEARCH || it == Page.LIBRARY) }.forEach { page ->
                    Box(Modifier.size(48.dp).destination(page, active, navigate), Alignment.Center) {
                        Icon(page.icon, page.label, tint = if (page == active) c.primary else c.onSurfaceVariant)
                    }
                }
            }
            if (open) GlassSheet({ open = false }) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(22.dp)) {
                    Text("SUMÁRIO", letterSpacing = 3.sp, color = c.primary)
                    Page.entries.forEach { page ->
                        Row(Modifier.fillMaxWidth().clickable { open = false; navigate?.invoke(page) }
                            .heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(page.label, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                            if (page == active) AstralyStar(Modifier.size(22.dp))
                            else Icon(Icons.Rounded.ArrowOutward, null)
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
        HIFI -> Row(bar.rack().padding(horizontal = 10.dp, vertical = 3.dp)) {
            Page.entries.forEach { page ->
                SelectorButton(active == page, navigate?.let { go -> { go(page) } }, Modifier.weight(1f), Role.Tab) {
                    Icon(page.icon, page.label, Modifier.size(20.dp))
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
                DeckSwitch(Modifier.weight(1f).height(54.dp).semantics { selected = down }, down,
                    true, navigate?.let { go -> { go(page) } }, Role.Tab) {
                    Icon(page.icon, page.label, tint = if (down) Color(0xFF2E140C) else Color.White)
                }
            }
        }
        VAPOR -> {
            var rooms by remember { mutableStateOf(false) }
            val prior = Page.entries.getOrNull(active.ordinal - 1)
            val next = Page.entries.getOrNull(active.ordinal + 1)
            Row(bar.padding(horizontal = 12.dp, vertical = 4.dp).windowFrame(),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton({ prior?.let { navigate?.invoke(it) } }, enabled = prior != null && navigate != null) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, prior?.label ?: "Início")
                }
                Row(Modifier.weight(1f).destination(active, active, navigate).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(active.icon, null, tint = Lagoon)
                    Text(active.label, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
                }
                IconButton({ next?.let { navigate?.invoke(it) } }, enabled = next != null && navigate != null) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, next?.label ?: "Fim")
                }
                Box(Modifier.size(48.dp).background(Lagoon)
                    .then(if (navigate == null) Modifier else Modifier.clickable { rooms = true }), Alignment.Center) {
                    Icon(Icons.Rounded.Dashboard, "Todas as salas", tint = Midnight)
                }
            }
            if (rooms) GlassSheet({ rooms = false }) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp), Arrangement.spacedBy(7.dp)) {
                    Page.entries.forEachIndexed { i, page ->
                        val offset = (i % 3 * 14).dp
                        val backwards = i % 2 == 1
                        Row(Modifier.fillMaxWidth().padding(start = offset, end = 28.dp - offset)
                            .clickable { rooms = false; navigate?.invoke(page) },
                            verticalAlignment = Alignment.CenterVertically) {
                            if (!backwards) RoomRelief(Room.entries[i], Modifier.size(72.dp))
                            Row(Modifier.weight(1f).windowFrame().padding(9.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(page.icon, null, tint = Lagoon)
                                Text(page.label, Modifier.weight(1f).padding(horizontal = 9.dp), style = MaterialTheme.typography.titleLarge)
                                if (page == active) Icon(Icons.Rounded.Check, "Sala atual")
                            }
                            if (backwards) RoomRelief(Room.entries[i], Modifier.size(72.dp))
                        }
                    }
                }
            }
        }
    }
}
