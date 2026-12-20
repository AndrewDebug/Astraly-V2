package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.ui.Identity.*

// Keep a single tree. Only the incoming ink, edge lighting and scale move.
// Capturing or retaining the old NavHost here would also retain its effects.
@Composable
internal fun IdentityReveal(identity: Identity, content: @Composable () -> Unit) {
    val last = remember { mutableStateOf(identity) }
    val motion = LocalMotion.current
    val from = remember(identity) { last.value }
    val pass = remember(identity) {
        Animatable(if (identity == from || motion == Motion.OFF) 1f else 0f)
    }
    val paper = MaterialTheme.colorScheme.background
    val ink = MaterialTheme.colorScheme.primary
    val full = motion == Motion.NORMAL
    LaunchedEffect(identity, motion) {
        last.value = identity
        if (motion == Motion.OFF) pass.snapTo(1f)
        else if (pass.value < 1f) pass.animateTo(1f, tween(if (full) 490 else 155, easing = FastOutSlowInEasing))
    }
    Box(Modifier.fillMaxSize().background(paper).graphicsLayer {
        val t = pass.value
        if (full) {
            val direction = if (identity == DISC || identity == CASSETTE) -1f else 1f
            scaleX = 1f + direction * .042f * (1f - t)
            scaleY = scaleX
        }
    }.drawWithCache {
        val r = size.maxDimension.coerceAtLeast(1f) * 1.32f
        val light = Brush.radialGradient(0f to Color.Transparent, .63f to Color.Transparent,
            .79f to ink.copy(.19f), .86f to from.accent.copy(.25f), 1f to Color.Transparent,
            center = Offset.Zero, radius = r)
        onDrawWithContent {
            drawContent()
            val p = pass.value
            if (p < 1f) {
                drawRect(paper, alpha = .38f * (1f - p))
                if (full) translate(size.width * .38f, size.height * .7f) {
                    scale(.1f + p, pivot = Offset.Zero) { drawCircle(light, r, Offset.Zero, alpha = 1f - p) }
                }
            }
        }
    }) { content() }
}
