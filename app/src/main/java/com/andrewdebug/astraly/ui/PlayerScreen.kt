package com.andrewdebug.astraly.ui

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.playback.Playback
import com.andrewdebug.astraly.playback.PlaybackState
import java.util.Locale

@Composable
fun MiniPlayer(player: Playback, state: PlaybackState, expand: () -> Unit) {
    val track = state.current ?: return
    val spacing = LocalSpacing.current
    Surface(
        onClick = expand,
        modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = spacing.medium),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = spacing.small, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Crossfade(track, Modifier.weight(1f), tween(200), label = "Faixa") { song ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Cover(song, Modifier.size(44.dp))
                        SongLabel(
                            song.title, if (state.failed) "Erro ao tocar • Tente novamente" else song.artist,
                            Modifier.weight(1f).padding(horizontal = spacing.medium)
                        )
                    }
                }
                PlayButton(player, state)
                IconButton(player::next, enabled = state.hasNext) { Icon(Icons.Rounded.SkipNext, "Próxima") }
            }
            val bar = Modifier.fillMaxWidth().padding(horizontal = spacing.large).height(3.dp)
            if (state.buffering) LinearProgressIndicator(bar)
            else key(track.id) {
                val position by player.position.collectAsStateWithLifecycle(0L)
                LinearProgressIndicator(
                    progress = { if (state.duration > 0) (position.toFloat() / state.duration).coerceIn(0f, 1f) else 0f },
                    modifier = bar, trackColor = MaterialTheme.colorScheme.outlineVariant
                )
            }
        }
    }
}

@Composable
fun PlayButton(player: Playback, state: PlaybackState, size: Dp = 48.dp) {
    val icon = when {
        state.failed -> Icons.Rounded.Refresh
        state.playing -> Icons.Rounded.Pause
        else -> Icons.Rounded.PlayArrow
    }
    val label = if (state.failed) "Tentar novamente" else if (state.playing) "Pausar" else "Reproduzir"
    val radius by animateDpAsState(if (state.playing) size * .3f else size / 2, label = "Reprodução")
    FilledIconButton(player::toggle, Modifier.size(size), shape = RoundedCornerShape(radius)) {
        Icon(icon, label, Modifier.size(size * .56f))
    }
}

@Composable
fun PlayerScreen(model: MusicViewModel, state: PlaybackState, back: () -> Unit, queue: () -> Unit) {
    val track = state.current
    if (track == null) {
        LaunchedEffect(Unit) { back() }
        return
    }
    val colors = MaterialTheme.colorScheme
    val black = colors.background == Color.Black
    var accent by remember(track.id, track.cover) { mutableStateOf<Color?>(null) }
    val tint by animateColorAsState(
        if (black) colors.background else accent?.copy(alpha = .32f)?.compositeOver(colors.background)
            ?: colors.surfaceContainerHigh,
        animationSpec = tween(480), label = "Cor da capa"
    )
    BoxWithConstraints(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(colors.background, tint, colors.background, colors.background))
        ),
        contentAlignment = Alignment.Center
    ) {
        val spacing = LocalSpacing.current
        val fontScale = LocalDensity.current.fontScale
        val landscape = maxWidth >= 420.dp && maxWidth > maxHeight
        val compact = maxHeight < 560.dp || maxWidth < 350.dp || fontScale > 1.4f
        val inset = if (compact) spacing.medium else spacing.section
        val artwork: @Composable () -> Unit = {
            BoxWithConstraints(contentAlignment = Alignment.Center) {
                val side = minOf(maxWidth, maxHeight)
                if (side > 0.dp) {
                    Crossfade(track, Modifier.size(side), tween(280), label = "Capa") { song ->
                        Cover(
                            song.cover, Modifier.fillMaxSize(), song.id, MaterialTheme.shapes.large,
                            onBitmap = if (black) null else { bitmap ->
                                if (song == track) accent = artworkTint(bitmap)
                            }
                        )
                    }
                }
            }
        }
        if (landscape) {
            val showTitle = maxWidth >= 620.dp && fontScale <= 1.3f
            val compactControls = maxHeight < 340.dp || fontScale > 1.4f
            val controlsWidth = ((maxWidth - inset * 2 - spacing.section) * .57f).coerceAtLeast(252.dp)
            Row(
                Modifier.fillMaxSize().padding(horizontal = inset),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.section)
            ) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    PlayerHeader(back, queue, showTitle)
                    Box(Modifier.weight(1f).padding(bottom = spacing.small), Alignment.Center) { artwork() }
                }
                PlayerControls(model, state, track, Modifier.width(controlsWidth), compactControls)
            }
        } else if (maxHeight < 320.dp + 64.dp * (fontScale - 1f)) {
            // Short split-screen windows share the header with the artwork.
            Column(Modifier.padding(horizontal = spacing.small), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(back) { Icon(Icons.Rounded.KeyboardArrowDown, "Minimizar") }
                    Box(Modifier.weight(1f).height(48.dp), Alignment.Center) { artwork() }
                    IconButton(queue) { Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Abrir fila") }
                }
                PlayerControls(model, state, track, Modifier.fillMaxWidth(), compact = true)
            }
        } else {
            Column(
                Modifier.widthIn(max = 540.dp).fillMaxSize().padding(horizontal = inset, vertical = spacing.small),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                PlayerHeader(back, queue)
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { artwork() }
                PlayerControls(model, state, track, Modifier.fillMaxWidth(), compact)
            }
        }
    }
}

