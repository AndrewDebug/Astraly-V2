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

import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import kotlinx.coroutines.isActive
import com.andrewdebug.astraly.data.discFrom
import androidx.lifecycle.compose.collectAsStateWithLifecycle

// Dimensions in millimetres. Object space stays independent of the projected
// screen rectangle and of edition photographs. The sleeve pivots at its spine.
internal data class CaseGeometry(val width: Float, val height: Float, val thickness: Float, val hinge: Float) {
    val ratio get() = width / height
    val pivot get() = hinge / width
}

internal val JewelBox = CaseGeometry(142f, 125f, 10.4f, 11f)
internal val KeepCase = CaseGeometry(135f, 190f, 14f, 9f)

@Composable
internal fun Jewel(modifier: Modifier, geometry: CaseGeometry = caseForm(LocalDesign.current.disc.box), art: @Composable (Modifier) -> Unit) {
    val design = LocalDesign.current
    val care = design.disc
    val finish = design.finish
    val crystal = when (finish) {
        1 -> Color(0xFF736B67)
        2 -> Color(0xFF34568C)
        else -> Color(0xFFC2D5DE)
    }
    val corner = RoundedCornerShape(3.dp)
    Box(modifier.aspectRatio(geometry.ratio).clip(corner).background(Color(0xFF14191F)).drawWithCache {
        val pitch = size.width * geometry.pivot
        val depth = size.width * geometry.thickness / geometry.width
        val edge = Brush.horizontalGradient(0f to crystal.copy(.76f), .12f to Color.Transparent,
            .19f to crystal.copy(.3f), .87f to crystal.copy(.075f), 1f to crystal.copy(.52f), endX = pitch.coerceAtLeast(1f))
        val varnish = Brush.linearGradient(0f to crystal.copy(.20f), .28f to Color.White.copy(.04f),
            .285f to Color.Transparent, .74f to Color.Transparent, 1f to crystal.copy(.19f))
        onDrawWithContent {
            drawContent()
            drawRect(edge, size = Size(pitch, size.height))
            for (i in 1..6) {
                val x = pitch * i / 7f
                drawLine(crystal.copy(.28f), Offset(x, 0f), Offset(x, size.height), .65f)
            }
            drawRect(varnish, alpha = .45f + .27f * care.glare)
            if (care.wear > 0) {
                for (i in 1..(care.wear * 3)) {
                    val x = size.width * ((i * 37) % 86 + 5) / 100f
                    val y = size.height * ((i * 23) % 83 + 6) / 100f
                    drawLine(Color.White.copy(.20f), Offset(x, y), Offset(x + pitch * .65f, y - pitch), .75f)
                }
                drawRect(Color(0xFFFFCC88).copy(.035f * care.wear))
            }
            for (y in listOf(.13f, .83f)) drawRoundRect(crystal.copy(.65f),
                Offset(size.width - depth * .34f, size.height * y), Size(depth * .34f, depth * .66f), CornerRadius(2f))
            drawRect(crystal.copy(.62f), style = Stroke(1.dp.toPx()))
        }
    }.padding(2.dp), Alignment.CenterEnd) {
        art(Modifier.fillMaxWidth(1f - geometry.pivot).fillMaxHeight())
    }
}

@Composable
internal fun Foil(modifier: Modifier, playing: Boolean = false) {
    val silver = when (LocalDesign.current.detail) {
        1 -> Color(0xFFFFDA83)
        2 -> Color(0xFFA99DF7)
        else -> Color(0xFFC7D4DD)
    }
    val spin = remember { Animatable(0f) }
    val enabled = playing && playerMotionEnabled() && LocalMotion.current == Motion.NORMAL
    LaunchedEffect(enabled) {
        if (enabled) while (isActive) {
            spin.animateTo(360f, tween(((360f - spin.value) * 18f).toInt().coerceAtLeast(1), easing = LinearEasing))
            spin.snapTo(0f)
            withFrameNanos { }
        }
    }
    Box(modifier.aspectRatio(1f).graphicsLayer { rotationZ = spin.value }.drawWithCache {
        val r = size.minDimension * .49f
        val foil = Brush.sweepGradient(listOf(silver, Color(0xFFF9E7FC), Color(0xFF84CFCB), silver,
            Color(0xFF515A78), silver, Color(0xFFFFE7B5), Color.White, silver, Color(0xFF738EA3), silver))
        onDrawBehind {
            drawCircle(foil, r)
            drawCircle(Color.White.copy(.8f), r, style = Stroke(r * .012f))
            drawCircle(Color.Black.copy(.14f), r * .88f, style = Stroke(r * .19f))
            drawCircle(Color.White.copy(.65f), r * .77f, style = Stroke(r * .009f))
            drawCircle(Color(0xFF1B2130), r * .26f)
            drawCircle(silver, r * .20f, style = Stroke(r * .04f))
            drawCircle(Color.Black, r * .125f)
        }
    })
}

