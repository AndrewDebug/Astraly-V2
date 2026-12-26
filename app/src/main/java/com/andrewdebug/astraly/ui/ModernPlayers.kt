package com.andrewdebug.astraly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.ui.Identity.*
import kotlinx.coroutines.launch
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.ui.text.TextStyle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.ui.DeckAction.*

// A still, its credit, and the next frames from the real queue.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ListeningRoom.Screening() {
    val c = MaterialTheme.colorScheme
    val framing = LocalDesign.current.detail
    val high = if (wide) height else (height * listOf(.55f, .65f, .41f)[framing]).coerceIn(284.dp, 510.dp)
    Stage(first = {
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(high)) {
                art(Modifier.matchParentSize())
                AuroraLight(Modifier.matchParentSize())
                Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to Color.Black.copy(.68f), .22f to Color.Transparent,
                    .5f to Color.Transparent, 1f to Color.Black.copy(.88f))))
            }
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Column(Modifier.fillMaxWidth().heightIn(min = high), Arrangement.SpaceBetween) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Key(HIDE)
                        Text(track.album?.takeIf { it.isNotBlank() } ?: status, Modifier.weight(1f),
                            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge)
                        Key(QUEUE)
                    }
                    // Reserve real space for the picture even for large type.
                    Spacer(Modifier.height(high * .32f))
                    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(
                        Color.Transparent, Color.Black.copy(.78f)))).padding(start = 22.dp, end = 22.dp,
                        top = 24.dp, bottom = 16.dp)) {
                        Byline(MaterialTheme.typography.headlineLarge.copy(
                            fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal,
                            lineHeight = 39.sp, fontSize = 35.sp), Color.White, Color(0xFFEAE0CB))
                    }
                }
            }
        }
    }, second = {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            Cursor()
            FlowRow(Modifier.fillMaxWidth().padding(vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween) {
                Key(SHUFFLE)
                Transport(32.dp, if (short) 60.dp else 72.dp)
                Key(REPEAT)
            }
            HorizontalDivider(color = c.onSurface.copy(.18f))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Key(LYRICS, legend = true)
                FavoriteButton(model, track)
                DownloadButton(model, track)
                Key(LAB)
                Key(EFFECTS)
                Key(RADIO)
            }
        }
        if (state.upcoming.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().clickable(onClick = queue).padding(horizontal = 18.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Em seguida", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                    fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic)
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Abrir fila")
            }
            key(track.id) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(horizontal = 18.dp)) {
                    items(state.upcoming.take(8), key = { it.index }) { entry ->
                        val song = entry.track
                        Box(Modifier.width(144.dp).clickable(onClickLabel = "Tocar agora") { choose(entry.index, song.id) }) {
                            Cover(song.cover, Modifier.fillMaxWidth().height(94.dp), song.id, RectangleShape)
                            Text(song.title, Modifier.align(Alignment.BottomStart).fillMaxWidth().background(
                                Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.96f))))
                                .padding(start = 7.dp, end = 7.dp, top = 21.dp, bottom = 7.dp),
                                color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
    })
}

// The listener can fold the text index down to a single sleeve. Track, timing, modes
// and transport remain reachable in both readings.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ListeningRoom.Score() {
    val c = MaterialTheme.colorScheme
    val start = LocalDesign.current.arrangement
    var image by rememberSaveable(start) { mutableStateOf(start == 1) }
    val rule = c.onSurface.copy(.26f)
    val title = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.SemiBold,
        letterSpacing = (-1.3).sp, fontSize = if (short) 34.sp else 44.sp, lineHeight = if (short) 37.sp else 47.sp)
    Stage(Modifier.padding(horizontal = 18.dp), first = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Key(HIDE)
            Text(status.uppercase(), Modifier.weight(1f), letterSpacing = 1.6.sp, style = MaterialTheme.typography.labelMedium)
            TextButton({ image = !image }) {
                Text(if (image) "Ficha" else "Capa", color = c.onSurface, fontWeight = FontWeight.Normal)
            }
        }
        HorizontalDivider(thickness = 2.dp, color = c.onSurface)
        Column(Modifier.fillMaxWidth().then(if (motion) Modifier.animateContentSize(tween(170)) else Modifier)
            .padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (image) art(Modifier.fillMaxWidth().aspectRatio(1f))
            else {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
                    if (start != 2) art(Modifier.size(if (short) 64.dp else 86.dp))
                    Column(Modifier.weight(1f)) {
                        track.album?.takeIf { it.isNotBlank() }?.let {
                            Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(track.artist, Modifier.artistLink(track), style = MaterialTheme.typography.titleMedium)
                    }
                }
                Spacer(Modifier.height(if (short) 4.dp else 24.dp))
            }
            if (image) Byline(MaterialTheme.typography.titleLarge, artistInk = c.onSurfaceVariant, lines = 1)
            else Text(track.title, style = title)
        }
        HorizontalDivider(color = rule)
        Counter(player, state)
    }, second = {
        Cursor()
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(::previous, enabled = state.canPrevious) { Icon(Icons.Rounded.SkipPrevious, "Anterior") }
            val toggle = when {
                state.failed -> "Tentar novamente"
                state.playing -> "Pausar"
                else -> "Reproduzir"
            }
            val tick = playerTick()
            Text(toggle, Modifier.weight(1f).background(Color.White).clickable(enabled = state.canToggle, role = Role.Button) {
                tick(); player.toggle()
            }.padding(vertical = 13.dp, horizontal = 6.dp), style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center, color = Color.Black)
            IconButton(::next, enabled = state.hasNext) { Icon(Icons.Rounded.SkipNext, "Próxima") }
        }
        HorizontalDivider(color = rule)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Key(LYRICS, legend = true)
            Key(SHUFFLE)
            Key(REPEAT)
            FavoriteButton(model, track)
            DownloadButton(model, track)
        }
        HorizontalDivider(color = rule)
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = queue).padding(horizontal = 8.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Text("Fila", fontWeight = FontWeight.Bold)
            Text(state.upcoming.firstOrNull()?.track?.title.orEmpty(), Modifier.weight(1f), color = c.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!state.external) Text(state.upcoming.size.toString(), fontWeight = FontWeight.Light)
        }
        HorizontalDivider(color = rule)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Key(EFFECTS, legend = true)
            Key(LAB)
            Key(RADIO)
        }
    })
}

