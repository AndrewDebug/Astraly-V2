package com.andrewdebug.astraly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.ui.Identity.*
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.layer.drawLayer
import kotlin.math.sqrt

// The record, the playing transport and the row in a collection are separate
// compositions. This slot holds publisher information, credits and library actions.
@Composable
internal fun RecordLayout(
    art: @Composable (Modifier) -> Unit, info: @Composable ColumnScope.() -> Unit
) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val gap = Arrangement.spacedBy(7.dp)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        val compact = width < 300.dp || LocalDensity.current.fontScale > 1.35f
        when (ui) {
            LUMEN -> Column(Modifier.fillMaxWidth().sunPaper(c.primary).padding(14.dp), gap,
                Alignment.CenterHorizontally) {
                Box(Modifier.width(minOf(width * .68f, 257.dp)).aspectRatio(1f)) {
                    art(Modifier.fillMaxSize().clip(petal()))
                    Bloom(Modifier.align(Alignment.BottomEnd).size(38.dp))
                }
                info()
            }
            DISC -> Column(Modifier.fillMaxWidth(), gap) {
                Jewel(Modifier.width(minOf(width * .87f, 304.dp)).align(Alignment.CenterHorizontally), art = art)
                Column(Modifier.fillMaxWidth().housing().padding(13.dp), gap, content = info)
            }
            NEBULA -> Column(Modifier.fillMaxWidth(), gap, Alignment.CenterHorizontally) {
                art(Modifier.widthIn(max = 288.dp).fillMaxWidth(.7f).aspectRatio(1f))
                info()
            }
            AURORA -> {
                val depth = (width * .81f).coerceAtMost(348.dp)
                Box(Modifier.fillMaxWidth().background(Color(0xFF101315))) {
                    Box(Modifier.fillMaxWidth().height(depth)) {
                        art(Modifier.fillMaxSize())
                        Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(
                            0f to Color.Transparent, .52f to Color.Transparent, 1f to Color(0xFF101315))))
                    }
                    Column(Modifier.fillMaxWidth().padding(top = depth * .81f, start = 18.dp, end = 18.dp, bottom = 14.dp), gap) {
                        Spacer(Modifier.size(40.dp, 2.dp).background(c.primary))
                        info()
                    }
                }
            }
            MONOLITH -> Column(Modifier.fillMaxWidth(), gap) {
                HorizontalDivider(color = c.onSurface, thickness = 2.dp)
                if (compact) {
                    art(Modifier.width(width * .36f).aspectRatio(1f))
                    info()
                } else Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f).padding(end = 18.dp), gap, content = info)
                    art(Modifier.size(minOf(152.dp, width * .31f)))
                }
                HorizontalDivider(color = c.outlineVariant)
            }
            MOSAIC -> if (compact) Column(Modifier.fillMaxWidth(), gap) {
                art(Modifier.fillMaxWidth().aspectRatio(1.42f))
                Column(Modifier.fillMaxWidth().housing().padding(12.dp), gap, content = info)
            } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                art(Modifier.width(width * .46f).aspectRatio(.84f))
                Column(Modifier.weight(1f), gap) {
                    Spacer(Modifier.fillMaxWidth(.68f).height(12.dp).background(c.secondary, CircleShape))
                    Column(Modifier.fillMaxWidth().background(c.primaryContainer, MaterialTheme.shapes.large)
                        .padding(14.dp), gap, content = info)
                }
            }
            CASSETTE -> Column(Modifier.fillMaxWidth().fascia(false).padding(8.dp), gap) {
                TapeShell(art, { 0f })
                Column(Modifier.fillMaxWidth().background(Color(0xFF201D19)).padding(12.dp), gap, content = info)
            }
            PIXEL -> Column(Modifier.fillMaxWidth().border(2.dp, Lcd).padding(6.dp), gap) {
                Row(Modifier.fillMaxWidth().background(Lcd).padding(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    DotSymbol(Sprite.CASE, color = LcdInk)
                    DotLabel("ASTRALY", Modifier.padding(start = 9.dp), LcdInk)
                }
                if (compact) {
                    art(Modifier.fillMaxWidth(.5f).aspectRatio(1f))
                    info()
                } else Row(verticalAlignment = Alignment.CenterVertically) {
                    art(Modifier.width(width * .32f).aspectRatio(1f))
                    Column(Modifier.weight(1f).padding(8.dp), gap, content = info)
                }
            }
            HIFI -> Column(Modifier.fillMaxWidth().rack().padding(16.dp), gap) {
                if (compact) {
                    art(Modifier.fillMaxWidth(.65f).aspectRatio(1f).align(Alignment.CenterHorizontally))
                    Column(Modifier.fillMaxWidth().inspectionGlass().padding(12.dp), gap, content = info)
                } else Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(minOf(158.dp, width * .36f)).inspectionGlass().padding(5.dp)) {
                        art(Modifier.fillMaxWidth().aspectRatio(1f))
                    }
                    Column(Modifier.weight(1f).padding(start = 8.dp).inspectionGlass().padding(10.dp), gap, content = info)
                }
            }
            VAPOR -> Column(Modifier.fillMaxWidth().loggia(Room.ARCHIVE), horizontalAlignment = Alignment.CenterHorizontally) {
                ReflectedSleeve(Modifier.width(minOf(228.dp, width * .56f)).padding(top = 10.dp), art)
                Column(Modifier.fillMaxWidth(.9f).windowFrame().padding(12.dp), gap, content = info)
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
internal fun ReflectedSleeve(modifier: Modifier, art: @Composable (Modifier) -> Unit) {
    // A single Coil image is recorded into a local display list. Its inverted
    // bottom edge appears in the pool without decoding or reading a second bitmap.
    val layer = rememberGraphicsLayer()
    BoxWithConstraints(modifier) {
        val depth = maxWidth * .23f
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(.91f).drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }.clip(Portal)) { art(Modifier.fillMaxSize()) }
            Spacer(Modifier.fillMaxWidth().height(depth).clipToBounds().drawWithCache {
                val water = Brush.verticalGradient(listOf(Midnight.copy(.38f), Midnight))
                onDrawBehind {
                    scale(1f, -1f, Offset.Zero) {
                        translate(0f, -layer.size.height.toFloat()) { drawLayer(layer) }
                    }
                    drawRect(water)
                    repeat(5) { i ->
                        val y = (i + 1) * size.height / 6
                        val dx = size.width * (.05f + i * .08f)
                        drawLine(Lagoon.copy(.32f), Offset(dx, y), Offset(size.width - dx, y), 1f)
                    }
                }
            })
        }
    }
}

