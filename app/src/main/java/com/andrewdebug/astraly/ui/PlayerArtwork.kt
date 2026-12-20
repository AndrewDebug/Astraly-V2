package com.andrewdebug.astraly.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import coil.memory.MemoryCache
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.data.Track

// Store only color values. Coil remains the sole owner of image memory.
private val tints = LruCache<String, Color>(48)

internal fun cachedArtworkTint(key: String, bitmap: Bitmap, fallback: Color): Color =
    tints.get(key) ?: artworkTint(bitmap)?.also { tints.put(key, it) } ?: fallback

internal class PlayerArtworkState {
    var tint by mutableStateOf<Color?>(null)
    var lastImage: MemoryCache.Key? = null
}

@Composable
internal fun Modifier.playerBackground(
    artwork: PlayerArtworkState, black: Boolean, motion: Boolean,
): Modifier {
    val colors = MaterialTheme.colorScheme
    val base = colors.background
    val mood = if (LocalIdentity.current == Identity.NEBULA) LocalDesign.current.finish else 0
    val power = if (base.luminance() > .5f) listOf(.20f, .09f, .28f) else listOf(.36f, .14f, .48f)
    val target = if (black) base else artwork.tint?.copy(alpha = power[mood])?.compositeOver(base)
        ?: colors.surfaceContainerHigh
    val reduced = LocalMotion.current == Motion.REDUCED
    val atmosphere = animateColorAsState(target, tween(if (!motion) 0 else if (reduced) 220 else 650), label = "Atmosfera")
    return drawWithCache {
        if (black) {
            onDrawBehind { drawRect(Color.Black) }
        } else {
            val center = if (size.width > size.height) Offset(size.width * .25f, size.height * .46f)
                else Offset(size.width * .5f, size.height * .31f)
            val brush = Brush.radialGradient(
                listOf(atmosphere.value, base), center, size.maxDimension * when (mood) { 1 -> .49f; 2 -> .98f; else -> .73f }
            )
            onDrawBehind { drawRect(brush) }
        }
    }
}

@Composable
internal fun PlayerArtwork(
    track: Track, artwork: PlayerArtworkState, skipTint: Boolean, motion: Boolean, modifier: Modifier
) {
    val current by rememberUpdatedState(track)
    val fallback = MaterialTheme.colorScheme.primary
    val key = LocalCovers.current[track.id] ?: track.cover ?: track.id
    LaunchedEffect(key, skipTint) {
        if (!skipTint) tints.get(key)?.let { artwork.tint = it }
    }
    val reduced = LocalMotion.current == Motion.REDUCED
    Crossfade(track, modifier, tween(if (!motion) 0 else if (reduced) 120 else 300), label = "Capa") { song ->
        // Keep the previous decoded cover visible until the incoming request succeeds.
        val placeholder = remember(song) { if (motion) artwork.lastImage else null }
        Cover(
            song.cover, Modifier.fillMaxSize(), song.id, MaterialTheme.shapes.large,
            previousArtwork = placeholder
        ) { bitmap, memoryKey ->
            if (song == current) {
                artwork.lastImage = memoryKey
                if (!skipTint) {
                    artwork.tint = cachedArtworkTint(key, bitmap, fallback)
                }
            }
        }
    }
}

// Pick a recurring hue instead of averaging complementary colors into gray.
// The grid is constant-cost even for a full-resolution cover.
private fun artworkTint(bitmap: Bitmap): Color? {
    if (bitmap.isRecycled || bitmap.config == Bitmap.Config.HARDWARE) return null
    val weights = FloatArray(12)
    val hues = FloatArray(12)
    val saturations = FloatArray(12)
    val hsv = FloatArray(3)
    for (y in 1 until 24 step 2) {
        for (x in 1 until 24 step 2) {
            val pixel = bitmap.getPixel(bitmap.width * x / 24, bitmap.height * y / 24)
            if (android.graphics.Color.alpha(pixel) < 160) continue
            android.graphics.Color.colorToHSV(pixel, hsv)
            if (hsv[1] < .1f || hsv[2] < .14f) continue
            val bin = (hsv[0] / 30f).toInt().coerceIn(0, 11)
            val weight = (.3f + hsv[1]) * hsv[2]
            weights[bin] += weight
            hues[bin] += hsv[0] * weight
            saturations[bin] += hsv[1] * weight
        }
    }
    val best = weights.indices.maxBy { weights[it] }
    val weight = weights[best]
    if (weight < 2f) return null
    hsv[0] = hues[best] / weight
    hsv[1] = (saturations[best] / weight).coerceIn(.22f, .58f)
    hsv[2] = .65f
    return Color(android.graphics.Color.HSVToColor(hsv))
}
