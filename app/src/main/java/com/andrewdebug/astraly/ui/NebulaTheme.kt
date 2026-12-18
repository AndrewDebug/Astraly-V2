package com.andrewdebug.astraly.ui

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.andrewdebug.astraly.R
import com.andrewdebug.astraly.data.*

@Immutable
internal data class Spacing(
    val gutter: Dp = 20.dp,
    val tiny: Dp = 4.dp,
    val small: Dp = 8.dp,
    val medium: Dp = 12.dp,
    val large: Dp = 16.dp,
    val section: Dp = 24.dp,
)

internal val LocalSpacing = staticCompositionLocalOf { Spacing() }

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private val typography = Typography().run {
    copy(
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.7).sp),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        titleLarge = titleLarge.copy(fontSize = 21.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        titleSmall = titleSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
        labelMedium = labelMedium.copy(letterSpacing = 0.2.sp)
    )
}

@Composable
private fun originalScheme(amoled: Boolean): ColorScheme {
    val night = colorResource(R.color.nebula_night)
    val ink = colorResource(R.color.nebula_ink)
    val lilac = colorResource(R.color.nebula_lilac)
    val canvas = if (amoled) Color.Black else night
    return darkColorScheme(
        primary = lilac, onPrimary = night, surfaceTint = lilac,
        primaryContainer = Color(0xFF473158), onPrimaryContainer = ink,
        secondary = Color(0xFFCCB8EA), onSecondary = night,
        secondaryContainer = Color(0xFF3B2B4E), onSecondaryContainer = ink,
        background = canvas, onBackground = ink, surface = canvas, onSurface = ink,
        surfaceContainerLowest = canvas, surfaceContainerLow = Color(0xFF1D1726),
        surfaceContainer = Color(0xFF251D30), surfaceContainerHigh = Color(0xFF30223F),
        surfaceContainerHighest = Color(0xFF3B2B4E), surfaceVariant = Color(0xFF392E46),
        onSurfaceVariant = Color(0xFFBFB1D0), outline = Color(0xFF9887AD),
        outlineVariant = Color(0xFF51435F), inverseSurface = ink, inverseOnSurface = night,
        inversePrimary = Color(0xFF59358B)
    )
}

internal val LocalAppearance = compositionLocalOf { Appearance() }
internal val LocalGlass = compositionLocalOf { Glass() }
internal val LocalMotion = compositionLocalOf { Motion.NORMAL }

internal fun Palette.swatch(custom: Int) = Color((if (this == Palette.CUSTOM) custom else rgb) or 0xff000000.toInt())

// Mix in sRGB so the surface tint stays subtle even for fully saturated seeds.
private fun Color.mix(other: Color, weight: Float) =
    Color(ColorUtils.blendARGB(toArgb(), other.toArgb(), weight))

internal fun tonalScheme(seed: Color, light: Boolean, black: Boolean): ColorScheme {
    val paper = if (light) Color.White else Color.Black
    val ink = if (light) Color.Black else Color.White
    var primary = seed
    // Reserve contrast for elevated surfaces and glass, including extreme custom RGB values.
    for (step in 1..20) {
        if (if (light) primary.luminance() <= .071f else primary.luminance() >= .445f) break
        primary = seed.mix(ink, step / 20f)
    }
    fun tone(depth: Float, tint: Float = .06f) = paper.mix(ink, depth).mix(seed, tint)
    val base = if (black) Color.Black else tone(.025f, .04f)
    val text = tone(.94f)
    val high = tone(.105f, .075f)
    val elevated = tone(.145f, .085f)
    val accent = tone(.10f, .20f)
    val neutral = tone(.77f)
    val scheme = if (light) lightColorScheme() else darkColorScheme()
    return scheme.copy(
        primary = primary, onPrimary = paper, surfaceTint = primary,
        primaryContainer = accent, onPrimaryContainer = text,
        secondary = primary.mix(text, .28f), onSecondary = paper,
        secondaryContainer = elevated, onSecondaryContainer = text,
        tertiary = neutral, onTertiary = paper, tertiaryContainer = high, onTertiaryContainer = text,
        background = base, onBackground = text, surface = base, onSurface = text,
        surfaceBright = if (light) paper else elevated, surfaceDim = if (light) elevated else base,
        surfaceContainerLowest = base, surfaceContainerLow = tone(.05f),
        surfaceContainer = tone(.08f), surfaceContainerHigh = high,
        surfaceContainerHighest = elevated, surfaceVariant = elevated, onSurfaceVariant = neutral,
        outline = tone(.56f), outlineVariant = tone(.29f),
        inverseSurface = text, inverseOnSurface = base, inversePrimary = seed.mix(paper, .55f)
    )
}

@Composable
internal fun appearanceScheme(value: Appearance, forceBlack: Boolean = false): ColorScheme {
    val light = !forceBlack && (value.theme == ThemeMode.LIGHT || value.theme == ThemeMode.SYSTEM && !isSystemInDarkTheme())
    val black = forceBlack || value.theme == ThemeMode.AMOLED
    val palette = value.palette
    val dynamic = palette == Palette.DYNAMIC && Build.VERSION.SDK_INT >= 31
    if (!light && (palette == Palette.NEBULA || (palette == Palette.DYNAMIC && !dynamic))) {
        return originalScheme(black)
    }
    val context = LocalContext.current
    val seed = if (palette == Palette.DYNAMIC && Build.VERSION.SDK_INT >= 31) {
        // Use the system accent with the same contrast and surface rules as custom colors.
        remember(context, LocalConfiguration.current, light) {
            if (light) dynamicLightColorScheme(context).primary else dynamicDarkColorScheme(context).primary
        }
    } else palette.swatch(value.custom)
    return remember(seed, light, black) { tonalScheme(seed, light, black) }
}

@Composable
internal fun NebulaTheme(value: Appearance, content: @Composable () -> Unit) {
    val colors = appearanceScheme(value)
    BoxWithConstraints {
        val gutter = when {
            maxWidth >= 720.dp -> 32.dp
            maxWidth < 360.dp -> 16.dp
            else -> 20.dp
        }
        CompositionLocalProvider(
            LocalSpacing provides Spacing(gutter), LocalAppearance provides value,
            LocalGlass provides value.glass, LocalMotion provides value.motion
        ) {
            MaterialTheme(colorScheme = colors, typography = typography, shapes = shapes, content = content)
        }
    }
}

@Composable
internal fun AstralyStar(modifier: Modifier = Modifier.size(28.dp)) {
    Image(painterResource(R.drawable.astraly_star), contentDescription = null, modifier = modifier)
}
