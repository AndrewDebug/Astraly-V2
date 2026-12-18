package com.andrewdebug.astraly.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.data.PlayerBackdrop
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.playback.Playback
import com.andrewdebug.astraly.playback.PlaybackState
import java.util.Locale

@Composable
fun MiniPlayer(player: Playback, state: PlaybackState, expand: () -> Unit) {
    val track = state.current ?: return
    if (LocalIdentity.current != Identity.NEBULA) {
        InterfaceMini(player, state, track, expand)
        return
    }
    val spacing = LocalSpacing.current
    val motion = playerMotionEnabled()
    val tick = playerTick()
    val fallback = MaterialTheme.colorScheme.primary
    val artKey = LocalCovers.current[track.id] ?: track.cover ?: track.id
    var tint by remember(artKey) { mutableStateOf(fallback) }
    val wash by animateColorAsState(tint, tween(if (motion) 440 else 0), label = "Reflexo da capa")
    CompositionLocalProvider(LocalGlassTint provides wash) {
        GlassPanel(
            Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = spacing.medium),
            MaterialTheme.shapes.large, raised = true
        ) {
            Column(Modifier.clickable(onClickLabel = "Abrir player", onClick = expand)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = spacing.small, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Crossfade(track, Modifier.weight(1f), tween(if (motion) 260 else 0), label = "Faixa") { song ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Cover(song.cover, Modifier.size(44.dp).artistLink(song), song.id) { bitmap, _ ->
                                if (song.id == track.id) tint = cachedArtworkTint(artKey, bitmap, fallback)
                            }
                            Column(Modifier.weight(1f).padding(horizontal = spacing.medium)) {
                                PlayerTitle(song.title, MaterialTheme.typography.titleMedium, motion)
                                Text(
                                    if (state.failed) "Erro ao tocar • Tente novamente" else song.artist,
                                    modifier = if (state.failed) Modifier else Modifier.artistLink(song),
                                    style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    PlayButton(player, state, motion = motion)
                    IconButton({ tick(); player.next() }, enabled = state.hasNext) {
                        Icon(Icons.Rounded.SkipNext, "Próxima")
                    }
                }
                key(track.id) { MiniProgress(player, state, motion) }
            }
        }
    }
}

@Composable
fun PlayButton(player: Playback, state: PlaybackState, size: Dp = 48.dp, motion: Boolean = playerMotionEnabled()) {
    val icon = when {
        state.failed -> Icons.Rounded.Refresh
        state.playing -> Icons.Rounded.Pause
        else -> Icons.Rounded.PlayArrow
    }
    val label = if (state.failed) "Tentar novamente" else if (state.playing) "Pausar" else "Reproduzir"
    val tick = playerTick()
    if (LocalIdentity.current == Identity.CASSETTE) {
        DeckSwitch(Modifier.size(size), state.playing, true, { tick(); player.toggle() }) {
            Icon(icon, label, Modifier.size(size * .54f),
                tint = if (state.playing) Color.Black else Color.White)
        }
        return
    }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val reduced = LocalMotion.current == Motion.REDUCED
    val scale = animateFloatAsState(
        if (motion && pressed) (if (reduced) .97f else .93f) else 1f, tween(if (pressed) 85 else 170), label = "Pressão"
    )
    val radius by animateDpAsState(
        if (state.playing) size * .31f else size / 2,
        tween(if (!motion) 0 else if (reduced) 130 else 240), label = "Reprodução"
    )
    FilledIconButton(
        onClick = { tick(); player.toggle() },
        modifier = Modifier.size(size).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
        shape = when (LocalIdentity.current) {
            Identity.PIXEL, Identity.CASSETTE, Identity.MOSAIC, Identity.VAPOR -> MaterialTheme.shapes.medium
            else -> RoundedCornerShape(radius)
        }, interactionSource = source
    ) {
        if (LocalIdentity.current == Identity.PIXEL) {
            val mark = if (state.failed) Mark.RETRY else if (state.playing) Mark.PAUSE else Mark.PLAY
            DigitalMark(mark, MaterialTheme.colorScheme.onPrimary,
                Modifier.size(size * .45f).semantics { contentDescription = label })
        } else Icon(icon, label, Modifier.size(size * .56f))
    }
}

@Composable
fun PlayerScreen(model: MusicViewModel, state: PlaybackState, back: () -> Unit, queue: () -> Unit) {
    val track = state.current
    if (track == null) {
        LaunchedEffect(Unit) { back() }
        return
    }
    val black = MaterialTheme.colorScheme.background == Color.Black
    val adaptive = !black && LocalAppearance.current.backdrop == PlayerBackdrop.ART
    val artwork = remember { PlayerArtworkState() }
    var lab by rememberSaveable { mutableStateOf(false) }
    if (lab) {
        AudioLab(model, state, track, artwork) { lab = false }
        return
    }
    val openLab = { lab = true }
    var effects by rememberSaveable { mutableStateOf(false) }
    val openEffects = { effects = true }
    if (effects) AudioCenter(model) { effects = false }
    var lyricsOpen by rememberSaveable { mutableStateOf(false) }
    val openLyrics = { lyricsOpen = true }
    var radio by remember(track.id) { mutableStateOf(false) }
    val openRadio = { radio = true }
    if (radio) RadioDialog(model, com.andrewdebug.astraly.data.RadioSeed(track)) { radio = false }
    if (lyricsOpen) {
        LyricsScreen(model, state, track, artwork) { lyricsOpen = false }
        return
    }
    val motion = playerMotionEnabled()
    val tick = playerTick()
    BoxWithConstraints(
        Modifier.fillMaxSize().then(
            if (adaptive) Modifier.playerBackground(artwork, false, motion)
            else Modifier.background(MaterialTheme.colorScheme.background)
        )
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)),
        contentAlignment = Alignment.Center
    ) {
        val spacing = LocalSpacing.current
        val fontScale = LocalDensity.current.fontScale
        // Reserve five 48 dp actions above the artwork, even in split screen.
        val landscape = maxWidth >= 610.dp && maxWidth > maxHeight
        val compact = maxHeight < 560.dp || maxWidth < 350.dp || fontScale > 1.4f
        val inset = if (compact) spacing.medium else spacing.section
        val art: @Composable (Modifier) -> Unit = { modifier ->
            PlayerArtwork(track, artwork, !adaptive, motion,
                modifier.artworkGestures(
                    track.id, motion,
                    next = {
                        val latest = model.playback.state.value
                        if (latest.current?.id == track.id && latest.hasNext) {
                            tick()
                            model.playback.next()
                        }
                    },
                    previous = { if (model.previousFromArtwork(track.id)) tick() },
                    minimize = back
                ).artistLink(track))
        }
        if (LocalIdentity.current != Identity.NEBULA) {
            InterfacePlayer(model, state, track, openLab,
                header = { PlayerHeader(back, queue, openLyrics, openRadio, openEffects) }, cover = art)
            return@BoxWithConstraints
        }
        val cover: @Composable () -> Unit = {
            BoxWithConstraints(contentAlignment = Alignment.Center) {
                val side = minOf(maxWidth, maxHeight)
                if (side > 0.dp) art(Modifier.size(side))
            }
        }
        if (landscape) {
            val compactControls = maxHeight < 340.dp || fontScale > 1.4f
            val controlsWidth = ((maxWidth - inset * 2 - spacing.section) * .57f).coerceAtLeast(252.dp)
            Row(
                Modifier.fillMaxSize().padding(horizontal = inset),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.section)
            ) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    PlayerHeader(back, queue, openLyrics, openRadio, openEffects)
                    Box(Modifier.weight(1f).padding(bottom = spacing.small), Alignment.Center) { cover() }
                }
                PlayerControls(model, state, track, openLab, Modifier.width(controlsWidth).verticalScroll(rememberScrollState()),
                    compactControls, motion, if (compactControls) spacing.tiny else spacing.large)
            }
        } else if (maxHeight < 320.dp + 64.dp * (fontScale - 1f)) {
            // A short split-screen window can scroll if accessibility text outgrows it.
            Column(Modifier.padding(horizontal = spacing.small).verticalScroll(rememberScrollState())) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(back) { Icon(Icons.Rounded.KeyboardArrowDown, "Minimizar") }
                    Box(Modifier.weight(1f).height(48.dp), Alignment.Center) { cover() }
                    IconButton(openEffects) { Icon(Icons.Rounded.Tune, "Áudio e efeitos") }
                    IconButton(openRadio) { Icon(Icons.Rounded.Radio, "Iniciar rádio") }
                    IconButton(openLyrics) { Icon(Icons.Rounded.Lyrics, "Abrir letras") }
                    IconButton(queue) { Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Abrir fila") }
                }
                PlayerControls(model, state, track, openLab, Modifier.fillMaxWidth(), true, motion, spacing.tiny)
            }
        } else {
            val gap = when {
                compact -> spacing.tiny
                maxHeight >= 740.dp -> spacing.section
                maxHeight >= 630.dp -> spacing.large
                else -> spacing.small
            }
            Column(
                Modifier.widthIn(max = 540.dp).fillMaxSize().padding(horizontal = inset, vertical = spacing.small),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                PlayerHeader(back, queue, openLyrics, openRadio, openEffects)
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { cover() }
                PlayerControls(model, state, track, openLab, Modifier.fillMaxWidth(), compact, motion, gap)
            }
        }
    }
}

