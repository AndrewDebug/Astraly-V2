package com.andrewdebug.astraly.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.Motion

internal val Manila = Color(0xFFEBDCB8)
internal val Carbon = Color(0xFF251F1A)
internal val Phosphor = Color(0xFFFFD68D)
internal val Lcd = Color(0xFFB6DF88)
internal val LcdInk = Color(0xFF102A1D)

// The grain and machined side rails are stable in object space. No noise texture
// allocation, screen capture or per-frame path generation.
internal fun Modifier.rack() = composed {
    val look = LocalDesign.current
    chassis(look.finish, look.detail)
}

private fun Modifier.chassis(finish: Int, wood: Int) = drawWithCache {
    val anodised = when (finish) {
        1 -> Brush.horizontalGradient(listOf(Color(0xFF19232D), Color(0xFF475464), Color(0xFF222D3A), Color(0xFF354354)))
        2 -> Brush.horizontalGradient(listOf(Color(0xFF372C22), Color(0xFF55402C), Color(0xFF281B16), Color(0xFF45362A)))
        else -> Brush.horizontalGradient(0f to Color(0xFF393630), .06f to Color(0xFF292827),
        .34f to Color(0xFF3B3936), .72f to Color(0xFF211F1E), 1f to Color(0xFF343331))
    }
    val shade = Brush.verticalGradient(0f to Color.White.copy(.12f), .11f to Color.Transparent,
        .92f to Color.Black.copy(.13f), 1f to Color.Black.copy(.40f))
    val rail = when (wood) { 1 -> 4.dp; 2 -> 8.dp; else -> 6.dp }.toPx()
    val grainLight = when (wood) { 1 -> Color(0xFF514948); 2 -> Color(0xFFE7B985); else -> Color(0xFF8C5835) }
    val grainDark = when (wood) { 1 -> Color(0xFF251F20); 2 -> Color(0xFF996441); else -> Color(0xFF6C3C21) }
    val edge = Brush.horizontalGradient(0f to Color(0xFF362118), .28f to grainLight,
        .48f to grainDark, .9f to Color(0xFF3E2115), 1f to Color.Black, startX = 0f, endX = rail)
    val grain = Path()
    var y = 2f
    while (y < size.height) {
        val x = size.width * ((y.toInt() * 37) % 23) / 23f
        grain.moveTo(x * .58f, y)
        grain.lineTo(x * .32f + size.width * .68f, y)
        y += 2f + (y.toInt() % 3)
    }
    onDrawBehind {
        drawRect(anodised)
        drawPath(grain, Color.White.copy(.038f), style = Stroke(1f))
        drawRect(shade)
        drawRect(edge, size = Size(rail, size.height))
        scale(-1f, 1f) { drawRect(edge, size = Size(rail, size.height)) }
        drawLine(Color(0xFF999284), Offset(rail, 0f), Offset(size.width - rail, 0f), 2f)
        drawLine(Color.Black, Offset(0f, size.height), Offset(size.width, size.height), 3.dp.toPx())
    }
}

internal fun Modifier.inspectionGlass() = drawWithCache {
    val glass = Brush.linearGradient(0f to Color.White.copy(.12f), .34f to Color.White.copy(.026f),
        .35f to Color.Transparent, .81f to Color.Transparent, 1f to Color.White.copy(.075f))
    val shade = Brush.verticalGradient(0f to Color.Black.copy(.48f), .12f to Color.Transparent,
        .97f to Color.Transparent, 1f to Color.White.copy(.19f))
    onDrawWithContent {
        drawRect(Color(0xFF0D0E0C))
        drawRect(shade)
        drawContent()
        drawRect(glass)
    }
}

@Composable
internal fun Pilot(on: Boolean, modifier: Modifier = Modifier) {
    val lamp = instrumentLight()
    Canvas(modifier.size(14.dp)) {
        val r = size.minDimension * .24f
        if (on && r > 0f) drawCircle(Brush.radialGradient(listOf(
            lamp.copy(.67f), Color.Transparent), center, 2f * r), 2f * r)
        drawCircle(Color.Black, r * 1.22f)
        drawCircle(if (on) lamp else Color(0xFF554E3D), r)
        drawCircle(Color.White.copy(if (on) .95f else .24f), r * .36f, center - Offset(r * .24f, r * .32f))
    }
}

@Composable
internal fun SelectorButton(selected: Boolean, action: (() -> Unit)?, modifier: Modifier = Modifier,
    role: Role = Role.Button, content: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val depth by animateDpAsState(if (pressed || selected) 1.dp else 4.dp,
        tween(if (LocalMotion.current == Motion.NORMAL) 85 else 0), label = "Seletor")
    val tick = playerTick()
    val switch = if (action == null) Modifier else Modifier.clickable(interaction, null, role = role) {
        tick()
        action()
    }
    Column(modifier.heightIn(min = 52.dp).semantics {
        if (role == Role.Tab || role == Role.RadioButton) this.selected = selected
        if (action == null) disabled()
    }.then(switch).padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Pilot(selected)
        Box(Modifier.fillMaxWidth().background(Color.Black, RoundedCornerShape(4.dp))
            .padding(start = 2.dp, end = 2.dp, top = 5.dp - depth, bottom = depth)
            .background(Brush.verticalGradient(listOf(Color(0xFFAAA79F), Color(0xFFE2DCCF),
                Color(0xFFA5A198), Color(0xFF6B6966))), RoundedCornerShape(2.dp))
            .heightIn(min = 34.dp).padding(4.dp), Alignment.Center) {
            CompositionLocalProvider(LocalContentColor provides Color(0xFF171718)) { content() }
        }
    }
}

