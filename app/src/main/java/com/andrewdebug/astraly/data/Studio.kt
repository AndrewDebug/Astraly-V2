package com.andrewdebug.astraly.data

import kotlinx.serialization.Serializable

// Index zero inherits the original art direction. Append options rather than
// reordering them. A missing design leaves all build 12 preferences intact.
@Serializable
internal data class Optics(
    val reflection: Int = 42,
    val refraction: Int = 54,
    val depth: Int = 42,
    val tint: Int = 9,
    val chroma: Int = 55
) {
    fun bounded() = Optics(reflection.percent(), refraction.percent(), depth.percent(), tint.percent(), chroma.percent())
}

private fun Int.percent() = coerceIn(0, 100)

@Serializable
internal data class StudioDesign(
    val finish: Int = 0,
    val detail: Int = 0,
    val arrangement: Int = 0,
    val accent: Int? = null,
    val typography: Int = 0,
    val density: Int = 0,
    val navigation: Int = 0,
    val firstLibrary: Int = -1,
    val chapters: List<String> = emptyList(),
    val mini: Int = 0,
    val transport: Int = 0,
    val scale: Int = 0,
    val verse: Int = 0,
    val movement: Int = 0,
    val silentTouch: Boolean = false,
    val optics: Optics = Optics(),
    val disc: DiscArt = DiscArt(),
    val glass: Glass? = null
) {
    fun bounded() = copy(
        finish = finish.coerceIn(0, 2), detail = detail.coerceIn(0, 2), arrangement = arrangement.coerceIn(0, 2),
        accent = accent?.takeIf { it in 0..0xffffff }, typography = typography.coerceIn(0, 3),
        density = density.coerceIn(0, 2), navigation = navigation.coerceIn(0, 2), firstLibrary = firstLibrary.coerceIn(-1, 5),
        chapters = chapters.distinct().take(9), mini = mini.coerceIn(0, 2), transport = transport.coerceIn(0, 2),
        scale = scale.coerceIn(0, 3), verse = verse.coerceIn(0, 2), movement = movement.coerceIn(0, 2),
        disc = disc.safe(), optics = optics.bounded(), glass = glass?.bounded()
    )

    fun applyTo(base: Appearance, nebula: Boolean): Appearance = base.copy(
        glass = if (nebula) glass ?: base.glass else base.glass,
        palette = if (nebula && accent != null) Palette.CUSTOM else base.palette,
        custom = if (nebula) accent ?: base.custom else base.custom,
        motion = when {
            movement == 2 || base.motion == Motion.OFF -> Motion.OFF
            movement == 1 -> Motion.REDUCED
            else -> base.motion
        },
        haptics = base.haptics && !silentTouch,
        lyrics = when (verse) {
            1 -> base.lyrics.copy(centered = false, size = (base.lyrics.size - 3).coerceAtLeast(18))
            2 -> base.lyrics.copy(centered = true, size = (base.lyrics.size + 4).coerceAtMost(42))
            else -> base.lyrics
        }
    )
}

@Serializable
internal data class StudioPreset(val name: String, val design: StudioDesign)

@Serializable
internal data class ClassicStyle(
    val finish: Int = 0,
    val accent: Int = 0,
    val keys: Int = 0,
    val display: Int = 0,
    val haptics: Boolean = true,
    val pattern: Int = 0,
    val intensity: Int = 42,
    val pitch: Int = 100
) {
    fun bounded() = copy(
        pattern = pattern.coerceIn(0, 5), intensity = intensity.percent(), pitch = pitch.coerceIn(60, 180),
        finish = finish.coerceIn(0, 4), accent = accent.coerceIn(0, 5),
        keys = keys.coerceIn(0, 2), display = display.coerceIn(0, 3)
    )
}

@Serializable
internal data class StudioShelf(
    val design: StudioDesign = StudioDesign(),
    val presets: List<StudioPreset> = emptyList(),
    val classic: ClassicStyle? = null,
    val wheel: WheelStyle? = null,
    val retro: RetroStyle? = null
) {
    fun bounded() = copy(retro = retro?.bounded(), wheel = wheel?.bounded(), classic = classic?.bounded(), design = design.bounded(), presets = presets.map {
        StudioPreset(it.name.trim().take(48), it.design.bounded())
    }.filter { it.name.isNotBlank() }.distinctBy { it.name.lowercase() })
}

@Serializable
internal data class WheelStyle(
    val body: Int = 0, val dial: Int = 0, val glass: Int = 0, val accent: Int = 0,
    val type: Int = 0, val pattern: Int = 0, val intensity: Int = 44, val pitch: Int = 100,
    val ink: Int = 0, val sensitivity: Int = 100, val accelerate: Boolean = true,
    val feedback: Boolean = true, val animate: Boolean = true, val layout: Int = 0,
    val density: Int = 1, val shortcut: Int = 0, val technical: Boolean = true,
    val lcdCover: Boolean = true, val menuMode: Int = 0, val spaceGray: Boolean = false
) {
    fun bounded() = copy(pattern = pattern.coerceIn(0, 5), intensity = intensity.coerceIn(0, 100),
        pitch = pitch.coerceIn(60, 180), sensitivity = sensitivity.coerceIn(50, 180),
        type = type.coerceIn(0, 3), layout = layout.coerceIn(0, 2), density = density.coerceIn(0, 2),
        shortcut = shortcut.coerceIn(0, 3), menuMode = menuMode.coerceIn(0, 2))
}

@Serializable
internal data class RetroStyle(
    val finish: Int = 0, val color: Int = 0, val screen: Int = 0,
    val pattern: Int = 0, val keys: Int = 0, val light: Int = 80,
    val speed: Int = 100, val feedback: Boolean = true,
    val sides: Boolean = true, val scanlines: Boolean = true, val meters: Boolean = true
) {
    fun bounded() = copy(finish=finish.coerceIn(0,3), color=color.coerceIn(0,6),
        screen=screen.coerceIn(0,3), pattern=pattern.coerceIn(0,5), keys=keys.coerceIn(0,2),
        light=light.percent(), speed=if(speed==0) 0 else speed.coerceIn(50,150))
}
