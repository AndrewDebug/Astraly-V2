package com.andrewdebug.astraly.data

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.sin

internal val bandHz = listOf(31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

internal enum class LevelMode(val label: String) {
    LIGHT("Suave"), STANDARD("Padrão"), NIGHT("Noturno")
}

internal enum class LevelSource(val label: String) { TRACK("Faixa"), ALBUM("Álbum") }

internal enum class FadeCurve(val label: String) {
    SMOOTH("Suave"), LINEAR("Linear"), POWER("Equal Power");

    // Evaluate the same law for the preview and both players (t and 1 - t).
    fun gain(t: Double): Float = when (this) {
        SMOOTH -> (sin(PI * t / 2) * (1.0 - .15 * sin(PI * t))).toFloat()
        LINEAR -> t.toFloat()
        POWER -> sin(PI * t / 2).toFloat()
    }
}

@Serializable
internal data class EchoSettings(
    val equalizer: Boolean = false,
    val gains: List<Int> = List(bandHz.size) { 0 },
    val preamp: Int = 0,
    val bass: Int = 0,
    val gapless: Boolean = false,
    val normalize: Boolean = false,
    val mode: LevelMode = LevelMode.STANDARD,
    val crossfade: Boolean = false,
    val seconds: Int = 5,
    val frequencies: List<Int> = bandHz,
    val presetId: String? = null,
    val fade: FadeCurve = FadeCurve.SMOOTH,
    val skipAlbum: Boolean = false,
    val skipLive: Boolean = false,
    val automaticOnly: Boolean = true,
    val albumGapless: Boolean = false,
    val source: LevelSource = LevelSource.TRACK,
    val intensity: Int = 100
) {
    val leveling get() = normalize && intensity > 0
    val curve get() = EqCurve(1, frequencies, gains, preamp, bass)

    fun select(preset: SoundPreset) = copy(
        presetId = preset.id, frequencies = preset.curve.frequencies, gains = preset.curve.gains,
        preamp = preset.curve.preamp, bass = preset.curve.bass
    )

    fun safe(): EchoSettings {
        val hz = frequencies.takeIf(::validBands) ?: bandHz
        return copy(
            frequencies = hz, intensity = intensity.coerceIn(0, 100),
            gains = List(hz.size) { gains.getOrNull(it)?.coerceIn(-12, 12) ?: 0 },
            preamp = preamp.coerceIn(-12, 6), bass = bass.coerceIn(0, 9), seconds = seconds.coerceIn(1, 12)
        )
    }
}

internal const val WELCOME_VERSION = 42

internal enum class Welcome { NEW, UPDATE, DONE }

internal fun welcomeStage(completed: Int?, existing: Boolean): Welcome = when {
    (completed ?: 0) >= WELCOME_VERSION -> Welcome.DONE
    completed != null || existing -> Welcome.UPDATE
    else -> Welcome.NEW
}