@Composable
internal fun instrumentLight() = when (LocalDesign.current.arrangement) {
    1 -> Color(0xFFB6E3FF)
    2 -> Color(0xFF9AFAC5)
    else -> Phosphor
}

@Composable
internal fun displayStock() = when (LocalDesign.current.finish) {
    1 -> Color(0xFFB2E4F1)
    2 -> Color(0xFFEDC374)
    else -> Lcd
}

internal fun Modifier.lcdFrame() = composed { displayFrame(displayStock(), LocalDesign.current.detail) }

private fun Modifier.displayFrame(screen: Color, matrix: Int) = clip(RoundedCornerShape(5.dp))
    .background(Brush.verticalGradient(listOf(Color(0xFF777D69), Color(0xFF343C37), Color(0xFF919687))))
    .padding(3.dp).background(Color.Black).padding(4.dp).background(screen)
    .drawWithCache {
        val grid = Path()
        val step = 3.dp.toPx().coerceAtLeast(3f)
        var x = step
        while (matrix != 2 && x < size.width) { grid.moveTo(x, 0f); grid.lineTo(x, size.height); x += step }
        var y = step
        while (y < size.height) { grid.moveTo(0f, y); grid.lineTo(size.width, y); y += step }
        val shadow = Brush.verticalGradient(listOf(Color.Black.copy(.22f), Color.Transparent), endY = 6.dp.toPx())
        onDrawBehind {
            drawPath(grid, LcdInk.copy(if (matrix == 2) .16f else .052f), style = Stroke(1f))
            drawRect(shadow)
        }
    }

@Composable
internal fun LcdPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val Lcd = displayStock()
    val colors = MaterialTheme.colorScheme.copy(primary = LcdInk, onPrimary = Lcd, onSurface = LcdInk,
        onSurfaceVariant = Color(0xFF244134), secondary = LcdInk, surface = Lcd, background = Lcd,
        onBackground = LcdInk, primaryContainer = LcdInk, onPrimaryContainer = Lcd)
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalContentColor provides LcdInk) {
            Column(modifier.lcdFrame().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
        }
    }
}

internal fun Modifier.paperStrip(index: Int = 0) = composed { stockLabel(index, LocalDesign.current.detail) }

private fun Modifier.stockLabel(index: Int, paper: Int) = drawWithCache {
    val stock = when (paper) {
        1 -> Brush.horizontalGradient(listOf(Color(0xFFDAD6BF), Color(0xFFFFFBED), Color(0xFFD1CBB8)))
        2 -> Brush.horizontalGradient(listOf(Color(0xFFA4BDD1), Color(0xFFD3E3EC), Color(0xFFA6C4D9)))
        else -> Brush.horizontalGradient(listOf(Color(0xFFBDB093), Manila, Color(0xFFF3EAD3),
        Color(0xFFD8C8A9), Color(0xFFAE9F84)))
    }
    val ink = when (index.mod(4)) {
        0 -> Color(0xFFB53C19)
        1 -> Color(0xFF236359)
        2 -> Color(0xFFAB6A13)
        else -> Color(0xFF424C76)
    }
    val stripe = 4.dp.toPx()
    val ribs = Path()
    for (i in 1..6) {
        val x = size.width - i * 2.dp.toPx()
        ribs.moveTo(x, 0f); ribs.lineTo(x, size.height)
    }
    onDrawBehind {
        drawRect(stock)
        if (paper == 2) {
            val pitch = 9.dp.toPx()
            for (i in 1..(size.height / pitch).toInt()) {
                drawLine(Color(0x33173662), Offset(0f, i * pitch), Offset(size.width, i * pitch), 1f)
            }
        }
        drawRect(ink, Offset(stripe, 0f), Size(stripe * 1.7f, size.height))
        drawRect(ink, Offset(stripe * 3.2f, 0f), Size(stripe * .46f, size.height))
        drawPath(ribs, Color.Black.copy(.16f), style = Stroke(1.dp.toPx()))
        drawLine(Color.White.copy(.8f), Offset.Zero, Offset(size.width, 0f), 2.dp.toPx())
        drawLine(Color.Black.copy(.45f), Offset(0f, size.height), Offset(size.width, size.height), 3.dp.toPx())
    }
}

@Composable
internal fun TapeSpine(title: String, subtitle: String?, index: Int, modifier: Modifier,
    selected: Boolean = false, stamp: @Composable () -> Unit = {}) {
    val inset by animateDpAsState(if (selected) 0.dp else 9.dp,
        tween(if (LocalMotion.current == Motion.NORMAL) 155 else 0), label = "Retirar fita")
    Row(modifier.padding(start = inset, bottom = 3.dp)
        .background(Color(0xFF090908), RoundedCornerShape(4.dp)).padding(3.dp)
        .clip(RoundedCornerShape(2.dp)).paperStrip(index).heightIn(min = 50.dp)
        .padding(start = 20.dp, top = 6.dp, bottom = 6.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        CompositionLocalProvider(LocalContentColor provides Carbon) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Carbon, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!subtitle.isNullOrEmpty()) Text(subtitle, color = Carbon.copy(.82f),
                    style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            stamp()
        }
    }
}
