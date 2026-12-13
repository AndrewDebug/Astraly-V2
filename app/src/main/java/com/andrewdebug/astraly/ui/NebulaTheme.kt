package com.andrewdebug.astraly.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewdebug.astraly.R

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
internal fun NebulaTheme(amoled: Boolean, content: @Composable () -> Unit) {
    val night = colorResource(R.color.nebula_night)
    val ink = colorResource(R.color.nebula_ink)
    val lilac = colorResource(R.color.nebula_lilac)
    val canvas = if (amoled) Color.Black else night
    val colors = darkColorScheme(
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
    BoxWithConstraints {
        val gutter = when {
            maxWidth >= 720.dp -> 32.dp
            maxWidth < 360.dp -> 16.dp
            else -> 20.dp
        }
        CompositionLocalProvider(LocalSpacing provides Spacing(gutter)) {
            MaterialTheme(colorScheme = colors, typography = typography, shapes = shapes, content = content)
        }
    }
}

@Composable
internal fun AstralyStar(modifier: Modifier = Modifier.size(28.dp)) {
    Image(painterResource(R.drawable.astraly_star), contentDescription = null, modifier = modifier)
}
