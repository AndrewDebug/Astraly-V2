package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.ui.Identity.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.graphics.vector.ImageVector

// Secondary screens carry the same materials as the active source and transport.
// Adopt the parent's density, avoid inset changes inside dialogs, and retain its semantics.
@Composable
internal fun Modifier.housing(): Modifier {
    val c = MaterialTheme.colorScheme
    return when (LocalIdentity.current) {
        LUMEN -> clip(RoundedCornerShape(24.dp)).background(c.surfaceContainer)
        DISC -> clip(RoundedCornerShape(4.dp)).background(c.surfaceContainer)
            .border(1.dp, c.outlineVariant, RoundedCornerShape(4.dp)).padding(start = 3.dp)
        NEBULA -> this
        AURORA -> background(Brush.verticalGradient(listOf(c.surfaceContainer, c.background)))
        MONOLITH -> drawWithCache {
            val rule = c.outlineVariant
            onDrawBehind { drawLine(rule, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }
        }
        MOSAIC -> clip(MaterialTheme.shapes.large).background(c.surfaceContainerHigh)
        CASSETTE -> clip(RoundedCornerShape(5.dp)).fascia(false).padding(6.dp)
            .background(Color(0xFF181715), RoundedCornerShape(3.dp))
        PIXEL -> border(2.dp, Lcd.copy(.56f)).padding(4.dp).background(LcdInk)
        HIFI -> rack().padding(horizontal = 13.dp, vertical = 8.dp).inspectionGlass()
        VAPOR -> windowFrame()
    }
}

@Composable
internal fun ReturnStrip(title: String, back: () -> Unit, actions: @Composable () -> Unit = {}) {
    val ui = LocalIdentity.current
    val space = LocalSpacing.current
    val type = MaterialTheme.typography
    val c = MaterialTheme.colorScheme
    val strip = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)
    val start: @Composable () -> Unit = {
        when (ui) {
            CASSETTE -> DeckSwitch(Modifier.size(50.dp), false, true, back) { Icon(Icons.Rounded.Eject, "Voltar") }
            PIXEL -> IconButton(back) { DotSymbol(Sprite.BACK, "Voltar") }
            VAPOR -> IconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar", tint = Lagoon) }
            else -> IconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar") }
        }
    }
    val face = when (ui) {
        HIFI -> strip.rack().padding(horizontal = 9.dp)
        CASSETTE -> strip.fascia(false).padding(4.dp)
        PIXEL -> strip.background(LcdInk)
        MOSAIC -> strip.background(c.primaryContainer, MaterialTheme.shapes.large)
        VAPOR -> strip.windowFrame()
        else -> strip
    }
    if (ui == AURORA) {
        Row(strip, verticalAlignment = Alignment.CenterVertically) {
            start()
            HorizontalDivider(Modifier.weight(1f).padding(horizontal = space.medium))
            actions()
        }
        Text(title, Modifier.padding(horizontal = space.gutter, vertical = 6.dp).semantics { heading() },
            style = type.headlineMedium)
    } else {
        Row(face, verticalAlignment = Alignment.CenterVertically) {
            start()
            val titleModifier = Modifier.weight(1f).padding(horizontal = 6.dp).semantics { heading() }
            if (ui == PIXEL) DotLabel(title, titleModifier)
            else Text(if (ui == HIFI) title.uppercase() else title, titleModifier,
                color = if (ui == HIFI) Phosphor else c.onSurface,
                style = when (ui) {
                    HIFI -> type.labelLarge
                    MOSAIC, VAPOR -> type.titleLarge
                    else -> type.titleMedium
                }, maxLines = 2, overflow = TextOverflow.Ellipsis)
            actions()
        }
        if (ui == MONOLITH) HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = c.onSurface)
    }
}

