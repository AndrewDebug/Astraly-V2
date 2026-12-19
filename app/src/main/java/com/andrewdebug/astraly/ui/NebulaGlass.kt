package com.andrewdebug.astraly.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.geometry.Size
import com.andrewdebug.astraly.data.Motion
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
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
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
internal fun rememberLayerSupport(): Boolean {
    if (Build.VERSION.SDK_INT < 31 || !LocalView.current.isHardwareAccelerated) return false
    val context = LocalContext.current
    if (context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true) return false
    val power = context.getSystemService(PowerManager::class.java) ?: return false
    var saving by remember(power) { mutableStateOf(power.isPowerSaveMode) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { saving = power.isPowerSaveMode }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return !saving
}

@Composable
internal fun rememberGlassSource(): GraphicsLayer? =
    if (LocalGlass.current.mode != GlassMode.OFF && rememberLayerSupport()) rememberGraphicsLayer() else null


// The list can move inside its own RenderNode with the bar stationary. Invalidate
// only the glass draws on scroll. No polling, layout passes or bitmap capture.
internal class GlassViewport : NestedScrollConnection {
    var topLeft by mutableStateOf(Offset.Zero)
    private var revision by mutableIntStateOf(0)

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed != Offset.Zero) revision++
        return Offset.Zero
    }

    fun origin(): Offset {
        // This state read belongs to drawBehind, never to composition.
        @Suppress("UNUSED_VARIABLE") val frame = revision
        return topLeft
    }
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

// Compress highlights behind light ink (shadows behind dark ink) in the
// already blurred image. Preserve local hue without tinting the controls.
@androidx.annotation.RequiresApi(33)
private fun backdropCurve(light: Boolean): android.graphics.RenderEffect? = try {
    val shader = android.graphics.RuntimeShader("""
        uniform shader frosted;
        uniform float light;
        half4 main(float2 xy) {
            half4 pixel = frosted.eval(xy);
            float3 ink = float3(pixel.rgb);
            float luma = dot(ink, float3(0.213, 0.715, 0.072));
            float exposure = mix(luma, 1.0 - luma, light);
            float shoulder = max(0.0, exposure - 0.23);
            float mapped = min(exposure, 0.23) + shoulder / (1.0 + 2.45 * shoulder);
            float correction = 1.0 - mapped / max(0.0001, exposure);
            float3 outputColor = mix(ink, float3(light), clamp(correction, 0.0, 1.0));
            return half4(half3(outputColor), pixel.a);
        }
    """.trimIndent())
    shader.setFloatUniform("light", if (light) 1f else 0f)
    android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "frosted")
} catch (_: RuntimeException) {
    null
} catch (_: LinkageError) {
    null
}

// Keep platform render effects behind the API guard. The curve is independent of
// radius so adjusting blur never recompiles the shader on every slider sample.
@androidx.annotation.RequiresApi(31)
@Composable
private fun frost(blur: Float, light: Boolean): Pair<RenderEffect, Boolean> {
    val curve = remember(light) { if (Build.VERSION.SDK_INT >= 33) backdropCurve(light) else null }
    return remember(blur, curve) {
        val body = android.graphics.RenderEffect.createBlurEffect(blur, blur, android.graphics.Shader.TileMode.CLAMP)
        val mapped = if (curve == null) body else android.graphics.RenderEffect.createChainEffect(curve, body)
        mapped.asComposeRenderEffect() to (curve != null)
    }
}

