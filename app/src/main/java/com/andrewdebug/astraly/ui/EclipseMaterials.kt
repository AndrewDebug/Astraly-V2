package com.andrewdebug.astraly.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.sin
import kotlin.math.cos
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.andrewdebug.astraly.data.Motion

// Short, deterministic brush lines are recorded once for each size.
internal fun Modifier.fascia(brushed: Boolean) = drawWithCache {
    val metal = Brush.verticalGradient(if (brushed) listOf(Color(0xFF51545A), Color(0xFF2B2E34),
        Color(0xFF393B40), Color(0xFF1C1E22)) else listOf(Color(0xFF413E39), Color(0xFF24221F)))
    val grooves = Path()
    val spacing = if (brushed) 1.6.dp.toPx() else 4.dp.toPx()
    var y = 0f
    while (y < size.height) {
        grooves.moveTo(0f, y)
        grooves.lineTo(size.width, y)
        y += spacing
    }
    onDrawBehind {
        drawRect(metal)
        drawPath(grooves, Color.White.copy(alpha = if (brushed) .047f else .022f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
        drawLine(Color.White.copy(.32f), Offset.Zero, Offset(size.width, 0f), 2f)
    }
}

internal enum class Mark { PREVIOUS, PLAY, PAUSE, NEXT, RETRY }

// The same key mechanism drives the transport and the function keys on the tape deck.
@Composable
internal fun DeckSwitch(
    modifier: Modifier, selected: Boolean, enabled: Boolean, action: (() -> Unit)?,
    role: Role = Role.Button, content: @Composable () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val down = enabled && (pressed || selected)
    val depth by animateDpAsState(if (down) 5.dp else 0.dp,
        tween(if (LocalMotion.current == Motion.NORMAL) 75 else 0), label = "Curso da tecla")
    val shape = RoundedCornerShape(4.dp)
    val lip = if (selected) Color(0xFFAA542F) else Color(0xFF141517)
    val face = if (selected) listOf(Color(0xFFFFC292), Color(0xFFEE8556))
        else listOf(Color(0xFF57595D), Color(0xFF323438))
    Box(modifier.then(if (action == null) Modifier else Modifier.clickable(
        interactionSource = source, indication = null, role = role, enabled = enabled, onClick = action
    )).padding(top = depth).clip(shape).background(lip).padding(bottom = 6.dp - depth)
        .background(Brush.verticalGradient(face), shape)
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(.38f), Color.Transparent)), shape)
        .drawWithCache {
            val line = 1.dp.toPx()
            val gap = size.width * .15f
            onDrawWithContent {
                drawContent()
                if (size.height > 32.dp.toPx()) for (rib in 0..1) {
                    val start = Offset(gap, size.height - line * (3 + rib * 2))
                    val end = Offset(size.width - gap, start.y)
                    drawLine(Color.Black.copy(.35f), start, end, line)
                    drawLine(Color.White.copy(.13f), start + Offset(0f, line), end + Offset(0f, line), line)
                }
            }
        }, contentAlignment = Alignment.Center) { content() }
}

@Composable
internal fun DigitalMark(mark: Mark, color: Color, modifier: Modifier) {
    val rows = remember(mark) {
        when (mark) {
            Mark.PLAY -> listOf("1100000","1111000","1111110","1111111","1111110","1111000","1100000")
            Mark.PAUSE -> List(7) { "1100011" }
            Mark.RETRY -> listOf("0011100","0100011","1000111","1000000","1000001","0100010","0011100")
            Mark.NEXT, Mark.PREVIOUS -> listOf("1000011","1100011","1110011","1111011","1110011","1100011","1000011")
                .map { if (mark == Mark.NEXT) it else it.reversed() }
        }
    }
    Canvas(modifier) {
        val unit = size.minDimension / 7f
        rows.forEachIndexed { y, row -> row.forEachIndexed { x, bit ->
            if (bit == '1') drawRect(color, Offset(x * unit, y * unit), Size(unit + .2f, unit + .2f))
        } }
    }
}

