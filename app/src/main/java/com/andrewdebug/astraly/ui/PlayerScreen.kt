package com.andrewdebug.astraly.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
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
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = expand).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Cover(track, Modifier.size(48.dp))
                SongLabel(
                    track.title, if (state.failed) "Erro ao tocar • Tente novamente" else track.artist,
                    Modifier.weight(1f).padding(horizontal = 12.dp)
                )
                PlayButton(player, state)
                IconButton(player::next, enabled = state.hasNext) { Icon(Icons.Default.SkipNext, "Próxima") }
            }
            if (state.buffering) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
            else {
                val position by player.position.collectAsStateWithLifecycle(0L)
                LinearProgressIndicator(
                    { (position.toFloat() / state.duration.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    Modifier.fillMaxWidth().height(2.dp)
                )
            }
        }
    }
}

@Composable
fun PlayButton(player: Playback, state: PlaybackState, large: Boolean = false) {
    val icon = when {
        state.failed -> Icons.Default.Refresh
        state.playing -> Icons.Default.Pause
        else -> Icons.Default.PlayArrow
    }
    val label = if (state.failed) "Tentar novamente" else if (state.playing) "Pausar" else "Reproduzir"
    if (large) {
        FilledIconButton(player::toggle, Modifier.size(60.dp)) { Icon(icon, label, Modifier.size(34.dp)) }
    } else IconButton(player::toggle) { Icon(icon, label) }
}

@Composable
fun PlayerScreen(model: MusicViewModel, state: PlaybackState, back: () -> Unit, queue: () -> Unit) {
    val track = state.current
    if (track == null) {
        LaunchedEffect(Unit) { back() }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        val landscape = maxWidth >= 520.dp && maxWidth > maxHeight
        if (landscape) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(12.dp), contentAlignment = Alignment.Center) {
                    Cover(track, Modifier.aspectRatio(1f))
                }
                Column(
                    Modifier.widthIn(min = 280.dp, max = 440.dp).fillMaxWidth(0.56f).fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceEvenly
                ) {
                    PlayerActions(model, track, back, queue)
                    PlayerControls(model.playback, state, track)
                }
            }
        } else {
            Column(
                Modifier.widthIn(max = 540.dp).fillMaxSize().padding(bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                PlayerActions(model, track, back, queue)
                Box(Modifier.weight(1f).padding(12.dp), contentAlignment = Alignment.Center) {
                    Cover(track, Modifier.aspectRatio(1f))
                }
                PlayerControls(model.playback, state, track)
            }
        }
    }
}

@Composable
private fun PlayerActions(model: MusicViewModel, track: Track, back: () -> Unit, queue: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(back) { Icon(Icons.Default.KeyboardArrowDown, "Minimizar") }
        Spacer(Modifier.weight(1f))
        FavoriteButton(model, track)
        DownloadButton(model, track)
        IconButton(queue) { Icon(Icons.AutoMirrored.Filled.QueueMusic, "Abrir fila") }
    }
}

@Composable
private fun PlayerControls(player: Playback, state: PlaybackState, track: Track) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        Text(track.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            when {
                state.failed -> "Falha ao reproduzir. Verifique a conexão ou tente outra faixa."
                state.buffering -> "${track.artist} • Carregando…"
                else -> track.artist
            },
            maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SeekBar(player, track.id, state.duration, state.audioLabel)
        Row(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconToggleButton(state.shuffle, { player.shuffle() }) {
                Icon(Icons.Default.Shuffle, "Aleatório")
            }
            IconButton(player::previous) { Icon(Icons.Default.SkipPrevious, "Anterior") }
            PlayButton(player, state, large = true)
            IconButton(player::next, enabled = state.hasNext) { Icon(Icons.Default.SkipNext, "Próxima") }
            IconToggleButton(state.repeat != Player.REPEAT_MODE_OFF, { player.repeat() }) {
                if (state.repeat == Player.REPEAT_MODE_ONE) Icon(Icons.Default.RepeatOne, "Repetir uma")
                else Icon(Icons.Default.Repeat, "Repetir fila")
            }
        }
    }
}

@Composable
private fun SeekBar(player: Playback, id: String, duration: Long, audioLabel: String?) {
    val position by player.position.collectAsStateWithLifecycle(0L)
    var drag by remember(id) { mutableStateOf<Float?>(null) }
    val current = drag ?: position.toFloat().coerceIn(0f, duration.toFloat())
    Slider(
        value = current,
        onValueChange = { drag = it },
        onValueChangeFinished = { drag?.let { player.seek(it.toLong()) }; drag = null },
        valueRange = 0f..duration.coerceAtLeast(1L).toFloat(),
        enabled = duration > 0
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(time(current.toLong()), style = MaterialTheme.typography.labelMedium)
        if (audioLabel != null) {
            Text(audioLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(time(duration), style = MaterialTheme.typography.labelMedium)
    }
}

internal fun time(ms: Long): String = String.format(Locale.ROOT, "%d:%02d", ms / 60000, ms / 1000 % 60)
