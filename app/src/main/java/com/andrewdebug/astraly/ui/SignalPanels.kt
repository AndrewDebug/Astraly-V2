package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.ui.Identity.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.roundToInt

// This is a plot of the requested response at the device's band centres,
// independent of the live Visualizer. All geometries share the same zero line.
@Composable
internal fun ResponsePlot(levels: List<Float>, index: Int, description: String, select: (Int) -> Unit) {
    if (levels.isEmpty()) return
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val paper = when (ui) {
        HIFI -> Modifier.inspectionGlass()
        CASSETTE -> Modifier.fascia(false)
        PIXEL -> Modifier.lcdFrame()
        MONOLITH -> Modifier
        VAPOR -> Modifier.windowFrame()
        else -> Modifier.background(c.surfaceContainer, MaterialTheme.shapes.large)
    }
    val ink = when (ui) {
        HIFI -> Phosphor
        PIXEL -> LcdInk
        else -> c.primary
    }
    val lastSelect by rememberUpdatedState(select)
    Canvas(Modifier.padding(horizontal = LocalSpacing.current.gutter).fillMaxWidth().height(135.dp).then(paper)
        .semantics {
            contentDescription = description
            if (levels.size > 1) {
                progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..levels.lastIndex.toFloat(), levels.size - 2)
                setProgress { lastSelect(it.roundToInt().coerceIn(levels.indices)); true }
            }
        }.instrumentKeys(levels.size > 1, step = { lastSelect((index + it).coerceIn(levels.indices)) })
        .pointerInput(levels.size) {
            detectTapGestures {
                lastSelect((it.x / size.width.coerceAtLeast(1) * levels.size).toInt().coerceIn(levels.indices))
            }
        }) {
        val step = size.width / levels.size
        val unit = size.height / 30f
        val stroke = 1.dp.toPx()
        val path = Path()
        for (line in -2..2) {
            val y = center.y - line * unit * 6f
            drawLine(ink.copy(if (line == 0) .48f else .16f), Offset(0f, y), Offset(size.width, y), stroke)
        }
        for (i in levels.indices) {
            val x = step * (i + .5f)
            val y = center.y - unit * levels[i]
            val on = i == index
            val pigment = ink.copy(if (on) 1f else .68f)
            val r = minOf(step * .34f, 12.dp.toPx())
            if (on) drawRect(ink.copy(.085f), Offset(step * i, 0f), Size(step, size.height))
            when (ui) {
                CASSETTE, HIFI -> {
                    drawLine(Color.Black, Offset(x, unit), Offset(x, size.height - unit), 5.dp.toPx(), StrokeCap.Round)
                    val knob = Brush.verticalGradient(listOf(Color(0xFF63605C), Color(0xFFE8E4D9),
                        Color(0xFF999892), Color(0xFF433F38)), y - 7 * stroke, y + 7 * stroke)
                    drawRect(knob, Offset(x - r, y - 7 * stroke), Size(2 * r, 14 * stroke))
                    drawLine(if (on) ink else Carbon, Offset(x - r, y), Offset(x + r, y), 3 * stroke)
                    if (on) drawCircle(ink, 2 * stroke, Offset(x, size.height - 5 * stroke))
                }
                PIXEL -> {
                    val db = levels[i].roundToInt()
                    for (n in minOf(db, 0)..maxOf(0, db)) {
                        drawRect(pigment, Offset(x - r, center.y - unit * (n + .36f)), Size(r * 2, unit * .76f))
                    }
                    if (on) drawRect(ink, Offset(x - r, 0f), Size(r * 2, unit))
                }
                MOSAIC -> {
                    val top = minOf(y, center.y)
                    val height = kotlin.math.abs(y - center.y).coerceAtLeast(3 * stroke)
                    drawRoundRect(if (on) ink else c.secondary, Offset(x - r, top), Size(r * 2, height),
                        androidx.compose.ui.geometry.CornerRadius(minOf(r, height / 2)))
                }
                MONOLITH -> {
                    drawLine(ink.copy(.35f), Offset(x, center.y), Offset(x, y), 1.5f * stroke)
                    drawLine(ink, Offset(x - r * .72f, y), Offset(x + r * .72f, y), if (on) 5 * stroke else 2 * stroke)
                }
                else -> {
                    val p = Offset(x, y)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    drawCircle(pigment, minOf(r, if (on) 6 * stroke else 3 * stroke), p)
                }
            }
        }
        if (ui == VAPOR) translate(0f, stroke * 4f) { drawPath(path, Lagoon.copy(.7f), style = Stroke(2 * stroke)) }
        if (ui == AURORA || ui == NEBULA || ui == VAPOR) drawPath(path, ink, style = Stroke(2 * stroke))
        if (ui == AURORA) {
            path.lineTo(size.width - step * .5f, size.height)
            path.lineTo(step * .5f, size.height)
            path.close()
            drawPath(path, Brush.verticalGradient(listOf(ink.copy(.35f), Color.Transparent)))
        }
    }
}

