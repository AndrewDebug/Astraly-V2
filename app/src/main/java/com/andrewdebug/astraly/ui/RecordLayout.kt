package com.andrewdebug.astraly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.andrewdebug.astraly.ui.Identity.*

// One set of content slots for album, artist, playlist, queue, Home and gallery.
@Composable
internal fun RecordLayout(
    art: @Composable (Modifier) -> Unit,
    rotation: () -> Float = { 0f },
    expanded: Boolean = false,
    info: @Composable ColumnScope.() -> Unit
) {
    val ui = LocalIdentity.current
    val colors = MaterialTheme.colorScheme
    val panel = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
    val accent = colors.primary
    val surface = colors.surfaceContainerHigh
    val gap = Arrangement.spacedBy(6.dp)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        val side = minOf(244.dp, width * .7f)
        when (ui) {
            NEBULA -> Column(Modifier.fillMaxWidth(), gap, Alignment.CenterHorizontally) {
                art(Modifier.widthIn(max = 288.dp).fillMaxWidth(.7f).aspectRatio(1f))
                info()
            }
            AURORA -> Box(panel.background(Color(0xFF0A1015))) {
                // Extend the photograph into the type area without fixing the caption height.
                val depth = width * if (expanded) 1f else .76f
                Box(Modifier.fillMaxWidth().height(depth)) {
                    art(Modifier.fillMaxSize())
                    Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(
                        0f to Color.Transparent, .50f to Color.Transparent, 1f to Color(0xFF0A1015))))
                }
                Column(Modifier.fillMaxWidth().padding(top = depth * .79f)
                    .padding(horizontal = 18.dp).padding(bottom = 16.dp), gap) {
                    Spacer(Modifier.size(38.dp, 2.dp).background(accent))
                    info()
                }
            }
            MONOLITH -> Column(Modifier.fillMaxWidth(), gap) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    art(Modifier.size(minOf(if (expanded) 148.dp else 88.dp, width * .32f)))
                    Column(Modifier.weight(1f).padding(start = 18.dp), gap) {
                        if (expanded) Text("EM REPRODUÇÃO", style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant)
                        info()
                    }
                }
                HorizontalDivider(thickness = 2.dp, color = colors.onSurface)
            }
            MOSAIC -> Row(panel, horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                val tile = width * if (expanded) .51f else .42f
                art(Modifier.width(tile).height(tile * 1.20f))
                Column(Modifier.weight(1f), gap) {
                    Box(Modifier.fillMaxWidth().background(colors.primary, MaterialTheme.shapes.medium)
                        .padding(12.dp), Alignment.CenterStart) {
                        Icon(Icons.Rounded.Album, null, tint = colors.onPrimary)
                    }
                    Column(Modifier.fillMaxWidth().background(surface, MaterialTheme.shapes.medium)
                        .padding(10.dp), gap, content = info)
                }
            }
            CASSETTE -> Column(panel.fascia(false).padding(10.dp), gap) {
                Column(Modifier.fillMaxWidth().background(Color(0xFF191715)).padding(6.dp), gap) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        art(Modifier.size(minOf(72.dp, width * .24f)))
                        Column(Modifier.weight(1f).padding(start = 10.dp), gap, content = info)
                    }
                    Row(Modifier.fillMaxWidth().height(6.dp)) {
                        Spacer(Modifier.weight(4f).fillMaxHeight().background(Color(0xFFE3804D)))
                        Spacer(Modifier.weight(2f).fillMaxHeight().background(Color(0xFFEFBC74)))
                        Spacer(Modifier.weight(1f).fillMaxHeight().background(Color(0xFFEAD9BB)))
                    }
                }
                TapeWindow(rotation)
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Screw()
                    Text("ASTRALY   /   STEREO", style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant)
                    Screw()
                }
            }
            PIXEL -> Column(panel.background(Color(0xFF101F18)).border(2.dp, accent).padding(6.dp)
                .border(1.dp, accent.copy(.45f)), gap) {
                Row(Modifier.fillMaxWidth().background(accent).padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    CompositionLocalProvider(LocalContentColor provides colors.onPrimary) {
                        Text(if (expanded) "◆ FAIXA ATUAL" else "◆ ASTRALY", Modifier.weight(1f),
                            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        DigitalMark(Mark.NEXT, colors.onPrimary, Modifier.size(14.dp))
                    }
                }
                Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    art(Modifier.size(minOf(if (expanded) 118.dp else 78.dp, width * .31f)))
                    Column(Modifier.weight(1f).padding(start = 12.dp), gap, content = info)
                }
                Canvas(Modifier.fillMaxWidth().height(5.dp)) {
                    val step = 9.dp.toPx()
                    repeat((size.width / step).toInt()) { i ->
                        drawRect(accent.copy(.32f), Offset(i * step, 0f), Size(step * .7f, size.height))
                    }
                }
            }
            HIFI -> Column(panel.fascia(true).padding(10.dp), gap) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    art(Modifier.size(minOf(110.dp, width * .29f)))
                    Column(Modifier.weight(1f).padding(start = 10.dp)
                        .border(1.dp, Color(0xFF666155)).background(Color(0xFF100F0B))
                        .padding(12.dp), gap, content = info)
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Screw()
                    Canvas(Modifier.weight(1f).padding(horizontal = 12.dp).height(9.dp)) {
                        for (i in 0..60) {
                            val x = size.width * i / 60
                            drawLine(accent, Offset(x, 0f), Offset(x, if (i % 5 == 0) size.height else size.height * .4f))
                        }
                    }
                    Screw()
                }
            }
            VAPOR -> Column(panel.background(Color(0xFF151230))) {
                Box(Modifier.fillMaxWidth().sunset().padding(start = 22.dp, top = 16.dp, bottom = 20.dp)) {
                    val size = minOf(side, width * .5f)
                    Spacer(Modifier.offset(8.dp, 6.dp).size(size).rotate(-7f)
                        .background(Color(0xFF7BE4FA), MaterialTheme.shapes.large))
                    art(Modifier.size(size).rotate(-7f))
                }
                Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp, bottom = 16.dp)
                    .background(Color(0xFF302050), MaterialTheme.shapes.large).padding(12.dp),
                    gap, Alignment.End, content = info)
            }
        }
    }
}

