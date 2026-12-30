package com.andrewdebug.astraly.ui

import android.view.KeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

// Canvas controls retain their gesture handlers. Tab/D-pad focus is independent of
// pointer input, and activation keys cannot retrigger while held down.
internal fun Modifier.instrumentKeys(
    enabled: Boolean = true,
    step: ((Int) -> Unit)? = null,
    activate: (() -> Unit)? = null,
    home: (() -> Unit)? = null,
    vertical: ((Int) -> Unit)? = null
): Modifier = if (!enabled) this else composed {
    var focused by remember { mutableStateOf(false) }
    onFocusChanged { focused = it.isFocused }
        .drawWithContent {
            drawContent()
            if (focused) {
                drawRect(Color.Black, style = Stroke(7.dp.toPx()))
                drawRect(Color.White, style = Stroke(4.dp.toPx()))
            }
        }.onKeyEvent { input ->
            val key = input.nativeKeyEvent
            val code = key.keyCode
            val direction = when (code) {
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_DOWN -> -1
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP -> 1
                else -> 0
            }
            val adjust = if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN)
                vertical else step
            if (direction != 0 && adjust != null) {
                if (key.action == KeyEvent.ACTION_DOWN) adjust(direction)
                return@onKeyEvent true
            }
            val action = when (code) {
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_SPACE -> activate
                KeyEvent.KEYCODE_MOVE_HOME -> home
                else -> null
            } ?: return@onKeyEvent false
            if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) action()
            true
        }.focusable()
}

internal fun Modifier.adjustArtwork(
    label: String, horizontal: (Int) -> Unit, vertical: (Int) -> Unit,
    zoom: ((Int) -> Unit)? = null, reset: () -> Unit
): Modifier = semantics {
    contentDescription = label
    onClick("Restaurar visualização") { reset(); true }
    customActions = buildList {
        add(CustomAccessibilityAction("Esquerda") { horizontal(-1); true })
        add(CustomAccessibilityAction("Direita") { horizontal(1); true })
        add(CustomAccessibilityAction("Para cima") { vertical(1); true })
        add(CustomAccessibilityAction("Para baixo") { vertical(-1); true })
        if (zoom != null) {
            add(CustomAccessibilityAction("Ampliar") { zoom(1); true })
            add(CustomAccessibilityAction("Reduzir") { zoom(-1); true })
        }
    }
}.instrumentKeys(step = horizontal, vertical = vertical, activate = reset)

// The same clamped image transform is available without pinch or a double tap.
internal fun Modifier.inspectArtwork(
    label: String, scale: Float, limit: Float, pan: androidx.compose.ui.geometry.Offset,
    update: (Float, androidx.compose.ui.geometry.Offset) -> Unit
) = composed {
    var bounds by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    fun move(x: Int, y: Int) {
        val reach = (scale - 1f).coerceAtLeast(0f) / 2f
        update(scale, androidx.compose.ui.geometry.Offset(
            (pan.x + x * bounds.width * .12f).coerceIn(-reach * bounds.width, reach * bounds.width),
            (pan.y - y * bounds.height * .12f).coerceIn(-reach * bounds.height, reach * bounds.height)))
    }
    onSizeChanged { bounds = it }.semantics { stateDescription = "Zoom ${(scale * 100).toInt()}%" }
        .adjustArtwork(label, { move(it, 0) }, { move(0, it) },
            { update((scale + it * .5f).coerceIn(1f,limit), androidx.compose.ui.geometry.Offset.Zero) },
            { update(1f,androidx.compose.ui.geometry.Offset.Zero) })
}
