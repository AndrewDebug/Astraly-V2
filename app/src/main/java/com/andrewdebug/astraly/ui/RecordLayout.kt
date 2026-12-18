package com.andrewdebug.astraly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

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
            AURORA -> Column(panel.background(Brush.verticalGradient(listOf(surface, colors.background))), gap) {
                art(Modifier.fillMaxWidth().aspectRatio(if (expanded) 1f else 1.6f))
                Column(Modifier.padding(14.dp), gap, content = info)
            }
            MONOLITH -> Column(Modifier.fillMaxWidth(), gap) {
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp), gap, content = info)
                    art(Modifier.size(minOf(96.dp, width * .25f)))
                }
                HorizontalDivider()
            }
            MOSAIC -> Row(panel, horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                art(Modifier.size(width * .38f))
                Column(Modifier.weight(1f).background(surface, MaterialTheme.shapes.medium).padding(12.dp), gap, content = info)
            }
            CASSETTE -> Column(panel.background(surface).padding(10.dp), gap) {
                Row(Modifier.fillMaxWidth().background(colors.background).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    art(Modifier.size(minOf(70.dp, width * .24f)))
                    Column(Modifier.weight(1f).padding(start = 10.dp), gap, content = info)
                }
                TapeWindow(rotation)
            }
            PIXEL -> Column(panel.border(2.dp, accent).padding(10.dp), gap) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PixelStar()
                    Spacer(Modifier.width(8.dp))
                    Text("ASTRALY  //  PIXEL", color = accent, style = MaterialTheme.typography.labelMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    art(Modifier.size(minOf(84.dp, width * .3f)))
                    Column(Modifier.weight(1f).padding(start = 12.dp), gap, content = info)
                }
            }
            HIFI -> Column(panel.background(surface).padding(8.dp), gap) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    art(Modifier.size(minOf(108.dp, width * .33f)))
                    Column(Modifier.weight(1f).padding(start = 8.dp).background(Color.Black)
                        .padding(10.dp), gap, content = info)
                }
                Canvas(Modifier.fillMaxWidth().height(9.dp)) {
                    for (i in 0..60) {
                        val x = size.width * i / 60
                        drawLine(accent, Offset(x, 0f), Offset(x, if (i % 5 == 0) size.height else size.height * .4f))
                    }
                }
            }
            VAPOR -> Column(panel.background(Brush.linearGradient(listOf(Color(0xFF492D7E),
                Color(0xFF162342), Color(0xFF351337)))).padding(12.dp), gap, Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth(), Alignment.Center) {
                    Canvas(Modifier.matchParentSize()) {
                        for (i in 1..9) {
                            val y = size.height * i / 10
                            drawLine(accent.copy(.48f), Offset(0f, y), Offset(size.width, y * .72f), 2.dp.toPx())
                        }
                    }
                    art(Modifier.size(side * .76f))
                }
                info()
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
internal fun TapeWindow(rotation: () -> Float) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(76.dp).background(Color(0xFF110E0C), CircleShape)) {
        val radius = minOf(size.height * .36f, size.width * .14f)
        val angle = rotation()
        drawLine(color.copy(.6f), Offset(size.width * .24f, center.y + radius),
            Offset(size.width * .76f, center.y + radius), 2.dp.toPx())
        for (fraction in listOf(.24f,.76f)) {
            val hub = Offset(size.width * fraction, center.y)
            drawCircle(color.copy(.24f), radius, hub)
            drawCircle(color, radius, hub, style = Stroke(2.dp.toPx()))
            drawCircle(Color.Black, radius * .38f, hub)
            rotate(angle, hub) {
                repeat(6) {
                    val a = it * PI / 3
                    drawCircle(color, radius * .11f, hub + Offset(cos(a).toFloat(), sin(a).toFloat()) * (radius * .68f))
                }
            }
        }
    }
}
