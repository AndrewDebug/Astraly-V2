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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.unit.IntSize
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
internal val LocalGlassOrigin = compositionLocalOf<() -> Offset> { { Offset.Zero } }
internal val LocalGlassTint = compositionLocalOf { Color.Unspecified }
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

// Record only the page (or its isolated gallery sample). The bottom bar is a sibling,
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
    val glass = LocalGlassPreview.current.value ?: LocalGlass.current
    if (glass.mode == GlassMode.OFF) return this
    val colors = MaterialTheme.colorScheme
    val light = colors.background.luminance() > .5f
    val rim = remember(glass.mode, light, colors.primary) {
        val edge = if (light) colors.primary else Color.White
        Brush.linearGradient(
            0f to edge.copy(.40f + glass.strength * .28f),
            .18f to colors.primary.copy(.18f),
            .43f to edge.copy(.04f),
            .76f to colors.primary.copy(.10f),
            1f to edge.copy(.24f + glass.strength * .18f)
        )
    }
    return border(.75.dp, rim, shape)
}

// The shader receives a blurred copy of the page only. Bend sampling near the
// perimeter of the rounded panel, leaving the centre and all foreground pixels alone.
@androidx.annotation.RequiresApi(33)
private fun lens(size: IntSize, blur: Float, amount: Float): RenderEffect {
    val shader = android.graphics.RuntimeShader("""
        uniform shader page;
        uniform float2 extent;
        uniform float power;
        half4 main(float2 xy) {
            float2 p = xy - extent * 0.5;
            float r = min(extent.y * 0.38, extent.x * 0.35);
            float2 q = abs(p) - (extent * 0.5 - r);
            float2 corner = max(q, float2(0.0));
            float inside = r - length(corner) - min(max(q.x, q.y), 0.0);
            float edge = 1.0 - smoothstep(0.0, r * 0.78, inside);
            float2 normal = sign(p) * corner / max(length(corner), 0.01);
            float2 source = xy - normal * (edge * edge * r * power);
            return page.eval(source);
        }
    """.trimIndent())
    shader.setFloatUniform("extent", size.width.toFloat(), size.height.toFloat())
    shader.setFloatUniform("power", amount)
    val warp = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "page")
    val frost = android.graphics.RenderEffect.createBlurEffect(blur, blur, android.graphics.Shader.TileMode.CLAMP)
    return android.graphics.RenderEffect.createChainEffect(warp, frost).asComposeRenderEffect()
}

private fun Modifier.polish(accent: Color, strength: Float, raised: Boolean, light: Boolean) =
    drawWithCache {
        val peak = (.085f + strength * .09f) * (if (light) .65f else 1f)
        val glint = Brush.linearGradient(
            0f to Color.White.copy(peak),
            .21f to Color.White.copy(peak * .16f),
            .42f to Color.Transparent,
            .88f to accent.copy(peak * .30f),
            1f to Color.White.copy(peak * .44f),
            start = Offset(size.width * .08f, 0f), end = Offset(size.width * .88f, size.height)
        )
        val bevel = Brush.verticalGradient(
            0f to Color.White.copy(peak * 1.45f), .09f to Color.Transparent,
            .78f to Color.Transparent, .97f to Color.Black.copy(if (raised) .14f else .09f),
            1f to accent.copy(.18f)
        )
        onDrawBehind { drawRect(glint); drawRect(bevel) }
    }

@Composable
internal fun GlassPanel(
    modifier: Modifier, shape: Shape, raised: Boolean = false, content: @Composable BoxScope.() -> Unit
) {
    val glass = LocalGlassPreview.current.value ?: LocalGlass.current
    val layer = LocalGlassSource.current.takeUnless { glass.mode == GlassMode.OFF }
    val colors = MaterialTheme.colorScheme
    val light = colors.background.luminance() > .5f
    val black = colors.background == Color.Black
    val accent = LocalGlassTint.current.takeOrElse { colors.primary }
    val surface = if (black) Color.Black else lerp(colors.surfaceContainerHigh, accent, if (raised) .085f else .035f)
    val strength = glass.strength
    val depth = if (layer == null) Modifier else Modifier.shadow(if (raised) 9.dp else 4.dp, shape)
    Box(modifier.then(depth).clip(shape).rim(shape)) {
        if (layer != null) {
            val layerOrigin = LocalGlassOrigin.current
            var origin by remember { mutableStateOf(Offset.Zero) }
            var extent by remember { mutableStateOf(IntSize.Zero) }
            val blur = with(LocalDensity.current) { glass.blur.dp.toPx().coerceAtMost(glass.blur * 2.8f) }
            val effect = remember(blur, extent, strength, raised) {
                val simple = BlurEffect(blur, blur, TileMode.Clamp)
                if (Build.VERSION.SDK_INT >= 33 && extent.width > 0 && extent.height > 0) {
                    try { lens(extent, blur, .10f + strength * .20f + if (raised) .035f else 0f) }
                    catch (_: RuntimeException) { simple }
                    catch (_: LinkageError) { simple }
                } else simple
            }
            val magnification = 1f + strength * .024f + if (raised) .009f else 0f
            Spacer(Modifier.matchParentSize().onGloballyPositioned {
                origin = it.positionInRoot()
                extent = it.size
            }.graphicsLayer { renderEffect = effect; clip = true }.drawBehind {
                val relative = origin - layerOrigin()
                scale(magnification) { translate(-relative.x, -relative.y) { drawLayer(layer) } }
            })
            // A single transmission control replaces three stacked opacity reductions.
            val transmission = (glass.transparency * .013f).coerceIn(.18f, .56f)
            val veil = if (light) Color.White else Color.Black
            val shade = remember(light, raised) {
                val guard = veil.copy(if (light) .19f else if (raised) .18f else .15f)
                Brush.verticalGradient(0f to Color.Transparent, .24f to guard, .76f to guard, 1f to Color.Transparent)
            }
            Spacer(Modifier.matchParentSize().background(surface.copy(1f - transmission)).background(shade))
        } else Spacer(Modifier.matchParentSize().background(if (glass.mode == GlassMode.OFF && !black) colors.surfaceContainerHigh else surface))
        if (glass.mode != GlassMode.OFF) Spacer(Modifier.matchParentSize().polish(accent, strength, raised, light))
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
