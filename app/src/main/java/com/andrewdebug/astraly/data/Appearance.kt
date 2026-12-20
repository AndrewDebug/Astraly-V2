package com.andrewdebug.astraly.data

import androidx.datastore.preferences.core.*

internal enum class ThemeMode(val label: String) {
    DARK("Nebula Dark"), LIGHT("Claro"), AMOLED("AMOLED"), SYSTEM("Sistema")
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

@kotlinx.serialization.Serializable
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

internal data class LyricsStyle(
    val size: Int = 28,
    val centered: Boolean = false,
    val motion: Motion = Motion.NORMAL,
    val accent: Boolean = true,
    val opacity: Int = 54,
    val blur: Boolean = false,
    val black: Boolean = false,
    val follow: Boolean = true,
    val blurStrength: Int = 9,
    val immersive: Boolean = false,
    val progressive: Boolean = true,
    val glow: Boolean = true,
    val lift: Boolean = true,
    val atmosphere: Boolean = false,
    val backing: Boolean = true,
    val translations: Boolean = true,
    val romanization: Boolean = true,
    val intervals: Boolean = true,
    val estimateWords: Boolean = false
)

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
    val motion: Motion = Motion.NORMAL,
    val lyrics: LyricsStyle = LyricsStyle()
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
    private val size = intPreferencesKey("lyrics_size")
    private val centered = booleanPreferencesKey("lyrics_centered")
    private val lyricsMotion = stringPreferencesKey("lyrics_motion")
    private val accent = booleanPreferencesKey("lyrics_accent")
    private val opacity = intPreferencesKey("lyrics_opacity")
    private val soften = booleanPreferencesKey("lyrics_blur")
    private val black = booleanPreferencesKey("lyrics_black")
    private val strength = intPreferencesKey("lyrics_strength")
    private val immersive = booleanPreferencesKey("lyrics_immersive")
    private val progressive = booleanPreferencesKey("lyrics_progressive")
    private val glow = booleanPreferencesKey("lyrics_glow")
    private val lift = booleanPreferencesKey("lyrics_lift")
    private val atmosphere = booleanPreferencesKey("lyrics_atmosphere")
    private val backing = booleanPreferencesKey("lyrics_backing")
    private val translations = booleanPreferencesKey("lyrics_translations")
    private val romanization = booleanPreferencesKey("lyrics_romanization")
    private val estimateWords = booleanPreferencesKey("lyrics_estimate_words")
    private val intervals = booleanPreferencesKey("lyrics_intervals")
    private val follow = booleanPreferencesKey("lyrics_follow")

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
            motion = p[motion].choice(Motion.NORMAL),
            lyrics = LyricsStyle(
                size = (p[size] ?: 28).coerceIn(18, 42), centered = p[centered] ?: false,
                motion = p[lyricsMotion].choice(Motion.NORMAL), accent = p[accent] ?: true,
                opacity = (p[opacity] ?: 54).coerceIn(35, 85), blur = p[soften] ?: false,
                black = p[black] ?: false, follow = p[follow] ?: true,
                blurStrength = (p[strength] ?: 9).coerceIn(3, 28),
                immersive = p[immersive] ?: false,
                progressive = p[progressive] ?: true,
                glow = p[glow] ?: true,
                lift = p[lift] ?: true,
                atmosphere = p[atmosphere] ?: false,
                backing = p[backing] ?: true,
                translations = p[translations] ?: true,
                romanization = p[romanization] ?: true,
                intervals = p[intervals] ?: true,
                estimateWords = p[estimateWords] ?: false
            )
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
        p[size] = value.lyrics.size
        p[centered] = value.lyrics.centered
        p[lyricsMotion] = value.lyrics.motion.name
        p[accent] = value.lyrics.accent
        p[opacity] = value.lyrics.opacity
        p[soften] = value.lyrics.blur
        p[black] = value.lyrics.black
        p[strength] = value.lyrics.blurStrength
        p[immersive] = value.lyrics.immersive
        p[progressive] = value.lyrics.progressive
        p[glow] = value.lyrics.glow
        p[lift] = value.lyrics.lift
        p[atmosphere] = value.lyrics.atmosphere
        p[backing] = value.lyrics.backing
        p[translations] = value.lyrics.translations
        p[romanization] = value.lyrics.romanization
        p[estimateWords] = value.lyrics.estimateWords
        p[intervals] = value.lyrics.intervals
        p[follow] = value.lyrics.follow
    }
}
