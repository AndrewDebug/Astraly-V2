package com.andrewdebug.astraly.ui

import android.content.*
import android.os.PowerManager
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.andrewdebug.astraly.data.Motion
import android.animation.ValueAnimator
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.abs

// The Studio may animate the visible player preview while keeping the tab
// inactive for capture, data loading and navigation side effects.
internal val LocalStudioMotion = androidx.compose.runtime.compositionLocalOf { false }

@Composable
internal fun playerMotionEnabled(): Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateFlow.collectAsState()
    val focused = LocalWindowInfo.current.isWindowFocused
    val durationScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    return (LocalTabVisible.current || LocalStudioMotion.current) && LocalMotion.current != Motion.OFF && focused && state.isAtLeast(Lifecycle.State.RESUMED) &&
        (durationScale?.scaleFactor ?: 1f) > 0f && ValueAnimator.areAnimatorsEnabled()
}

@Composable
internal fun playerTick(): () -> Unit {
    if (!LocalAppearance.current.haptics) return {}
    val view = LocalView.current
    return remember(view) {
        { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); Unit }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlayerTitle(title: String, style: TextStyle, motion: Boolean) {
    // basicMarquee measures first and only scrolls overflowing content.
    val scroll = if (motion) Modifier.basicMarquee(
        spacing = MarqueeSpacing.fractionOfContainer(.25f), iterations = Int.MAX_VALUE, initialDelayMillis = 1800, velocity = 26.dp
    ) else Modifier
    androidx.compose.runtime.key(title) { Text(title, scroll, style = style, maxLines = 1, softWrap = false,
        overflow = if (motion) TextOverflow.Clip else TextOverflow.Ellipsis) }
}

// Only the artwork accepts horizontal drags. Keep taps, the slider and the
// transport buttons outside this recognizer.
@Composable
internal fun Modifier.artworkGestures(
    trackId: String,
    motion: Boolean,
    next: () -> Unit,
    previous: () -> Unit,
    minimize: () -> Unit,
): Modifier {
    if (!LocalAppearance.current.gestures) return this
    val onNext by rememberUpdatedState(next)
    val onPrevious by rememberUpdatedState(previous)
    val onMinimize by rememberUpdatedState(minimize)
    var drag by remember(trackId) { mutableStateOf(Offset.Zero) }
    val x = animateFloatAsState(if (motion) drag.x else 0f, tween(105), label = "Deslizar capa")
    val y = animateFloatAsState(if (motion) drag.y.coerceAtLeast(0f) else 0f, tween(105), label = "Recolher")
    return pointerInput(trackId) {
        val threshold = (size.width * .17f).coerceIn(40.dp.toPx(), 84.dp.toPx())
        detectDragGestures(
            onDragStart = { drag = Offset.Zero },
            onDragCancel = { drag = Offset.Zero },
            onDragEnd = {
                val dx = drag.x
                val dy = drag.y
                drag = Offset.Zero
                when {
                    dy > threshold && dy > abs(dx) * 1.25f -> onMinimize()
                    abs(dx) > threshold && abs(dx) > abs(dy) * 1.25f ->
                        if (dx < 0f) onNext() else onPrevious()
                }
            },
            onDrag = { change, delta ->
                change.consume()
                drag += delta
            }
        )
    }.graphicsLayer {
        val limit = 18.dp.toPx()
        translationX = (x.value * .17f).coerceIn(-limit, limit)
        translationY = (y.value * .17f).coerceAtMost(limit)
    }
}


// Supply the system setting once. Window focus and lifecycle are read at
// the point of use, including inside the separate Studio and Room windows.
internal val LocalPowerSaving = compositionLocalOf { false }

@Composable
internal fun rememberPowerSaving(): Boolean {
    val context=LocalContext.current
    val power=remember(context) { context.getSystemService(PowerManager::class.java) }
    var saving by remember(power) { mutableStateOf(power?.isPowerSaveMode==true) }
    DisposableEffect(context) {
        val watch=object : BroadcastReceiver() {
            override fun onReceive(context: Context,intent: Intent) { saving=power?.isPowerSaveMode==true }
        }
        ContextCompat.registerReceiver(context,watch,IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        saving=power?.isPowerSaveMode==true
        onDispose { context.unregisterReceiver(watch) }
    }
    return saving
}

@Composable
internal fun nostalgiaMotion() = !LocalPowerSaving.current && LocalMotion.current==Motion.NORMAL && playerMotionEnabled()
