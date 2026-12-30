package com.andrewdebug.astraly.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.andrewdebug.astraly.data.LabStyle
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.AudioLabSettings
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.playback.PlaybackRouter
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.ui.Identity.*
import kotlin.math.atan2
import kotlin.math.roundToInt

@Composable
internal fun Counter(player: PlaybackRouter, state: PlaybackState) {
    val raw = player.position.collectAsStateWithLifecycle(player.positionMs)
    val clock by remember(raw) { derivedStateOf { raw.value / 1000 * 1000 } }
    val tape = LocalIdentity.current == CASSETTE
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().background(Color.Black).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(if (state.remote?.positionKnown == false) "–:––" else time(clock), Modifier.weight(1f), color = c.primary,
            fontFamily = if (tape) FontFamily.Monospace else FontFamily.SansSerif,
            fontSize = if (tape) 22.sp else 44.sp, lineHeight = if (tape) 26.sp else 50.sp,
            fontWeight = if (tape) FontWeight.Bold else FontWeight.Light)
        if (state.duration > 0 && state.remote?.positionKnown != false) Text("−" + time((state.duration - clock).coerceAtLeast(0)),
            style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
    }
}

@Composable
internal fun TapeDrive(player: PlaybackRouter, state: PlaybackState, motion: Boolean,
    face: @Composable (() -> Float) -> Unit) {
    // Both the wind and the spindle angle use the same interpolated Media3
    // position, read only by TapeWindow when drawing. A seek snaps directly.
    val time = remember(player, state.current?.id) { Animatable(player.positionMs.toFloat()) }
    val owner = LocalLifecycleOwner.current
    val turn = LocalMotion.current == Motion.NORMAL && motion
    val moving = state.advancing && motion && turn
    val visible = LocalTabVisible.current
    LaunchedEffect(time, owner, visible, moving) {
        if (!visible) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = player.positionMs
            time.snapTo(last.toFloat())
            player.position.collectLatest { sample ->
                val delta = sample - last
                last = sample
                if (moving && delta in 1L..550L) {
                    time.animateTo(sample.toFloat(), tween(delta.toInt(), easing = LinearEasing))
                } else time.snapTo(sample.toFloat())
            }
        }
    }
    val duration = state.duration
    CompositionLocalProvider(LocalWind provides { if (duration > 0L) time.value / duration else .5f }) {
        face { if (turn) time.value * .09f else 0f }
    }
}

@Composable
internal fun RackMeter(model: MusicViewModel, state: PlaybackState, lab: () -> Unit) {
    if (state.external) {
        Text("Áudio gerenciado pelo ${state.remote?.label}", style = MaterialTheme.typography.bodySmall)
        return
    }
    val session by model.playback.telemetry.session.collectAsStateWithLifecycle()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val available = ContextCompat.checkSelfPermission(LocalContext.current, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    var onScreen by remember { mutableStateOf(false) }
    val visible = onScreen && lifecycle == Lifecycle.State.RESUMED && LocalWindowInfo.current.isWindowFocused && LocalTabVisible.current
    Box(Modifier.fillMaxWidth().heightIn(min = 116.dp).background(Color.Black)
        .onGloballyPositioned { onScreen = !it.boundsInWindow().isEmpty }, Alignment.Center) {
        when {
            !LocalTabVisible.current -> Box(Modifier.fillMaxWidth().height(116.dp)) { AnalogMeter { null } }
            !available || session.id <= 0 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(82.dp)) { AnalogMeter { null } }
                if (!available) TextButton(lab) {
                    Text("Permitir medidor no Audio Lab", textAlign = TextAlign.Center)
                } else Text("Medidor indisponível", Modifier.padding(6.dp), style = MaterialTheme.typography.bodySmall)
            }
            !state.advancing || !visible -> Box(Modifier.fillMaxWidth().height(116.dp)) { AnalogMeter { null } }
            visible -> Box(Modifier.fillMaxWidth().height(116.dp)) {
                LiveCanvas(session.id, remember { AudioLabSettings(style = LabStyle.PULSE, glow = 0) },
                    MaterialTheme.colorScheme.primary, Color(0xFFFF9757), analog = true)
            }
        }
    }
}

@Composable
internal fun TuningDial(player: PlaybackRouter, state: PlaybackState) {
    val duration = state.duration
    if (!state.canSeek) return
    val id = state.current?.id
    val position by player.position.collectAsStateWithLifecycle(player.positionMs)
    key(id, duration) {
        RackDial("Posição da faixa", (position.toFloat() / duration).coerceIn(0f, 1f),
            label = { time((it * duration).toLong()) }) {
            if (player.state.value.current?.id == id) player.seek((it * duration).toLong())
        }
    }
}

