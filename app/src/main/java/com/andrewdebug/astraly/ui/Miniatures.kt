package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.ui.Identity.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.playback.Playback
import com.andrewdebug.astraly.playback.PlaybackState

// Each miniature borrows a working part from the full instrument.
@Composable
internal fun InterfaceMini(player: Playback, state: PlaybackState, track: Track, expand: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val motion = playerMotionEnabled()
    val tick = playerTick()
    val open = Modifier.clickable(onClickLabel = "Abrir player", onClick = expand)
    val next: () -> Unit = { tick(); player.next() }
    val nextKey: @Composable () -> Unit = {
        IconButton(next, enabled = state.hasNext) { IdentityIcon(Icons.Rounded.SkipNext, "Próxima") }
    }
    val play: @Composable () -> Unit = { PlayButton(player, state, motion = motion) }
    val portrait: @Composable (Modifier) -> Unit = { Cover(track, it.artistLink(track)) }
    val miniature: @Composable (Modifier, Color) -> Unit = { bounds, ink ->
        Column(bounds) {
            key(track.id) {
                PlayerTitle(track.title, MaterialTheme.typography.titleMedium.copy(color = ink), motion)
                Text(when {
                    state.failed -> "Falha ao tocar"
                    state.buffering -> "Carregando…"
                    else -> track.artist
                }, Modifier.artistLink(track), color = ink.copy(.84f), style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    val line: @Composable () -> Unit = { key(track.id) { MiniProgress(player, state, motion) } }
    BoxWithConstraints(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(vertical = 3.dp)) {
        val tight = maxWidth < 335.dp || LocalDensity.current.fontScale > 1.5f
        when (LocalIdentity.current) {
            LUMEN -> Column(Modifier.padding(horizontal = 11.dp).clip(RoundedCornerShape(30.dp))
                .background(c.surfaceContainerHigh).then(open)) {
                Row(Modifier.padding(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    portrait(Modifier.size(47.dp).clip(petal()))
                    miniature(Modifier.weight(1f).padding(horizontal = 8.dp), c.onSurface)
                    play()
                    nextKey()
                }
                line()
            }
            DISC -> Column(Modifier.padding(horizontal=11.dp).clip(RoundedCornerShape(32.dp,12.dp,12.dp,32.dp))
                .background(Brush.horizontalGradient(listOf(c.surfaceContainerHigh,c.surfaceContainerLow)))
                .border(1.dp,c.primary.copy(.24f),RoundedCornerShape(32.dp,12.dp,12.dp,32.dp)).then(open)) {
                Row(Modifier.padding(start=5.dp,end=2.dp,top=5.dp,bottom=5.dp),verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(if(tight) 44.dp else 53.dp), Alignment.Center) {
                        Foil(Modifier.fillMaxSize(),state.advancing && motion && LocalTabVisible.current)
                        portrait(Modifier.fillMaxSize(.74f).clip(androidx.compose.foundation.shape.CircleShape))
                        Box(Modifier.size(7.dp).background(c.background,androidx.compose.foundation.shape.CircleShape))
                    }
                    Column(Modifier.weight(1f).padding(horizontal=10.dp)) {
                        miniature(Modifier.fillMaxWidth(),c.onSurface)
                        Spacer(Modifier.height(4.dp))
                        line()
                    }
                    play()
                    nextKey()
                }
            }
            AURORA -> {
                // Let the photograph run underneath the caption, without framing the artwork twice.
                Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(6.dp))
                    .background(c.surfaceContainerHigh).then(open)) {
                    Box(Modifier.matchParentSize()) {
                        Cover(track.cover, Modifier.fillMaxWidth(.45f).fillMaxHeight(), track.id, RectangleShape)
                        Spacer(Modifier.matchParentSize().background(Brush.horizontalGradient(0f to Color.Transparent,
                            .14f to c.background.copy(.35f), .27f to c.background.copy(.89f), .46f to c.background)))
                    }
                    Column {
                        Row(Modifier.padding(vertical = 11.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(if (tight) 42.dp else 68.dp))
                            miniature(Modifier.weight(1f).padding(end = 6.dp), c.onSurface)
                            play()
                            nextKey()
                        }
                        line()
                    }
                }
            }
            MONOLITH -> {
                Column(Modifier.fillMaxWidth().background(Color.Black).then(open)) {
                    line()
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ tick(); player.toggle() }) {
                            Icon(when {
                                state.failed -> Icons.Rounded.Refresh
                                state.playing -> Icons.Rounded.Pause
                                else -> Icons.Rounded.PlayArrow
                            }, if (state.playing) "Pausar" else "Reproduzir", Modifier.size(34.dp))
                        }
                        miniature(Modifier.weight(1f).padding(horizontal = 6.dp), c.onSurface)
                        if (!tight) MiniClock(player)
                        nextKey()
                        portrait(Modifier.size(32.dp))
                    }
                    HorizontalDivider(color = c.outlineVariant)
                }
            }
            MOSAIC -> Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).then(open),
                Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                Box(Modifier.clip(RoundedCornerShape(24.dp, 8.dp, 8.dp, 24.dp))
                    .background(c.primaryContainer).padding(6.dp)) { play() }
                Column(Modifier.weight(1f).background(c.surfaceContainerHigh, RoundedCornerShape(8.dp))) {
                    Row(Modifier.padding(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        portrait(Modifier.size(46.dp))
                        miniature(Modifier.weight(1f).padding(start = 9.dp), c.onSurface)
                    }
                    line()
                }
                Box(Modifier.heightIn(min = 60.dp).background(c.secondaryContainer, RoundedCornerShape(8.dp,24.dp,24.dp,8.dp)),
                    Alignment.Center) { nextKey() }
            }
            CASSETTE -> Row(Modifier.fillMaxWidth().fascia(false).then(open).padding(7.dp),
                Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                if (!tight) key(track.id) {
                    TapeDrive(player, state, motion) { TapeWindow(it, Modifier.size(72.dp, 36.dp)) }
                }
                Row(Modifier.weight(1f).paperStrip(0).padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    portrait(Modifier.size(40.dp))
                    Column(Modifier.weight(1f).padding(start = 6.dp)) {
                        miniature(Modifier.fillMaxWidth(), Carbon)
                        if (tight) MiniLine(player, state.duration, Carbon)
                    }
                }
                play()
                DeckSwitch(Modifier.size(48.dp), false, state.hasNext, next) {
                    Icon(Icons.Rounded.SkipNext, "Próxima", tint = Color.White.copy(if (state.hasNext) 1f else .4f))
                }
            }
            PIXEL -> Row(Modifier.fillMaxWidth().background(c.background).padding(horizontal = 6.dp).then(open),
                Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                LcdPanel(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        portrait(Modifier.size(36.dp))
                        miniature(Modifier.weight(1f).padding(start = 6.dp), LcdInk)
                    }
                    PixelProgress(player, state.duration)
                }
                play()
                Box(Modifier.size(48.dp).border(2.dp, c.primary).clickable(enabled = state.hasNext,
                    onClick = next, role = Role.Button), Alignment.Center) {
                    DigitalMark(Mark.NEXT, c.primary.copy(if (state.hasNext) 1f else .38f),
                        Modifier.size(20.dp).semantics { contentDescription = "Próxima" })
                }
            }
            HIFI -> Row(Modifier.fillMaxWidth().rack().then(open).padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                portrait(Modifier.size(42.dp))
                Column(Modifier.weight(1f).padding(horizontal = 6.dp).inspectionGlass().padding(7.dp)) {
                    miniature(Modifier.fillMaxWidth(), c.primary)
                    MiniLine(player, state.duration, c.primary)
                }
                play()
                SelectorButton(false, if (state.hasNext) player::next else null, Modifier.width(48.dp)) {
                    Icon(Icons.Rounded.SkipNext, "Próxima", tint = Carbon.copy(if (state.hasNext) 1f else .4f))
                }
            }
            VAPOR -> Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).then(open)) {
                Spacer(Modifier.matchParentSize().padding(start = 30.dp, top = 6.dp).background(Lagoon))
                Row(Modifier.fillMaxWidth().padding(end = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
                    portrait(Modifier.size(56.dp, 70.dp).clip(Portal))
                    Column(Modifier.weight(1f).windowFrame()) {
                        Row(Modifier.padding(horizontal = 5.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            miniature(Modifier.weight(1f).padding(start = 4.dp), Coral)
                            nextKey()
                            play()
                        }
                        MiniLine(player, state.duration, Lagoon)
                    }
                }
            }
            NEBULA -> Unit
        }
    }
}

@Composable
private fun MiniClock(player: Playback) {
    val current by player.position.collectAsStateWithLifecycle(player.positionMs)
    Text(time(current), fontWeight = FontWeight.Light, style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun MiniLine(player: Playback, duration: Long, ink: Color) {
    if (duration <= 0) return
    val ms = player.position.collectAsStateWithLifecycle(player.positionMs)
    Canvas(Modifier.fillMaxWidth().height(2.dp)) {
        drawRect(ink.copy(.22f))
        drawRect(ink, size = size.copy(width = size.width * (ms.value.toFloat() / duration).coerceIn(0f, 1f)))
    }
}