// The frosted body and the polished perimeter have different optical paths.
// The perimeter reads the original display list. Blurring it before refraction
// erased fine detail in build 11. All samples are from this app's content layer.
@androidx.annotation.RequiresApi(33)
private fun meniscus(size: IntSize, radius: Float, breadth: Float, amount: Float): RenderEffect {
    val shader = android.graphics.RuntimeShader("""
        uniform shader page;
        uniform float2 extent;
        uniform float radius;
        uniform float breadth;
        uniform float power;
        half4 main(float2 xy) {
            float2 p = xy - extent * 0.5;
            float2 q = abs(p) - (extent * 0.5 - radius);
            float2 pos = max(q, float2(0.0));
            float depth = radius - length(pos) - min(max(q.x, q.y), 0.0);
            if (depth >= breadth) return half4(0.0);
            float2 n = sign(p) * (length(pos) > 0.001
                ? pos / max(length(pos), 0.001)
                : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0)));
            float slope = clamp(1.0 - depth / breadth, 0.0, 1.0);
            float2 shift = n * (slope * slope * breadth * (1.2 + 1.4 * power));
            float2 uv = clamp(xy - shift, float2(0.5), extent - 0.5);
            half3 rgb = page.eval(uv).rgb;
            // A narrow secondary reflection follows the curved normal. Sample
            // the page inwards to keep the light tied to the actual artwork.
            float2 reflected = clamp(uv - n * breadth * 0.65, float2(0.5), extent - 0.5);
            rgb = mix(rgb, page.eval(reflected).rgb, half(0.17 * slope * slope));
            float key = max(dot(n, float2(-0.47, -0.88)), 0.0);
            float rim = smoothstep(0.79, 1.0, slope);
            float shine = key * key * rim;
            half alpha = half(smoothstep(0.0, 1.0, slope) * (0.38 + power * 0.30));
            return half4(mix(rgb, half3(1.0), half(shine * 0.54)) * alpha, alpha);
        }
    """.trimIndent())
    shader.setFloatUniform("extent", size.width.toFloat(), size.height.toFloat())
    shader.setFloatUniform("radius", radius)
    shader.setFloatUniform("breadth", breadth)
    shader.setFloatUniform("power", amount)
    return android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "page").asComposeRenderEffect()
}

// Read the same RenderNode twice on capable GPUs, never snapshot a bitmap.
// The second pass is restricted to the thin edge by the shader.
@Composable
private fun BoxScope.OpticalEdge(layer: GraphicsLayer, extent: IntSize, shape: Shape,
    strength: Float, relative: () -> Offset) {
    if (Build.VERSION.SDK_INT < 33 || extent.width < 2 || extent.height < 2) return
    val density = LocalDensity.current
    val layout = LocalLayoutDirection.current
    val warp = remember(extent, shape, density, layout, strength) {
        val bounds = Size(extent.width.toFloat(), extent.height.toFloat())
        val outline = shape.createOutline(bounds, layout, density)
        val radius = (outline as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 0f
        val width = minOf(bounds.minDimension * .19f, with(density) { (5f + strength * 5f).dp.toPx() })
        try { meniscus(extent, radius, width, strength) }
        catch (_: RuntimeException) { null }
        catch (_: LinkageError) { null }
    } ?: return
    Spacer(Modifier.matchParentSize().graphicsLayer { renderEffect = warp; clip = true }.drawBehind {
        val pos = relative()
        translate(-pos.x, -pos.y) { drawLayer(layer) }
    })
}

// A resting light follows the selected destination. A short highlight travels
// with a finger without consuming a single event from the controls below.
internal val LocalLightAnchor = compositionLocalOf { .28f }

@Composable
private fun Modifier.reflection(accent: Color, light: Boolean, active: Boolean): Modifier {
    if (!active) return this
    val motion = LocalMotion.current == Motion.NORMAL && playerMotionEnabled()
    val home = animateFloatAsState(LocalLightAnchor.current, tween(if (motion) 330 else 0), label = "Luz de bordo")
    var pressed by remember { mutableStateOf(false) }
    val point = remember { mutableStateOf(Offset.Zero) }
    val touch = animateFloatAsState(if (pressed) 1f else 0f, tween(if (pressed) 85 else 440), label = "Luz de toque")
    val track = if (!motion) Modifier else Modifier.pointerInput(Unit) {
        try {
            awaitPointerEventScope {
                while (true) {
                    val pointer = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.pressed }
                    if (pointer != null) point.value = pointer.position
                    pressed = pointer != null
                }
            }
        } finally { pressed = false }
    }
    return then(track).drawWithCache {
        val radius = minOf(size.width * .29f, size.height * 1.65f).coerceAtLeast(1f)
        val gleam = Brush.radialGradient(listOf(Color.White.copy(if (light) .16f else .22f),
            accent.copy(.08f), Color.Transparent), Offset.Zero, radius)
        onDrawWithContent {
            drawContent()
            val pressure = if (motion) touch.value else 0f
            val x = home.value * size.width
            translate(x, 0f) { drawCircle(gleam, radius, Offset.Zero, alpha = .43f) }
            if (pressure > .005f) {
                val p = point.value
                translate(p.x, p.y) { drawCircle(gleam, radius, Offset.Zero, alpha = pressure * .68f) }
            }
        }
    }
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
    GlassBody(modifier, shape, raised, navigation = false, content = content)
}

