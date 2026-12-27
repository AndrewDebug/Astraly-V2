package com.andrewdebug.astraly.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import com.andrewdebug.astraly.data.ClassicStyle
import kotlin.math.ceil

// Retain the drawing modifier across clock ticks, playback callbacks and navigation.
// Paths are rebuilt only when their inputs, density or measured bounds change.
@Composable
internal fun classicShell(f: Finish, style: ClassicStyle): Modifier =
    vectorShell(f.body, f.contour, if (f.light) Color.Black else Color.White,
        style.pattern, style.intensity, style.pitch, .096f)

@Composable
internal fun vectorShell(body: Color, contour: Color, ink: Color, patternId: Int,
                         intensity: Int, scalePercent: Int, rounding: Float): Modifier =
    remember(body, contour, ink, patternId, intensity, scalePercent, rounding) {
        Modifier.drawWithCache {
            val radius = CornerRadius(minOf(size.width * rounding, size.height * .115f, 48.dp.toPx()))
            val stroke = 1.4.dp.toPx().coerceAtLeast(1f)
            val outline = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), radius)) }
            val motif = patternId.takeIf { intensity > 0 } ?: 0
            val opacity = intensity * .00165f
            val pitch = (when (motif) {
                1, 5 -> 11.dp
                3 -> 9.dp
                else -> 7.dp
            }.toPx() * scalePercent / 100).coerceAtLeast(2f)
            val pattern = Path()
            val weave = Path()
            val cols = ceil(size.width / pitch).toInt()
            val rows = ceil(size.height / pitch).toInt()
            when (motif) {
                1 -> {
                    // Alternating warp and weft, staggered across each pair of rows.
                    val u = pitch / 2
                    for (row in -1..rows * 2) for (col in -1..cols * 2) {
                        val x = col * u
                        val y = row * u
                        when ((col - row) and 3) {
                            0 -> pattern.addRect(Rect(x, y, x + u * 1.94f, y + u * .91f))
                            3 -> weave.addRect(Rect(x, y, x + u * .91f, y + u * 1.94f))
                        }
                    }
                }
                2 -> {
                    for (col in 0..cols) {
                        pattern.moveTo(col * pitch, 0f)
                        pattern.lineTo(col * pitch, size.height)
                    }
                    for (row in 0..rows) {
                        pattern.moveTo(0f, row * pitch)
                        pattern.lineTo(size.width, row * pitch)
                    }
                }
                3, 5 -> for (i in -rows..cols) {
                    val x = i * pitch
                    pattern.moveTo(x, size.height)
                    pattern.lineTo(x + size.height, 0f)
                    if (motif == 5) {
                        pattern.moveTo(x, 0f)
                        pattern.lineTo(x + size.height, size.height)
                    }
                }
                4 -> for (row in 0..rows) for (col in 0..cols) {
                    val x = (col + (row and 1) * .5f) * pitch
                    pattern.addOval(Rect(Offset(x, row * pitch), pitch * .16f))
                }
            }
            val thin = Stroke((pitch * .085f).coerceAtLeast(.7f))
            onDrawBehind {
                drawPath(outline, body)
                if (motif != 0) clipPath(outline) {
                    when (motif) {
                        1 -> {
                            drawPath(pattern, ink.copy(opacity))
                            drawPath(weave, ink.copy(opacity * .38f))
                        }
                        4 -> drawPath(pattern, ink.copy(opacity * 1.4f))
                        else -> drawPath(pattern, ink.copy(opacity), style = thin)
                    }
                }
                drawRoundRect(contour, Offset(stroke / 2, stroke / 2),
                    Size(size.width - stroke, size.height - stroke), radius, style = Stroke(stroke))
            }
        }
    }
