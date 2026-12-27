package com.andrewdebug.astraly.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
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
internal fun ListeningRoom.ClassicClock(signal: Color, text: Color, showLine: Boolean) {
    val position = player.position.collectAsStateWithLifecycle(player.positionMs)
    if (showLine) CurrentLine(position, signal)
    val duration = state.duration.coerceAtLeast(0L)
    var drag by remember(state.canSeek, duration) { mutableStateOf<Float?>(null) }
    val known = state.remote?.positionKnown != false
    val current = drag ?: if (known) position.value.coerceAtLeast(0).toFloat() else 0f
    val fraction = if (duration > 0) (current / duration).coerceIn(0f, 1f) else 0f
    val elapsed = if (known || drag != null) time(current.toLong()) else "–:––"
    val total = if (duration > 0) time(duration) else "–:––"
    Slider(
        value = fraction, enabled = state.canSeek,
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = "Posição na faixa"
            stateDescription = "$elapsed de $total"
        },
        onValueChange = { drag = it * duration },
        onValueChangeFinished = {
            val target = drag
            drag = null
            val live = player.state.value
            if (target != null && live.canSeek && live.current?.id == track.id &&
                live.remote?.identity == state.remote?.identity && live.duration == duration) {
                player.seek(target.toLong().coerceIn(0, duration))
            }
        },
        thumb = {
            Box(Modifier.size(12.dp).background(if (state.canSeek) signal else text.copy(.45f), CircleShape))
        },
        track = {
            Box(Modifier.fillMaxWidth().height(4.dp).background(text.copy(.18f), CircleShape)) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(signal, CircleShape))
            }
        }
    )
    Row(Modifier.fillMaxWidth().padding(bottom = 9.dp), Arrangement.SpaceBetween) {
        Text(elapsed, color = text, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        Text(total, color = text.copy(.75f), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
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