// A thin navigation lens should transmit much more detail than a raised control
// panel. Keep the preference values from earlier builds, including manual values.
@Composable
internal fun NavigationGlass(modifier: Modifier, shape: Shape, content: @Composable BoxScope.() -> Unit) {
    GlassBody(modifier, shape, raised = false, navigation = true, content = content)
}

@Composable
private fun GlassBody(modifier: Modifier, shape: Shape, raised: Boolean, navigation: Boolean,
    content: @Composable BoxScope.() -> Unit) {
    if (LocalIdentity.current != Identity.NEBULA) {
        Box(modifier.background(MaterialTheme.colorScheme.background).housing(), content = content)
        return
    }
    val glass = LocalGlassPreview.current.value ?: LocalGlass.current
    val layer = LocalGlassSource.current.takeUnless { glass.mode == GlassMode.OFF }
    val colors = MaterialTheme.colorScheme
    val light = colors.background.luminance() > .5f
    val black = colors.background == Color.Black
    val accent = LocalGlassTint.current.takeOrElse { colors.primary }
    val surface = when {
        black -> Color.Black
        navigation -> colors.background
        else -> lerp(colors.surfaceContainerHigh, accent, if (raised) .085f else .035f)
    }
    val strength = glass.strength
    val depth = if (layer == null) Modifier else Modifier.shadow(if (raised) 9.dp else 4.dp, shape)
    val neutral = if (light) Color.White else Color.Black
    val clarity = (glass.transparency.coerceIn(16, 44) - 16) / 28f
    Box(modifier.then(depth).clip(shape).rim(shape)
        .reflection(accent, light, layer != null)) {
        if (layer != null && Build.VERSION.SDK_INT >= 31) {
            val layerOrigin = LocalGlassOrigin.current
            var origin by remember { mutableStateOf(Offset.Zero) }
            var extent by remember { mutableStateOf(IntSize.Zero) }
            val radius = glass.blur * if (navigation) .40f else 1f
            val blur = with(LocalDensity.current) { radius.dp.toPx().coerceIn(.5f, radius * 2.8f) }
            val (effect, mapped) = frost(blur, light)
            val magnification = 1f + strength * .024f + if (raised) .009f else 0f
            Spacer(Modifier.matchParentSize().onGloballyPositioned {
                origin = it.positionInRoot()
                extent = it.size
            }.graphicsLayer { renderEffect = effect; clip = true }.drawBehind {
                val relative = origin - layerOrigin()
                scale(magnification) { translate(-relative.x, -relative.y) { drawLayer(layer) } }
            })
            if (navigation) {
                // One tint, no second full-width purple veil. At Soft defaults the
                // page contributes 76% before local contrast, highlights and rim.
                val through = .62f + clarity * .28f
                Spacer(Modifier.matchParentSize().background(surface.copy(1f - through)))
            } else {
                val transmission = (glass.transparency * .014f).coerceIn(.20f, .60f)
                val shade = remember(light, raised, mapped, transmission) {
                    val floor = if (light) .19f else if (raised) .18f else .15f
                    val guard = neutral.copy(if (mapped) floor else maxOf(floor, 1f - .245f / transmission))
                    Brush.verticalGradient(0f to Color.Transparent, .24f to guard, .76f to guard, 1f to Color.Transparent)
                }
                Spacer(Modifier.matchParentSize().background(surface.copy(1f - transmission)).background(shade))
            }
            OpticalEdge(layer, extent, shape, strength) { origin - layerOrigin() }
            if (navigation) {
                val mask = if (mapped) .20f + clarity * .10f else .54f + clarity * .15f
                NavigationContrast(neutral, mask)
            }
        } else if (navigation && glass.mode != GlassMode.OFF) {
            // Power saving, low RAM, software rendering and Android 8–11. Let
            // the unfiltered page show through without creating a second layer.
            Spacer(Modifier.matchParentSize().background(surface.copy(.73f - clarity * .19f)))
            NavigationContrast(neutral, .24f + clarity * .19f)
        } else Spacer(Modifier.matchParentSize().background(if (glass.mode == GlassMode.OFF && !black) colors.surfaceContainerHigh else surface))
        if (glass.mode != GlassMode.OFF) Spacer(Modifier.matchParentSize().polish(accent, strength, raised, light))
        content()
    }
}