// Accessible rotary control. Commit on release so dragging never floods DataStore or Media3.
@Composable
internal fun RackDial(
    title: String, value: Float, label: (Float) -> String, commit: (Float) -> Unit
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val level = (drag ?: value).coerceIn(0f, 1f)
    val latest by rememberUpdatedState(commit)
    val input by rememberUpdatedState(level)
    val c = MaterialTheme.colorScheme
    val readout = label(level)
    val below = LocalDensity.current.fontScale > 1.22f || readout.length > 7
    Column(Modifier.width(92.dp).semantics(mergeDescendants = true) {
        contentDescription = title
        stateDescription = readout
        progressBarRangeInfo = ProgressBarRangeInfo(level, 0f..1f)
        setProgress { latest(it.coerceIn(0f, 1f)); true }
    }.instrumentKeys(step = { latest((level + it * .05f).coerceIn(0f,1f)) })
        .pointerInput(Unit) {
        detectDragGestures(onDragCancel = { drag = null }, onDragEnd = {
            drag?.let { latest(it) }
            drag = null
        }) { change, _ ->
            change.consume()
            val midpoint = Offset(size.width * .5f, size.width * .5f)
            val from = change.previousPosition - midpoint
            val to = change.position - midpoint
            if (minOf(from.getDistance(), to.getDistance()) > size.width * .09f) {
                // Relative travel, including crossing the 6 o'clock seam. Never
                // jump levels just because a finger landed far from the pointer.
                val angular = atan2(from.x * to.y - from.y * to.x, from.x * to.x + from.y * to.y)
                drag = ((drag ?: input) + angular / 4.712389f).coerceIn(0f, 1f)
            }
        }
    }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(92.dp).drawWithCache {
            val r = size.minDimension * .5f
            val unit = 1.dp.toPx()
            val edge = Brush.sweepGradient(listOf(Color(0xFF393732), Color(0xFFC5BFB1), Color(0xFF403F3C),
                Color(0xFFECE6D7), Color(0xFF686761), Color(0xFF393732)))
            val cap = Brush.radialGradient(listOf(Color(0xFF4C4A48), Color(0xFF242321), Color(0xFF100F0F)),
                Offset(size.width * .5f - .22f * r, size.height * .5f - .34f * r), (r * 1.15f).coerceAtLeast(1f))
            onDrawBehind {
                drawCircle(Color(0xFF171614), r)
                drawCircle(edge, r * .845f)
                repeat(56) { i -> rotate(i * 360f / 56f) {
                    drawLine(Color.Black.copy(.4f), center - Offset(0f, r * .84f),
                        center - Offset(0f, r * .76f), unit)
                } }
                drawCircle(cap, r * .755f)
                drawCircle(Color.White.copy(.22f), r * .715f, style = Stroke(unit * .55f))
                repeat(19) { i ->
                    rotate(-135f + 15f * i) {
                        drawLine(c.onSurfaceVariant, center - Offset(0f, r * .97f),
                            center - Offset(0f, r * if (i % 3 == 0) .86f else .91f), unit)
                    }
                }
            }
        }, Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension * .5f
                val d = 1.dp.toPx()
                drawArc(c.primary, 135f, level * 270f, false, Offset(d, d),
                    androidx.compose.ui.geometry.Size(size.width - 2*d, size.height - 2*d), style = Stroke(1.5f*d))
                rotate(-135f + 270f * level) {
                    drawLine(Color.Black, center - Offset(0f, r * .81f), center - Offset(0f, r * .47f), 5 * d)
                    drawLine(Phosphor, center - Offset(0f, r * .79f), center - Offset(0f, r * .48f), 2 * d)
                }
            }
            if (!below) Text(readout, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center, color = Phosphor, maxLines = 1)
        }
        if (below) Text(readout, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center)
    }
}

@Composable
internal fun DeckKey(label: String, press: () -> Unit, previous: Boolean, enabled: Boolean, small: Boolean = false) {
    val c = MaterialTheme.colorScheme
    val size = Modifier.size(if (small) 48.dp else 60.dp)
    if (LocalIdentity.current == CASSETTE) {
        DeckSwitch(size, false, enabled, press) {
            Icon(if (previous) Icons.Rounded.SkipPrevious else Icons.Rounded.SkipNext, label,
                tint = Color.White.copy(alpha = if (enabled) 1f else .4f))
        }
    } else Box(size.border(1.dp, c.primary).clickable(enabled = enabled, role = Role.Button, onClick = press),
        Alignment.Center) {
        DigitalMark(if (previous) Mark.PREVIOUS else Mark.NEXT,
            c.primary.copy(alpha = if (enabled) 1f else .38f), Modifier.size(22.dp).semantics { contentDescription = label })
    }
}

@Composable
internal fun PixelProgress(player: PlaybackRouter, duration: Long) {
    if (duration <= 0L) return
    val position = player.position.collectAsStateWithLifecycle(player.positionMs)
    val c = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(5.dp)) {
        val n = (size.width / 9.dp.toPx()).roundToInt().coerceAtLeast(1)
        val step = size.width / n
        val through = (position.value.toDouble() / duration * n).roundToInt()
        repeat(n) { i ->
            drawRect(if (i < through) c.primary else c.primary.copy(.23f), Offset(i * step, 0f),
                androidx.compose.ui.geometry.Size(step * .75f, size.height))
        }
    }
}