@Composable
internal fun PixelStar() = DotSymbol(Sprite.STAR, color = MaterialTheme.colorScheme.primary)

internal val LocalWind = compositionLocalOf<() -> Float> { { .5f } }

@Composable
internal fun TapeShell(art: @Composable (Modifier) -> Unit, rotation: () -> Float) {
    val shell = LocalDesign.current.finish
    val plastic = when (shell) {
        1 -> Brush.verticalGradient(listOf(Color(0xFF4F7A79), Color(0xFF123638), Color(0xFF102222), Color(0xFF265153)))
        2 -> Brush.verticalGradient(listOf(Color(0xFF92515C), Color(0xFF491D2A), Color(0xFF27121A), Color(0xFF592733)))
        else -> Brush.verticalGradient(listOf(Color(0xFF55504B), Color(0xFF221F1D),
        Color(0xFF131312), Color(0xFF302C28)))
    }
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(plastic)
        .border(1.dp, Color(0xFF81776D), RoundedCornerShape(9.dp))) {
        val w = maxWidth
        val h = (w * .58f).coerceAtMost(270.dp)
        Column(Modifier.fillMaxWidth().height(h).padding(horizontal = w * .065f, vertical = h * .07f),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().weight(.36f).paperStrip(0).padding(start = 19.dp, end = 18.dp),
                verticalAlignment = Alignment.CenterVertically) {
                art(Modifier.fillMaxHeight(.88f).aspectRatio(1f))
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text("ASTRALY", color = Carbon, fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp, lineHeight = 15.sp, letterSpacing = 1.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.fillMaxWidth().height(2.dp).background(Carbon))
                }
            }
            Box(Modifier.fillMaxWidth().weight(.44f).background(Brush.verticalGradient(listOf(
                Color(0xFFBD4828), Color(0xFFEC983F), Manila))).padding(horizontal = 12.dp, vertical = 4.dp)) {
                TapeWindow(rotation, Modifier.fillMaxSize())
            }
            Canvas(Modifier.fillMaxWidth().weight(.20f)) {
                val plate = Path().apply {
                    moveTo(size.width * .16f, size.height)
                    lineTo(size.width * .22f, size.height * .12f)
                    lineTo(size.width * .78f, size.height * .12f)
                    lineTo(size.width * .84f, size.height)
                    close()
                }
                drawPath(plate, Color(0xFF423E3A))
                drawPath(plate, Color.White.copy(.22f), style = Stroke(1.dp.toPx()))
                for (x in listOf(.27f, .40f, .6f, .73f)) {
                    val pivot = Offset(x * size.width, size.height * .65f)
                    drawCircle(Color(0xFF6E6962), size.height * .205f, pivot)
                    drawCircle(Color.Black, size.height * .17f, pivot)
                }
            }
        }
        Canvas(Modifier.matchParentSize()) {
            for (i in 0..3) {
                val center = Offset(size.width * (if (i % 2 == 0) .035f else .965f), size.height * (if (i < 2) .06f else .94f))
                val r = minOf(size.height * .028f, 6.dp.toPx())
                drawCircle(Color.Black, r * 1.2f, center)
                drawCircle(Color(0xFF99918A), r * .86f, center)
                rotate(20f * (i + 1), center) {
                    drawLine(Carbon, center - Offset(r, 0f), center + Offset(r, 0f), 1.25.dp.toPx())
                }
            }
        }
    }
}