// Keep the spaces between destinations clear. Darken (or lighten) only the
// fields immediately under the foreground glyphs. Nothing ever filters the row.
@Composable
private fun BoxScope.NavigationContrast(neutral: Color, opacity: Float) {
    Spacer(Modifier.matchParentSize().drawWithCache {
        val count = Page.entries.size
        val pitch = size.width / count
        val r = minOf(pitch * .62f, 43.dp.toPx()).coerceAtLeast(1f)
        // A long, feathered tail prevents a row of visible dark discs on
        // white artwork, especially on API 31–32 without the tone curve.
        val reach = r * 1.09f
        val mask = Brush.radialGradient(
            0f to neutral.copy(opacity), .312f to neutral.copy(opacity * .99f),
            .459f to neutral.copy(opacity * .95f), .596f to neutral.copy(opacity * .89f),
            .716f to neutral.copy(opacity * .56f), .844f to neutral.copy(opacity * .21f),
            1f to Color.Transparent, center = Offset.Zero, radius = reach
        )
        val scaleY = (size.height / (r * 1.92f)).coerceIn(.65f, 1.35f)
        onDrawBehind {
            for (i in 0 until count) {
                translate(pitch * (i + .5f), size.height * .52f) {
                    scale(1f, scaleY, Offset.Zero) { drawCircle(mask, reach, Offset.Zero) }
                }
            }
        }
    })
}

// Dialogs and ModalBottomSheet use separate windows. Let SurfaceFlinger handle
// the backdrop there rather than sampling another Compose tree.
@Composable
private fun windowBlurAvailable(): Boolean {
    if (Build.VERSION.SDK_INT < 31 || LocalIdentity.current != Identity.NEBULA ||
        LocalGlass.current.mode == GlassMode.OFF) return false
    // The full player deliberately owns no page recording. A dialog above it
    // can still use system blur, subject to the same power and memory limits.
    if (LocalGlassSource.current == null && !rememberLayerSupport()) return false
    val manager = LocalContext.current.getSystemService(WindowManager::class.java) ?: return false
    var enabled by remember(manager) { mutableStateOf(manager.isCrossWindowBlurEnabled) }
    DisposableEffect(manager) {
        val listener = java.util.function.Consumer<Boolean> { enabled = it }
        manager.addCrossWindowBlurEnabledListener(listener)
        onDispose { manager.removeCrossWindowBlurEnabledListener(listener) }
    }
    return enabled
}

@Composable
private fun WindowBlur(enabled: Boolean) {
    if (Build.VERSION.SDK_INT < 31 || !enabled) return
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val glass = LocalGlass.current
    val radius = with(LocalDensity.current) { (glass.blur * .85f).dp.roundToPx().coerceAtMost((glass.blur * 2.4f).toInt()) }
    DisposableEffect(window, radius) {
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        window.attributes = window.attributes.apply { setBlurBehindRadius(radius) }
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND) }
    }
}

@Composable
private fun modalColor(supported: Boolean): Color {
    val colors = MaterialTheme.colorScheme
    val surface = if (colors.background == Color.Black) Color.Black else colors.surfaceContainerHigh
    val glass = LocalGlass.current
    return if (supported) {
        val transmission = (glass.transparency * (.0055f + .003f * glass.strength)).coerceIn(.08f, .32f)
        surface.copy(alpha = 1f - transmission)
    } else surface
}