@Composable
internal fun PixelStar() {
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(24.dp)) {
        val unit = size.width / 9f
        listOf(1,1,3,5,9,5,3,1,1).forEachIndexed { y, n ->
            drawRect(color, Offset((9 - n) / 2 * unit, y * unit), Size(n * unit, unit))
        }
    }
}

@Composable
private fun Screw() {
    Canvas(Modifier.size(10.dp)) {
        drawCircle(Color.Black)
        drawCircle(Color(0xFF676764), radius = size.minDimension * .39f)
        rotate(-32f) { drawLine(Color(0xFF191A1B), Offset(2f, center.y), Offset(size.width - 2f, center.y), 1.dp.toPx()) }
    }
}

internal val LocalWind = compositionLocalOf<() -> Float> { { .5f } }

@Composable
internal fun TapeWindow(rotation: () -> Float) {
    val wind = LocalWind.current
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(96.dp).background(Color(0xFF100F0E), CircleShape)) {
        val radius = minOf(size.height * .43f, size.width * .20f)
        val angle = rotation()
        val progress = wind().coerceIn(0f, 1f)
        val left = Offset(size.width * .24f, center.y)
        val right = Offset(size.width * .76f, center.y)
        fun reel(hub: Offset, amount: Float): Offset {
            val tape = radius * kotlin.math.sqrt(.26f + amount * .74f)
            drawCircle(Color(0xFF573B2C), tape, hub)
            drawCircle(Color(0xFF96705A), tape, hub, style = Stroke(1.dp.toPx()))
            drawCircle(Color(0xFFE7D4AB), radius * .5f, hub)
            drawCircle(Color(0xFF1D1B19), radius * .36f, hub)
            rotate(angle, hub) {
                repeat(6) {
                    rotate(it * 60f, hub) {
                        drawLine(Color(0xFFE7D4AB), hub - Offset(0f, radius * .36f),
                            hub - Offset(0f, radius * .22f), radius * .11f)
                    }
                }
            }
            return hub + Offset(0f, tape)
        }
        val start = reel(left, 1f - progress)
        val end = reel(right, progress)
        drawLine(color.copy(.74f), start, end, 1.5.dp.toPx())
        for (i in -2..2) {
            val mid = center + Offset(size.width * i * .038f, 0f)
            drawLine(color, mid, mid - Offset(0f, if (i == 0) 10.dp.toPx() else 5.dp.toPx()), 1.dp.toPx())
        }
    }
}
