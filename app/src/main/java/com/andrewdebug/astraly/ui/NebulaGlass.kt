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

@Composable
private fun Modifier.rim(shape: Shape) = if (LocalGlass.current.mode == GlassMode.OFF) this else border(
    .75.dp, Brush.linearGradient(listOf(Color.White.copy(.19f), Color.White.copy(.035f),
        Color.White.copy(.10f))), shape
)

@Composable
internal fun GlassPanel(
    modifier: Modifier, shape: Shape, content: @Composable BoxScope.() -> Unit
) {
    val layer = LocalGlassSource.current
    val colors = MaterialTheme.colorScheme
    val black = colors.background == Color.Black
    val surface = if (black) Color.Black else colors.surfaceContainerHigh
    val glass = LocalGlassPreview.current.value ?: LocalGlass.current
    val light = colors.background.luminance() > .5f
    Box(modifier.clip(shape).rim(shape).background(if (light) Color.White else Color.Black)) {
        if (layer != null) {
            var origin by remember { mutableStateOf(Offset.Zero) }
            val blur = with(LocalDensity.current) { glass.blur.dp.toPx().coerceAtMost((glass.blur * 3f).coerceAtMost(52f)) }
            val effect = remember(blur) { BlurEffect(blur, blur, TileMode.Clamp) }
            // Blur just this crop of the page, never the text/icons drawn above it.
            Spacer(Modifier.matchParentSize().onGloballyPositioned { origin = it.positionInRoot() }
                .graphicsLayer {
                    // Limit highlights even when a white album cover passes beneath the labels.
                    alpha = minOf(.43f, .10f + 9.9f / glass.transparency)
                    renderEffect = effect
                    clip = true
                }
                .drawBehind {
                    scale(1f + .022f * glass.blur / 12f) {
                        translate(-origin.x, -origin.y) { drawLayer(layer) }
                    }
                })
        }
        val alpha = if (layer == null) 1f else 1f - glass.transparency / 100f
        Spacer(Modifier.matchParentSize().background(surface.copy(alpha = alpha)))
        if (glass.mode != GlassMode.OFF) {
            val shine = if (black) .015f else .03f
            Spacer(Modifier.matchParentSize().background(
                Brush.verticalGradient(listOf(Color.White.copy(shine), Color.Transparent))
            ))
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
    val blur = LocalGlass.current.blur
    val radius = with(LocalDensity.current) { (blur * 5f / 6f).dp.roundToPx().coerceAtMost(42) }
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
    return if (supported) surface.copy(alpha = 1f - LocalGlass.current.transparency * .003f) else surface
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
