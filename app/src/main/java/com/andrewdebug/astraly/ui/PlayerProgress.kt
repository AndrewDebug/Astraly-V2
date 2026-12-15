package com.andrewdebug.astraly.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.playback.Playback
import com.andrewdebug.astraly.playback.PlaybackState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
internal fun MiniProgress(player: Playback, state: PlaybackState, motion: Boolean) {
    val modifier = Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.large).height(3.dp)
    if (state.buffering && motion) {
        LinearProgressIndicator(modifier)
        return
    }
    val duration = state.duration.coerceAtLeast(0L)
    val initial = remember(player, state.current?.id) { player.positionMs }
    val position by player.position.collectAsStateWithLifecycle(initial)
    val smooth = remember(player, state.current?.id) { Animatable(initial.toFloat()) }
    val active = motion && state.advancing && duration > 0L
    LaunchedEffect(smooth, position, active) {
        val target = position.toFloat()
        // Interpolate consecutive Media3 samples, never animate a seek or a restart.
        if (active && target - smooth.value in 1f..600f) {
            smooth.animateTo(target, tween(320, easing = LinearEasing))
        } else smooth.snapTo(target)
    }
    LinearProgressIndicator(
        progress = { if (duration > 0) (smooth.value / duration).coerceIn(0f, 1f) else 0f },
        modifier = modifier, trackColor = MaterialTheme.colorScheme.outlineVariant
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SeekBar(player: Playback, state: PlaybackState, motion: Boolean) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var position by remember { mutableLongStateOf(player.positionMs) }
    LaunchedEffect(player, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            player.position.collect { position = it }
        }
    }
    val duration = state.duration.coerceAtLeast(0L)
    var drag by remember { mutableStateOf<Float?>(null) }
    val current = (drag ?: position.toFloat()).coerceIn(0f, duration.toFloat())
    val colors = MaterialTheme.colorScheme
    val tick = playerTick()
    val codec = LocalAppearance.current.codec
    var details by remember { mutableStateOf(false) }
    if (codec && details && state.audioInfo != null) GlassDialog(
        onDismissRequest = { details = false }, title = { Text("Áudio em reprodução") },
        text = { Text(state.audioInfo) },
        confirmButton = { TextButton({ details = false }) { Text("Fechar") } }
    )
    Column {
        Slider(
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Posição na faixa" },
            value = current,
            onValueChange = { drag = it },
            onValueChangeFinished = {
                val requested = drag
                if (requested != null && duration > 0 && player.state.value.current?.id == state.current?.id) {
                    val target = requested.toLong().coerceIn(0L, duration)
                    player.seek(target)
                    position = target
                    tick()
                }
                drag = null
            },
            valueRange = 0f..duration.coerceAtLeast(1L).toFloat(),
            enabled = duration > 0,
            thumb = {
                val color = if (duration > 0) colors.primary else colors.outline
                Spacer(Modifier.size(5.dp, if (drag == null) 24.dp else 30.dp).background(color, CircleShape))
            },
            track = {
                WaveTrack(
                    fraction = if (duration > 0) current / duration else 0f,
                    moving = LocalAppearance.current.waves && motion && state.advancing && drag == null && current > 0
                )
            }
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(time(current.toLong()), style = MaterialTheme.typography.labelMedium)
            Text(
                if (codec) state.audioLabel.orEmpty() else "",
                Modifier.weight(1f).clickable(enabled = codec && state.audioInfo != null,
                    onClickLabel = "Detalhes do áudio") { details = true }, style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant, textAlign = TextAlign.Center,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(time(duration), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun WaveTrack(fraction: Float, moving: Boolean) {
    val active = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.outlineVariant
    val progress = rememberUpdatedState(fraction)
    val phase = remember { mutableFloatStateOf(0f) }
    val reduced = LocalMotion.current == Motion.REDUCED
    LaunchedEffect(moving, reduced) {
        if (!moving) return@LaunchedEffect
        // Only the drawing layer reads phase. Cap the slow wave at 25 updates/s.
        while (isActive) {
            phase.floatValue = (SystemClock.uptimeMillis() % 1800L) / 1800f
            delay(if (reduced) 64 else 40)
        }
    }
    Spacer(Modifier.fillMaxWidth().height(14.dp).drawWithCache {
        val center = size.height / 2
        val gap = 7.dp.toPx()
        val width = 4.dp.toPx()
        val period = 28.dp.toPx()
        val amplitude = (if (reduced) 1.5.dp else 3.dp).toPx()
        val stroke = Stroke(width = width, cap = StrokeCap.Round)
        val wave = Path().apply {
            var x = -period
            moveTo(x, center)
            while (x < size.width) {
                cubicTo(x + period / 6, center - amplitude, x + period / 3, center - amplitude,
                    x + period / 2, center)
                cubicTo(x + period * 2 / 3, center + amplitude, x + period * 5 / 6, center + amplitude,
                    x + period, center)
                x += period
            }
        }
        onDrawBehind {
            val thumb = progress.value * size.width
            val start = width / 2
            val end = size.width - start
            scale(scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, scaleY = 1f) {
                if (thumb + gap < end) {
                    drawLine(inactive, Offset(thumb + gap, center), Offset(end, center), width, StrokeCap.Round)
                }
                if (thumb - gap > start) {
                    if (moving) {
                        clipRect(right = thumb - gap) {
                            translate(left = period * phase.floatValue) { drawPath(wave, active, style = stroke) }
                        }
                    } else {
                        drawLine(active, Offset(start, center), Offset(thumb - gap, center), width, StrokeCap.Round)
                    }
                }
            }
        }
    })
}
