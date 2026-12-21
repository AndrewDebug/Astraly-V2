package com.andrewdebug.astraly.ui

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewdebug.astraly.ui.Identity.*
import com.andrewdebug.astraly.data.Appearance
import com.andrewdebug.astraly.data.StudioDesign
import com.andrewdebug.astraly.data.StudioShelf

internal enum class InterfaceGroup(val label: String) { MODERN("Modernas"), RETRO("Retrô") }

// Art directions are keyed by the stable identity ID, never by its position in the gallery.
internal enum class Identity(
    val id: String, val title: String, val group: InterfaceGroup, val description: String,
    val accent: Color, val radius: Int, val lanes: Int, val artSize: Int,
    val family: FontFamily = FontFamily.Default
) {
    NEBULA("nebula", "Nebula", InterfaceGroup.MODERN, "Capas flutuantes, vidro óptico e um player que acompanha as cores de cada faixa.",
        Color(0xFFC5A3FF), 16, 1, 48),
    AURORA("aurora", "Aurora", InterfaceGroup.MODERN, "Uma edição de música em capítulos. Abra as fotografias, percorra as seleções e leia as letras em cena.",
        Color(0xFFEED9B7), 5, 1, 88, FontFamily.Serif),
    MONOLITH("monolith", "Monolith", InterfaceGroup.MODERN, "Uma coleção tipográfica com índice alfabético, seções recolhíveis e um player para ouvir sem distrações.",
        Color.White, 0, 4, 36),
    MOSAIC("mosaic", "Mosaic", InterfaceGroup.MODERN, "Um mural de música com destaques interligados. Toque em uma peça para abrir a seleção completa.",
        Color(0xFFC5F47A), 20, 2, 68),
    CASSETTE("cassette", "Cassette", InterfaceGroup.RETRO, "Escolha uma fita pela lombada, leia o encarte e veja a fita passar entre os carretéis.",
        Color(0xFFFFA570), 5, 2, 54, FontFamily.Monospace),
    PIXEL("pixel", "Pixel", InterfaceGroup.RETRO, "Um aparelho de bolso com matriz de pontos, programas por página e teclas de comando.",
        Color(0xFFB5F58D), 0, 3, 40, FontFamily.Monospace),
    HIFI("hifi", "Hi-Fi", InterfaceGroup.RETRO, "Sintonize uma seleção, regule o som no rack e acompanhe o nível do sinal quando disponível.",
        Color(0xFFFFD589), 6, 3, 48, FontFamily.Monospace),
    VAPOR("vapor", "Vapor", InterfaceGroup.RETRO, "Passeie por galerias suspensas, escadarias e arcos. As capas abrem passagens entre as salas.",
        Color(0xFFFFAECA), 9, 1, 64),
    LUMEN("lumen", "Lumen", InterfaceGroup.MODERN, "Um jardim de pequenas descobertas. Capas em pétalas, papel tingido e um caderno para ouvir devagar.",
        Color(0xFFA44839), 24, 2, 56, FontFamily.Serif),
    DISC("disc", "Disc", InterfaceGroup.RETRO, "Gire o estojo, folheie o encarte e encaixe o disco no leitor. Descubra edições físicas ou componha a sua.",
        Color(0xFFEDEAE3), 8, 2, 58, FontFamily.SansSerif);

    companion object {
        fun from(id: String?) = entries.firstOrNull { it.id == id } ?: NEBULA
    }
}

internal val LocalDesign = compositionLocalOf { StudioDesign() }
internal val LocalShelves = compositionLocalOf { emptyMap<String, StudioShelf>() }
internal val LocalFoundation = compositionLocalOf { Appearance() }
internal val LocalIdentity = compositionLocalOf { NEBULA }

