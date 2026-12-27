package com.andrewdebug.astraly.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.ui.Identity.*
import kotlinx.coroutines.launch
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.ui.text.TextStyle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.ui.DeckAction.*

// The stage holds presentation callbacks only. Queue indices and media commands always
// come from the session that produced the currently displayed track.
internal enum class DeckAction(val namePt: String) {
    HIDE("Minimizar"), RADIO("Rádio"), LYRICS("Letras"), EFFECTS("Áudio e efeitos"),
    LAB("Audio Lab"), QUEUE("Fila"), SHUFFLE("Aleatório"), REPEAT("Repetir")
}

internal class ListeningRoom(
    val model: MusicViewModel, val state: PlaybackState, val track: Track,
    val art: @Composable (Modifier) -> Unit,
    val motion: Boolean, val height: Dp, val width: Dp,
    private val tick: () -> Unit, private val hide: () -> Unit, val queue: () -> Unit,
    private val lyrics: () -> Unit, private val radio: () -> Unit,
    private val effects: () -> Unit, val lab: () -> Unit
) {
    val player get() = model.playback
    val wide = width >= 620.dp && (width > height || width >= 790.dp)
    val short = height < 640.dp
    val status get() = when {
        state.failed -> "Falha ao tocar"
        state.buffering -> "Carregando"
        state.advancing -> "Tocando"
        else -> "Em pausa"
    }
    fun previous() { tick(); player.previous() }
    fun next() { tick(); player.next() }
    fun supported(action: DeckAction) = when (action) {
        RADIO, EFFECTS, LAB -> !state.external
        SHUFFLE -> state.canShuffle
        REPEAT -> state.canRepeat
        else -> true
    }
    fun activate(action: DeckAction) {
        if (!supported(action)) return
        when (action) {
            HIDE -> hide()
            QUEUE -> queue()
            RADIO -> radio()
            LYRICS -> lyrics()
            EFFECTS -> effects()
            LAB -> lab()
            SHUFFLE -> { tick(); player.shuffle() }
            REPEAT -> { tick(); player.repeat() }
        }
    }

    // Dismiss a stale tap if the controller advanced or an edit moved the entry.
    fun choose(index: Int, id: String) {
        if (player.state.value.upcoming.any { it.index == index && it.track.id == id }) player.playIndex(index)
    }
}

@Composable
internal fun InterfacePlayer(
    model: MusicViewModel, state: PlaybackState, track: Track, cover: @Composable (Modifier) -> Unit,
    back: () -> Unit, queue: () -> Unit, lyrics: () -> Unit, radio: () -> Unit, effects: () -> Unit, lab: () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
        val room = ListeningRoom(model, state, track, cover, playerMotionEnabled(), maxHeight, maxWidth,
            playerTick(), back, queue, lyrics, radio, effects, lab)
        with(room) {
            when (LocalIdentity.current) {
                AURORA -> Screening()
                MONOLITH -> Score()
                MOSAIC -> SoundBoard()
                CASSETTE -> Recorder()
                PIXEL -> PocketPlayer()
                HIFI -> Amplifier()
                VAPOR -> WaterTheatre()
                LUMEN -> LumenPlayer()
                DISC -> if (LocalClassicPlayer.current != null) ClassicPlayer() else DiscPlayer()
                NEBULA -> Unit // Original immersive player stays in PlayerScreen.
            }
        }
    }
}

// Two independent scroll regions in landscape, one natural reading order on a phone.
// Only sizing and overflow policy live here. Stages may put controls on either side.
@Composable
internal fun ListeningRoom.Stage(
    modifier: Modifier = Modifier,
    first: @Composable ColumnScope.() -> Unit,
    second: @Composable ColumnScope.() -> Unit
) {
    val bounds = Modifier.widthIn(max = if (wide) 1130.dp else 572.dp).fillMaxWidth().then(modifier)
    if (wide) {
        Row(bounds, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), content = first)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), content = second)
        }
    } else {
        Column(bounds.verticalScroll(rememberScrollState())) { first(); second() }
    }
}

@Composable
internal fun ListeningRoom.Key(action: DeckAction, modifier: Modifier = Modifier, legend: Boolean = false) {
    if (!supported(action)) return
    val active = when (action) {
        SHUFFLE -> state.shuffle
        REPEAT -> state.repeat != Player.REPEAT_MODE_OFF
        else -> false
    }
    val one = state.repeat == Player.REPEAT_MODE_ONE
    val name = if (action == REPEAT && one) "Repetir uma" else action.namePt
    val icon = when (action) {
        HIDE -> Icons.Rounded.KeyboardArrowDown
        QUEUE -> Icons.AutoMirrored.Rounded.QueueMusic
        RADIO -> Icons.Rounded.Radio
        LYRICS -> Icons.Rounded.Lyrics
        EFFECTS -> Icons.Rounded.Tune
        LAB -> Icons.Rounded.GraphicEq
        SHUFFLE -> Icons.Rounded.Shuffle
        REPEAT -> if (one) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat
    }
    val c = MaterialTheme.colorScheme
    val mark = if (active) c.primary else LocalContentColor.current
    val key = modifier.semantics {
        if (action == SHUFFLE || action == REPEAT) selected = active
    }
    if (legend) {
        Row(key.heightIn(min = 48.dp).clickable(role = Role.Button) { activate(action) }
            .padding(horizontal = 8.dp, vertical = 6.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
            IdentityIcon(icon, null, Modifier.size(20.dp), tint = mark)
            Text(name, color = mark, style = MaterialTheme.typography.labelLarge)
        }
    } else IconButton({ activate(action) }, key) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            IdentityIcon(icon, name, Modifier.size(listOf(24, 20, 30)[LocalDesign.current.transport].dp), tint = mark)
            if (active) Spacer(Modifier.size(11.dp, 2.dp).background(mark))
        }
    }
}

@Composable
internal fun ListeningRoom.Transport(iconSize: Dp = 32.dp, playSize: Dp = 66.dp) {
    IconButton(::previous, enabled = state.canPrevious) { IdentityIcon(Icons.Rounded.SkipPrevious, "Anterior", Modifier.size(iconSize)) }
    PlayButton(player, state, playSize, motion)
    IconButton(::next, enabled = state.hasNext) { IdentityIcon(Icons.Rounded.SkipNext, "Próxima", Modifier.size(iconSize)) }
}

@Composable
internal fun ListeningRoom.Cursor() = key(track.id) { SeekBar(model, state, motion) }

@Composable
internal fun ListeningRoom.Byline(
    style: TextStyle, ink: Color = LocalContentColor.current,
    artistInk: Color = MaterialTheme.colorScheme.primary, lines: Int = 2
) {
    key(track.id) {
        if (lines == 1) PlayerTitle(track.title, style.copy(color = ink), motion)
        else Text(track.title, color = ink, style = style)
        Box(Modifier.artistLink(track)) {
            PlayerTitle(track.artist, MaterialTheme.typography.bodyLarge.copy(color = artistInk), motion)
        }
        if (state.failed || state.buffering) Text(status, color = ink, style = MaterialTheme.typography.labelMedium)
    }
}
