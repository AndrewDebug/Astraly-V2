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
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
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
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(.38f), Color.Transparent)), shape),
        contentAlignment = Alignment.Center) { content() }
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
    Canvas(Modifier.fillMaxSize().padding(6.dp).clip(RoundedCornerShape(6.dp))
        .semantics { contentDescription = "Nível relativo do sinal de áudio" }.drawWithCache {
            val lamp = Brush.radialGradient(listOf(Color(0xFFFFE5AD), Color(0xFFB68850)),
                Offset(size.width * .5f, size.height), size.width * .64f)
            onDrawBehind { drawRect(lamp) }
        }) {
        val pivot = Offset(center.x, size.height * .93f)
        val radius = minOf(size.width * .53f, size.height * .85f)
        val ink = Color(0xFF392C22)
        repeat(41) { i ->
            rotate(-65f + i * 3.25f, pivot) {
                val len = if (i % 5 == 0) .15f else .068f
                drawLine(if (i >= 33) Color(0xFFA12D21) else ink,
                    pivot - Offset(0f, radius), pivot - Offset(0f, radius * (1f - len)),
                    if (i % 5 == 0) 2.dp.toPx() else 1.dp.toPx())
            }
        }
        energy()?.let { level ->
            rotate(-65f + level.coerceIn(0f, 1f) * 130f, pivot) {
                drawLine(Color.Black.copy(.25f), pivot, pivot + Offset(4.dp.toPx(), -radius * .94f), 2.dp.toPx())
                drawLine(Color(0xFF9C2316), pivot, pivot - Offset(0f, radius * .96f), 2.dp.toPx())
            }
        }
        drawCircle(ink, 10.dp.toPx(), pivot)
        drawCircle(Color(0xFF77634C), 4.dp.toPx(), pivot)
    }
}

internal fun Modifier.sunset() = drawWithCache {
    val sky = Brush.verticalGradient(listOf(Color(0xFF151231), Color(0xFF512263), Color(0xFF101126)))
    val neon = Brush.verticalGradient(listOf(Color(0xFFFFB578), Color(0xFFE659BC)), 0f, size.height * .7f)
    val r = minOf(size.width * .27f, size.height * .46f)
    val sun = Offset(size.width * .75f, size.height * .51f)
    val horizon = size.height * .67f
    val grid = Path()
    for (x in -6..6) {
        grid.moveTo(sun.x, horizon)
        grid.lineTo(sun.x + x * size.width * .18f, size.height)
    }
    for (n in 0..5) {
        val y = horizon + (size.height - horizon) * n * n / 25f
        grid.moveTo(0f, y)
        grid.lineTo(size.width, y)
    }
    onDrawBehind {
        drawRect(sky)
        drawCircle(neon, r, sun)
        for (n in 0..4) {
            val y = sun.y + (n - 2) * r * .13f
            drawLine(Color(0xFF472059), Offset(sun.x - r, y), Offset(sun.x + r, y), (1 + n).dp.toPx())
        }
        drawRect(Color(0xFF151230), Offset(0f, horizon), Size(size.width, size.height - horizon))
        drawPath(grid, Color(0xFF85EDFF).copy(.45f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
    }
}
