package com.andrewdebug.astraly.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.andrewdebug.astraly.data.LabStyle
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.andrewdebug.astraly.data.AudioLabSettings
import com.andrewdebug.astraly.data.Motion
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.playback.Playback
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.ui.Identity.*
import kotlin.math.atan2
import kotlin.math.roundToInt

@Composable
internal fun InterfaceMini(player: Playback, state: PlaybackState, track: Track, expand: () -> Unit) {
    val ui = LocalIdentity.current
    val c = MaterialTheme.colorScheme
    val motion = playerMotionEnabled()
    val tick = playerTick()
    val caption: @Composable RowScope.() -> Unit = {
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            PlayerTitle(track.title, MaterialTheme.typography.titleMedium, motion)
            Text(if (state.failed) "Erro ao tocar" else track.artist, Modifier.artistLink(track),
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                color = c.onSurfaceVariant)
        }
    }
    val play: @Composable () -> Unit = { PlayButton(player, state, motion = motion) }
    val next: @Composable () -> Unit = {
        IconButton({ tick(); player.next() }, enabled = state.hasNext) { Icon(Icons.Rounded.SkipNext, "Próxima") }
    }
    val fallback = c.primary
    var tint by remember(track.id) { mutableStateOf(fallback) }
    val art: @Composable () -> Unit = {
        val size = Modifier.size(44.dp).artistLink(track)
        if (ui == AURORA) Cover(track.cover, size, track.id) { bitmap, _ ->
            tint = cachedArtworkTint(track.cover ?: track.id, bitmap, fallback)
        } else Cover(track, size)
    }
    val progress: @Composable () -> Unit = {
        key(track.id) {
            if (ui == PIXEL) PixelProgress(player, state.duration) else MiniProgress(player, state, motion)
        }
    }
    val face = when (ui) {
        AURORA -> Modifier.background(Brush.horizontalGradient(listOf(
            androidx.compose.ui.graphics.lerp(c.background, tint, .40f), c.background)))
        HIFI -> Modifier.fascia(true)
        CASSETTE -> Modifier.fascia(false)
        VAPOR -> Modifier.sunset().background(Color(0xBF190F35))
        MONOLITH -> Modifier.background(Color.Black)
        PIXEL -> Modifier.background(Color(0xFF0E2013)).border(1.dp, c.primary)
        else -> Modifier.background(c.surfaceContainerHigh)
    }
    val top = ui == MONOLITH || ui == PIXEL || ui == CASSETTE
    Column(Modifier.widthIn(max = 740.dp).fillMaxWidth()
        .padding(horizontal = if (top) 0.dp else 10.dp, vertical = 3.dp)
        .clip(MaterialTheme.shapes.large).then(face)
        .clickable(onClickLabel = "Abrir player", onClick = expand)) {
        if (top) progress()
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            when (ui) {
                AURORA -> { art(); caption(); play(); next() }
                MONOLITH -> { caption(); art(); play(); next() }
                MOSAIC -> { play(); caption(); art(); next() }
                CASSETTE -> { play(); next(); caption(); art() }
                PIXEL -> { PixelStar(); caption(); play(); next() }
                HIFI -> { art(); play(); next(); caption() }
                VAPOR -> { art(); caption(); next(); play() }
                NEBULA -> Unit
            }
        }
        if (!top) progress()
    }
}

