package com.andrewdebug.astraly.data

import kotlinx.serialization.Serializable

internal enum class LabStyle(val label: String) {
    BARS("Spectrum Bars"), WAVEFORM("Waveform"), CIRCULAR("Circular Spectrum"),
    AURORA("Aurora"), PULSE("Pulse"), MINIMAL("Minimal")
}

internal enum class LabPalette(val label: String) {
    COVER("Da capa"), NEBULA("Nebula"), CUSTOM("Personalizada")
}

@Serializable
internal data class AudioLabSettings(
    val style: LabStyle = LabStyle.BARS,
    val palette: LabPalette = LabPalette.COVER,
    val first: Int = 0xC5A3FF,
    val second: Int = 0x76D9FA,
    val sensitivity: Int = 100,
    val smoothing: Int = 55,
    val glow: Int = 38,
    val opacity: Int = 95,
    val bars: Int = 48,
    val fps: Int = 30
) {
    fun safe() = copy(
        first = first and 0xffffff, second = second and 0xffffff,
        sensitivity = sensitivity.coerceIn(25, 200), smoothing = smoothing.coerceIn(0, 95),
        glow = glow.coerceIn(0, 100), opacity = opacity.coerceIn(15, 100),
        bars = bars.coerceIn(12, 96), fps = if (fps == 60) 60 else 30
    )
}
