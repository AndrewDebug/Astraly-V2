package com.andrewdebug.astraly.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.ui.geometry.CornerRadius
import com.andrewdebug.astraly.ui.Identity.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.andrewdebug.astraly.playback.PlaybackRouter
import com.andrewdebug.astraly.playback.PlaybackState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
internal fun MiniProgress(player: PlaybackRouter, state: PlaybackState, motion: Boolean) {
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
internal fun SeekBar(model: MusicViewModel, state: PlaybackState, motion: Boolean) {
    val player = model.playback
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var position by remember(player, state.current?.id) { mutableLongStateOf(player.positionMs) }
    LaunchedEffect(player, lifecycle, state.current?.id) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            player.position.collect { position = it }
        }
    }
    val duration = state.duration.coerceAtLeast(0L)
    var drag by remember(state.current?.id, state.remote?.identity, state.canSeek) { mutableStateOf<Float?>(null) }
    val current = (drag ?: position.toFloat()).coerceIn(0f, if (duration > 0) duration.toFloat() else Float.MAX_VALUE)
    val colors = MaterialTheme.colorScheme
    val tick = playerTick()
    val codec = !state.external && LocalAppearance.current.codec
    var details by remember { mutableStateOf(false) }
    if (codec && details) AudioReport(model, diagnostics = false) { details = false }
    Column {
        Slider(
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Posição na faixa" },
            value = if (duration > 0) current else 0f,
            onValueChange = { drag = it },
            onValueChangeFinished = {
                val requested = drag
                if (requested != null && state.canSeek &&
                    player.state.value.remote?.identity == state.remote?.identity &&
                    player.state.value.current?.id == state.current?.id) {
                    val target = requested.toLong().coerceIn(0L, duration)
                    player.seek(target)
                    if (!state.external) position = target
                    tick()
                }
                drag = null
            },
            valueRange = 0f..duration.coerceAtLeast(1L).toFloat(),
            enabled = state.canSeek,
            thumb = {
                LevelGrip(LocalIdentity.current, if (state.canSeek) colors.primary else colors.outline, drag != null)
            },
            track = {
                val ui = LocalIdentity.current
                val fraction = if (duration > 0) current / duration else 0f
                val style = LocalDesign.current.scale
                if (style == 3) DashTrack(fraction)
                else if (style != 0 || ui == Identity.NEBULA || ui == Identity.AURORA) WaveTrack(
                    fraction = fraction,
                    moving = (style == 2 || style == 0 && LocalAppearance.current.waves) && motion && state.advancing && drag == null && current > 0
                ) else PositionScale(ui, fraction)
            }
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (state.remote?.positionKnown == false && drag == null) "–:––" else time(current.toLong()),
                style = MaterialTheme.typography.labelMedium)
            ConnectButton(player, state.remote?.via ?: "Connect", Modifier.weight(1f))
            if (codec && state.audioInfo != null) Text(
                if (LocalIdentity.current == DISC) "Detalhes do áudio" else state.audioLabel.orEmpty(),
                Modifier.weight(1f).clickable(
                    onClickLabel = "Detalhes do áudio") { details = true }, style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant, textAlign = TextAlign.Center,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(if (state.external && duration == 0L) "–:––" else time(duration), style = MaterialTheme.typography.labelMedium)
        }
        if (state.external) state.current?.albumRoute(state.remote?.albumArtist)?.let { album ->
            val open = LocalCatalog.current
            Text(album.name, Modifier.fillMaxWidth().clickable(onClickLabel="Abrir álbum") { open(album) }
                .padding(vertical=6.dp), style=MaterialTheme.typography.labelMedium,
                maxLines=2, overflow=TextOverflow.Ellipsis, textAlign=TextAlign.Center)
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

// Use Material's hit testing, keyboard steps, RTL and TalkBack range semantics.
// Only the track and the grip change between instruments.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InstrumentSlider(
    value: Float, onValueChange: (Float) -> Unit, modifier: Modifier,
    valueRange: ClosedFloatingPointRange<Float>, steps: Int = 0, onValueChangeFinished: () -> Unit
) {
    val ui = LocalIdentity.current
    if (ui == NEBULA) {
        Slider(value, onValueChange, modifier, valueRange = valueRange,
            steps = steps, onValueChangeFinished = onValueChangeFinished)
        return
    }
    val source = remember { MutableInteractionSource() }
    val drag by source.collectIsDraggedAsState()
    val width = (valueRange.endInclusive - valueRange.start).coerceAtLeast(.0001f)
    Slider(value, onValueChange, modifier.heightIn(min = 48.dp), valueRange = valueRange,
        steps = steps, onValueChangeFinished = onValueChangeFinished, interactionSource = source,
        thumb = { LevelGrip(ui, MaterialTheme.colorScheme.primary, drag) },
        track = { PositionScale(ui, (value - valueRange.start) / width) })
}

@Composable
private fun LevelGrip(ui: Identity, ink: Color, dragging: Boolean) {
    val width = when (ui) {
        CASSETTE, HIFI -> 21.dp
        MONOLITH -> 2.dp
        VAPOR -> 16.dp
        LUMEN -> 18.dp
        DISC -> 10.dp
        MOSAIC -> 14.dp
        PIXEL -> 11.dp
        else -> 5.dp
    }
    val thumb = Modifier.size(width, if (dragging) 31.dp else 24.dp)
    when (ui) {
        LUMEN -> Bloom(thumb, dragging)
        DISC -> Spacer(Modifier.size(if (dragging) 13.dp else width).background(ink,CircleShape))
        HIFI, CASSETTE -> Spacer(thumb.drawWithCache {
            val steel = ui == HIFI
            val face = Brush.verticalGradient(if (steel)
                listOf(Color(0xFFF9F3E1), Color(0xFF958F7D), Color(0xFFDEDACC), Color(0xFF625C53))
                else listOf(Color(0xFF777570), Color(0xFF474440), Color(0xFF272521)))
            val pad = 2.dp.toPx()
            onDrawBehind {
                drawRoundRect(Color.Black, cornerRadius = CornerRadius(3.dp.toPx()))
                drawRoundRect(face, Offset(pad, pad), Size(size.width - pad * 2, size.height - pad * 2),
                    CornerRadius(1.dp.toPx()))
                for (i in -1..1) {
                    val x = center.x + size.width * .21f * i
                    drawLine(if (i == 0) if (steel) Carbon else ink else Carbon.copy(.55f),
                        Offset(x, pad), Offset(x, size.height - pad), if (i == 0) pad else pad * .55f)
                }
            }
        })
        VAPOR -> Spacer(thumb.drawWithCache {
            val midpoint = Offset(size.width * .5f, size.height * .5f)
            val kite = Path().apply {
                moveTo(midpoint.x, 0f)
                lineTo(size.width, midpoint.y)
                lineTo(midpoint.x, size.height)
                lineTo(0f, midpoint.y)
                close()
            }
            onDrawBehind {
                drawPath(kite, Midnight)
                drawPath(kite, ink, style = Stroke(2.dp.toPx()))
                drawCircle(Lagoon, 2.dp.toPx())
            }
        })
        PIXEL -> Spacer(thumb.background(ink).padding(3.dp).background(LcdInk))
        NEBULA -> Spacer(thumb.background(ink, CircleShape))
        else -> Spacer(thumb.background(ink, MaterialTheme.shapes.extraSmall))
    }
}

@Composable
internal fun PositionScale(ui: Identity, fraction: Float) {
    val c = MaterialTheme.colorScheme
    val light = instrumentLight()
    val neon = remember(c.primary) { Brush.horizontalGradient(listOf(Lagoon, c.primary)) }
    Canvas(Modifier.fillMaxWidth().height(18.dp)) {
        if (size.width <= 0f) return@Canvas
        val elapsed = fraction.coerceIn(0f, 1f) * size.width
        val unit = 1.dp.toPx()
        scale(if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, 1f) {
            when (ui) {
                HIFI -> {
                    drawRect(Color.Black)
                    val steps = ((size.width / unit / 5).toInt() / 5 * 5).coerceIn(10, 80)
                    val pitch = size.width / steps
                    repeat(steps) { i ->
                        val x = i * pitch
                        val ink = if (x < elapsed) light else light.copy(.24f)
                        drawRect(ink, Offset(x, center.y - 2 * unit), Size(.68f * pitch, 4 * unit))
                    }
                }
                CASSETTE -> {
                    drawRect(Carbon)
                    drawLine(Color.Black, Offset(0f, center.y), Offset(size.width, center.y), 5 * unit)
                    for (i in 0..40) {
                        val x = size.width * i / 40
                        val h = if (i % 5 == 0) size.height * .45f else size.height * .2f
                        drawLine(if (x <= elapsed) c.primary else Manila.copy(.62f),
                            Offset(x, center.y - h), Offset(x, center.y + h), unit)
                    }
                }
                PIXEL -> {
                    val cells = (size.width / (8 * unit)).toInt().coerceIn(8, 36)
                    val pitch = size.width / cells
                    drawRect(LcdInk)
                    repeat(cells) { i ->
                        val x = pitch * i
                        drawRect(if (x < elapsed) c.primary else c.primary.copy(.25f),
                            Offset(x, 3 * unit), Size(pitch * .77f, 12 * unit))
                    }
                }
                MOSAIC -> {
                    val pitch = size.width / 8
                    repeat(8) { i ->
                        val h = unit * if (i % 3 == 0) 14f else 10f
                        val bounds = Offset(i * pitch, center.y - h * .5f)
                        val cell = Size(pitch * .93f, h)
                        drawRoundRect(c.outlineVariant, bounds, cell, CornerRadius(h / 3))
                        clipRect(right = elapsed) {
                            drawRoundRect(if (i % 3 == 0) c.secondary else c.primary, bounds, cell, CornerRadius(h / 3))
                        }
                    }
                }
                LUMEN -> {
                    drawLine(c.outlineVariant, Offset(0f, center.y), Offset(size.width, center.y), 2 * unit, StrokeCap.Round)
                    drawLine(c.primary, Offset(0f, center.y), Offset(elapsed, center.y), 4 * unit, StrokeCap.Round)
                }
                DISC -> {
                    drawLine(c.outlineVariant, Offset(0f, center.y), Offset(size.width, center.y), 2*unit,StrokeCap.Round)
                    drawLine(c.primary, Offset(0f, center.y), Offset(elapsed, center.y), 2*unit,StrokeCap.Round)
                }
                VAPOR -> {
                    drawLine(c.outline, Offset(0f, center.y), Offset(size.width, center.y), unit)
                    drawLine(neon, Offset(0f, center.y), Offset(elapsed, center.y), 3 * unit)
                    for (i in 1..9) {
                        val x = size.width * i / 10
                        val d = if (i == 5) 6 * unit else 3 * unit
                        drawLine(if (x < elapsed) Lagoon else c.onSurfaceVariant, Offset(x - d * .45f, center.y + d),
                            Offset(x + d * .45f, center.y - d), unit)
                    }
                }
                else -> {
                    val stroke = if (ui == MONOLITH) unit else 2 * unit
                    drawLine(c.outlineVariant, Offset(0f, center.y), Offset(size.width, center.y), stroke)
                    drawLine(c.primary, Offset(0f, center.y), Offset(elapsed, center.y), stroke * 1.5f)
                    if (ui == AURORA) for (i in 1..3) {
                        val x = i * size.width / 4
                        drawCircle(c.primary, 2 * unit, Offset(x, center.y))
                    }
                }
            }
        }
    }
}

@Composable
private fun DashTrack(fraction: Float) {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(18.dp)) {
        val n = (size.width / 6.dp.toPx()).toInt().coerceIn(16, 96)
        val pitch = size.width / n
        scale(if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, 1f) {
            repeat(n) { i ->
                val h = size.height * if (i % 4 == 0) .84f else .48f
                drawRoundRect(if ((i + .5f) / n <= fraction) colors.primary else colors.outlineVariant,
                    Offset((i + .19f) * pitch, center.y - h / 2), Size(.62f * pitch, h), CornerRadius(pitch * .3f))
            }
        }
    }
}
