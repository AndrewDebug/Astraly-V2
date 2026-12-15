package com.andrewdebug.astraly.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.andrewdebug.astraly.data.LyricsStyle
import com.andrewdebug.astraly.data.Verse
import kotlin.math.sin

@Composable
internal fun Modifier.lyricAtmosphere(artwork: PlayerArtworkState, animate: Boolean): Modifier {
    if (!animate || LocalGlassSource.current == null) return this
    val tint = animateColorAsState(artwork.tint ?: MaterialTheme.colorScheme.primary,
        tween(1100), label = "Cor da capa")
    val phase = rememberInfiniteTransition(label = "Atmosfera").animateFloat(0f, 6.283185f,
        infiniteRepeatable(tween(36000, easing = LinearEasing)), label = "Órbita")
    return drawWithCache {
        val radius = size.maxDimension * .72f
        val brush = Brush.radialGradient(listOf(tint.value.copy(alpha = .15f), tint.value.copy(alpha = 0f)),
            center = Offset(size.width * .5f, size.height * .5f), radius = radius)
        onDrawBehind {
            val t = phase.value
            translate(size.width * .35f * sin(t), size.height * .29f * sin(2 * t)) {
                drawCircle(brush, radius)
            }
        }
    }
}

@Composable
internal fun IntervalDots(moving: Boolean) {
    val phase = if (moving) rememberInfiniteTransition(label = "Intervalo").animateFloat(0f, 6.283185f,
        infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "Pulso") else null
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(58.dp, 32.dp)) {
        repeat(3) { i ->
            val amount = phase?.let { .5f + .5f * sin(it.value - i) } ?: .5f
            drawCircle(color, (3 + amount).dp.toPx(), Offset((6 + i * 15).dp.toPx(), center.y), .4f + .6f * amount)
        }
    }
}

// Isolate the mask from the cover, glass, buttons and text outside the scrolling list.
internal fun Modifier.lyricEdges(top: Dp, bottom: Dp, fade: Dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val start = top.toPx()
        val stop = size.height - bottom.toPx()
        val edge = minOf(fade.toPx(), (stop - start) / 2f)
        if (edge <= 0f) {
            onDrawWithContent { }
        } else {
            val mask = Brush.verticalGradient(
                0f to Color.Transparent, edge / (stop - start) to Color.Black,
                1f - edge / (stop - start) to Color.Black, 1f to Color.Transparent,
                startY = start, endY = stop
            )
            onDrawWithContent {
                drawContent()
                drawRect(mask, blendMode = BlendMode.DstIn)
            }
        }
    }

// Keep shaping, line wrapping, accessibility and bidi layout in Text. Only the painted
// ranges change on a clock sample. No paragraph measurement runs in the draw loop.
internal fun Modifier.sungText(
    verse: Verse, layout: State<TextLayoutResult?>, clock: LongState, accent: Color,
    style: LyricsStyle, motion: Boolean
) = drawWithCache {
    val result = layout.value
    val shadow = Shadow(accent.copy(alpha = .55f), Offset.Zero, 5.dp.toPx())
    val rise = 2.dp.toPx()
    var previous = -2
    var mask = Path()
    var completed = Path()
    onDrawWithContent {
        if (result == null || result.layoutInput.text.text != verse.text) {
            drawContent()
            return@onDrawWithContent
        }
        val now = clock.longValue
        val cues = verse.words
        val index = cues.indexOfLast { it.at <= now }
        if (index < 0) {
            drawContent()
            return@onDrawWithContent
        }
        val cue = cues[index]
        val start = cue.from ?: cues.getOrNull(index - 1)?.through ?: 0
        val end = cue.end ?: cues.getOrNull(index + 1)?.at ?: verse.end
        if (previous != index) {
            previous = index
            mask = result.getPathForRange(start, cue.through)
            completed = result.getPathForRange(0, start)
        }
        if (start > 0) clipPath(completed) { drawText(result, color = accent) }
        clipPath(mask, ClipOp.Difference) {
            clipPath(completed, ClipOp.Difference) { this@onDrawWithContent.drawContent() }
        }
        val fraction = if (end != null && end > cue.at)
            ((now - cue.at).toFloat() / (end - cue.at)).coerceIn(0f, 1f) else 1f
        val progress = if (style.progressive && motion) fraction else 1f
        val dy = if (style.lift && motion) -rise * sin(fraction * 3.141593f) else 0f
        val glow = if (style.glow && fraction < 1f) {
            val strength = if (motion) (.35f + .65f * sin(fraction * 3.141593f)) * (1f - fraction * fraction) else 1f
            shadow.copy(color = shadow.color.copy(alpha = shadow.color.alpha * strength))
        } else null
        translate(top = dy) {
            clipPath(mask) {
                if (progress < 1f) drawText(result, color = accent.copy(alpha = .52f))
                if (progress == 1f) drawText(result, color = accent, shadow = glow)
                else {
                    val first = result.getLineForOffset(start)
                    val last = result.getLineForOffset(cue.through - 1)
                    for (line in first..last) {
                        val left = maxOf(start, result.getLineStart(line))
                        val right = minOf(cue.through, result.getLineEnd(line))
                        if (right <= left) continue
                        val a = result.getBoundingBox(left)
                        val b = result.getBoundingBox(right - 1)
                        val x0 = minOf(a.left, b.left)
                        val x1 = maxOf(a.right, b.right)
                        val p = ((progress * (cue.through - start) + start - left) / (right - left)).coerceIn(0f, 1f)
                        val rtl = result.getBidiRunDirection(left) == ResolvedTextDirection.Rtl
                        val width = p * (x1 - x0)
                        clipRect(if (rtl) x1 - width else x0, a.top, if (rtl) x1 else x0 + width, b.bottom) {
                            drawText(result, color = accent, shadow = glow)
                        }
                    }
                }
            }
        }
    }
}