@Composable
internal fun EditionHeading(title: String, page: Boolean, actions: @Composable () -> Unit) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val line = Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter, vertical = 5.dp)
    val heading = Modifier.semantics { heading() }
    if (ui == VAPOR) {
        Row(line.background(Brush.horizontalGradient(listOf(Lagoon, Coral))).heightIn(min = 46.dp)
            .padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            CompositionLocalProvider(LocalContentColor provides Midnight) {
                Text(title, Modifier.weight(1f).then(heading), style = type.titleLarge, color = Midnight)
                actions()
            }
        }
        return
    }
    val style = when (ui) {
        AURORA -> if (page) type.headlineMedium else type.titleLarge
        MONOLITH -> if (page) type.titleLarge else type.titleMedium
        HIFI, CASSETTE -> type.labelLarge
        else -> if (page) type.headlineSmall else type.titleMedium
    }
    val modifier = when (ui) {
        HIFI -> line.rack().padding(horizontal = 14.dp)
        CASSETTE -> line.fascia(false).padding(horizontal = 9.dp)
        MOSAIC -> line.clip(MaterialTheme.shapes.medium).background(c.surfaceContainer).padding(start = 12.dp)
        else -> line
    }
    Row(modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (ui == PIXEL) {
            DotSymbol(Sprite.STAR, color = Lcd)
            DotLabel(title, Modifier.weight(1f).then(heading).padding(start = 8.dp))
        } else {
            if (ui == CASSETTE) Spacer(Modifier.size(6.dp, 25.dp).background(c.primary))
            Text(if (ui == HIFI) title.uppercase() else title,
                Modifier.weight(1f).then(heading).padding(horizontal = 6.dp),
                style = style, color = if (ui == HIFI) Phosphor else c.onSurface)
        }
        actions()
    }
    if (ui == MONOLITH || ui == AURORA) HorizontalDivider(Modifier.padding(horizontal = LocalSpacing.current.gutter),
        color = if (page) c.onSurface else c.outlineVariant)
}

@Composable
internal fun EditionSetting(icon: ImageVector, title: String, value: String, modifier: Modifier,
    action: (@Composable () -> Unit)?) {
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val ui = LocalIdentity.current
    val plate = Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter, vertical = 3.dp)
    val key = Modifier.then(modifier).heightIn(min = 54.dp)
    val copy: @Composable (Modifier) -> Unit = { bounds ->
        Column(bounds, Arrangement.spacedBy(4.dp)) {
            Text(title, style = if (ui == AURORA) type.titleLarge else type.titleMedium)
            Text(value, color = c.onSurfaceVariant, style = type.bodyMedium)
        }
    }
    when (ui) {
        LUMEN, DISC -> Row(plate.housing().then(key).padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = c.primary)
            copy(Modifier.weight(1f).padding(horizontal = 11.dp))
            action?.invoke()
        }
        MONOLITH -> Column(plate.then(key)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = type.titleMedium)
                action?.invoke()
            }
            Text(value, style = type.bodyMedium, color = c.onSurfaceVariant)
            HorizontalDivider(Modifier.padding(top = 12.dp))
        }
        AURORA -> Row(plate.then(key).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            copy(Modifier.weight(1f).padding(end = 12.dp))
            action?.invoke()
        }
        MOSAIC -> Row(plate.housing().then(key).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.background(c.primary, MaterialTheme.shapes.medium).padding(9.dp), c.background)
            copy(Modifier.weight(1f).padding(horizontal = 10.dp))
            action?.invoke()
        }
        PIXEL -> Column(plate.then(key).padding(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IdentityIcon(icon, null, tint = Lcd)
                Text(title, Modifier.weight(1f).padding(horizontal = 10.dp), style = type.labelLarge)
                action?.invoke()
            }
            Text(value, Modifier.padding(start = 8.dp, top = 6.dp), color = c.onSurfaceVariant, style = type.bodyMedium)
        }
        HIFI -> Column(plate.rack().then(key).padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title.uppercase(), Modifier.weight(1f), style = type.labelMedium, color = Manila)
                action?.invoke()
            }
            Text(value, Modifier.fillMaxWidth().inspectionGlass().padding(10.dp), color = Phosphor, style = type.bodyMedium)
        }
        VAPOR -> VaporWindow(title, plate.then(key)) {
            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(value, Modifier.weight(1f), style = type.bodyMedium)
                action?.invoke()
            }
        }
        CASSETTE -> Row(plate.fascia(false).then(key).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).paperStrip(title.hashCode())
                .padding(start = 18.dp, top = 9.dp, end = 15.dp, bottom = 9.dp)) {
                Text(title, style = type.titleMedium, color = Carbon)
                Text(value, style = type.bodySmall, color = Carbon)
            }
            action?.invoke()
        }
        NEBULA -> Unit
    }
}