@Composable
private fun ListeningRoom.Tray() {
    val desk = LocalDiscDesk.current
    val shelf by model.discShelf.collectAsStateWithLifecycle()
    val vault by model.vault.collectAsStateWithLifecycle()
    val record = remember(shelf, track, desk?.mounted) { desk?.playing(track, shelf) ?: discFrom(track) }
    val tick = mechanicalClick()
    val ejected = desk?.ejected == true && !state.playing
    LaunchedEffect(state.playing) { if (state.playing) desk?.ejected = false }
    TrayScene(record, vault.selections[record.key], ejected, state.advancing,
        Modifier.widthIn(max = if (short) 204.dp else 298.dp).fillMaxWidth()) {
        tick()
        if (!ejected && state.playing) model.playback.toggle()
        desk?.ejected = !ejected
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp)) { art(Modifier.fillMaxSize()) }
        TextButton({ desk?.go(DiscPage.BOX, record) }) { Text("Estojo") }
        TextButton({ desk?.go(DiscPage.DECK, record) }) { Text("CD Player") }
        TextButton({ desk?.go(DiscPage.ROOM, record) }) { Text("Sala") }
    }
}

@Composable
internal fun ListeningRoom.DiscPlayer() {
    val c = MaterialTheme.colorScheme
    Stage(Modifier.padding(horizontal = 14.dp), first = {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Key(HIDE)
            Text(track.album ?: "Disc", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Key(QUEUE)
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { Tray() }
    }, second = {
        Column(Modifier.fillMaxWidth().padding(top = 10.dp).housing().padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Byline(MaterialTheme.typography.titleLarge, c.onSurface, lines = 1) }
                FavoriteButton(model, track)
            }
            Cursor()
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                Key(SHUFFLE); Transport(25.dp, 54.dp); Key(REPEAT)
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) { Key(LYRICS); Key(RADIO); Key(EFFECTS); Key(LAB) }
    })
}

@Composable
internal fun DiscShop(desk: DiscoveryDesk) {
    val c = MaterialTheme.colorScheme
    val t = MaterialTheme.typography
    val arrangement = LocalDesign.current.arrangement
    val gutter = LocalSpacing.current.gutter
    LazyColumn(Modifier.fillMaxSize(), state = rootListState(), contentPadding = deskPadding(),
        verticalArrangement = Arrangement.spacedBy(13.dp)) {
        item {
            Row(Modifier.padding(horizontal = gutter), verticalAlignment = Alignment.CenterVertically) {
                Foil(Modifier.size(37.dp))
                Text(desk.greeting, Modifier.weight(1f).padding(start = 10.dp), style = t.titleLarge)
                desk.Shortcuts()
            }
        }
        item("store") { StoreCounter(desk, gutter) }
        desk.chapters.forEachIndexed { index, chapter ->
            item(chapter.id) {
                Column {
                    Row(Modifier.padding(horizontal = gutter), verticalAlignment = Alignment.CenterVertically) {
                        Text((index + 1).toString().padStart(2, '0'), color = c.primary, style = t.labelLarge)
                        Text(chapter.title, Modifier.weight(1f).padding(10.dp), style = t.titleMedium)
                        chapter.Refresh()
                    }
                    if (chapter.entries.isEmpty()) chapter.NoEntries() else {
                        val rail = rememberLazyListState()
                        val moving = LocalMotion.current == Motion.NORMAL
                        LazyRow(state = rail, contentPadding = PaddingValues(horizontal = gutter, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                            itemsIndexed(chapter.entries) { i, piece ->
                                val width = when (arrangement) { 1 -> 213.dp; 2 -> 116.dp; else -> 162.dp }
                                Column(Modifier.width(width).choose(piece)) {
                                    Jewel(Modifier.fillMaxWidth().graphicsLayer {
                                        if (moving) {
                                            val item = rail.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }
                                            val x = (item?.offset ?: 0).toFloat()
                                            translationY = -6.dp.toPx() * (1f - (kotlin.math.abs(x) / size.width.coerceAtLeast(1f)).coerceIn(0f,1f))
                                        }
                                    }) { piece.Art(it, RectangleShape) }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        piece.Caption(Modifier.weight(1f).padding(top = 9.dp), lines = 2)
                                        piece.Options()
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.fillMaxWidth().height(6.dp).background(Brush.verticalGradient(
                            listOf(c.outline, c.surfaceContainerHigh, Color.Black))))
                    }
                }
            }
            if (index == 1) item("universe") { desk.summary() }
        }
    }
}

@Composable
internal fun DiscIndex(title: String, entries: List<Destination>, state: LazyListState, footer: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    val t = MaterialTheme.typography
    LazyColumn(state = state, contentPadding = deskPadding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = t.headlineMedium)
                Foil(Modifier.size(44.dp))
            }
        }
        if (title == "Biblioteca") item { DiscLinks() }
        itemsIndexed(entries) { i, dest ->
            val photo = dest.picture
            Row(Modifier.fillMaxWidth().clickable(onClick = dest.enter).housing().padding(9.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                if (photo != null) Jewel(Modifier.width(78.dp), art = photo)
                else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(dest.symbol, null, tint = c.primary)
                    Text((i + 1).toString().padStart(2, '0'), style = t.labelSmall)
                }
                Column(Modifier.weight(1f)) {
                    Text(dest.title, style = t.titleMedium)
                    dest.hint?.let { Text(it, color = c.onSurfaceVariant, style = t.bodySmall) }
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.primary)
            }
        }
        item { footer() }
    }
}
