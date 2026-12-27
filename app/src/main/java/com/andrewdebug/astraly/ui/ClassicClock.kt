package com.andrewdebug.astraly.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.andrewdebug.astraly.data.LyricsQuery
import com.andrewdebug.astraly.data.LyricsState
import kotlinx.coroutines.delay

// The rail and lyric line share one lifecycle-bound clock. Scrubbing only previews
// the counter. Lyrics follow the source clock, including an external seek confirmation.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ClassicClock(room: ListeningRoom?, signal: Color, text: Color, showLine: Boolean,
                          durationMs: Long, samplePosition: Long?) {
    val clock = if (room != null) room.player.position.collectAsStateWithLifecycle(room.player.positionMs) else null
    if (showLine) {
        if (room != null && clock != null) room.CurrentLine(clock, signal)
        else Box(Modifier.fillMaxWidth().heightIn(min = 54.dp), Alignment.Center) {
            Text("Letra sincronizada", color = signal, fontSize = 16.sp)
        }
    }
    val duration = durationMs.coerceAtLeast(0L)
    val canSeek = room?.state?.canSeek == true
    var drag by remember(canSeek, duration) { mutableStateOf<Float?>(null) }
    val position = if (room?.state?.remote?.positionKnown == false) null else clock?.value ?: samplePosition
    val current = drag ?: position?.coerceAtLeast(0)?.toFloat()
    val fraction = if (duration > 0 && current != null) (current / duration).coerceIn(0f, 1f) else 0f
    val elapsed = current?.let { time(it.toLong()) } ?: "–:––"
    val total = if (duration > 0) time(duration) else "–:––"
    val counter = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp,
        lineHeight = 16.sp, textDirection = TextDirection.Ltr)
    val rail: @Composable (Modifier) -> Unit = { bounds ->
        Slider(
            value = fraction, enabled = canSeek,
            modifier = bounds.semantics {
                contentDescription = "Posição na faixa"
                stateDescription = "$elapsed de $total"
            },
            onValueChange = { drag = it * duration },
            onValueChangeFinished = {
                val target = drag
                drag = null
                if (room != null && target != null) {
                    val live = room.player.state.value
                    if (live.canSeek && live.current?.id == room.track.id &&
                        live.remote?.identity == room.state.remote?.identity && live.duration == duration) {
                        room.player.seek(target.toLong().coerceIn(0, duration))
                    }
                }
            },
            thumb = {
                Box(Modifier.size(if (drag == null) 10.dp else 14.dp)
                    .background(if (canSeek || room == null) signal else text.copy(.5f), CircleShape))
            },
            track = {
                Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                    val start = Offset(0f, center.y)
                    drawLine(text.copy(.24f), start, Offset(size.width, center.y), 3.dp.toPx(), StrokeCap.Round)
                    if (fraction > 0f) drawLine(signal, start, Offset(size.width * fraction, center.y),
                        3.dp.toPx(), StrokeCap.Round)
                }
            }
        )
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 196.dp * LocalDensity.current.fontScale || elapsed.length + total.length > 12
        if (stacked) {
            Column {
                rail(Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text(elapsed, color = text, style = counter)
                    Text(total, color = text, style = counter)
                }
            }
        } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Text(elapsed, color = text, style = counter)
            rail(Modifier.weight(1f))
            Text(total, color = text.copy(.76f), style = counter)
        }
    }
}

@Composable
private fun ListeningRoom.CurrentLine(position: State<Long>, signal: Color) {
    val choice by remember(track.id) { model.lyricChoice(track.id) }.collectAsStateWithLifecycle(initialValue = null)
    val sources by model.sources.collectAsStateWithLifecycle(initialValue = null)
    val query = remember(track, state.duration, choice) {
        LyricsQuery.from(track, state.duration.takeIf { it > 0 } ?: track.durationMs)?.copy(selection = choice ?: 0)
    }
    val visible = LocalTabVisible.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var result by remember(query, sources) { mutableStateOf<LyricsState>(LyricsState.Loading) }
    var offset by remember(query, sources) { mutableIntStateOf(0) }
    LaunchedEffect(query, sources, choice, lifecycle, visible) {
        val policy = sources ?: return@LaunchedEffect
        if (choice == null || !visible) return@LaunchedEffect
        if (query == null) {
            result = LyricsState.Missing
            return@LaunchedEffect
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (result is LyricsState.Ready) return@repeatOnLifecycle
            delay(250)
            val response = model.lyricsFor(query, false, policy)
            if (response is LyricsState.Ready && response.lyrics.synced) {
                offset = model.calibration(track.id, response.revision)
            }
            result = response
        }
    }
    val lyrics = (result as? LyricsState.Ready)?.lyrics
    val line by remember(lyrics, position, offset, state.remote?.positionKnown) {
        derivedStateOf {
            if (lyrics == null || !lyrics.synced || state.remote?.positionKnown == false) null
            else lyrics.lines.getOrNull(lyrics.indexAt(position.value + offset))?.text
        }
    }
    val fallback = when {
        result is LyricsState.Loading -> "…"
        result is LyricsState.Instrumental -> "Instrumental"
        lyrics?.synced != true -> "Letra sincronizada indisponível"
        else -> "♪"
    }
    Box(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Abrir letra completa") {
        activate(DeckAction.LYRICS)
    }.heightIn(min = 54.dp), Alignment.Center) {
        Text(line ?: fallback, color = signal, textAlign = TextAlign.Center, fontSize = 16.sp,
            lineHeight = 21.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}
