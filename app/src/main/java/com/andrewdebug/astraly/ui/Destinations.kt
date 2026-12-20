package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.ui.Identity.*
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.vector.ImageVector

import kotlin.math.roundToInt

// Labels, thumbnails and counts come from the caller. This file only owns
// the way a collection of destinations can be explored.
internal class Destination(
    val title: String, val symbol: ImageVector, val hint: String? = null,
    val picture: (@Composable (Modifier) -> Unit)? = null, val enter: () -> Unit
)

@Composable
internal fun DestinationIndex(title: String, destinations: List<Destination>,
    state: LazyListState, footer: @Composable () -> Unit = {}) {
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val ui = LocalIdentity.current
    val tick = playerTick()
    val padding = deskPadding(14.dp)
    when (ui) {
        LUMEN -> GardenIndex(title, destinations, state, footer)
        DISC -> DiscIndex(title, destinations, state, footer)
        AURORA -> LazyColumn(state = state, contentPadding = deskPadding(),
            verticalArrangement = Arrangement.spacedBy(15.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = type.headlineMedium)
                    HorizontalDivider(Modifier.weight(1f).padding(horizontal = 14.dp))
                    AstralyStar(Modifier.size(20.dp))
                }
            }
            itemsIndexed(destinations) { i, entry ->
                val photo = entry.picture
                if (i == 0 && photo != null) {
                    BoxWithConstraints(Modifier.fillMaxWidth().clickable(onClick = entry.enter)) {
                        photo(Modifier.fillMaxWidth().height((maxWidth * .62f).coerceAtMost(280.dp)))
                        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(.9f)))))
                        EditorialCaption(entry, Modifier.align(Alignment.BottomStart).padding(20.dp))
                    }
                } else {
                    val image: @Composable () -> Unit = {
                        if (photo != null) photo(Modifier.size(98.dp, 114.dp))
                        else Box(Modifier.size(68.dp, 76.dp).background(c.surfaceContainerHigh), Alignment.Center) {
                            Icon(entry.symbol, null, tint = c.primary)
                        }
                    }
                    Row(Modifier.fillMaxWidth().clickable(onClick = entry.enter)
                        .padding(horizontal = 20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                        if (i % 2 == 1) image()
                        EditorialCaption(entry, Modifier.weight(1f))
                        if (i % 2 == 0) image()
                    }
                }
            }
            item { footer() }
        }
        MONOLITH -> LazyColumn(state = state, contentPadding = deskPadding(20.dp)) {
            item {
                Text(title, Modifier.padding(vertical = 16.dp), style = type.headlineMedium)
                HorizontalDivider(thickness = 2.dp, color = c.onSurface)
            }
            items(destinations) { entry ->
                Row(Modifier.fillMaxWidth().clickable(onClick = entry.enter).heightIn(min = 66.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(entry.title, Modifier.weight(1f), style = type.titleLarge)
                    entry.hint?.let { Text(it, Modifier.widthIn(max = 120.dp), style = type.labelMedium,
                        color = c.onSurfaceVariant, textAlign = TextAlign.End) }
                    Icon(Icons.Rounded.ArrowOutward, null, Modifier.padding(start = 10.dp).size(16.dp))
                }
                HorizontalDivider()
            }
            item { footer() }
        }
        MOSAIC -> BoxWithConstraints(Modifier.fillMaxSize()) {
            val n = when {
                maxWidth < 320.dp || LocalDensity.current.fontScale > 1.45f -> 1
                maxWidth >= 690.dp -> 3
                else -> 2
            }
            LazyColumn(state = state, contentPadding = deskPadding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item { Text(title, Modifier.padding(8.dp), style = type.headlineMedium) }
                itemsIndexed(destinations.chunked(n)) { i, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEachIndexed { j, entry ->
                            val large = (i % n == j)
                            val ink = if (large) c.background else c.onSurface
                            val paint = if (!large) c.surfaceContainerHigh else if (i % 2 == 0) c.primary else c.secondary
                            Column(Modifier.weight(if (large) 1.35f else 1f).clip(MaterialTheme.shapes.large)
                                .background(paint).clickable(onClick = entry.enter).padding(12.dp),
                                Arrangement.spacedBy(9.dp)) {
                                val image = entry.picture
                                if (image == null) Icon(entry.symbol, null, Modifier.size(if (large) 35.dp else 24.dp), ink)
                                else image(Modifier.fillMaxWidth().height(if (large) 92.dp else 68.dp))
                                Text(entry.title, style = type.titleMedium, color = ink)
                                entry.hint?.let { Text(it, style = type.bodySmall, color = ink) }
                            }
                        }
                    }
                }
                item { footer() }
            }
        }
        CASSETTE -> LazyColumn(state = state, contentPadding = padding) {
            item {
                Row(Modifier.fillMaxWidth().fascia(false).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(title, Modifier.weight(1f), style = type.titleLarge)
                    Icon(Icons.Rounded.Inventory2, null, tint = Manila)
                }
            }
            itemsIndexed(destinations) { index, entry ->
                TapeSpine(entry.title, entry.hint, index, Modifier.fillMaxWidth()
                    .clickable { tick(); entry.enter() }) {
                    val image = entry.picture
                    if (image != null) image(Modifier.size(42.dp))
                    else Icon(entry.symbol, null)
                }
            }
            item { footer() }
        }
        PIXEL -> {
            var cursor by rememberSaveable(title) { mutableIntStateOf(0) }
            val selected = cursor.coerceIn(0, destinations.lastIndex)
            val target = destinations[selected]
            val scope = rememberCoroutineScope()
            LazyColumn(state = state, contentPadding = padding) {
                item {
                    LcdPanel(Modifier.fillMaxWidth()) {
                        DotLabel(title, scale = 2.3.sp)
                        HorizontalDivider(color = LcdInk)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val image = target.picture
                            if (image != null) image(Modifier.size(54.dp))
                            else IdentityIcon(target.symbol, null, Modifier.size(36.dp))
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(target.title, fontWeight = FontWeight.Bold)
                                target.hint?.let { Text(it, style = type.bodySmall) }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ tick(); cursor = (selected + destinations.size - 1) % destinations.size }) {
                                DotSymbol(Sprite.BACK, "Anterior")
                            }
                            Box(Modifier.weight(1f).background(LcdInk).clickable(onClick = target.enter)
                                .heightIn(min = 48.dp), Alignment.Center) { DotLabel("Abrir", color = Lcd) }
                            IconButton({ tick(); cursor = (selected + 1) % destinations.size }) {
                                DotSymbol(Sprite.RIGHT, "Próximo")
                            }
                        }
                    }
                }
                itemsIndexed(destinations) { index, entry ->
                    val active = selected == index
                    Row(Modifier.fillMaxWidth().clickable { cursor = index; entry.enter() }.heightIn(min = 52.dp)
                        .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (active) DigitalMark(Mark.PLAY, Lcd, Modifier.size(14.dp))
                        else Spacer(Modifier.width(14.dp))
                        DotLabel(entry.title, Modifier.weight(1f).padding(horizontal = 12.dp))
                        IconButton({ cursor = index; scope.launch { state.scrollToItem(0) } }) {
                            DotSymbol(Sprite.LENS, "Ver detalhes de ${entry.title}")
                        }
                    }
                    HorizontalDivider(color = Lcd.copy(.23f))
                }
                item { footer() }
            }
        }
        HIFI -> {
            var input by rememberSaveable(title) { mutableIntStateOf(0) }
            val end = destinations.lastIndex.coerceAtLeast(1)
            val target = destinations[input.coerceIn(0, destinations.lastIndex)]
            LazyColumn(state = state, contentPadding = deskPadding(8.dp)) {
                item {
                    Column(Modifier.rack().padding(18.dp), Arrangement.spacedBy(12.dp)) {
                        Text(title.uppercase(), letterSpacing = 2.sp, color = Manila, style = type.labelLarge)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).inspectionGlass().clickable(onClick = target.enter)
                                .padding(12.dp), Arrangement.spacedBy(5.dp)) {
                                target.picture?.invoke(Modifier.size(55.dp))
                                Text(target.title, color = Phosphor, style = type.titleMedium)
                                target.hint?.let { Text(it, style = type.bodySmall, color = Phosphor) }
                            }
                            Spacer(Modifier.width(8.dp))
                            RackDial("Selecionar seção", input.coerceAtMost(end).toFloat() / end,
                                { ((it * end).roundToInt() + 1).toString() }) {
                                input = (it * end).roundToInt().coerceAtMost(destinations.lastIndex)
                            }
                        }
                        SelectorButton(true, target.enter, Modifier.fillMaxWidth()) { Text("Abrir ${target.title}") }
                    }
                }
                itemsIndexed(destinations) { i, entry ->
                    Row(Modifier.fillMaxWidth().rack().clickable { input = i; tick(); entry.enter() }
                        .heightIn(min = 54.dp).padding(horizontal = 18.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Pilot(i == input)
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(entry.title, style = type.titleMedium)
                            entry.hint?.let { Text(it, color = Phosphor, style = type.labelSmall) }
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = Manila)
                    }
                }
                item { footer() }
            }
        }
        VAPOR -> Box(Modifier.fillMaxSize().loggia(Room.ARCHIVE, dim = true)) {
            LazyColumn(state = state, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item { Text(title, style = type.headlineMedium, color = Coral) }
                itemsIndexed(destinations) { i, entry ->
                    val step = ((i % 3) * 14).dp
                    Row(Modifier.padding(start = step, end = 28.dp - step)
                        .fillMaxWidth().clickable(onClick = entry.enter), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(82.dp, 102.dp).clip(Portal).loggia(Room.entries[i % 5]), Alignment.Center) {
                            val image = entry.picture
                            if (image != null) image(Modifier.fillMaxSize(.84f).clip(Portal))
                            else Icon(entry.symbol, null, Modifier.background(Midnight, CircleShape).padding(10.dp), Lagoon)
                        }
                        VaporWindow(entry.title, Modifier.weight(1f)) {
                            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(entry.hint.orEmpty(), Modifier.weight(1f), style = type.labelMedium)
                                Icon(Icons.Rounded.ArrowOutward, null, tint = Lagoon)
                            }
                        }
                    }
                }
                item { footer() }
            }
        }
        NEBULA -> Unit
    }
}

@Composable
private fun EditorialCaption(entry: Destination, modifier: Modifier) {
    Column(modifier, Arrangement.spacedBy(5.dp)) {
        Text(entry.title, style = MaterialTheme.typography.titleLarge)
        entry.hint?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
        Spacer(Modifier.size(34.dp, 1.dp).background(MaterialTheme.colorScheme.primary))
    }
}
