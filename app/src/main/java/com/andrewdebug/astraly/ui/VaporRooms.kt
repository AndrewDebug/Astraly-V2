package com.andrewdebug.astraly.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.dp

internal val Lagoon = Color(0xFF9BEEE0)
internal val Coral = Color(0xFFFFAFCA)
internal val Midnight = Color(0xFF191329)
internal enum class Room { ATRIUM, ARCHIVE, POOL, ORACLE, THEATRE }

internal val Portal = GenericShape { size, _ ->
    val r = minOf(size.width / 2, size.height * .48f)
    moveTo(0f, size.height)
    lineTo(0f, r)
    cubicTo(0f, r * .44f, size.width * .22f, 0f, size.width * .5f, 0f)
    cubicTo(size.width * .78f, 0f, size.width, r * .44f, size.width, r)
    lineTo(size.width, size.height)
    close()
}

// A small stage set for each destination. Draw the architectural silhouettes
// once at the surface's own resolution, without a background bitmap.
internal fun Modifier.loggia(room: Room, dim: Boolean = false) = composed {
    val look = LocalDesign.current
    landscape(room, dim, look.finish, look.detail, look.arrangement)
}

private fun Modifier.landscape(room: Room, dim: Boolean, skyTone: Int, light: Int, view: Int) =
    clipToBounds().drawWithCache {
    val Lagoon = when (light) { 1 -> Color(0xFFE69DFF); 2 -> Color(0xFFFFDA7B); else -> Lagoon }
    val Coral = when (skyTone) { 1 -> Color(0xFFFF906C); 2 -> Color(0xFF91C7FF); else -> Coral }
    val w = size.width
    val h = size.height
    val unit = minOf(w, h * 1.5f) * when (view) { 1 -> .73f; 2 -> 1.23f; else -> 1f }
    val floorY = when (room) {
        Room.POOL -> h * .59f
        Room.THEATRE -> h * .82f
        else -> h * .71f
    }
    val originalStone = when (room) {
        Room.ATRIUM -> Color(0xFF9483F5)
        Room.ARCHIVE -> Color(0xFF9D8ACE)
        Room.POOL -> Color(0xFF6EBADE)
        Room.ORACLE -> Color(0xFFB976AE)
        Room.THEATRE -> Color(0xFF936FE5)
    }
    val stone = when (skyTone) {
        1 -> lerp(originalStone, Color(0xFFE85C7B), .61f)
        2 -> lerp(originalStone, Color(0xFF315BF4), .67f)
        else -> originalStone
    }
    val sky = Brush.verticalGradient(0f to Color(0xFF201544), .42f to stone.copy(alpha = .78f),
        .68f to Coral, 1f to Midnight)
    val pool = Brush.verticalGradient(listOf(Color(0xFF766BCC), Color(0xFF362F81), Midnight), floorY, h)
    val marble = Brush.horizontalGradient(listOf(Color(0xFF544479), stone, Coral, Color(0xFF534181)))
    // Keep a single sculptural focus above the waterline. The other
    // architecture is built in scene coordinates, so a tall lyric panel
    // and a wide sleeve keep the same proportions.
    val subject = when (room) {
        Room.ARCHIVE -> Offset(w * .27f, floorY - unit * .33f)
        Room.ORACLE -> Offset(w * .71f, floorY - unit * .32f)
        Room.POOL -> Offset(w * .72f, floorY - unit * .18f)
        Room.ATRIUM -> Offset(w * .68f, floorY - unit * .42f)
        Room.THEATRE -> Offset(w * .5f, h * .37f)
    }
    val side = when (room) {
        Room.ARCHIVE -> unit * .42f
        Room.POOL -> unit * .39f
        Room.ORACLE -> unit * .46f
        Room.ATRIUM -> unit * .31f
        Room.THEATRE -> unit * .68f
    }
    val backlight = Brush.radialGradient(listOf(Coral.copy(.6f), stone.copy(.22f), Color.Transparent),
        subject, (side * .95f).coerceAtLeast(1f))
    val hanging = Path().apply {
        for (strand in 0..8) {
            val x = w * (.065f + strand * .025f)
            val y = floorY * (.34f - strand * .023f)
            moveTo(x, 0f); lineTo(x, y)
            moveTo(w - x, 0f); lineTo(w - x, y)
        }
    }
    val crown = Path().apply {
        val center = Offset(w * .5f, h * .34f)
        for (hoop in 0..3) {
            val r = unit * (.39f + .034f * hoop)
            addOval(Rect(center, r))
        }
    }
    val aqueduct = Path().apply {
        fillType = PathFillType.EvenOdd
        val level = floorY - unit * .32f
        addRect(Rect(-2f, level, w + 2f, floorY))
        for (bay in 0..4) {
            val x = w * (.016f + bay * .2f)
            val a = w * .168f
            moveTo(x, floorY)
            lineTo(x, level + unit * .15f)
            cubicTo(x, level + unit * .04f, x + a, level + unit * .04f, x + a, level + unit * .15f)
            lineTo(x + a, floorY)
            close()
        }
    }
    val stairs = Path().apply {
        moveTo(0f, 0f)
        for (s in 1..9) {
            lineTo((s - 1) * unit * .055f, -s * unit * .033f)
            lineTo(s * unit * .055f, -s * unit * .033f)
        }
        lineTo(unit * .495f, 0f)
        close()
    }
    val ripples = Path().apply {
        for (i in 0..20) {
            val y = floorY + (h - floorY) * i * i / 441f
            val x = w * (.49f + .015f * ((i * 7) % 9))
            moveTo(x, y)
            lineTo(w * (.80f + .021f * ((i * 5) % 7)), y)
        }
    }
    val silhouette = Color(0xFF302053)
    val shade = Brush.verticalGradient(0f to Midnight.copy(.35f), .42f to Color.Transparent, 1f to Midnight)
    onDrawBehind {
        drawRect(sky)
        drawRect(backlight)
        val hairline = 1.dp.toPx()
        if (room == Room.THEATRE) {
            drawPath(crown, Lagoon.copy(.54f), style = Stroke(hairline))
            drawPath(hanging, Coral.copy(.8f), style = Stroke(hairline))
        } else {
            drawPath(aqueduct, marble)
            drawPath(aqueduct, silhouette.copy(.68f))
        }
        if (room == Room.ORACLE || room == Room.POOL || room == Room.ATRIUM) {
            translate(w * .02f, floorY) {
                drawPath(stairs, silhouette)
                drawPath(stairs, Coral.copy(.8f), style = Stroke(hairline))
            }
        }
        // No continuous bitmap capture. The same paths form the reflection.
        drawRelief(room, subject, side)

        if (room == Room.ARCHIVE || room == Room.THEATRE) {
            translate(w * 1.06f, floorY - unit * .12f) {
                scale(-.78f, -.78f, Offset.Zero) { drawPath(stairs, marble) }
            }
        }
        drawRect(pool, Offset(0f, floorY), Size(w, h - floorY))
        if (room == Room.POOL || room == Room.ARCHIVE) {
            val water = Offset(subject.x, floorY)
            clipRect(top = floorY) {
                scale(1f, -.63f, water) { drawRelief(room, subject, side, .23f) }
            }
        }
        drawPath(ripples, Lagoon.copy(.49f), style = Stroke(hairline))
        // Fluted columns frame the content plane.
        for (i in 0..1) {
            val x = if (i == 0) -.02f * w else .94f * w
            val col = .081f * w
            val base = if (i == 1) h * .91f else h * .86f
            val height = if (room == Room.ORACLE) base * .48f else base
            drawRect(silhouette, Offset(x, base - height), Size(col, height))
            for (flute in 0 until 6) {
                val left = x + flute * col / 6f
                drawLine(stone.copy(.74f), Offset(left, base - height), Offset(left, base), col / 18f)
            }
            drawRect(stone, Offset(x - col * .16f, base), Size(col * 1.32f, unit * .018f))
            drawRect(Coral, Offset(x - col * .25f, base + unit * .018f), Size(col * 1.5f, unit * .011f))
        }
        drawRect(shade)
        if (dim) drawRect(Midnight.copy(.61f))
    }
}

internal fun Modifier.windowFrame() = shadow(4.dp).background(Midnight)
    .borderLine().padding(4.dp).background(Color(0xFF241C43))

private fun Modifier.borderLine() = drawWithCache {
    val stroke = 1.dp.toPx()
    onDrawBehind {
        drawRect(Lagoon, style = Stroke(stroke * 2))
        drawLine(Coral, Offset(0f, size.height - stroke * 2),
            Offset(size.width, size.height - stroke * 2), stroke * 2)
        drawLine(Coral, Offset(size.width - stroke * 2, 0f),
            Offset(size.width - stroke * 2, size.height), stroke * 2)
    }
}

@Composable
internal fun VaporWindow(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.windowFrame()) {
        Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Lagoon, Coral)))
            .padding(horizontal = 9.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            AstralyStar(Modifier.size(16.dp))
            Text(title, Modifier.weight(1f).padding(start = 8.dp), color = Midnight,
                style = MaterialTheme.typography.labelLarge)
        }
        content()
    }
}
