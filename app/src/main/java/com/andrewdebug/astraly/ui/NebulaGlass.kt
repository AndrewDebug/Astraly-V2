package com.andrewdebug.astraly.ui

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import com.andrewdebug.astraly.data.Glass
import com.andrewdebug.astraly.data.GlassMode

// Keep drag samples out of the navigation graph and the persisted appearance flow.
internal val LocalGlassPreview = staticCompositionLocalOf<MutableState<Glass?>> { error("Missing glass preview") }
internal val LocalGlassSource = staticCompositionLocalOf<GraphicsLayer?> { null }
internal val LocalBottomSpace = compositionLocalOf { 0.dp }

@Composable
internal fun rememberGlassSource(): GraphicsLayer? {
    if (LocalGlass.current.mode == GlassMode.OFF || Build.VERSION.SDK_INT < 31 || !LocalView.current.isHardwareAccelerated) return null
    val context = LocalContext.current
    if (context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true) return null
    val power = context.getSystemService(PowerManager::class.java) ?: return null
    var saving by remember(power) { mutableStateOf(power.isPowerSaveMode) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { saving = power.isPowerSaveMode }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return if (saving) null else rememberGraphicsLayer()
}

// Record only the full-size page at the root origin. The bottom bar is a sibling,
// so neither its controls nor the glass itself can re-enter the source display list.
internal fun Modifier.glassSource(source: GraphicsLayer?, base: Color): Modifier =
    if (source == null) this else drawWithContent {
        source.record {
            // Opaque pixels prevent the sharp page underneath from leaking through
            // the transparent parts of the blurred display list.
            drawRect(base)
            this@drawWithContent.drawContent()
        }
        drawLayer(source)
    }

private val Glass.strength: Float get() = when (mode) {
    GlassMode.OFF -> 0f
    GlassMode.SOFT -> .25f
    GlassMode.BALANCED -> .6f
    GlassMode.INTENSE -> 1f
}

@Composable
private fun Modifier.rim(shape: Shape): Modifier {
    val glass = LocalGlass.current
    if (glass.mode == GlassMode.OFF) return this
    val colors = MaterialTheme.colorScheme
    val light = colors.background.luminance() > .5f
    val rim = remember(glass.mode, light, colors.primary) {
        val edge = if (light) colors.primary else Color.White
        Brush.linearGradient(listOf(
            edge.copy(.17f + glass.strength * .23f), colors.primary.copy(.09f),
            edge.copy(.025f), edge.copy(.08f + glass.strength * .13f)
        ))
    }
    return border(.75.dp, rim, shape)
}

@Composable
internal fun GlassPanel(
    modifier: Modifier, shape: Shape, raised: Boolean = false, content: @Composable BoxScope.() -> Unit
) {
    val layer = LocalGlassSource.current
    val colors = MaterialTheme.colorScheme
    val black = colors.background == Color.Black
    val surface = if (black) Color.Black else colors.surfaceContainerHigh
    val glass = LocalGlassPreview.current.value ?: LocalGlass.current
    val light = colors.background.luminance() > .5f
    val base = if (light) Color.White else Color.Black
    val depth = if (layer == null) Modifier else Modifier.shadow(if (raised) 7.dp else 3.dp, shape)
    Box(modifier.then(depth).clip(shape).rim(shape).background(base)) {
        if (layer != null) {
            var origin by remember { mutableStateOf(Offset.Zero) }
            val blur = with(LocalDensity.current) { glass.blur.dp.toPx().coerceAtMost(glass.blur * 2.8f) }
            val effect = remember(blur) { BlurEffect(blur, blur, TileMode.Clamp) }
            val strength = glass.strength
            val magnification = 1f + strength * .032f + if (raised) .01f else 0f
            Spacer(Modifier.matchParentSize().onGloballyPositioned { origin = it.positionInRoot() }
                .graphicsLayer {
                    renderEffect = effect
                    clip = true
                    alpha = .66f + strength * .22f
                }
                .drawBehind {
                    scale(magnification) { translate(-origin.x, -origin.y) { drawLayer(layer) } }
                })
            // Keep the edges clearer. Protect the middle band occupied by labels and controls.
            val transmission = glass.transparency / 100f
            val shade = remember(glass, light, raised) {
                // Do not cancel out the transparency slider with a second proportional overlay.
                val center = .18f + strength * .055f +
                    (if (raised) .035f else 0f) + (if (light) .05f else 0f)
                Brush.verticalGradient(
                    0f to Color.White.copy(.04f + .04f * strength),
                    .15f to base.copy(center),
                    .85f to base.copy(center),
                    1f to base.copy(center * .3f)
                )
            }
            Spacer(Modifier.matchParentSize().background(surface.copy(1f - transmission)).background(shade))
        } else {
            Spacer(Modifier.matchParentSize().background(surface))
        }
        content()
    }
}

// Dialogs and ModalBottomSheet use separate windows. Let SurfaceFlinger handle
// the backdrop there rather than sampling another Compose tree.
@Composable
private fun WindowBlur() {
    if (Build.VERSION.SDK_INT < 31 || LocalGlassSource.current == null) return
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val glass = LocalGlass.current
    val radius = with(LocalDensity.current) { (glass.blur * .85f).dp.roundToPx().coerceAtMost((glass.blur * 2.4f).toInt()) }
    DisposableEffect(window, radius) {
        val enabled = window.windowManager.isCrossWindowBlurEnabled
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply { setBlurBehindRadius(radius) }
        }
        onDispose { if (enabled) window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND) }
    }
}

@Composable
private fun modalColor(): Color {
    val colors = MaterialTheme.colorScheme
    val surface = if (colors.background == Color.Black) Color.Black else colors.surfaceContainerHigh
    val supported = Build.VERSION.SDK_INT >= 31 && LocalGlassSource.current != null &&
        LocalContext.current.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
    val glass = LocalGlass.current
    return if (supported) surface.copy(alpha = 1f - glass.transparency * (.004f + .002f * glass.strength)) else surface
}

@Composable
internal fun GlassDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = Modifier.rim(MaterialTheme.shapes.extraLarge),
        containerColor = modalColor(), tonalElevation = 0.dp,
        title = { WindowBlur(); title() }, text = text,
        confirmButton = confirmButton, dismissButton = dismissButton
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlassSheet(onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.extraLarge
    ModalBottomSheet(
        onDismissRequest = onDismissRequest, modifier = Modifier.rim(shape),
        shape = shape, containerColor = modalColor(), tonalElevation = 0.dp
    ) {
        WindowBlur()
        content()
    }
}
