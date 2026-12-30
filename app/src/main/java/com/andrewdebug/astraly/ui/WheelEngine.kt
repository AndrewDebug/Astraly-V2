package com.andrewdebug.astraly.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.*

internal enum class DialKey(val title: String, val alignment: Alignment) {
    MENU("Voltar", Alignment.TopCenter), PREVIOUS("Faixa anterior", Alignment.CenterStart),
    PLAY("Reproduzir ou pausar", Alignment.BottomCenter), NEXT("Próxima faixa", Alignment.CenterEnd),
    CENTER("Confirmar", Alignment.Center)
}

// A partial detent survives direction changes. Reduce the difference, not the
// absolute angles, to the principal interval at the seam.
internal class AngularSteps(private val sensitivity: Int, private val acceleration: Boolean) {
    private var residual = 0.0
    private var last = 0L
    fun move(from: Offset, to: Offset, time: Long): Int {
        val angle = atan2((from.x * to.y - from.y * to.x).toDouble(),
            (from.x * to.x + from.y * to.y).toDouble())
        residual += angle * sensitivity / 100
        val step = PI / 12
        val count = (residual / step).toInt()
        if (count == 0) return 0
        residual -= count * step
        val fast = acceleration && last != 0L && time - last in 1..36
        last = time
        return if (fast) count * 2 else count
    }
}

internal class DialActions(
    val owner: Any,
    val enabled: (DialKey) -> Boolean,
    val click: (DialKey) -> Unit,
    val home: () -> Unit,
    val rotate: (Int) -> Boolean,
    val finish: (Boolean) -> Unit = {},
    val accelerating: Boolean = true,
    val confirm: String = "Confirmar seleção"
)

private fun hit(offset: Offset, radius: Float, hub: Float): DialKey? {
    val r = offset.getDistance() / radius
    if (r <= hub) return DialKey.CENTER
    if (r > 1 || min(abs(offset.x), abs(offset.y)) > .43f * radius) return null
    return if (abs(offset.x) > abs(offset.y)) {
        if (offset.x > 0) DialKey.NEXT else DialKey.PREVIOUS
    } else if (offset.y > 0) DialKey.PLAY else DialKey.MENU
}

@Composable
internal fun DialSurface(face: Face, actions: DialActions, playing: Boolean, modifier: Modifier) {
    val view = LocalView.current
    val live by rememberUpdatedState(actions)
    val haptic by rememberUpdatedState(face.style.feedback && LocalFoundation.current.haptics)
    fun turn(amount: Int): Boolean {
        if (!live.rotate(amount)) return false
        if (haptic) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        return true
    }
    var pressed by remember { mutableStateOf<DialKey?>(null) }
    val ring = Modifier.pointerInput(face, actions.owner) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val radius = size.width / 2f
            val center = Offset(radius, radius)
            val start = down.position - center
            if (start.getDistance() > radius) return@awaitEachGesture
            down.consume()
            val key = hit(start, radius, face.kind.hub)
            val owner = live.owner
            val steps = AngularSteps(face.style.sensitivity, face.style.accelerate && live.accelerating)
            var previous = start
            var drag = false
            var released = false
            var held = false
            pressed = key
            try {
                val deadline = down.uptimeMillis + viewConfiguration.longPressTimeoutMillis
                var remaining = viewConfiguration.longPressTimeoutMillis
                while (live.owner == owner) {
                    val event = if (!held && !drag && key == DialKey.MENU)
                        withTimeoutOrNull(remaining.coerceAtLeast(1)) { awaitPointerEvent() }
                    else awaitPointerEvent()
                    if (event == null) {
                        held = true
                        pressed = null
                        if (live.owner == owner) live.home()
                        continue
                    }
                    val change = event.changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed || owner != live.owner) break
                    change.consume()
                    remaining = deadline - change.uptimeMillis
                    if (held) break
                    val point = change.position - center
                    if ((point - start).getDistance() > viewConfiguration.touchSlop) {
                        drag = true
                        pressed = null
                    }
                    if (drag) {
                        if (key == DialKey.CENTER || point.getDistance() / radius !in face.kind.hub..1.14f) break
                        val ticks = steps.move(previous, point, change.uptimeMillis)
                        previous = point
                        if (ticks != 0) turn(ticks)
                    }
                    if (!change.pressed) {
                        released = true
                        if (!drag && key != null && hit(point, radius, face.kind.hub) == key && live.enabled(key)) {
                            if (remaining > 0) live.click(key) else if (key == DialKey.MENU) live.home()
                        }
                        break
                    }
                }
            } finally {
                pressed = null
                if (drag && owner == live.owner) live.finish(released)
            }
        }
    }
    fun nudge(n: Int) {
        turn(n)
        live.finish(true)
    }
    fun press(key: DialKey): Boolean {
        if (!live.enabled(key)) return false
        live.click(key)
        return true
    }
    Box(modifier.then(ring).semantics {
        contentDescription = "Roda de navegação"
        onClick(actions.confirm) { press(DialKey.CENTER) }
        customActions = listOf("Girar para trás" to -1, "Girar para frente" to 1).map { (label, n) ->
            CustomAccessibilityAction(label) { nudge(n); true }
        }
    }.instrumentKeys(step = ::nudge, activate = { press(DialKey.CENTER) }, home = { live.home() })) {
        DialArt(face, actions, playing, pressed)
        DialKey.entries.forEach { key ->
            Box(Modifier.align(key.alignment).size(48.dp).semantics {
                contentDescription = when (key) {
                    DialKey.CENTER -> actions.confirm
                    DialKey.PLAY -> if (playing) "Pausar" else "Reproduzir"
                    else -> key.title
                }
                role = Role.Button
                if (!actions.enabled(key)) disabled() else onClick { press(key) }
                if (key == DialKey.MENU && actions.enabled(key)) onLongClick("Início") { live.home(); true }
            }.instrumentKeys(enabled = actions.enabled(key), activate = { press(key) }, home = { live.home() }))
        }
    }
}
