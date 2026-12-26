package com.andrewdebug.astraly.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.data.PlayerBackdrop
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.playback.PlaybackRouter
import com.andrewdebug.astraly.playback.PlaybackState
import java.util.Locale

@Composable
fun MiniPlayer(player: PlaybackRouter, state: PlaybackState, expand: () -> Unit) {
    val track = state.current ?: return
    val choice = LocalDesign.current.mini
    if (choice == 0) {
        MiniTransport(player, state, track, expand)
        return
    }
    val c = MaterialTheme.colorScheme
    val form = if (choice == 1) Modifier.padding(horizontal = 12.dp, vertical = 2.dp) else Modifier
    Column(form.widthIn(max = 720.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        MiniTransport(player, state, track, expand)
        if (choice == 2 && !state.external) {
            val next = state.upcoming.firstOrNull()?.track
            Text(if (next != null) "A seguir  ·  ${next.title}  /  ${next.artist}" else "Fim da fila",
                Modifier.padding(horizontal = 24.dp).fillMaxWidth()
                    .background(c.background, MaterialTheme.shapes.small).padding(horizontal = 10.dp, vertical = 3.dp),
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = c.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun MiniTransport(player: PlaybackRouter, state: PlaybackState, track: Track, expand: () -> Unit) {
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
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Crossfade(track, Modifier.size(44.dp), tween(if (motion) 230 else 0), label = "Capa") { item ->
                            Cover(item.cover, Modifier.size(44.dp).artistLink(item), item.id) { bitmap, _ ->
                                if (item.id == track.id) tint = cachedArtworkTint(artKey, bitmap, fallback)
                            }
                        }
                        key(track.id) {
                            val song = track
                            Column(Modifier.weight(1f).padding(horizontal = spacing.medium)) {
                                PlayerTitle(song.title, MaterialTheme.typography.titleMedium, motion)
                                Text(
                                    if (state.failed) "Erro ao tocar • Tente novamente" else listOfNotNull(state.remote?.via, song.artist).joinToString(" · "),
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
fun PlayButton(player: PlaybackRouter, state: PlaybackState, size: Dp = 48.dp, motion: Boolean = playerMotionEnabled()) {
    val iconScale = when (LocalDesign.current.transport) { 1 -> .79f; 2 -> 1.21f; else -> 1f }
    val icon = when {
        state.failed -> Icons.Rounded.Refresh
        state.playing -> Icons.Rounded.Pause
        else -> Icons.Rounded.PlayArrow
    }
    val label = if (state.failed) "Tentar novamente" else if (state.playing) "Pausar" else "Reproduzir"
    if (!state.canToggle) {
        IconButton({}, enabled = false, modifier = Modifier.size(size)) { Icon(icon, label) }
        return
    }
    val tick = playerTick()
    if (LocalIdentity.current == Identity.CASSETTE) {
        DeckSwitch(Modifier.size(size), state.playing, true, { tick(); player.toggle() }) {
            Icon(icon, label, Modifier.size(size * .54f * iconScale),
                tint = if (state.playing) Color.Black else Color.White)
        }
        return
    }
    if (LocalIdentity.current == Identity.HIFI) {
        SelectorButton(state.playing, player::toggle, Modifier.width(size)) {
            Icon(icon, label, Modifier.size((size * .48f * iconScale).coerceAtMost(32.dp)))
        }
        return
    }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val reduced = LocalMotion.current == Motion.REDUCED
    val scale = animateFloatAsState(
        if (motion && pressed) (if (reduced) .97f else .93f) else 1f, tween(if (pressed) 85 else 170), label = "Pressão"
    )
    val ui = LocalIdentity.current
    val target = Modifier.size(size).graphicsLayer { scaleX = scale.value; scaleY = scale.value }
    val toggle: () -> Unit = { tick(); player.toggle() }
    if (ui == Identity.NEBULA) {
        val radius by animateDpAsState(
            if (state.playing) size * .31f else size / 2,
            tween(if (!motion) 0 else if (reduced) 130 else 240), label = "Reprodução"
        )
        FilledIconButton(onClick = toggle, modifier = target, shape = RoundedCornerShape(radius),
            interactionSource = source) { Icon(icon, label, Modifier.size(size * .56f * iconScale)) }
        return
    }
    val c = MaterialTheme.colorScheme
    val key = target.clickable(source, null, role = Role.Button, onClick = toggle)
    val amount = animateFloatAsState(if (state.playing) 1f else 0f,
        tween(if (motion && !reduced && ui != Identity.PIXEL) 180 else 0), label = "Transporte")
    val glyph = Modifier.size(size * .52f * iconScale)
    when (ui) {
        Identity.LUMEN -> Box(key.clip(petal()).background(c.primary), Alignment.Center) {
            Icon(icon, label, glyph, c.onPrimary)
        }
        Identity.DISC -> Box(key, Alignment.Center) {
            Icon(icon, label, Modifier.size(size*.70f), c.onSurface)
        }
        Identity.PIXEL -> Box(key.border(2.dp, c.primary).padding(4.dp)
            .background(if (pressed) c.onPrimary else c.primary), Alignment.Center) {
            val mark = if (state.failed) Mark.RETRY else if (state.playing) Mark.PAUSE else Mark.PLAY
            DigitalMark(mark, if (pressed) c.primary else c.onPrimary,
                Modifier.size(size * .45f).semantics { contentDescription = label })
        }
        Identity.MONOLITH -> Box(key.background(Color.White), Alignment.Center) {
            if (state.failed) Icon(icon, label, glyph, Color.Black)
            else Canvas(glyph.semantics { contentDescription = label }) {
                if (state.playing) {
                    val bar = Size(this.size.width * .21f, this.size.height * .8f)
                    for (x in listOf(.20f, .59f)) drawRect(Color.Black, Offset(this.size.width * x, this.size.height * .1f), bar)
                } else {
                    val edge = this.size.width
                    val triangle = Path().apply {
                        moveTo(.21f * edge, .05f * edge)
                        lineTo(.96f * edge, .5f * edge)
                        lineTo(.21f * edge, .95f * edge)
                        close()
                    }
                    drawPath(triangle, Color.Black)
                }
            }
        }
        Identity.MOSAIC -> {
            val r = size * .24f
            val tile = RoundedCornerShape(r, size * .48f, r, size * .48f)
            Box(key.clip(tile).background(c.secondary), Alignment.Center) {
                Canvas(Modifier.matchParentSize()) {
                    drawCircle(c.primary, this.size.minDimension * (.48f + .45f * amount.value),
                        Offset(this.size.width * .28f, this.size.height * .66f))
                }
                Icon(icon, label, glyph, c.background)
            }
        }
        Identity.AURORA -> Box(key, Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                val r = this.size.minDimension * .5f
                drawCircle(Color.Black.copy(.56f), r)
                drawCircle(c.primary.copy(.72f), r - .7.dp.toPx(), style = Stroke(1.dp.toPx()))
                drawCircle(c.primary, r - (3 + 3 * amount.value).dp.toPx())
            }
            Icon(icon, label, glyph, c.background)
        }
        Identity.VAPOR -> {
            val edge = MaterialTheme.shapes.medium
            val shine = remember { Brush.linearGradient(listOf(Lagoon, Coral)) }
            Box(key.clip(edge).background(shine).padding(3.dp).clip(edge).background(Midnight),
                Alignment.Center) {
                Icon(icon, label, glyph, if (state.playing) Lagoon else Coral)
            }
        }
        else -> Unit // Nebula, the cassette latch and the amplifier use their own switches above.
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
    val adaptive = !black && LocalIdentity.current != Identity.DISC && LocalAppearance.current.backdrop == PlayerBackdrop.ART
    val artwork = remember(state.remote?.packageName) { PlayerArtworkState() }
    var lab by rememberSaveable { mutableStateOf(false) }
    if (state.external && lab) {
        ExternalAudioNotice(state) { lab = false }
    }
    if (!state.external && lab) {
        AudioLab(model, state, track, artwork) { lab = false }
        return
    }
    val openLab = { lab = true }
    var effects by rememberSaveable { mutableStateOf(false) }
    val openEffects = { if (state.external) lab = true else effects = true }
    if (!state.external && effects) AudioCenter(model) { effects = false }
    var lyricsOpen by rememberSaveable { mutableStateOf(false) }
    val openLyrics = { lyricsOpen = true }
    var radio by remember(track.id) { mutableStateOf(false) }
    val openRadio = { if (state.external) lab = true else radio = true }
    if (!state.external && radio) RadioDialog(model, com.andrewdebug.astraly.data.RadioSeed(track)) { radio = false }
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
            .windowInsetsPadding(if (LocalIdentity.current == Identity.DISC) discInsets() else WindowInsets.systemBars.union(WindowInsets.displayCutout)),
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
            InterfacePlayer(model, state, track, art, back, queue, openLyrics, openRadio, openEffects, openLab)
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
                    PlayerHeader(back, queue, openLyrics, openRadio, openEffects, state.external)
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
                    if (!state.external) IconButton(openEffects) { Icon(Icons.Rounded.Tune, "Áudio e efeitos") }
                    if (!state.external) IconButton(openRadio) { Icon(Icons.Rounded.Radio, "Iniciar rádio") }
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
                PlayerHeader(back, queue, openLyrics, openRadio, openEffects, state.external)
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { cover() }
                PlayerControls(model, state, track, openLab, Modifier.fillMaxWidth(), compact, motion, gap)
            }
        }
    }
}

@Composable
private fun PlayerHeader(back: () -> Unit, queue: () -> Unit, openLyrics: () -> Unit, openRadio: () -> Unit, openEffects: () -> Unit, external: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(back) { Icon(Icons.Rounded.KeyboardArrowDown, "Minimizar", Modifier.size(30.dp)) }
        if (!external) IconButton(openRadio) { Icon(Icons.Rounded.Radio, "Iniciar rádio") }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            if (!external) IconButton(openEffects) { Icon(Icons.Rounded.Tune, "Áudio e efeitos", tint = MaterialTheme.colorScheme.primary) }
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
            if (!state.external) IconButton(openLab) {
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
                IconToggleButton(state.shuffle, { tick(); player.shuffle() }, enabled = state.canShuffle) {
                    Icon(Icons.Rounded.Shuffle, "Aleatório")
                }
                IconButton({ tick(); player.previous() }, enabled = state.canPrevious) {
                    Icon(Icons.Rounded.SkipPrevious, "Anterior", Modifier.size(32.dp))
                }
                PlayButton(player, state, size, motion)
                IconButton({ tick(); player.next() }, enabled = state.hasNext) {
                    Icon(Icons.Rounded.SkipNext, "Próxima", Modifier.size(32.dp))
                }
                IconToggleButton(state.repeat != Player.REPEAT_MODE_OFF, { tick(); player.repeat() }, enabled = state.canRepeat) {
                    if (state.repeat == Player.REPEAT_MODE_ONE) Icon(Icons.Rounded.RepeatOne, "Repetir uma")
                    else Icon(Icons.Rounded.Repeat, "Repetir fila")
                }
            }
        }
    }
}

internal fun time(ms: Long): String = String.format(Locale.ROOT, "%d:%02d", ms / 60000, ms / 1000 % 60)