@Composable
internal fun InterfacePlayer(
    model: MusicViewModel, state: PlaybackState, track: Track, lab: () -> Unit,
    header: @Composable () -> Unit, cover: @Composable (Modifier) -> Unit
) {
    val ui = LocalIdentity.current
    val player = model.playback
    val c = MaterialTheme.colorScheme
    val motion = playerMotionEnabled()
    val tick = playerTick()
    val tall = ui == AURORA || ui == VAPOR
    val seek: @Composable () -> Unit = { key(track.id) { SeekBar(model, state, motion) } }
    val actions: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(),
            Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            IconToggleButton(state.shuffle, { tick(); player.shuffle() }) { Icon(Icons.Rounded.Shuffle, "Aleatório") }
            FavoriteButton(model, track)
            IconButton(lab) { Icon(Icons.Rounded.GraphicEq, "Audio Lab", tint = c.primary) }
            DownloadButton(model, track)
            IconToggleButton(state.repeat != Player.REPEAT_MODE_OFF, { tick(); player.repeat() }) {
                Icon(if (state.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repetir")
            }
        }
    }
    val transport: @Composable () -> Unit = {
        val previous = { tick(); player.previous(); Unit }
        val next = { tick(); player.next(); Unit }
        val panel = when (ui) {
            CASSETTE -> Modifier.background(Color.Black).padding(5.dp)
            PIXEL -> Modifier.border(2.dp, c.primary).padding(6.dp)
            VAPOR -> Modifier.background(
                Brush.horizontalGradient(listOf(Color(0xFF451454), Color(0xFF142946))),
                MaterialTheme.shapes.large
            ).padding(vertical = 8.dp)
            else -> Modifier
        }
        Row(Modifier.fillMaxWidth().then(panel), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            when (ui) {
                CASSETTE, PIXEL -> {
                    DeckKey("Anterior", previous, true, true)
                    PlayButton(player, state, 64.dp, motion)
                    DeckKey("Próxima", next, false, state.hasNext)
                }
                MONOLITH -> {
                    TextButton(previous, Modifier.weight(1f)) { Text("Anterior") }
                    PlayButton(player, state, 68.dp, motion)
                    TextButton(next, Modifier.weight(1f), enabled = state.hasNext) { Text("Próxima") }
                }
                MOSAIC, VAPOR -> {
                    PlayButton(player, state, if (tall) 76.dp else 68.dp, motion)
                    Spacer(Modifier.weight(1f))
                    FilledTonalIconButton(previous) { Icon(Icons.Rounded.SkipPrevious, "Anterior") }
                    FilledTonalIconButton(next, enabled = state.hasNext) { Icon(Icons.Rounded.SkipNext, "Próxima") }
                }
                else -> {
                    IconButton(previous) { Icon(Icons.Rounded.SkipPrevious, "Anterior", Modifier.size(32.dp)) }
                    PlayButton(player, state, if (tall) 76.dp else 60.dp, motion)
                    IconButton(next, enabled = state.hasNext) { Icon(Icons.Rounded.SkipNext, "Próxima", Modifier.size(32.dp)) }
                }
            }
        }
    }
    val display: @Composable () -> Unit = {
        val face: @Composable (() -> Float) -> Unit = { angle ->
            RecordLayout(art = cover, rotation = angle, expanded = true) {
                val style = when (ui) {
                    HIFI, PIXEL, MOSAIC -> MaterialTheme.typography.titleLarge
                    AURORA, MONOLITH -> MaterialTheme.typography.headlineMedium
                    else -> MaterialTheme.typography.headlineSmall
                }
                Text(track.title, style = style, textAlign = if (ui == VAPOR) TextAlign.End else TextAlign.Start)
                if (state.failed) Text("Erro ao tocar. Tente novamente.", color = c.error)
                Text(if (state.buffering) "Carregando • ${track.artist}" else track.artist,
                    Modifier.artistLink(track), color = c.primary)
                if (ui == PIXEL) PixelProgress(player, state.duration)
            }
        }
        if (ui == CASSETTE) key(track.id) { TapeDrive(player, state, motion, face) }
        else face { 0f }
    }
    val tools: @Composable () -> Unit = {
        when (ui) {
            AURORA -> {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                    seek()
                    transport()
                    actions()
                }
            }
            MONOLITH -> { Counter(player, state); seek(); HorizontalDivider(); transport(); actions() }
            MOSAIC -> {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    Surface(Modifier.weight(1f), shape = MaterialTheme.shapes.large, color = c.surfaceContainerHigh) {
                        Column(Modifier.padding(10.dp)) { transport(); seek() }
                    }
                    Column(Modifier.background(c.primaryContainer, MaterialTheme.shapes.medium)) {
                        FavoriteButton(model, track)
                        IconButton(lab) { Icon(Icons.Rounded.GraphicEq, "Audio Lab") }
                        DownloadButton(model, track)
                    }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                    FilterChip(state.shuffle, { tick(); player.shuffle() }, { Text("Aleatório") },
                        Modifier.weight(1f), leadingIcon = { Icon(Icons.Rounded.Shuffle, null) })
                    FilterChip(state.repeat != Player.REPEAT_MODE_OFF, { tick(); player.repeat() },
                        { Text(if (state.repeat == Player.REPEAT_MODE_ONE) "Repetir uma" else "Repetir fila") },
                        Modifier.weight(1f), leadingIcon = { Icon(Icons.Rounded.Repeat, null) })
                }
            }
            CASSETTE -> {
                Column(Modifier.fillMaxWidth().fascia(false).padding(10.dp)) {
                    Counter(player, state)
                    transport()
                    seek()
                }
                actions()
            }
            PIXEL -> {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.SpaceBetween) {
                    Text(when {
                        state.failed -> "ERRO"
                        state.buffering -> "..."
                        state.advancing -> "▶ PLAY"
                        else -> "Ⅱ PAUSE"
                    }, color = c.primary)
                    Text("${state.upcoming.size} NA FILA", style = MaterialTheme.typography.labelLarge)
                }
                transport()
                seek()
                actions()
            }
            HIFI -> Column(Modifier.fillMaxWidth().fascia(true).padding(10.dp)) {
                RackMeter(model, state, lab)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth < 265.dp) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        TuningDial(player, state)
                        transport()
                    } else Row(verticalAlignment = Alignment.CenterVertically) {
                        TuningDial(player, state)
                        Box(Modifier.weight(1f)) { transport() }
                    }
                }
                seek()
                actions()
            }
            VAPOR -> { transport(); seek(); actions() }
            NEBULA -> Unit
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
        val wide = maxWidth >= 620.dp && maxWidth > maxHeight
        val gap = if (maxHeight < 600.dp) 4.dp else 14.dp
        val pane = Modifier.verticalScroll(rememberScrollState()).padding(12.dp)
        if (wide) {
            Row(Modifier.widthIn(max = 980.dp).fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).then(pane)) { header(); display() }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(14.dp),
                    Arrangement.spacedBy(gap)) { tools() }
            }
        } else {
            Column(Modifier.widthIn(max = 540.dp).fillMaxWidth().then(pane), Arrangement.spacedBy(gap)) {
                if (ui == AURORA) {
                    Box(Modifier.fillMaxWidth()) {
                        display()
                        Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(
                            listOf(Color.Black.copy(.76f), Color.Transparent)))) { header() }
                    }
                } else {
                    header()
                    display()
                }
                tools()
            }
        }
    }
}