@Composable
private fun DialogTitle(ui: Identity, title: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val width = Modifier.fillMaxWidth()
    when (ui) {
        Identity.NEBULA -> title()
        Identity.AURORA -> Column(width, Arrangement.spacedBy(9.dp)) {
            ProvideTextStyle(type.headlineSmall) { title() }
            Spacer(Modifier.size(44.dp, 1.dp).background(c.primary))
        }
        Identity.MONOLITH -> Column(width, Arrangement.spacedBy(8.dp)) {
            ProvideTextStyle(type.titleLarge) { title() }
            HorizontalDivider(color = c.onSurface)
        }
        Identity.MOSAIC -> Box(width.background(c.primaryContainer, MaterialTheme.shapes.medium).padding(12.dp)) {
            ProvideTextStyle(type.titleLarge) { title() }
        }
        Identity.CASSETTE -> Box(width.paperStrip().padding(start = 22.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)) {
            CompositionLocalProvider(LocalContentColor provides Carbon) { ProvideTextStyle(type.titleMedium) { title() } }
        }
        Identity.PIXEL -> Row(width.background(Lcd).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            DotSymbol(Sprite.RIGHT, color = LcdInk)
            CompositionLocalProvider(LocalContentColor provides LcdInk) { ProvideTextStyle(type.titleMedium) { title() } }
        }
        Identity.HIFI -> Row(width, verticalAlignment = Alignment.CenterVertically) {
            Pilot(true, Modifier.padding(end = 8.dp))
            ProvideTextStyle(type.titleMedium.copy(color = Phosphor)) { title() }
        }
        Identity.VAPOR -> Box(width.background(Brush.horizontalGradient(listOf(Lagoon, Coral))).padding(9.dp)) {
            CompositionLocalProvider(LocalContentColor provides Midnight) { ProvideTextStyle(type.titleLarge) { title() } }
        }
    }
}

@Composable
internal fun GlassDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
) {
    val ui = LocalIdentity.current
    val frame = MaterialTheme.shapes.extraLarge
    val c = MaterialTheme.colorScheme
    val blur = windowBlurAvailable()
    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = if (ui == Identity.NEBULA) Modifier.rim(frame).reflection(c.primary, c.background.luminance() > .5f,
            blur)
        else Modifier.clip(frame).background(c.background).housing(),
        containerColor = if (ui == Identity.NEBULA) modalColor(blur) else Color.Transparent, tonalElevation = 0.dp,
        title = {
            WindowBlur(blur)
            DialogTitle(ui, title)
        }, text = text,
        confirmButton = confirmButton, dismissButton = dismissButton
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlassSheet(onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val shape = if (ui == Identity.NEBULA) MaterialTheme.shapes.extraLarge else MaterialTheme.shapes.medium
    val blur = windowBlurAvailable()
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = if (ui == Identity.NEBULA) Modifier.rim(shape)
            .reflection(c.primary, c.background.luminance() > .5f,
                blur) else Modifier,
        shape = shape, containerColor = if (ui == Identity.NEBULA) modalColor(blur) else c.background,
        tonalElevation = 0.dp,
        dragHandle = {
            if (ui == Identity.NEBULA) BottomSheetDefaults.DragHandle()
            else Box(Modifier.fillMaxWidth().height(28.dp), Alignment.Center) {
                when (ui) {
                    Identity.PIXEL -> DotSymbol(Sprite.HANDLE, "Deslizar")
                    Identity.CASSETTE, Identity.HIFI -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        repeat(3) { Spacer(Modifier.size(53.dp, 2.dp).background(c.outline)) }
                    }
                    Identity.VAPOR -> Spacer(Modifier.size(75.dp, 4.dp)
                        .background(Brush.horizontalGradient(listOf(Lagoon, Coral))))
                    else -> Spacer(Modifier.size(42.dp, if (ui == Identity.MONOLITH) 1.dp else 4.dp)
                        .background(c.outline, RoundedCornerShape(4.dp)))
                }
            }
        }
    ) {
        WindowBlur(blur)
        if (ui == Identity.NEBULA) content()
        else Column(Modifier.fillMaxWidth().housing(), content = content)
    }
}
