package com.andrewdebug.astraly.data

import kotlinx.serialization.Serializable

internal val bandHz = listOf(31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

internal enum class LevelMode(val label: String) {
    LIGHT("Suave"), STANDARD("Padrão"), NIGHT("Noturno")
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
    val seconds: Int = 5
) {
    fun safe() = copy(
        gains = List(bandHz.size) { gains.getOrNull(it)?.coerceIn(-12, 12) ?: 0 },
        preamp = preamp.coerceIn(-12, 6), bass = bass.coerceIn(0, 9), seconds = seconds.coerceIn(1, 12)
    )
}

internal enum class Welcome { NEW, UPDATE, DONE }
internal const val ECHO_VERSION = 6