@Composable
internal fun PresetFace(name: String, detail: String, active: Boolean, apply: () -> Unit,
    curve: @Composable () -> Unit, buttons: @Composable RowScope.() -> Unit) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val edge = Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter, vertical = 4.dp)
        .clickable(role = Role.RadioButton, onClick = apply).semantics { selected = active }
    val caption: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.padding(7.dp)) {
            Text(name, style = if (ui == AURORA || ui == VAPOR) MaterialTheme.typography.titleLarge
                else MaterialTheme.typography.titleMedium, color = if (active) c.primary else c.onSurface)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
    }
    when (ui) {
        DISC, LUMEN, MOSAIC, VAPOR -> Column(edge.housing().padding(6.dp)) {
            caption(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                curve()
                Spacer(Modifier.weight(1f))
                buttons()
            }
        }
        HIFI, PIXEL -> Column(edge.housing().padding(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (ui == HIFI) Pilot(active) else DotSymbol(if (active) Sprite.RIGHT else Sprite.SOUND)
                caption(Modifier.weight(1f))
                curve()
            }
            Row(Modifier.fillMaxWidth(), Arrangement.End, verticalAlignment = Alignment.CenterVertically, content = buttons)
        }
        CASSETTE -> Column(edge) {
            TapeSpine(name, detail, name.hashCode(), Modifier.fillMaxWidth(), active) {
                if (active) Icon(Icons.Rounded.Check, "Em uso")
            }
            Row(Modifier.fillMaxWidth().fascia(false).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                curve()
                Spacer(Modifier.weight(1f))
                buttons()
            }
        }
        MONOLITH, AURORA -> Column(edge) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (ui == AURORA) curve()
                caption(Modifier.weight(1f))
                if (ui == MONOLITH) curve()
            }
            Row(Modifier.fillMaxWidth(), Arrangement.End, content = buttons)
            HorizontalDivider(color = if (active) c.primary else c.outlineVariant)
        }
        NEBULA -> Row(edge.background(if (active) c.primaryContainer else Color.Transparent),
            verticalAlignment = Alignment.CenterVertically) {
            curve()
            caption(Modifier.weight(1f))
            buttons()
        }
    }
}

