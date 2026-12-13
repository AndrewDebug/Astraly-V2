package com.andrewdebug.astraly.data

import androidx.datastore.preferences.core.*

internal enum class ThemeMode(val label: String) {
    DARK("Nebula Dark"), AMOLED("AMOLED"), SYSTEM("Sistema")
}

internal enum class Palette(val label: String, val rgb: Int = 0xC5A3FF) {
    NEBULA("Nebula"), OCEAN("Ocean", 0x79C6FF), AURORA("Aurora", 0x72E2B2),
    ROSE("Rose", 0xFFA7D1), SOLAR("Solar", 0xFFCF68), CRIMSON("Crimson", 0xFF8989),
    LUNAR("Lunar", 0xDEDEDE), CUSTOM("Personalizado"), DYNAMIC("Android")
}

internal enum class GlassMode(val label: String, val blur: Int, val transparency: Int) {
    OFF("Desativado", 0, 0), SOFT("Suave", 12, 30),
    BALANCED("Equilibrado", 16, 36), INTENSE("Intenso", 20, 42)
}

internal data class Glass(
    val mode: GlassMode = GlassMode.SOFT,
    val blur: Int = mode.blur,
    val transparency: Int = mode.transparency
) {
    fun bounded() = if (mode == GlassMode.OFF) Glass(mode)
        else copy(blur = blur.coerceIn(6, 22), transparency = transparency.coerceIn(16, 44))
}

internal enum class PlayerBackdrop(val label: String) {
    ART("Capa"), THEME("Tema"), BLACK("Preto")
}

internal enum class Motion(val label: String) {
    OFF("Desativadas"), REDUCED("Reduzidas"), NORMAL("Normais")
}

internal data class Appearance(
    val theme: ThemeMode = ThemeMode.DARK,
    val palette: Palette = Palette.NEBULA,
    val custom: Int = Palette.NEBULA.rgb,
    val glass: Glass = Glass(),
    val backdrop: PlayerBackdrop = PlayerBackdrop.ART,
    val waves: Boolean = true,
    val gestures: Boolean = true,
    val haptics: Boolean = true,
    val codec: Boolean = true,
    val motion: Motion = Motion.NORMAL
)

// Store stable names, never ordinal positions. Keep the legacy flag readable both ways.
internal object AppearanceKeys {
    private val amoled = booleanPreferencesKey("amoled")
    private val theme = stringPreferencesKey("theme")
    private val palette = stringPreferencesKey("palette")
    private val custom = intPreferencesKey("custom_rgb")
    private val glass = stringPreferencesKey("glass")
    private val blur = intPreferencesKey("glass_blur")
    private val transparency = intPreferencesKey("glass_transparency")
    private val backdrop = stringPreferencesKey("player_backdrop")
    private val waves = booleanPreferencesKey("player_waves")
    private val gestures = booleanPreferencesKey("player_gestures")
    private val haptics = booleanPreferencesKey("player_haptics")
    private val codec = booleanPreferencesKey("player_codec")
    private val motion = stringPreferencesKey("motion")

    private inline fun <reified T : Enum<T>> String?.choice(fallback: T) =
        enumValues<T>().firstOrNull { it.name == this } ?: fallback

    fun read(p: Preferences): Appearance {
        val mode = p[glass].choice(GlassMode.SOFT)
        return Appearance(
            theme = p[theme].choice(if (p[amoled] == true) ThemeMode.AMOLED else ThemeMode.DARK),
            palette = p[palette].choice(Palette.NEBULA),
            custom = p[custom]?.takeIf { it in 0..0xffffff } ?: Palette.NEBULA.rgb,
            glass = Glass(mode, p[blur] ?: mode.blur, p[transparency] ?: mode.transparency).bounded(),
            backdrop = p[backdrop].choice(PlayerBackdrop.ART),
            waves = p[waves] ?: true, gestures = p[gestures] ?: true,
            haptics = p[haptics] ?: true, codec = p[codec] ?: true,
            motion = p[motion].choice(Motion.NORMAL)
        )
    }

    fun write(p: MutablePreferences, value: Appearance) {
        p[amoled] = value.theme == ThemeMode.AMOLED
        p[theme] = value.theme.name
        p[palette] = value.palette.name
        p[custom] = value.custom
        p[glass] = value.glass.mode.name
        p[blur] = value.glass.blur
        p[transparency] = value.glass.transparency
        p[backdrop] = value.backdrop.name
        p[waves] = value.waves
        p[gestures] = value.gestures
        p[haptics] = value.haptics
        p[codec] = value.codec
        p[motion] = value.motion.name
    }
}
