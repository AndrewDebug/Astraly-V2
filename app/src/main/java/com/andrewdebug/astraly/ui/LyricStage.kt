package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.ui.Identity.*
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.playback.PlaybackRouter
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.data.Verse

// The timing model, translations and word shaping stay in LyricsScreen. These
// formats only change the arrangement of the page around that live text.
@Composable
internal fun LyricMasthead(
    track: Track, artwork: PlayerArtworkState, full: Boolean, compact: Boolean,
    side: Boolean, close: () -> Unit, expand: () -> Unit, modifier: Modifier
) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val motion = playerMotionEnabled()
    val type = MaterialTheme.typography
    val black = c.background == Color.Black
    val image: @Composable (Modifier) -> Unit = { PlayerArtwork(track, artwork, black, motion, it) }
    val info: @Composable (Modifier) -> Unit = { bounds ->
        Column(bounds) {
            val title = when {
                compact -> type.titleMedium
                ui == AURORA || ui == VAPOR -> type.titleLarge
                else -> type.titleMedium
            }
            PlayerTitle(track.title, title, motion)
            if (!compact) PlayerTitle(track.artist, type.bodyMedium.copy(color = when (ui) {
                HIFI -> Phosphor
                VAPOR -> Lagoon
                else -> c.onSurfaceVariant
            }), motion)
        }
    }
    val back: @Composable () -> Unit = {
        IconButton(close) { IdentityIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar ao player") }
    }
    val resize: @Composable () -> Unit = {
        IconButton(expand) {
            if (full) IdentityIcon(Icons.Rounded.FullscreenExit, "Sair da tela cheia")
            else IdentityIcon(Icons.Rounded.Fullscreen, "Tela cheia")
        }
    }
    val outfit = when (ui) {
        PIXEL -> Modifier.border(2.dp, Lcd).padding(horizontal = 5.dp)
        CASSETTE -> Modifier.fascia(false)
        VAPOR -> Modifier.windowFrame()
        HIFI -> Modifier.rack().padding(horizontal = 10.dp)
        else -> Modifier
    }
    if (side) Column(modifier.then(outfit)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            back()
            if (ui == PIXEL) DotLabel("Letras")
            resize()
        }
        info(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(10.dp), Alignment.Center) {
            val sideLength = minOf(maxWidth, maxHeight)
            if (sideLength >= 52.dp) {
                if (ui == VAPOR) ReflectedSleeve(Modifier.width(sideLength * .74f), image)
                else image(Modifier.size(sideLength))
            }
        }
    } else Column(modifier.then(outfit)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = if (compact) 0.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            back()
            if (!compact && ui == PIXEL) DotSymbol(Sprite.TEXT, color = Lcd)
            if (!compact && ui !in listOf(MONOLITH, PIXEL, VAPOR, MOSAIC)) {
                image(Modifier.size(if (full) 34.dp else if (ui == AURORA) 58.dp else 44.dp))
            }
            if (ui == MONOLITH && !compact) Spacer(Modifier.size(2.dp, 31.dp).background(c.onSurface))
            info(Modifier.weight(1f).padding(horizontal = 10.dp))
            if (!compact && (ui == VAPOR || ui == MOSAIC)) {
                image(if (ui == VAPOR) Modifier.size(37.dp, 47.dp).clip(Portal) else Modifier.size(46.dp))
            }
            resize()
        }
        if (ui == MONOLITH) HorizontalDivider(color = c.outlineVariant)
    }
}