// The large block flips between the sleeve and live queue, leaving the transport
// and tool tiles fixed. Switching views never changes track order.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ListeningRoom.SoundBoard() {
    var cards by rememberSaveable { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme
    val tile = MaterialTheme.shapes.large
    val gutter = Arrangement.spacedBy(7.dp)
    Stage(Modifier.padding(10.dp), first = {
        Row(Modifier.fillMaxWidth(), gutter, Alignment.CenterVertically) {
            Key(HIDE, Modifier.background(c.surfaceContainerHigh, CircleShape))
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Byline(MaterialTheme.typography.titleLarge, lines = 1)
            }
            FavoriteButton(model, track)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), gutter, Alignment.CenterVertically) {
            val side = (height * listOf(.38f, .31f, .46f)[LocalDesign.current.detail]).coerceIn(205.dp, 360.dp)
            Box(Modifier.weight(1f).height(side).clip(tile).background(c.surfaceContainerHigh)) {
                if (cards && !state.external) {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(10.dp)) {
                        item { Key(QUEUE, legend = true) }
                        if (state.upcoming.isEmpty()) item { Text("Nenhuma próxima faixa") }
                        items(state.upcoming, key = { it.index }) { entry ->
                            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable {
                                choose(entry.index, entry.track.id)
                            }, verticalAlignment = Alignment.CenterVertically) {
                                Cover(entry.track, Modifier.size(40.dp))
                                Text(entry.track.title, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                } else art(Modifier.fillMaxSize())
            }
            Column(Modifier.width(82.dp), gutter, Alignment.CenterHorizontally) {
                Column(Modifier.fillMaxWidth().background(c.primaryContainer, tile)
                    .clickable(role = Role.Button) { if (state.external) queue() else cards = !cards }.padding(vertical = 12.dp),
                    Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                    val song = state.upcoming.firstOrNull()?.track
                    if (cards || song == null) {
                        Icon(if (cards) Icons.Rounded.Album else Icons.AutoMirrored.Rounded.QueueMusic, null)
                    } else Cover(song, Modifier.size(44.dp))
                    Text(if (state.external) "Fila" else if (cards) "Capa" else "Fila · ${state.upcoming.size}", textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge)
                }
                Column(Modifier.fillMaxWidth().background(c.surfaceContainerHigh, tile).padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Key(LYRICS)
                    DownloadButton(model, track)
                }
            }
        }
    }, second = {
        Column(Modifier.fillMaxWidth().padding(top = 7.dp).background(c.surfaceContainerHigh, tile)
            .padding(start = 13.dp, end = 13.dp, bottom = 14.dp)) {
            Cursor()
            Spacer(Modifier.height(14.dp))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                PlayButton(player, state, 72.dp)
                Row(Modifier.background(c.secondaryContainer, CircleShape)) {
                    IconButton(::previous, enabled = state.canPrevious) { Icon(Icons.Rounded.SkipPrevious, "Anterior") }
                    IconButton(::next, enabled = state.hasNext) { Icon(Icons.Rounded.SkipNext, "Próxima") }
                }
                Key(QUEUE)
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), gutter, Alignment.CenterVertically) {
            Key(EFFECTS, Modifier.weight(1f).background(c.primaryContainer, tile), legend = true)
            Row(Modifier.background(c.surfaceContainerHigh, tile)) { Key(LAB); Key(RADIO) }
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = gutter, verticalArrangement = gutter) {
            Key(SHUFFLE, Modifier.background(c.surfaceContainerHigh, tile), legend = true)
            Key(REPEAT, Modifier.background(c.surfaceContainerHigh, tile), legend = true)
        }
    })
}