// Only the needle reads the real session's smoothed waveform energy. No dB scale or fake stereo.
@Composable
internal fun AnalogMeter(energy: () -> Float?) {
    // The Android Visualizer provides one relative signal, not calibrated dB
    // or independent L/R channels. The needle is absent without a real sample.
    val lampType = LocalDesign.current.arrangement
    val ink = Color(0xFF392C22)
    Box(Modifier.fillMaxSize().background(Color(0xFF1B1917)).padding(4.dp)
        .background(Color.Black, RoundedCornerShape(8.dp)).padding(3.dp)
        .clip(RoundedCornerShape(6.dp)).semantics { contentDescription = "Nível relativo do sinal de áudio" }
        .drawWithCache {
            val lamp = Brush.radialGradient(when (lampType) {
                1 -> listOf(Color.White, Color(0xFFB4D4E5), Color(0xFF7194A8))
                2 -> listOf(Color(0xFFE5FFEB), Color(0xFF89DEB3), Color(0xFF528576))
                else -> listOf(Color(0xFFFFE9BB), Color(0xFFEAC48B), Color(0xFFA57345))
            },
                Offset(size.width * .5f, size.height * .75f), (size.maxDimension * .72f).coerceAtLeast(1f))
            val glaze = Brush.verticalGradient(0f to Color.Black.copy(.54f),
                .09f to Color.Black.copy(.03f), .41f to Color.White.copy(.085f),
                .415f to Color.Transparent, .95f to Color.Transparent, 1f to ink.copy(.42f))
            val pivot = Offset(size.width * .5f, size.height * .94f)
            val radius = minOf(size.width * .51f, size.height * .84f)
            val heavy = Path()
            val minor = Path()
            val hot = Path()
            val step = 1.dp.toPx()
            for (i in 0..40) {
                val t = Math.toRadians(-65.0 + i * 3.25)
                val dx = sin(t).toFloat() * radius
                val dy = -cos(t).toFloat() * radius
                val cut = if (i % 5 == 0) .84f else .93f
                val marks = if (i > 32) hot else if (i % 5 == 0) heavy else minor
                marks.moveTo(pivot.x + dx, pivot.y + dy)
                marks.lineTo(pivot.x + dx * cut, pivot.y + dy * cut)
            }
            val copper = Color(0xFFA12D21)
            val dial = pivot - Offset(radius, radius)
            val face = Size(2f * radius, 2f * radius)
            val hub = Brush.linearGradient(listOf(Color.Black, Color(0xFF977246), ink),
                pivot - Offset(7 * step, 7 * step), pivot + Offset(7 * step, 7 * step))
            onDrawWithContent {
                drawRect(lamp)
                drawPath(heavy, ink, style = Stroke(1.6f * step))
                drawPath(minor, ink, style = Stroke(.85f * step))
                drawPath(hot, copper, style = Stroke(1.5f * step))
                drawArc(ink, 205f, 104f, false, dial, face, style = Stroke(step))
                drawArc(copper, 309f, 26f, false, dial, face, style = Stroke(3 * step))
                drawContent()
                drawCircle(ink, 10 * step, pivot)
                drawCircle(hub, 7 * step, pivot)
                drawCircle(Color.Black, 2 * step, pivot)
                drawRect(glaze)
            }
        }) {
        Canvas(Modifier.fillMaxSize()) {
            val level = energy() ?: return@Canvas
            val pivot = Offset(size.width * .5f, size.height * .94f)
            val radius = minOf(size.width * .51f, size.height * .84f)
            rotate(-65f + level.coerceIn(0f, 1f) * 130f, pivot) {
                drawLine(Color.Black.copy(.23f), pivot, pivot + Offset(4.dp.toPx(), -radius * .94f), 2.dp.toPx())
                drawLine(Color(0xFF9C2316), pivot, pivot - Offset(0f, radius * .96f), 1.8.dp.toPx())
            }
        }
    }
}