// Keep the six original FFT / waveform renderers in one place. Change the
// instrument they occupy and how its display and selectors are reached.
// Format the exact same whitelisted strings used by the technical report.
// Unstructured lines (including errors) stay intact.
@Composable
internal fun SignalReadout(text: String) {
    val ui = LocalIdentity.current
    if (ui == NEBULA) {
        AudioNote(text)
        return
    }
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val rows = remember(text) { text.lines().map { it.substringBefore(" · ", "") to it.substringAfter(" · ") } }
    @Composable fun pair(index: Int, bounds: Modifier) {
        val (label, value) = rows[index]
        val surface = when (ui) {
            CASSETTE -> bounds.paperStrip(index).padding(horizontal = 16.dp, vertical = 9.dp)
            MOSAIC -> bounds.background(if (index % 3 == 0) c.primaryContainer else c.surfaceContainerHighest,
                MaterialTheme.shapes.medium).padding(10.dp)
            VAPOR -> bounds.windowFrame().padding(11.dp)
            else -> bounds.padding(vertical = 6.dp)
        }
        val ink = when (ui) {
            CASSETTE -> Carbon
            HIFI -> Phosphor
            PIXEL -> Lcd
            VAPOR -> Lagoon
            else -> c.onSurface
        }
        if (ui == MONOLITH && label.isNotEmpty()) {
            Row(surface, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(label, Modifier.weight(.4f), style = type.labelLarge, color = c.onSurfaceVariant)
                Text(value, Modifier.weight(.6f), style = type.bodyMedium,
                    textAlign = TextAlign.End, fontFamily = FontFamily.Monospace)
            }
            HorizontalDivider(color = c.outlineVariant)
        } else Column(surface, Arrangement.spacedBy(3.dp)) {
            if (label.isNotEmpty()) {
                if (ui == PIXEL) DotLabel(label, Modifier.background(Lcd).padding(horizontal = 5.dp),
                    color = LcdInk, scale = 1.4.sp)
                else Text(if (ui == HIFI) label.uppercase() else label,
                    color = if (ui == VAPOR) Coral else ink.copy(.84f), style = type.labelMedium)
            }
            Text(value, color = ink, style = when (ui) {
                AURORA -> type.titleLarge
                HIFI, PIXEL -> type.labelLarge
                MOSAIC, VAPOR -> type.titleMedium
                else -> type.bodyMedium
            })
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp)) {
        val two = ui == MOSAIC && maxWidth >= 292.dp * LocalDensity.current.fontScale
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(5.dp)) {
            for (i in rows.indices step (if (two) 2 else 1)) {
                if (two && i < rows.lastIndex) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(5.dp)) {
                    pair(i, Modifier.weight(1.1f))
                    pair(i + 1, Modifier.weight(1f))
                } else pair(i, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
internal fun LabStage(
    full: Boolean, heading: @Composable () -> Unit, display: @Composable () -> Unit,
    modes: @Composable () -> Unit, keys: @Composable () -> Unit
) {
    val ui = LocalIdentity.current
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(horizontal = 10.dp, vertical = 5.dp), Alignment.Center) {
        val stack = Modifier.widthIn(max = 900.dp).fillMaxSize()
        val screen: @Composable (Modifier) -> Unit = { bounds ->
            val outfit = if (full) Modifier else when (ui) {
                PIXEL -> Modifier.border(2.dp, Lcd).padding(6.dp)
                HIFI -> Modifier.rack().padding(12.dp).inspectionGlass()
                CASSETTE -> Modifier.fascia(false).padding(8.dp).inspectionGlass()
                VAPOR -> Modifier.loggia(Room.POOL, dim = true).padding(8.dp).windowFrame()
                MONOLITH -> Modifier
                MOSAIC -> Modifier.clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainer)
                else -> Modifier
            }
            Box(bounds.then(outfit), Alignment.Center) { display() }
        }
        if (!full && maxWidth >= 502.dp && maxWidth > maxHeight) {
            Row(stack, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                screen(Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.width(278.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                    heading(); modes(); keys()
                }
            }
        } else if (!full && (maxHeight < 336.dp || maxHeight < 435.dp && LocalDensity.current.fontScale > 1.4f)) {
            // Very short multi-window viewports still have space for a real signal and controls.
            Column(stack, horizontalAlignment = Alignment.CenterHorizontally) {
                screen(Modifier.fillMaxWidth().height(this@BoxWithConstraints.maxHeight * .42f))
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                    heading()
                    modes()
                    keys()
                }
            }
        } else Column(stack, horizontalAlignment = Alignment.CenterHorizontally) {
            if (full) {
                heading()
                screen(Modifier.weight(1f).fillMaxWidth())
            } else when (ui) {
                AURORA -> {
                    screen(Modifier.weight(1f).fillMaxWidth())
                    heading(); keys(); modes()
                }
                PIXEL, MONOLITH -> {
                    heading(); modes()
                    screen(Modifier.weight(1f).fillMaxWidth())
                    keys()
                }
                HIFI -> {
                    heading()
                    screen(Modifier.weight(1f).fillMaxWidth())
                    Row(Modifier.fillMaxWidth().rack().padding(horizontal = 12.dp)) { modes() }
                    keys()
                }
                CASSETTE -> {
                    modes()
                    screen(Modifier.weight(1f).fillMaxWidth())
                    Box(Modifier.fillMaxWidth().fascia(false)) { heading() }
                    keys()
                }
                MOSAIC -> {
                    heading()
                    screen(Modifier.weight(1f).fillMaxWidth())
                    Box(Modifier.fillMaxWidth().padding(vertical = 7.dp).housing()) { modes() }
                    keys()
                }
                VAPOR -> {
                    Box(Modifier.padding(end = 16.dp).windowFrame()) { heading() }
                    screen(Modifier.weight(1f).fillMaxWidth())
                    Column(Modifier.padding(start = 16.dp).windowFrame()) { modes(); keys() }
                }
                LUMEN, DISC, NEBULA -> {
                    heading()
                    screen(Modifier.weight(1f).fillMaxWidth())
                    modes(); keys()
                }
            }
        }
    }
}
