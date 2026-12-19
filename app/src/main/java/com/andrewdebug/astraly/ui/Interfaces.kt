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

internal enum class InterfaceGroup(val label: String) { MODERN("Modernas"), RETRO("Retrô") }

// Stable IDs are the only presentation data that crosses into persistence.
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
        Color(0xFFFFAECA), 9, 1, 64);

    companion object {
        fun from(id: String?) = entries.firstOrNull { it.id == id } ?: NEBULA
    }
}

internal val LocalIdentity = compositionLocalOf { NEBULA }

@Composable
internal fun InterfaceTheme(identity: Identity, content: @Composable () -> Unit) {
    val base = MaterialTheme.typography
    val alternate = identity != NEBULA
    val colors = if (!alternate) MaterialTheme.colorScheme else remember(identity) {
        identity.studioPalette()
    }
    val type = if (!alternate) base else remember(identity, base) {
        val family = if (identity == VAPOR) FontFamily.Serif else identity.family
        val body = if (identity == PIXEL || identity == MONOLITH) family else FontFamily.Default
        val tight = identity == MONOLITH
        val weight = when (identity) {
            AURORA -> FontWeight.Normal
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
    val shapes = if (!alternate) MaterialTheme.shapes else remember(identity) {
        fun shape(n: Int) = if (identity == VAPOR) CutCornerShape(topStart = n.dp, bottomEnd = n.dp)
            else RoundedCornerShape(n.dp)
        val r = identity.radius
        Shapes(shape(r/4), shape(r/2), shape(r), shape(r), shape(r))
    }
    val spacing = when (identity) {
        MONOLITH, PIXEL -> Spacing(12.dp, medium = 8.dp, section = 14.dp)
        MOSAIC, HIFI, CASSETTE -> Spacing(12.dp, section = 16.dp)
        else -> LocalSpacing.current
    }
    CompositionLocalProvider(LocalIdentity provides identity, LocalSpacing provides spacing) {
        MaterialTheme(colorScheme = colors, typography = type, shapes = shapes, content = content)
    }
}


// Each material has its own neutral scale. Never override the user's Nebula tones.
private fun Identity.studioPalette(): ColorScheme {
    val base = tonalScheme(accent, light = false, black = this == MONOLITH)
    val ground = when (this) {
        AURORA -> Color(0xFF101315)
        MONOLITH -> Color.Black
        MOSAIC -> Color(0xFF141524)
        CASSETTE -> Color(0xFF1A1917)
        PIXEL -> Color(0xFF091C13)
        HIFI -> Color(0xFF100F0E)
        VAPOR -> Color(0xFF15102B)
        NEBULA -> return base
    }
    val paper = when (this) {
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
        secondary = signal, surfaceContainerLowest = ground, surfaceContainerLow = shade(.042f),
        surfaceContainer = shade(.075f), surfaceContainerHigh = shade(.12f),
        surfaceContainerHighest = shade(.16f), surfaceVariant = shade(.14f),
        primaryContainer = androidx.compose.ui.graphics.lerp(ground, accent, .20f),
        onPrimaryContainer = paper, onSurfaceVariant = shade(.75f), outlineVariant = shade(.22f))
}
