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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.ui.Identity.*
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.ui.DeckAction.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ListeningRoom.Recorder() {
    Stage(Modifier.fascia(false).padding(10.dp), first = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            DeckSwitch(Modifier.size(48.dp), false, true, { activate(HIDE) }) {
                Icon(Icons.Rounded.Eject, "Minimizar", tint = Color.White)
            }
            Row(Modifier.weight(1f).padding(horizontal = 10.dp).inspectionGlass().padding(vertical = 8.dp),
                Arrangement.Center, Alignment.CenterVertically) {
                Pilot(state.advancing)
                Text(status.uppercase(), Modifier.padding(start = 6.dp), color = Manila, letterSpacing = 1.sp,
                    style = MaterialTheme.typography.labelMedium)
            }
            Key(QUEUE)
        }
        Box(Modifier.fillMaxWidth().padding(vertical = 9.dp).background(Color.Black, RoundedCornerShape(11.dp))
            .padding(6.dp)) {
            key(track.id) { TapeDrive(player, state, motion) { angle -> TapeShell(art, angle) } }
        }
        Column(Modifier.fillMaxWidth().paperStrip(1).padding(start = 20.dp, end = 14.dp, top = 8.dp, bottom = 8.dp)) {
            Byline(MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), Carbon, Carbon)
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Carbon.copy(.6f)))
            track.album?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = Carbon)
            }
        }
    }, second = {
        Spacer(Modifier.height(8.dp))
        Counter(player, state)
        Column(Modifier.fillMaxWidth().padding(horizontal = 7.dp)) { Cursor() }
        Row(Modifier.fillMaxWidth().padding(vertical = 9.dp).background(Color(0xFF0A0908), RoundedCornerShape(6.dp))
            .padding(4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            DeckKey("Anterior", ::previous, true, state.canPrevious)
            val tick = playerTick()
            DeckSwitch(Modifier.weight(1f).height(60.dp), state.playing, state.canToggle, { tick(); player.toggle() }) {
                val symbol = when {
                    state.failed -> Icons.Rounded.Refresh
                    state.playing -> Icons.Rounded.Pause
                    else -> Icons.Rounded.PlayArrow
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(symbol, if (state.failed) "Tentar novamente" else if (state.playing) "Pausar" else "Reproduzir",
                        Modifier.size(34.dp), tint = if (state.playing) Carbon else Color.White)
                    Spacer(Modifier.fillMaxWidth(.72f).height(2.dp).background(Color.Black.copy(.45f)))
                }
            }
            DeckKey("Próxima", ::next, false, state.hasNext)
        }
        FlowRow(Modifier.fillMaxWidth().inspectionGlass(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Key(SHUFFLE)
            Key(REPEAT)
            Key(LYRICS, legend = true)
            FavoriteButton(model, track)
            DownloadButton(model, track)
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(4.dp)) {
            for (command in listOf(RADIO, EFFECTS, LAB)) {
                DeckSwitch(Modifier.weight(1f).heightIn(min = 50.dp), false, supported(command), { activate(command) }) {
                    Text(command.namePt.uppercase(), Modifier.padding(5.dp), color = Color.White,
                        style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                }
            }
        }
    })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ListeningRoom.PocketPlayer() {
    val c = MaterialTheme.colorScheme
    var browse by rememberSaveable { mutableStateOf(false) }
    Stage(Modifier.padding(12.dp), first = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Key(HIDE)
            DotLabel(status, Modifier.weight(1f))
            Key(QUEUE)
        }
        LcdPanel(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                DotSymbol(if (state.advancing) Sprite.NOTE else Sprite.ALBUM)
                DotLabel(if (browse && state.upcoming.isNotEmpty()) "Próximas" else "Faixa atual", Modifier.weight(1f), scale = 1.65.sp)
                if (!state.external) DotLabel("${state.upcoming.size}", scale = 1.65.sp)
            }
            Spacer(Modifier.fillMaxWidth().height(2.dp).background(LcdInk))
            // Track list and artwork share one LCD. Events remain mapped to their real queue entry.
            if (browse && state.upcoming.isNotEmpty()) {
                key(track.id) {
                    LazyColumn(Modifier.height((height * .28f).coerceIn(144.dp, 225.dp))) {
                        itemsIndexed(state.upcoming, key = { _, entry -> entry.index }) { i, entry ->
                            Row(Modifier.fillMaxWidth().clickable {
                                choose(entry.index, entry.track.id)
                                browse = false
                            }.heightIn(min = 48.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                                DotLabel((i + 1).toString().padStart(2, '0'), scale = 1.6.sp)
                                Text(entry.track.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                DotSymbol(Sprite.RIGHT)
                            }
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), Arrangement.spacedBy(8.dp),
                    Alignment.CenterVertically) {
                    art(Modifier.weight(1f).aspectRatio(1f).border(2.dp, LcdInk).padding(4.dp))
                    Column(Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Byline(MaterialTheme.typography.titleMedium, LcdInk, LcdInk)
                        track.album?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Cursor()
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Key(LYRICS, legend = true)
            if (state.upcoming.isNotEmpty()) {
                TextButton({ browse = !browse }) {
                    DotLabel(if (browse) "Voltar" else "Próximas", scale = 1.6.sp)
                }
            }
        }
    }, second = {
        Column(Modifier.fillMaxWidth().border(2.dp, c.outlineVariant).padding(8.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                DeckKey("Anterior", ::previous, true, state.canPrevious)
                PlayButton(player, state, if (short) 60.dp else 72.dp)
                DeckKey("Próxima", ::next, false, state.hasNext)
            }
            FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceAround) {
                Key(SHUFFLE)
                FavoriteButton(model, track)
                DownloadButton(model, track)
                Key(REPEAT)
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.spacedBy(5.dp)) {
            for ((action, text, sprite) in listOf(Triple(RADIO, "Rádio", Sprite.RADIO),
                Triple(EFFECTS, "Áudio", Sprite.SWITCH), Triple(LAB, "Lab", Sprite.SOUND))) {
                Column(Modifier.weight(1f).background(c.surfaceContainerHigh).border(1.dp, c.primary)
                    .clickable(enabled = supported(action), role = Role.Button) { activate(action) }.padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    DotSymbol(sprite)
                    DotLabel(text, scale = 1.6.sp)
                }
            }
        }
    })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ListeningRoom.Amplifier() {
    val c = MaterialTheme.colorScheme
    Stage(Modifier.rack().padding(horizontal = 16.dp, vertical = 9.dp), first = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Key(HIDE)
            Text(status.uppercase(), Modifier.weight(1f).padding(start = 6.dp), color = instrumentLight(),
                style = MaterialTheme.typography.labelLarge)
            Key(QUEUE)
        }
        Column(Modifier.fillMaxWidth().inspectionGlass().padding(9.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth < 286.dp) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        art(Modifier.size(98.dp))
                        RackMeter(model, state, lab)
                    }
                } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    art(Modifier.size(if (this@BoxWithConstraints.maxWidth > 364.dp) 146.dp else 106.dp))
                    Box(Modifier.weight(1f)) { RackMeter(model, state, lab) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Byline(MaterialTheme.typography.titleMedium.copy(letterSpacing = .5.sp), instrumentLight(), c.onSurface)
        }
        Box(Modifier.padding(bottom = 12.dp)) { Cursor() }
    }, second = {
        val hardware: @Composable () -> Unit = {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
                SelectorButton(false, if (state.canPrevious) player::previous else null, Modifier.weight(1f)) { Icon(Icons.Rounded.SkipPrevious, "Anterior") }
                PlayButton(player, state, 58.dp)
                SelectorButton(false, if (state.hasNext) player::next else null, Modifier.weight(1f)) {
                    Icon(Icons.Rounded.SkipNext, "Próxima", tint = Carbon.copy(if (state.hasNext) 1f else .4f))
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            val scrub: @Composable () -> Unit = {
                if (state.canSeek) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TuningDial(player, state)
                    Text("Posição", style = MaterialTheme.typography.labelMedium)
                }
            }
            if (maxWidth < 282.dp) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                hardware()
                Spacer(Modifier.height(14.dp))
                scrub()
            } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { hardware() }
                scrub()
            }
        }
        HorizontalDivider(color = c.outlineVariant)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            Key(SHUFFLE)
            Key(REPEAT)
            FavoriteButton(model, track)
            DownloadButton(model, track)
        }
        FlowRow(Modifier.fillMaxWidth().padding(3.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Key(EFFECTS, legend = true)
            Key(LAB, legend = true)
            Key(LYRICS, legend = true)
            Key(RADIO, legend = true)
        }
    })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ListeningRoom.WaterTheatre() {
    val widthLimit = minOf(width * .63f, (height * .35f).coerceIn(154.dp, 322.dp))
    Stage(Modifier.loggia(Room.THEATRE), first = {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp).background(Midnight.copy(.82f)),
            verticalAlignment = Alignment.CenterVertically) {
            Key(HIDE)
            Text(status, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Lagoon)
            Key(RADIO)
            Key(QUEUE)
        }
        Box(Modifier.fillMaxWidth().padding(top = 12.dp), Alignment.Center) {
            ReflectedSleeve(Modifier.width(widthLimit), art)
        }
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 28.dp).windowFrame().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Byline(MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Serif), Coral, Lagoon)
            }
            FavoriteButton(model, track)
        }
    }, second = {
        Column(Modifier.fillMaxWidth().padding(start = 25.dp, end = 10.dp, top = 8.dp, bottom = 6.dp)
            .windowFrame().padding(start = 9.dp, end = 9.dp, bottom = 7.dp)) {
            FlowRow(Modifier.fillMaxWidth().padding(top = 9.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                Transport(playSize = 58.dp)
                Key(LYRICS)
            }
            Cursor()
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Key(SHUFFLE)
                Key(REPEAT)
                DownloadButton(model, track)
                Key(LAB)
                Key(EFFECTS)
            }
        }
        state.upcoming.firstOrNull()?.let { upcoming ->
            Row(Modifier.padding(start = 10.dp, end = 34.dp, bottom = 8.dp).background(Lagoon)
                .clickable(onClickLabel = "Tocar próxima") { choose(upcoming.index, upcoming.track.id) }
                .padding(6.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                Cover(upcoming.track, Modifier.size(44.dp).clip(Portal))
                Column(Modifier.weight(1f)) {
                    Text("Em seguida", style = MaterialTheme.typography.labelSmall, color = Midnight)
                    Text(upcoming.track.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = Midnight, style = MaterialTheme.typography.titleMedium)
                }
                Icon(Icons.Rounded.SkipNext, null, tint = Midnight)
            }
        }
    })
}