@Composable
private fun Counter(player: Playback, state: PlaybackState) {
    val clock by player.position.collectAsStateWithLifecycle(player.positionMs)
    val tape = LocalIdentity.current == CASSETTE
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().background(Color.Black).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(time(clock), Modifier.weight(1f), color = c.primary,
            fontFamily = if (tape) FontFamily.Monospace else FontFamily.SansSerif,
            fontSize = if (tape) 22.sp else 44.sp, lineHeight = if (tape) 26.sp else 50.sp,
            fontWeight = if (tape) FontWeight.Bold else FontWeight.Light)
        if (state.duration > 0) Text("−" + time((state.duration - clock).coerceAtLeast(0)),
            style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
    }
}

@Composable
private fun TapeDrive(player: Playback, state: PlaybackState, motion: Boolean,
    face: @Composable (() -> Float) -> Unit) {
    val position by player.position.collectAsStateWithLifecycle(player.positionMs)
    val last = remember { mutableLongStateOf(position) }
    val smooth = remember(position, state.advancing, motion) {
        state.advancing && motion && position - last.longValue in 1L..550L
    }
    SideEffect { last.longValue = position }
    val angle = animateFloatAsState(position * .09f, tween(if (smooth) 340 else 0, easing = LinearEasing), label = "Fita")
    val wind = if (state.duration > 0L) position.toFloat() / state.duration else .5f
    val rotate = LocalMotion.current == Motion.NORMAL && motion
    CompositionLocalProvider(LocalWind provides { wind }) {
        face { if (rotate) angle.value else 0f }
    }
}

