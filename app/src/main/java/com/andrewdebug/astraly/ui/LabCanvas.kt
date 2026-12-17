package com.andrewdebug.astraly.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import com.andrewdebug.astraly.data.LabStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal fun DrawScope.drawLab(
    style: LabStyle,
    spectrum: FloatArray,
    wave: FloatArray,
    energy: Float,
    primary: Color,
    secondary: Color,
    glow: Float
) {
    if (size.minDimension <= 0f || spectrum.size < 2 || wave.size < 2) return
    val width = size.width
    val height = size.height
    val radius = size.minDimension * .5f
    val pen = minOf(2.dp.toPx(), radius * .045f)
    clipRect {
        when (style) {
            LabStyle.BARS -> {
                val step = width / spectrum.size
                val weight = minOf(step * .68f, height * .08f)
                val bars = Path()
                for (i in spectrum.indices) {
                    val x = step * (i + .5f)
                    val base = height * .91f
                    bars.moveTo(x, base)
                    bars.lineTo(x, base - height * .82f * spectrum[i])
                }
                val ink = Brush.verticalGradient(listOf(secondary, primary), height * .09f, height * .91f)
                luminousStroke(bars, ink, weight, glow)
            }
            LabStyle.WAVEFORM -> {
                val ink = Brush.horizontalGradient(listOf(primary, secondary, primary))
                val trace = Path()
                trace.moveTo(0f, center.y - wave[0] * height * .44f)
                for (i in 1..wave.lastIndex) {
                    trace.lineTo(width * i / wave.lastIndex, center.y - wave[i] * height * .44f)
                }
                luminousStroke(trace, ink, pen, glow)
            }
            LabStyle.CIRCULAR -> {
                val ring = radius * .49f
                val angleStep = (2 * PI / spectrum.size).toFloat()
                val spokes = Path()
                for (i in spectrum.indices) {
                    val angle = angleStep * i
                    val dx = sin(angle)
                    val dy = -cos(angle)
                    val outer = ring + radius * .42f * spectrum[i]
                    spokes.moveTo(center.x + dx * ring, center.y + dy * ring)
                    spokes.lineTo(center.x + dx * outer, center.y + dy * outer)
                }
                val ink = Brush.sweepGradient(listOf(primary, secondary, primary), center)
                drawCircle(ink, radius * .40f, alpha = .35f, style = Stroke(pen * .6f))
                luminousStroke(spokes, ink, minOf(ring * angleStep * .62f, radius * .07f), glow)
            }
            LabStyle.AURORA -> {
                val spread = width * energy * .42f
                val ink = Brush.horizontalGradient(listOf(primary, secondary, primary), -spread, width)
                val reverse = Brush.horizontalGradient(listOf(secondary, primary, secondary), 0f, width + spread)
                val ribbon = Path()
                // Average short windows of the waveform to bend the spectral envelope.
                val windows = minOf(24, spectrum.size, wave.size)
                for (layer in 0..1) {
                    ribbon.reset()
                    var previousX = 0f
                    var previousY = center.y
                    for (i in 0 until windows) {
                        val x = width * i / (windows - 1)
                        val bend = wave.windowMean(i, windows) * height * .21f
                        val band = if (layer == 0) i else windows - 1 - i
                        val lift = spectrum.windowMean(band, windows) * height * .26f
                        val y = center.y + bend + if (layer == 0) -lift else lift
                        if (i == 0) {
                            ribbon.moveTo(x, y)
                        } else {
                            val mid = (previousX + x) * .5f
                            ribbon.cubicTo(mid, previousY, mid, y, x, y)
                        }
                        previousX = x
                        previousY = y
                    }
                    val brush = if (layer == 0) ink else reverse
                    luminousStroke(ribbon, brush, pen * .85f, glow)
                    ribbon.lineTo(width, center.y)
                    ribbon.lineTo(0f, center.y)
                    ribbon.close()
                    drawPath(ribbon, brush, alpha = .18f)
                }
            }
            LabStyle.PULSE -> {
                val core = radius * (.14f + .48f * energy)
                val ink = Brush.radialGradient(listOf(secondary, primary), center, core)
                if (glow > 0f) {
                    val halo = Brush.radialGradient(
                        listOf(primary, primary.copy(alpha = 0f)), center, radius
                    )
                    drawCircle(halo, radius, alpha = glow * (.2f + .42f * energy))
                }
                drawCircle(ink, core)
                drawCircle(secondary, core + radius * .09f, alpha = .67f, style = Stroke(pen))
                drawCircle(primary, core + radius * (.16f + .16f * energy),
                    alpha = .24f, style = Stroke(pen * .6f))
            }
            LabStyle.MINIMAL -> {
                val ink = Brush.horizontalGradient(listOf(primary, secondary))
                val step = width / spectrum.size
                val dot = minOf(step * .28f, pen * 1.3f)
                for (i in spectrum.indices) {
                    val position = Offset(step * (i + .5f), center.y - spectrum[i] * height * .34f)
                    if (glow > 0f) drawCircle(ink, dot * 1.7f, position, alpha = .15f * glow)
                    drawCircle(ink, dot, position)
                }
            }
        }
    }
}

private fun FloatArray.windowMean(index: Int, count: Int): Float {
    val start = index * size / count
    val end = (index + 1) * size / count
    var sum = 0f
    for (i in start until end) sum += this[i]
    return sum / (end - start)
}

private fun DrawScope.luminousStroke(path: Path, brush: Brush, width: Float, glow: Float) {
    fun stroke(weight: Float) = Stroke(weight, cap = StrokeCap.Round, join = StrokeJoin.Round)
    if (glow > 0f) {
        val spread = minOf(width, 3.dp.toPx())
        drawPath(path, brush, alpha = .055f * glow, style = stroke(width + spread * 3f))
        drawPath(path, brush, alpha = .13f * glow, style = stroke(width + spread * 1.3f))
    }
    drawPath(path, brush, style = stroke(width))
}
