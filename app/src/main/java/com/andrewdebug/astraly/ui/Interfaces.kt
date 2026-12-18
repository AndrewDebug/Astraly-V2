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
    NEBULA("nebula", "Nebula", InterfaceGroup.MODERN, "A experiência original com vidro, capas arredondadas e a sua paleta.",
        Color(0xFFC5A3FF), 16, 1, 48),
    AURORA("aurora", "Aurora", InterfaceGroup.MODERN, "Capas panorâmicas, manchetes editoriais e um palco para cada álbum.",
        Color(0xFF8EE9DF), 22, 1, 88, FontFamily.Serif),
    MONOLITH("monolith", "Monolith", InterfaceGroup.MODERN, "Preto AMOLED, índices e listas compactas com foco nos títulos.",
        Color.White, 0, 4, 36),
    MOSAIC("mosaic", "Mosaic", InterfaceGroup.MODERN, "Blocos adaptáveis, atalhos e coleções em grade.",
        Color(0xFFFFCA87), 18, 2, 68),
    CASSETTE("cassette", "Cassette", InterfaceGroup.RETRO, "Teclas mecânicas e carretéis que acompanham a posição da música.",
        Color(0xFFFFB485), 5, 2, 54, FontFamily.Monospace),
    PIXEL("pixel", "Pixel", InterfaceGroup.RETRO, "Menu de bolso, comandos digitais e caracteres monoespaçados.",
        Color(0xFFACF999), 0, 3, 40, FontFamily.Monospace),
    HIFI("hifi", "Hi-Fi", InterfaceGroup.RETRO, "Painéis de som, ajuste rotativo e medidor do Audio Lab quando disponível.",
        Color(0xFFFFDA84), 8, 3, 48, FontFamily.Monospace),
    VAPOR("vapor", "Vapor", InterfaceGroup.RETRO, "Horizonte neon, recortes diagonais e capas em destaque.",
        Color(0xFFFF9BE5), 14, 1, 64);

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
        tonalScheme(identity.accent, light = false, black = identity == MONOLITH)
    }
    val type = if (!alternate) base else remember(identity, base) {
        val family = identity.family
        val body = if (identity == PIXEL) family else FontFamily.Default
        val tight = identity == MONOLITH
        val weight = when (identity) {
            AURORA -> FontWeight.Normal
            MONOLITH, VAPOR -> FontWeight.Black
            HIFI -> FontWeight.Medium
            else -> FontWeight.Bold
        }
        val slant = if (identity == VAPOR) FontStyle.Italic else FontStyle.Normal
        base.copy(
            headlineMedium = base.headlineMedium.copy(fontFamily = family, fontWeight = weight,
                fontStyle = slant, letterSpacing = if (tight) (-1.4).sp else 0.sp,
                fontSize = if (tight || identity == AURORA) 34.sp else 26.sp,
                lineHeight = if (tight || identity == AURORA) 40.sp else 32.sp),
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
