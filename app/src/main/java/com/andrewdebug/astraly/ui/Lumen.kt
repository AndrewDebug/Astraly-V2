package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.ui.Identity.*
import com.andrewdebug.astraly.ui.DeckAction.*

@Composable
internal fun petal(): Shape = when (LocalDesign.current.detail) {
    1 -> RoundedCornerShape(50, 50, 10, 10)
    2 -> CircleShape
    else -> RoundedCornerShape(50, 12, 50, 50)
}

@Composable
internal fun Bloom(modifier: Modifier, open: Boolean = true) {
    val ink = MaterialTheme.colorScheme.primary
    val turn by animateFloatAsState(if (open) 1f else 0f, tween(if (LocalMotion.current == Motion.NORMAL) 360 else 0),
        label = "Flor")
    Canvas(modifier) {
        val u = size.minDimension
        rotate(turn * 36f) {
            repeat(5) { i ->
                rotate(i * 72f) {
                    drawOval(ink.copy(.51f + i * .10f), center - Offset(.15f * u, u * (.32f + .16f * turn)),
                        Size(.30f * u, .44f * u))
                }
            }
        }
        drawCircle(Color(0xFFFFDF99), u * .103f)
    }
}

internal fun Modifier.sunPaper(ink: Color) = drawWithCache {
    val sun = Brush.radialGradient(listOf(ink.copy(.16f), ink.copy(0f)),
        Offset(size.width * .84f, size.height * .29f), size.width.coerceAtLeast(1f) * .77f)
    onDrawBehind { drawRect(sun) }
}

@Composable
internal fun ListeningGarden(desk: DiscoveryDesk) {
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val rhythm = LocalDesign.current.arrangement
    val gutter = LocalSpacing.current.gutter
    LazyColumn(Modifier.fillMaxSize(), state = rootListState(), contentPadding = deskPadding(gutter),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Bloom(Modifier.size(28.dp))
                    Text(desk.greeting, style = type.headlineMedium)
                }
                desk.Shortcuts()
            }
        }
        desk.chapters.forEachIndexed { i, part ->
            item(part.id) {
                Column(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(part.title, Modifier.weight(1f), style = type.titleLarge, color = c.primary)
                        part.Refresh()
                    }
                    if (part.entries.isEmpty()) part.NoEntries() else {
                        val count = when (rhythm) { 1 -> 2; 2 -> 3; else -> if (i % 2 == 0) 1 else 3 }
                        LazyRow(contentPadding = PaddingValues(vertical = 9.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            itemsIndexed(part.entries.chunked(count)) { j, column ->
                                if (count == 1) {
                                    val piece = column.first()
                                    Column(Modifier.width(if (j == 0) 195.dp else 143.dp)
                                        .padding(top = if (j % 2 == 0) 0.dp else 24.dp).choose(piece)) {
                                        piece.Art(Modifier.fillMaxWidth().aspectRatio(1f), petal())
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            piece.Caption(Modifier.weight(1f).padding(top = 9.dp))
                                            piece.Options()
                                        }
                                    }
                                } else Column(Modifier.width(276.dp).clip(MaterialTheme.shapes.large)
                                    .background(c.surfaceContainer).padding(8.dp)) {
                                    column.forEach { piece ->
                                        Row(Modifier.fillMaxWidth().choose(piece).padding(vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            piece.Art(Modifier.size(52.dp), petal())
                                            piece.Caption(Modifier.weight(1f).padding(start = 10.dp))
                                            piece.Options()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (i == 0) item("universe") { desk.summary() }
        }
    }
}

@Composable
internal fun GardenIndex(title: String, entries: List<Destination>, state: LazyListState, footer: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    LazyColumn(state = state, contentPadding = deskPadding(LocalSpacing.current.gutter),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(Modifier.sunPaper(c.primary).padding(vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = type.headlineMedium)
                Bloom(Modifier.size(43.dp))
            }
        }
        itemsIndexed(entries.chunked(2)) { index, row ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(9.dp)) {
                row.forEachIndexed { j, dest ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(24.dp))
                        .background(if ((j + index) % 2 == 0) c.surfaceContainerHigh else c.surfaceContainerLow)
                        .clickable(onClick = dest.enter).padding(14.dp), Arrangement.spacedBy(9.dp)) {
                        val art = dest.picture
                        if (art != null) art(Modifier.fillMaxWidth().aspectRatio(1.25f).clip(petal()))
                        else Icon(dest.symbol, null, Modifier.size(27.dp), tint = c.primary)
                        Text(dest.title, style = type.titleMedium)
                        dest.hint?.let { Text(it, color = c.onSurfaceVariant, style = type.bodySmall) }
                    }
                }
            }
        }
        item { footer() }
    }
}

@Composable
internal fun ListeningRoom.LumenPlayer() {
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val shape = petal()
    Stage(Modifier.sunPaper(c.primary).padding(horizontal = 14.dp), first = {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Key(HIDE)
            Bloom(Modifier.size(25.dp), state.advancing)
            Key(QUEUE)
        }
        Box(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 365.dp)
            .fillMaxWidth(if (short && !wide) .65f else .86f).aspectRatio(1f)) {
            Spacer(Modifier.matchParentSize().rotate(-11f).background(c.primary.copy(.14f), shape))
            art(Modifier.fillMaxSize().clip(shape))
            Box(Modifier.align(Alignment.BottomEnd).background(c.surfaceContainerHigh, CircleShape)) {
                FavoriteButton(model, track)
            }
        }
    }, second = {
        Column(Modifier.fillMaxWidth().padding(top = 17.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Byline(type.headlineSmall.copy(textAlign = TextAlign.Center), c.onSurface)
            Cursor()
            Row(Modifier.fillMaxWidth().background(c.surfaceContainerHigh, RoundedCornerShape(50)),
                Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                Key(SHUFFLE)
                Transport(26.dp, 58.dp)
                Key(REPEAT)
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.SpaceEvenly) {
                Key(LYRICS); Key(RADIO); Key(EFFECTS); Key(LAB)
            }
        }
    })
}