@Composable
internal fun InterfaceTheme(identity: Identity, draft: StudioDesign? = null, content: @Composable () -> Unit) {
    val design = draft ?: LocalShelves.current[identity.id]?.design ?: StudioDesign()
    val baseLook = LocalFoundation.current
    val look = remember(baseLook, design, identity) { design.applyTo(baseLook, identity == NEBULA) }
    val base = MaterialTheme.typography
    val alternate = identity != NEBULA
    val colors = if (!alternate) appearanceScheme(look) else remember(identity, design.finish, design.accent) {
        val seed = design.accent?.let { Color(it or 0xff000000.toInt()) } ?: identity.accent
        if (identity == LUMEN) {
            val sheet = listOf(Color(0xFFFFF6EB), Color(0xFFEFF6EC), Color(0xFFFCF0F3))[design.finish]
            val pen = Color(0xFF352B29)
            fun wash(p: Float) = androidx.compose.ui.graphics.lerp(sheet, seed, p)
            tonalScheme(seed, light = true, black = false).copy(background = sheet, surface = sheet,
                onSurface = pen, onBackground = pen, onSurfaceVariant = Color(0xFF675751),
                surfaceContainerLowest = Color.White, surfaceContainerLow = wash(.035f),
                surfaceContainer = wash(.065f), surfaceContainerHigh = wash(.105f),
                surfaceContainerHighest = wash(.15f), outlineVariant = wash(.26f))
        } else identity.studioPalette(if (identity == DISC && design.accent == null) seed else tonalScheme(seed, false, false).primary, design.finish)
    }
    val type = if (!alternate) base else remember(identity, base) {
        val family = if (identity == VAPOR) FontFamily.Serif else identity.family
        val body = if (identity == PIXEL || identity == MONOLITH) family else FontFamily.Default
        val tight = identity == MONOLITH
        val weight = when (identity) {
            LUMEN, AURORA, DISC -> FontWeight.Normal
            MONOLITH -> FontWeight.Medium
            VAPOR -> FontWeight.SemiBold
            HIFI -> FontWeight.Medium
            else -> FontWeight.Bold
        }
        val slant = if (identity == AURORA) FontStyle.Italic else FontStyle.Normal
        base.copy(
            headlineMedium = base.headlineMedium.copy(fontFamily = family, fontWeight = weight,
                fontStyle = slant, letterSpacing = if (tight) (-.8).sp else 0.sp,
                fontSize = if (identity == AURORA) 32.sp else if (tight) 27.sp else 25.sp,
                lineHeight = if (identity == AURORA) 38.sp else 32.sp),
            headlineSmall = base.headlineSmall.copy(fontFamily = family, fontWeight = weight, fontStyle = slant),
            titleLarge = base.titleLarge.copy(fontFamily = family, fontWeight = weight, fontStyle = slant),
            titleMedium = base.titleMedium.copy(fontFamily = body, fontSize = if (tight) 15.sp else 16.sp),
            labelLarge = base.labelLarge.copy(fontFamily = family, letterSpacing = if (identity == HIFI) 1.sp else .2.sp),
            labelMedium = base.labelMedium.copy(fontFamily = family),
            bodyMedium = base.bodyMedium.copy(fontFamily = body, fontSize = if (tight) 13.sp else 14.sp)
        )
    }
    val shapes = if (!alternate) MaterialTheme.shapes else remember(identity, design.finish) {
        fun shape(n: Int) = if (identity == VAPOR) CutCornerShape(topStart = n.dp, bottomEnd = n.dp)
            else RoundedCornerShape(n.dp)
        val r = if (identity == MOSAIC) listOf(20, 5, 32)[design.finish] else identity.radius
        Shapes(shape(r/4), shape(r/2), shape(r), shape(r), shape(r))
    }
    val spacing = when (identity) {
        MONOLITH, PIXEL -> Spacing(12.dp, medium = 8.dp, section = 14.dp)
        MOSAIC, HIFI, CASSETTE -> Spacing(12.dp, section = 16.dp)
        else -> LocalSpacing.current
    }
    val rhythm = remember(spacing, design.density) {
        val step = when (design.density) { 1 -> .75f; 2 -> 1.35f; else -> 1f }
        spacing.copy(gutter = spacing.gutter * step, medium = spacing.medium * step, section = spacing.section * step,
            large = spacing.large * step, small = spacing.small * step)
    }
    val style = remember(type, design.typography) {
        val font = when (design.typography) {
            1 -> FontFamily.Serif
            2 -> FontFamily.SansSerif
            3 -> FontFamily.Monospace
            else -> null
        }
        if (font == null) type else type.copy(
            headlineMedium = type.headlineMedium.copy(fontFamily = font), headlineSmall = type.headlineSmall.copy(fontFamily = font),
            headlineLarge = type.headlineLarge.copy(fontFamily = font), titleLarge = type.titleLarge.copy(fontFamily = font),
            titleMedium = type.titleMedium.copy(fontFamily = font), bodyMedium = type.bodyMedium.copy(fontFamily = font),
            bodyLarge = type.bodyLarge.copy(fontFamily = font), labelLarge = type.labelLarge.copy(fontFamily = font))
    }
    CompositionLocalProvider(LocalIdentity provides identity, LocalSpacing provides rhythm, LocalDesign provides design,
        LocalMotion provides look.motion, LocalGlass provides look.glass, LocalAppearance provides look) {
        MaterialTheme(colorScheme = colors, typography = style, shapes = shapes, content = content)
    }
}


// Each material has its own neutral scale. Never override the user's Nebula tones.
private fun Identity.studioPalette(ink: Color, finish: Int): ColorScheme {
    val base = tonalScheme(ink, light = false, black = this == MONOLITH)
    val ground = when (this) {
        AURORA -> Color(0xFF101315)
        MONOLITH -> listOf(Color.Black, Color(0xFF151515), Color(0xFF161411))[finish]
        MOSAIC -> Color(0xFF141524)
        CASSETTE -> Color(0xFF1A1917)
        PIXEL -> Color(0xFF091C13)
        HIFI -> Color(0xFF100F0E)
        VAPOR -> Color(0xFF15102B)
        DISC -> listOf(Color(0xFF0D0D0D), Color(0xFF141313), Color(0xFF101411))[finish]
        NEBULA, LUMEN -> return base
    }
    val paper = when (this) {
        DISC -> Color(0xFFF3F2ED)
        AURORA -> Color(0xFFF7F2E6)
        MOSAIC -> Color(0xFFF4F5FF)
        CASSETTE -> Color(0xFFF6E9CE)
        PIXEL -> Color(0xFFDAF8BB)
        HIFI -> Color(0xFFF3E9DA)
        VAPOR -> Color(0xFFFFF0FB)
        else -> Color(0xFFF4F4F4)
    }
    val signal = when (this) {
        MOSAIC -> Color(0xFFA6B6FF)
        VAPOR -> Color(0xFF91EFE8)
        AURORA -> Color(0xFFB5DBD4)
        else -> base.primary
    }
    fun shade(amount: Float) = androidx.compose.ui.graphics.lerp(ground, paper, amount)
    return base.copy(background = ground, surface = ground, onBackground = paper, onSurface = paper,
        primary = if (this == DISC && ink == accent) paper else base.primary,
        secondary = signal, surfaceContainerLowest = ground, surfaceContainerLow = shade(.042f),
        surfaceContainer = shade(.075f), surfaceContainerHigh = shade(.12f),
        surfaceContainerHighest = shade(.16f), surfaceVariant = shade(.14f),
        primaryContainer = androidx.compose.ui.graphics.lerp(ground, ink, .20f),
        onPrimaryContainer = paper, onSurfaceVariant = shade(.75f), outlineVariant = shade(.22f))
}