@Composable
internal fun ListeningControls(player: PlaybackRouter, state: PlaybackState, small: Boolean,
    resumeFollowing: (() -> Unit)?) {
    val ui = LocalIdentity.current
    val tick = playerTick()
    val prev: () -> Unit = { tick(); player.previous() }
    val next: () -> Unit = { tick(); player.next() }
    Row(Modifier.fillMaxWidth().padding(vertical = if (small) 0.dp else 3.dp),
        Arrangement.SpaceEvenly, Alignment.CenterVertically) {
        when (ui) {
            PIXEL, CASSETTE -> {
                DeckKey("Anterior", prev, true, state.canPrevious, small)
                PlayButton(player, state, if (small) 48.dp else 60.dp)
                DeckKey("Próxima", next, false, state.hasNext, small)
            }
            HIFI -> {
                SelectorButton(false, if (state.canPrevious) player::previous else null, Modifier.width(48.dp)) { Icon(Icons.Rounded.SkipPrevious, "Anterior") }
                PlayButton(player, state)
                SelectorButton(false, if (state.hasNext) player::next else null, Modifier.width(48.dp)) {
                    Icon(Icons.Rounded.SkipNext, "Próxima", tint = Carbon.copy(if (state.hasNext) 1f else .38f))
                }
            }
            VAPOR -> {
                IconButton(prev, Modifier.windowFrame(), enabled = state.canPrevious) { Icon(Icons.Rounded.SkipPrevious, "Anterior", tint = Lagoon) }
                PlayButton(player, state, if (small) 48.dp else 60.dp)
                IconButton(next, Modifier.windowFrame(), enabled = state.hasNext) {
                    Icon(Icons.Rounded.SkipNext, "Próxima", tint = if (state.hasNext) Coral else Coral.copy(.42f))
                }
            }
            MOSAIC -> {
                PlayButton(player, state, if (small) 48.dp else 60.dp)
                Row(Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium)) {
                    IconButton(prev, enabled = state.canPrevious) { Icon(Icons.Rounded.SkipPrevious, "Anterior") }
                    IconButton(next, enabled = state.hasNext) { Icon(Icons.Rounded.SkipNext, "Próxima") }
                }
            }
            MONOLITH -> {
                PlayButton(player, state, if (small) 48.dp else 60.dp)
                VerticalDivider(Modifier.height(26.dp))
                IconButton(prev, enabled = state.canPrevious) { Icon(Icons.Rounded.SkipPrevious, "Anterior") }
                IconButton(next, enabled = state.hasNext) { Icon(Icons.Rounded.SkipNext, "Próxima") }
            }
            else -> {
                IconButton(prev, enabled = state.canPrevious) { Icon(Icons.Rounded.SkipPrevious, "Anterior") }
                PlayButton(player, state)
                IconButton(next, enabled = state.hasNext) { Icon(Icons.Rounded.SkipNext, "Próxima") }
            }
        }
        if (resumeFollowing != null) IconButton(resumeFollowing) {
            IdentityIcon(Icons.Rounded.CenterFocusStrong, "Voltar ao verso atual", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
internal fun VerseLeaf(verse: Verse, selected: Boolean, backing: Boolean, index: Int, content: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val motion = LocalMotion.current == Motion.NORMAL
    val at = verse.at
    val w = Modifier.fillMaxWidth()
    val baseline = Modifier.heightIn(min = 48.dp)
    when (LocalIdentity.current) {
        LUMEN -> Row(w.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(25.dp)) { if (selected && !backing) Bloom(Modifier.size(18.dp)) }
            Box(Modifier.weight(1f)) { content() }
        }
        DISC -> Column(w.padding(vertical = 6.dp)) {
            if (!backing && at != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(time(at), color = if (selected) c.primary else c.onSurfaceVariant, style = type.labelSmall)
                HorizontalDivider(Modifier.padding(start = 10.dp), color = if (selected) c.primary else c.outlineVariant)
            }
            content()
        }
        NEBULA -> content()
        AURORA -> {
            val inset = if (backing) 20.dp else 0.dp
            Column(w.padding(start = inset, top = if (backing) 0.dp else 6.dp, bottom = 6.dp)) {
                if (!backing && index == 0) {
                    Spacer(Modifier.padding(bottom = 7.dp).size(46.dp, 2.dp).background(c.primary))
                }
                content()
            }
        }
        MONOLITH -> Row(w, Arrangement.spacedBy(9.dp), Alignment.Top) {
            if (!backing && at != null && LocalDensity.current.fontScale < 1.4f) {
                Text(time(at), Modifier.widthIn(min = 34.dp).padding(top = 16.dp), style = type.labelSmall,
                    fontWeight = FontWeight.Medium, color = if (selected) c.onSurface else c.onSurfaceVariant.copy(.62f))
            }
            Column(Modifier.weight(1f)) {
                HorizontalDivider(color = if (selected) c.primary else c.outlineVariant.copy(.42f))
                content()
            }
        }
        MOSAIC -> {
            val compact = verse.text.length < 21 && LocalDensity.current.fontScale < 1.4f
            val cut = if (compact || backing) 28.dp else 0.dp
            val left = (index % 2 == 0) xor verse.opposite
            val shape = RoundedCornerShape(if (left) 5.dp else 22.dp, 22.dp, if (left) 22.dp else 5.dp, 22.dp)
            Column(w.padding(start = if (left) 0.dp else cut, end = if (left) cut else 0.dp, bottom = 7.dp)
                .background(if (selected) c.primaryContainer else c.surfaceContainerLow, shape)
                .padding(horizontal = 13.dp)) { content() }
        }
        CASSETTE -> {
            // A continuous folded liner. Perforations run through secondary vocals as well.
            Column(w.drawWithCache {
                val dx = 7.dp.toPx()
                val step = 22.dp.toPx()
                onDrawBehind {
                    if (selected) drawRect(c.primary.copy(.095f))
                    drawLine(Manila.copy(.24f), Offset(dx * 2, 0f), Offset(dx * 2, size.height), 1f)
                    var y = step * .4f
                    while (y < size.height) {
                        drawCircle(if (selected) c.primary else Manila.copy(.32f), dx * .35f, Offset(dx, y))
                        y += step
                    }
                }
            }.padding(start = if (backing) 35.dp else 24.dp, end = 6.dp)) {
                content()
                HorizontalDivider(color = Manila.copy(.21f))
            }
        }
        PIXEL -> {
            val marker = animateFloatAsState(if (selected) 1f else 0f,
                tween(if (motion) 96 else 0, easing = { if (it < .5f) 0f else 1f }), label = "Cursor")
            Row(w.then(baseline).background(if (selected) LcdInk else Color.Transparent)
                .border(1.dp, if (selected) Lcd else Color.Transparent).padding(5.dp),
                Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                DotSymbol(if (backing) Sprite.NOTE else Sprite.RIGHT,
                    modifier = Modifier.size(16.dp).graphicsLayer { alpha = marker.value }, color = Lcd)
                Column(Modifier.weight(1f)) { content() }
            }
        }
        HIFI -> Column(w.inspectionGlass().padding(horizontal = 9.dp)) {
            if (at != null && !backing) Row(w.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Pilot(selected)
                Text(time(at), Modifier.padding(horizontal = 6.dp), color = if (selected) Phosphor else c.onSurfaceVariant,
                    style = type.labelSmall)
                HorizontalDivider(Modifier.weight(1f), color = if (selected) Phosphor.copy(.72f) else c.outlineVariant)
            }
            content()
        }
        VAPOR -> {
            val edge = if (verse.opposite || backing) Lagoon else Coral
            Column(w.padding(start = if (backing) 19.dp else 0.dp, bottom = 6.dp)
                .then(if (selected) Modifier.windowFrame() else Modifier.background(Midnight.copy(.48f)).padding(4.dp))
                .padding(start = 12.dp, end = 12.dp, top = 6.dp)) {
                Spacer(w.height(1.dp).background(if (selected) edge else Color.Transparent))
                content()
            }
        }
    }
}