@Composable
private fun PlayerHeader(back: () -> Unit, queue: () -> Unit, openLyrics: () -> Unit, openRadio: () -> Unit, openEffects: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(back) { Icon(Icons.Rounded.KeyboardArrowDown, "Minimizar", Modifier.size(30.dp)) }
        IconButton(openRadio) { Icon(Icons.Rounded.Radio, "Iniciar rádio") }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            IconButton(openEffects) { Icon(Icons.Rounded.Tune, "Áudio e efeitos", tint = MaterialTheme.colorScheme.primary) }
        }
        IconButton(openLyrics) { Icon(Icons.Rounded.Lyrics, "Abrir letras") }
        IconButton(queue) { Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Abrir fila") }
    }
}

@Composable
private fun PlayerControls(
    model: MusicViewModel, state: PlaybackState, track: Track, openLab: () -> Unit, modifier: Modifier,
    compact: Boolean, motion: Boolean, gap: Dp,
) {
    val player = model.playback
    val tick = playerTick()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        Row(Modifier.fillMaxWidth().padding(top = gap), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                key(track.id) {
                    PlayerTitle(
                        track.title,
                        if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                        motion
                    )
                }
                if (state.failed) {
                    Text("Falha ao reproduzir. Tente novamente.", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error)
                } else Box(Modifier.artistLink(track)) {
                    PlayerTitle(if (state.buffering) "Carregando • ${track.artist}" else track.artist,
                        MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant), motion)
                }
            }
            IconButton(openLab) {
                Icon(Icons.Rounded.GraphicEq, "Abrir Audio Lab", tint = MaterialTheme.colorScheme.primary)
            }
            FavoriteButton(model, track)
            DownloadButton(model, track)
        }
        key(track.id) { SeekBar(model, state, motion) }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = gap)) {
            val size = when {
                maxWidth < 256.dp || (compact && LocalDensity.current.fontScale > 1.4f) -> 48.dp
                compact || maxWidth < 288.dp -> 60.dp
                else -> 76.dp
            }
            Row(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconToggleButton(state.shuffle, { tick(); player.shuffle() }) {
                    Icon(Icons.Rounded.Shuffle, "Aleatório")
                }
                IconButton({ tick(); player.previous() }) {
                    Icon(Icons.Rounded.SkipPrevious, "Anterior", Modifier.size(32.dp))
                }
                PlayButton(player, state, size, motion)
                IconButton({ tick(); player.next() }, enabled = state.hasNext) {
                    Icon(Icons.Rounded.SkipNext, "Próxima", Modifier.size(32.dp))
                }
                IconToggleButton(state.repeat != Player.REPEAT_MODE_OFF, { tick(); player.repeat() }) {
                    if (state.repeat == Player.REPEAT_MODE_ONE) Icon(Icons.Rounded.RepeatOne, "Repetir uma")
                    else Icon(Icons.Rounded.Repeat, "Repetir fila")
                }
            }
        }
    }
}

internal fun time(ms: Long): String = String.format(Locale.ROOT, "%d:%02d", ms / 60000, ms / 1000 % 60)