// A fixed grid keeps sampling independent of the decoded image resolution.
private fun artworkTint(bitmap: Bitmap): Color? {
    if (bitmap.isRecycled || bitmap.config == Bitmap.Config.HARDWARE) return null
    var red = 0f
    var green = 0f
    var blue = 0f
    var total = 0f
    for (y in 1 until 16 step 2) {
        for (x in 1 until 16 step 2) {
            val pixel = Color(bitmap.getPixel(bitmap.width * x / 16, bitmap.height * y / 16))
            val chroma = maxOf(pixel.red, pixel.green, pixel.blue) - minOf(pixel.red, pixel.green, pixel.blue)
            val weight = pixel.alpha * chroma
            red += pixel.red * weight
            green += pixel.green * weight
            blue += pixel.blue * weight
            total += weight
        }
    }
    return if (total > 1f) Color(red / total, green / total, blue / total) else null
}

@Composable
private fun PlayerHeader(back: () -> Unit, queue: () -> Unit, showTitle: Boolean = true) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(back) { Icon(Icons.Rounded.KeyboardArrowDown, "Minimizar", Modifier.size(30.dp)) }
        Text(
            if (showTitle) "Tocando agora" else "", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        IconButton(queue) { Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Abrir fila") }
    }
}

@Composable
private fun PlayerControls(
    model: MusicViewModel, state: PlaybackState, track: Track, modifier: Modifier, compact: Boolean,
) {
    val player = model.playback
    val spacing = LocalSpacing.current
    val gap = if (compact) spacing.tiny else spacing.large
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        Row(Modifier.fillMaxWidth().padding(top = gap), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    track.title,
                    style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    when {
                        state.failed -> "Falha ao reproduzir. Tente novamente."
                        state.buffering -> "Carregando • ${track.artist}"
                        else -> track.artist
                    },
                    style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (state.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FavoriteButton(model, track)
            DownloadButton(model, track)
        }
        key(track.id) { SeekBar(player, state.duration, state.audioLabel) }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = gap)) {
            val size = when {
                maxWidth < 256.dp || (compact && LocalDensity.current.fontScale > 1.4f) -> 48.dp
                compact || maxWidth < 288.dp -> 60.dp
                else -> 76.dp
            }
            Row(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconToggleButton(state.shuffle, { player.shuffle() }) {
                    Icon(Icons.Rounded.Shuffle, "Aleatório")
                }
                IconButton(player::previous) { Icon(Icons.Rounded.SkipPrevious, "Anterior", Modifier.size(32.dp)) }
                PlayButton(player, state, size)
                IconButton(player::next, enabled = state.hasNext) {
                    Icon(Icons.Rounded.SkipNext, "Próxima", Modifier.size(32.dp))
                }
                IconToggleButton(state.repeat != Player.REPEAT_MODE_OFF, { player.repeat() }) {
                    if (state.repeat == Player.REPEAT_MODE_ONE) Icon(Icons.Rounded.RepeatOne, "Repetir uma")
                    else Icon(Icons.Rounded.Repeat, "Repetir fila")
                }
            }
        }
    }
}

@Composable
private fun SeekBar(player: Playback, duration: Long, audioLabel: String?) {
    val position by player.position.collectAsStateWithLifecycle(0L)
    var drag by remember { mutableStateOf<Float?>(null) }
    val current = (drag ?: position.toFloat()).coerceIn(0f, duration.coerceAtLeast(0L).toFloat())
    val colors = MaterialTheme.colorScheme
    Column {
        Slider(
            value = current,
            onValueChange = { drag = it },
            onValueChangeFinished = { drag?.let { player.seek(it.toLong()) }; drag = null },
            valueRange = 0f..duration.coerceAtLeast(1L).toFloat(),
            enabled = duration > 0,
            colors = SliderDefaults.colors(inactiveTrackColor = colors.outlineVariant)
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(time(current.toLong()), style = MaterialTheme.typography.labelMedium)
            Text(
                audioLabel.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant, textAlign = TextAlign.Center,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(time(duration), style = MaterialTheme.typography.labelMedium)
        }
    }
}

internal fun time(ms: Long): String = String.format(Locale.ROOT, "%d:%02d", ms / 60000, ms / 1000 % 60)