@Composable
private fun RackMeter(model: MusicViewModel, state: PlaybackState, lab: () -> Unit) {
    val session by model.playback.telemetry.session.collectAsStateWithLifecycle()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val available = ContextCompat.checkSelfPermission(LocalContext.current, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    var onScreen by remember { mutableStateOf(false) }
    val visible = onScreen && lifecycle == Lifecycle.State.RESUMED && LocalWindowInfo.current.isWindowFocused && LocalTabVisible.current
    Box(Modifier.fillMaxWidth().heightIn(min = 116.dp).background(Color.Black)
        .onGloballyPositioned { onScreen = !it.boundsInWindow().isEmpty }, Alignment.Center) {
        when {
            !LocalTabVisible.current -> Box(Modifier.fillMaxWidth().height(116.dp)) { AnalogMeter { null } }
            !available -> TextButton(lab) { Text("Permitir medidor no Audio Lab") }
            session.id <= 0 -> Text("Medidor indisponível")
            !state.advancing || !visible -> Box(Modifier.fillMaxWidth().height(116.dp)) { AnalogMeter { null } }
            visible -> Box(Modifier.fillMaxWidth().height(116.dp)) {
                LiveCanvas(session.id, remember { AudioLabSettings(style = LabStyle.PULSE, glow = 0) },
                    MaterialTheme.colorScheme.primary, Color(0xFFFF9757), analog = true)
            }
        }
    }
}

@Composable
private fun TuningDial(player: Playback, state: PlaybackState) {
    val duration = state.duration
    if (duration <= 0L) return
    val id = state.current?.id
    val position by player.position.collectAsStateWithLifecycle(player.positionMs)
    key(id, duration) {
        RackDial("Posição da faixa", (position.toFloat() / duration).coerceIn(0f, 1f),
            label = { time((it * duration).toLong()) }) {
            if (player.state.value.current?.id == id) player.seek((it * duration).toLong())
        }
    }
}

// Accessible rotary control. Commit on release so dragging never floods DataStore or Media3.
@Composable
internal fun RackDial(
    title: String, value: Float, label: (Float) -> String, commit: (Float) -> Unit
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val level = drag ?: value
    val latest by rememberUpdatedState(commit)
    val c = MaterialTheme.colorScheme
    Box(Modifier.size(92.dp).semantics {
        contentDescription = title
        stateDescription = label(level)
        progressBarRangeInfo = ProgressBarRangeInfo(level, 0f..1f)
        setProgress { latest(it.coerceIn(0f, 1f)); true }
    }.pointerInput(Unit) {
        detectDragGestures(onDragCancel = { drag = null }, onDragEnd = {
            drag?.let { latest(it) }
            drag = null
        }) { change, _ ->
            change.consume()
            val angle = atan2(change.position.x - size.width / 2f, size.height / 2f - change.position.y)
            val target = (.5f + angle / 4.71f).coerceIn(0f, 1f)
            // The unused arc between the two stops must not jump from maximum to minimum.
            if (kotlin.math.abs(target - (drag ?: target)) < .8f) drag = target
        }
    }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Brush.sweepGradient(listOf(Color.Gray, Color(0xFF272829), Color.LightGray, Color(0xFF17191B), Color.Gray)))
            drawCircle(Color(0xFF202024), size.minDimension * .415f)
            repeat(19) { i ->
                rotate(-135f + 15f * i) {
                    drawLine(c.onSurface, Offset(center.x, 0f), Offset(center.x, 4.dp.toPx()), 1.dp.toPx())
                }
            }
            drawArc(c.primary, 135f, level * 270f, false, style = Stroke(3.dp.toPx()))
            rotate(-135f + 270f * level) {
                drawLine(c.primary, Offset(center.x, 4.dp.toPx()), Offset(center.x, 14.dp.toPx()), 3.dp.toPx())
            }
        }
        Text(label(level), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
    }
}

@Composable
private fun DeckKey(label: String, press: () -> Unit, previous: Boolean, enabled: Boolean) {
    val c = MaterialTheme.colorScheme
    val size = Modifier.size(60.dp)
    if (LocalIdentity.current == CASSETTE) {
        DeckSwitch(size, false, enabled, press) {
            Icon(if (previous) Icons.Rounded.SkipPrevious else Icons.Rounded.SkipNext, label,
                tint = Color.White.copy(alpha = if (enabled) 1f else .4f))
        }
    } else Box(size.border(1.dp, c.primary).clickable(enabled = enabled, role = Role.Button, onClick = press),
        Alignment.Center) {
        DigitalMark(if (previous) Mark.PREVIOUS else Mark.NEXT,
            c.primary.copy(alpha = if (enabled) 1f else .38f), Modifier.size(22.dp).semantics { contentDescription = label })
    }
}

@Composable
private fun PixelProgress(player: Playback, duration: Long) {
    if (duration <= 0L) return
    val position = player.position.collectAsStateWithLifecycle(player.positionMs)
    val c = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(5.dp)) {
        val n = (size.width / 9.dp.toPx()).roundToInt().coerceAtLeast(1)
        val step = size.width / n
        val through = (position.value.toDouble() / duration * n).roundToInt()
        repeat(n) { i ->
            drawRect(if (i < through) c.primary else c.outlineVariant, Offset(i * step, 0f),
                androidx.compose.ui.geometry.Size(step * .75f, size.height))
        }
    }
}