// This is also used for switches whose entire parent row already owns the action.
@Composable
internal fun StudioSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, enabled: Boolean = true) {
    val ui = LocalIdentity.current
    if (ui == NEBULA) {
        Switch(checked, onCheckedChange, enabled = enabled)
        return
    }
    val c = MaterialTheme.colorScheme
    val active = if (checked) c.primary else c.onSurfaceVariant
    val position by animateFloatAsState(if (checked) 1f else 0f,
        tween(if (LocalMotion.current != Motion.NORMAL || ui == PIXEL) 0 else 140), label = "Chave")
    val click = if (onCheckedChange == null) Modifier else Modifier.toggleable(checked, enabled, Role.Switch, onCheckedChange)
    Box(Modifier.size(60.dp, 48.dp).then(click).alpha(if (enabled) 1f else .45f), Alignment.Center) {
        if (ui == PIXEL) DotLabel(if (checked) "ON" else "OFF",
            Modifier.background(if (checked) Lcd else LcdInk).padding(4.dp),
            color = if (checked) LcdInk else Lcd, scale = 1.7.sp)
        else Canvas(Modifier.size(48.dp, 24.dp)) {
            val u = 1.dp.toPx()
            val r = size.height / 2
            val x = (size.width - 2 * r) * position
            val pivot = Offset(x + r, r)
            scale(if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, 1f) {
                when (ui) {
                    LUMEN, DISC -> {
                        val arc = CornerRadius(if (ui == LUMEN) r else 2 * u)
                        drawRoundRect(active.copy(.21f), cornerRadius = arc)
                        drawRoundRect(active, Offset(x, 0f), Size(2*r, 2*r), arc)
                        if (ui == DISC) drawCircle(c.background, r * .32f, pivot)
                    }
                    AURORA -> {
                        drawRoundRect(active.copy(.18f), cornerRadius = CornerRadius(r))
                        drawRoundRect(active.copy(.7f), cornerRadius = CornerRadius(r), style = Stroke(u))
                        drawCircle(active, r - 3 * u, pivot)
                        // The aperture opens as the switch travels.
                        drawCircle(c.background, (r - 4 * u) * (1 - position), pivot)
                    }
                    MONOLITH -> {
                        drawLine(c.outline, Offset(0f, r), Offset(size.width, r), u)
                        val corner = Offset(x, 0f)
                        drawRect(c.background, corner, Size(r * 2, r * 2))
                        drawRect(active, corner, Size(r * 2, r * 2), style = Stroke(u))
                        drawLine(active, pivot - Offset(5 * u, 0f), pivot + Offset(5 * u, 0f), 2 * u)
                        if (checked) drawLine(active, pivot - Offset(0f, 5 * u), pivot + Offset(0f, 5 * u), 2 * u)
                    }
                    MOSAIC -> {
                        val radius = CornerRadius(6 * u)
                        drawRoundRect(c.background, cornerRadius = radius)
                        drawRoundRect(active, Offset(x, 0f), Size(2 * r, 2 * r), radius)
                        drawCircle(c.background, 4 * u, pivot)
                        drawCircle(active, 2 * u, Offset(3 * r - x, r))
                    }
                    CASSETTE -> {
                        drawRect(Color.Black)
                        drawLine(Manila.copy(.6f), Offset(0f, r), Offset(size.width, r), u)
                        drawRect(Carbon, Offset(x + u, u), Size(2 * r - 2 * u, 2 * r - 2 * u))
                        drawLine(active, pivot - Offset(0f, 8 * u), pivot + Offset(0f, 8 * u), 3 * u)
                        for (side in -1..1 step 2) {
                            val mid = pivot.x + side * 6 * u
                            drawLine(Color.Black, Offset(mid, 4 * u), Offset(mid, size.height - 4 * u), 2 * u)
                        }
                    }
                    HIFI -> {
                        drawRoundRect(Color.Black, cornerRadius = CornerRadius(3 * u))
                        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF8E8C86), Color(0xFFE8E5DD), Color(0xFF6A6965))),
                            Offset(x + 2 * u, 2 * u), Size(2 * r - 4 * u, 2 * r - 4 * u), CornerRadius(2 * u))
                        repeat(3) { i ->
                            val mid = pivot.x + (i - 1) * 3 * u
                            drawLine(Carbon, Offset(mid, 6 * u), Offset(mid, size.height - 6 * u), u)
                        }
                        drawCircle(if (checked) Phosphor else c.outline, 2.5f * u, Offset(3 * r - x, r))
                    }
                    VAPOR -> {
                        drawLine(Coral, Offset(0f, r), Offset(size.width, r), u)
                        rotate(45f, pivot) {
                            val edge = pivot - Offset(8 * u, 8 * u)
                            val box = Size(16 * u, 16 * u)
                            drawRect(if (checked) Lagoon else Midnight, edge, box)
                            drawRect(Lagoon, edge, box, style = Stroke(u))
                            drawCircle(if (checked) Midnight else Coral, 3 * u, pivot)
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}


// The fallback is also the empty-sleeve artwork for tracks without an image.
// Compose it only when Coil has no viable candidate left.
@Composable
internal fun EmptySleeve(modifier: Modifier) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    Box(modifier.then(when (ui) {
        VAPOR -> Modifier.loggia(Room.ORACLE)
        CASSETTE -> Modifier.paperStrip()
        HIFI -> Modifier.inspectionGlass()
        PIXEL -> Modifier.background(Lcd)
        else -> Modifier.background(c.surfaceContainerHigh)
    }), Alignment.Center) {
        when (ui) {
            LUMEN -> Bloom(Modifier.fillMaxSize(.56f))
            DISC -> Foil(Modifier.fillMaxSize(.72f))
            MONOLITH -> Icon(Icons.Rounded.Album, null, Modifier.fillMaxSize(.42f))
            PIXEL -> DotSymbol(Sprite.NOTE, modifier = Modifier.fillMaxSize(.65f), color = LcdInk)
            CASSETTE -> Box(Modifier.fillMaxWidth(.62f).fillMaxHeight(.30f).background(Carbon, CircleShape)) {
                Row(Modifier.fillMaxSize(), Arrangement.SpaceAround, Alignment.CenterVertically) {
                    repeat(2) { Icon(Icons.Rounded.Album, null, Modifier.fillMaxHeight().aspectRatio(1f), Manila) }
                }
            }
            AURORA -> {
                Canvas(Modifier.fillMaxSize()) {
                    val r = size.minDimension * .43f
                    repeat(8) { i ->
                        drawCircle(c.primary.copy(.12f + i * .04f), r - r * i * .095f,
                            center = center + Offset(i * r * .04f, 0f),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                    }
                }
                AstralyStar(Modifier.fillMaxSize(.20f))
            }
            MOSAIC -> Row(Modifier.fillMaxSize(.7f)) {
                Spacer(Modifier.fillMaxHeight().weight(1f).background(c.primary, RoundedCornerShape(50)))
                Column(Modifier.weight(1f)) {
                    Spacer(Modifier.fillMaxWidth().weight(1f).background(c.secondary, CircleShape))
                    Spacer(Modifier.fillMaxWidth().weight(1f).background(c.primaryContainer))
                }
            }
            HIFI -> Icon(Icons.Rounded.GraphicEq, null, Modifier.fillMaxSize(.52f), Phosphor)
            NEBULA -> AstralyStar(Modifier.fillMaxSize(.48f))
            VAPOR -> Unit
        }
    }
}

@Composable
internal fun Vacant(message: String, retry: (() -> Unit)?) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val padded = Modifier.padding(horizontal = LocalSpacing.current.gutter, vertical = 16.dp).fillMaxWidth()
    val text: @Composable () -> Unit = {
        Text(message, style = if (ui == AURORA) type.titleLarge else type.bodyLarge)
    }
    val again: @Composable () -> Unit = {
        if (retry != null) TextButton(retry) {
            IdentityIcon(Icons.Rounded.Refresh, null)
            Text("Tentar novamente", Modifier.padding(start = 8.dp))
        }
    }
    when (ui) {
        PIXEL -> LcdPanel(padded) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DotSymbol(if (retry == null) Sprite.BOX else Sprite.CLOSE)
                Text(message, Modifier.weight(1f).padding(start = 12.dp))
            }
            again()
        }
        HIFI -> Column(padded.housing().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pilot(false)
                Text(message, Modifier.weight(1f).padding(start = 8.dp), color = Phosphor,
                    style = type.labelLarge)
            }
            again()
        }
        CASSETTE -> Column(padded.fascia(false).padding(10.dp)) {
            TapeSpine(message, null, 1, Modifier.fillMaxWidth(), selected = true)
            if (retry != null) DeckSwitch(Modifier.fillMaxWidth().heightIn(min = 54.dp), false, true, retry) {
                Text("Tentar novamente")
            }
        }
        VAPOR -> Box(padded.heightIn(min = 146.dp).loggia(Room.ORACLE), Alignment.Center) {
            VaporWindow("Astraly", Modifier.fillMaxWidth(.82f).padding(vertical = 18.dp)) {
                Box(Modifier.padding(12.dp)) { text() }
                again()
            }
        }
        AURORA -> Column(padded, Arrangement.spacedBy(14.dp)) {
            Spacer(Modifier.size(46.dp, 1.dp).background(c.primary))
            text()
            again()
        }
        MONOLITH -> Column(padded, Arrangement.spacedBy(8.dp)) {
            HorizontalDivider()
            Text(message, color = c.onSurfaceVariant)
            again()
        }
        LUMEN, DISC, MOSAIC -> Row(padded.housing().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            EmptySleeve(Modifier.size(60.dp))
            Column(Modifier.weight(1f).padding(start = 14.dp)) { text(); again() }
        }
        NEBULA -> Column(padded, horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AstralyStar(Modifier.size(24.dp))
            Text(message, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
            again()
        }
    }
}

@Composable
internal fun EditionSkeleton(modifier: Modifier) {
    val ui = LocalIdentity.current
    val color = MaterialTheme.colorScheme.onSurface.copy(.15f)
    Row(modifier.housing().heightIn(min = 60.dp).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        when (ui) {
            PIXEL -> DotSymbol(Sprite.HOUR, color = Lcd)
            MONOLITH -> Unit
            VAPOR -> Spacer(Modifier.size(44.dp, 56.dp).background(color, Portal))
            AURORA -> Spacer(Modifier.size(86.dp, 60.dp).background(color))
            HIFI -> Pilot(false)
            CASSETTE -> Spacer(Modifier.size(8.dp, 34.dp).background(Manila))
            else -> Spacer(Modifier.size(46.dp).background(color, MaterialTheme.shapes.medium))
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(9.dp)) {
            Spacer(Modifier.fillMaxWidth(.72f).height(12.dp).background(color, MaterialTheme.shapes.small))
            Spacer(Modifier.fillMaxWidth(.41f).height(8.dp).background(color, MaterialTheme.shapes.small))
        }
    }
}