@Composable
internal fun TapeWindow(rotation: () -> Float, modifier: Modifier = Modifier.fillMaxWidth().height(80.dp)) {
    val wind = LocalWind.current
    val spokes = listOf(6, 3, 8)[LocalDesign.current.arrangement]
    Canvas(modifier.clip(CircleShape).inspectionGlass()) {
        val radius = minOf(size.height * .45f, size.width * .215f)
        val angle = rotation()
        val progress = wind().coerceIn(0f, 1f)
        val left = Offset(size.width * .235f, center.y)
        val right = Offset(size.width * .765f, center.y)
        fun reel(hub: Offset, amount: Float, turn: Float): Offset {
            val tape = radius * sqrt(.25f + amount * .75f)
            drawCircle(Color(0xFF674536), tape, hub)
            repeat(5) { ring ->
                drawCircle(Color(0xFF251C18).copy(.45f), radius * .46f + (tape - radius * .46f) * ring / 5,
                    hub, style = Stroke(1f))
            }
            drawCircle(Color(0xFFF3DDB2), radius * .48f, hub)
            drawCircle(Color(0xFF1C1917), radius * .37f, hub)
            rotate(turn % 360f, hub) {
                repeat(spokes) {
                    rotate(it * (360f / spokes), hub) {
                        drawLine(Manila, hub - Offset(0f, radius * .36f), hub - Offset(0f, radius * .22f), radius * if (spokes == 3) .17f else .105f)
                    }
                }
            }
            return hub + Offset(0f, tape)
        }
        // Integrated inverse radius gives the slower rotation on the fuller reel.
        val start = reel(left, 1f - progress, angle * 2f / (1f + sqrt(1f - .75f * progress)))
        val end = reel(right, progress, angle * 2f / (.5f + sqrt(.25f + .75f * progress)))
        drawLine(Color(0xFFB57C51), start, end, 1.2.dp.toPx())
        for (i in -2..2) {
            val mid = center + Offset(size.width * i * .043f, 0f)
            drawLine(Manila, mid, mid - Offset(0f, size.height * if (i == 0) .16f else .085f), 1.dp.toPx())
        }
    }
}
