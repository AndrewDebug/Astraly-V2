package com.andrewdebug.astraly.ui

import android.os.PowerManager
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.andrewdebug.astraly.data.*
import kotlin.random.Random

internal const val CLASSIC_ID = "classic"
internal class ClassicNavigation(val favorites: () -> Unit)
internal val LocalClassicPlayer = compositionLocalOf<ClassicNavigation?> { null }
internal val classicAccents = listOf(0xFFA78BFA, 0xFF79DCD2, 0xFFFFBD70, 0xFFF19BAF, 0xFFB2D3FF).map { Color(it) }

private class Finish(style: ClassicStyle) {
    val light = style.finish == 1 || style.finish == 3
    val metal = when (style.finish) {
        1 -> Color(0xFFC8CBD0)
        2 -> Color(0xFF141417)
        3 -> Color(0xFFE7DFCE)
        else -> Color(0xFF242428)
    }
    val ink = if (light) Color(0xFF27272D) else Color(0xFFF2F2F4)
    val accent = classicAccents[style.accent]
    val display = if (style.display == 1) Color(0xFF101814) else Color(0xFF09090C)
    val text = if (style.display == 1) Color(0xFFCCE1CC) else Color(0xFFF2F2F4)
    val signal = if (style.display == 1) text else accent
    val corner = when (style.keys) { 1 -> 7.dp; 2 -> 38.dp; else -> 17.dp }
}

private fun Modifier.brushed(f: Finish) = drawWithCache {
    val sheen = Brush.horizontalGradient(listOf(lerp(f.metal, Color.Black, .09f),
        lerp(f.metal, Color.White, .045f), f.metal, lerp(f.metal, Color.Black, .075f)))
    val grain = Path().apply {
        val random = Random(31)
        repeat((size.height / 2.dp.toPx()).toInt()) {
            val x = random.nextFloat() * size.width
            val y = random.nextFloat() * size.height
            moveTo(x, y)
            lineTo(x + size.width * .45f, y)
        }
    }
    onDrawBehind {
        drawRect(sheen)
        drawPath(grain, f.ink.copy(.027f), style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
    }
}

@Composable
internal fun ListeningRoom.ClassicPlayer() {
    val style = LocalShelves.current[CLASSIC_ID]?.classic ?: ClassicStyle()
    var studio by rememberSaveable { mutableStateOf(false) }
    var menu by remember(track.id, state.remote?.identity) { mutableStateOf(false) }
    var connect by rememberSaveable { mutableStateOf(false) }
    ClassicFace(style, track, this, { menu = true }, { connect = true })
    if (connect) ConnectSheet(player) { connect = false }
    if (menu) ClassicMenu({ menu = false }, { studio = true })
    if (studio) ClassicStudio(model, track) { studio = false }
}

// The studio renders the very same panel without a transport, position collector or lyrics request.
@Composable
internal fun ClassicFace(style: ClassicStyle, track: Track?, room: ListeningRoom? = null,
                         menu: () -> Unit = {}, connect: () -> Unit = {}) {
    val f = remember(style) { Finish(style) }
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val animate = room?.motion == true && LocalMotion.current == Motion.NORMAL && power?.isPowerSaveMode != true
    val view = LocalView.current
    val vibrate = style.haptics && LocalFoundation.current.haptics
    val tick: () -> Unit = {
        if (vibrate) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }
    BoxWithConstraints(Modifier.fillMaxSize().brushed(f), contentAlignment = Alignment.Center) {
        val split = maxWidth >= 610.dp && maxWidth > maxHeight
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val compact = style.display == 2 || maxHeight < 570.dp * scale || split
        val space = if (maxWidth < 355.dp || compact) 10.dp else 18.dp
        val side = minOf((maxWidth - 78.dp).coerceAtLeast(1.dp), 370.dp,
            (maxHeight - 390.dp - 145.dp * scale - (if (style.display == 3) 54.dp else 0.dp)).coerceAtLeast(112.dp))
        val screen: @Composable () -> Unit = {
            ClassicDisplay(f, style.display, track, room, compact, side, connect)
        }
        val controls: @Composable () -> Unit = { ClassicControls(f, room, animate, tick) }
        Column(Modifier.widthIn(max = if (split) 940.dp else 534.dp).fillMaxSize()
            .verticalScroll(rememberScrollState(), enabled = room != null).padding(horizontal = space),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ room?.activate(DeckAction.HIDE) }, enabled = room != null) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Minimizar", tint = f.ink)
                }
                Text("ASTRALY", Modifier.weight(1f), color = f.ink, textAlign = TextAlign.Center,
                    letterSpacing = 4.sp, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                IconButton(menu, enabled = room != null) { Icon(Icons.Rounded.MoreHoriz, "Menu da faixa", tint = f.ink) }
            }
            if (split) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Box(Modifier.weight(1.12f)) { screen() }
                    Box(Modifier.weight(1f)) { controls() }
                }
            } else {
                screen()
                Spacer(Modifier.height(if (compact) 14.dp else 24.dp))
                controls()
            }
            Spacer(Modifier.height(space))
        }
    }
}

@Composable
private fun ClassicDisplay(f: Finish, mode: Int, track: Track?, room: ListeningRoom?, compact: Boolean,
                           side: Dp, connect: () -> Unit) {
    val state = room?.state
    val album = remember(track, state?.remote?.albumArtist) { track?.albumRoute(state?.remote?.albumArtist) }
    val open = LocalCatalog.current
    val shape = RoundedCornerShape(23.dp)
    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black, Color.White.copy(.33f))), shape)
        .padding(1.dp).border(4.dp, Color(0xFF131316), shape).background(f.display, shape)
        .padding(horizontal = 19.dp, vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).background(if (state?.advancing == true) f.signal else f.text.copy(.5f), CircleShape))
            Text(room?.status ?: "Prévia", Modifier.weight(1f).padding(start = 8.dp), color = f.text.copy(.8f),
                fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.weight(1.2f, fill = false).clickable(enabled = room != null, role = Role.Button,
                onClickLabel = "Escolher fonte", onClick = connect).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Devices, null, Modifier.size(16.dp), tint = f.signal)
                Text(state?.remote?.via ?: "Astraly", Modifier.padding(start = 6.dp), color = f.signal,
                    fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        val cover: @Composable (Dp) -> Unit = { size ->
            val bounds = Modifier.size(size).clip(RoundedCornerShape(7.dp))
            if (track == null) {
                Box(bounds.background(f.signal.copy(.12f)), Alignment.Center) {
                    Icon(Icons.Rounded.GraphicEq, null, Modifier.fillMaxSize(.5f), tint = f.signal)
                }
            } else {
                val art = if (mode != 1) bounds else bounds.drawWithCache {
                    val paint = Paint().apply {
                        colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
                    }
                    onDrawWithContent {
                        val canvas = drawContext.canvas
                        canvas.saveLayer(Rect(Offset.Zero, this.size), paint)
                        drawContent()
                        canvas.restore()
                    }
                }
                Cover(track.cover, art, track.id, RoundedCornerShape(7.dp))
            }
        }
        val info: @Composable () -> Unit = {
            val align = if (compact) TextAlign.Start else TextAlign.Center
            Text(track?.title ?: "Classic Player", Modifier.fillMaxWidth(), color = f.text, fontWeight = FontWeight.SemiBold,
                fontSize = if (compact) 19.sp else 23.sp, lineHeight = if (compact) 23.sp else 28.sp,
                maxLines = 2, textAlign = align, overflow = TextOverflow.Ellipsis)
            Text(track?.artist ?: "Astraly", Modifier.fillMaxWidth()
                .then(if (room != null) Modifier.artistLink(room.track) else Modifier).padding(vertical = 5.dp),
                color = f.signal, fontSize = 16.sp, maxLines = 2, textAlign = align, overflow = TextOverflow.Ellipsis)
            if (album != null) Text(album.name, Modifier.fillMaxWidth().clickable(enabled = room != null,
                onClickLabel = "Abrir álbum") { open(album) }.padding(bottom = 5.dp), color = f.text.copy(.7f),
                fontSize = 13.sp, maxLines = 1, textAlign = align, overflow = TextOverflow.Ellipsis)
        }
        if (compact) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                cover(76.dp)
                Column(Modifier.weight(1f).padding(start = 14.dp)) { info() }
            }
        } else {
            cover(side)
            Spacer(Modifier.height(16.dp))
            info()
        }
        if (room == null) {
            if (mode == 3) Text("Letra sincronizada", color = f.signal, modifier = Modifier.padding(12.dp))
            Box(Modifier.fillMaxWidth().padding(vertical = 22.dp).height(3.dp).background(f.text.copy(.25f)))
        } else key(room.track.id, state?.remote?.identity) {
            room.ClassicClock(f.signal, f.text, mode == 3)
        }
    }
}

@Composable
private fun ClassicControls(f: Finish, room: ListeningRoom?, animate: Boolean, tick: () -> Unit) {
    val state = room?.state
    val desk = LocalDiscDesk.current
    val selected = if (room != null && !room.state.external) {
        val library by room.model.library.collectAsStateWithLifecycle()
        library.favorites.any { it.id == room.track.id }
    } else false
    fun send(action: () -> Unit) {
        if (room == null) return
        val live = room.player.state.value
        if (live.current?.id != room.track.id || live.remote?.identity != room.state.remote?.identity) return
        tick()
        action()
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            ClassicKey(f, Icons.Rounded.SkipPrevious, "Faixa anterior", Modifier.weight(1f), animate,
                state?.canPrevious == true) { send { room?.player?.previous() } }
            val playing = state?.playing == true
            ClassicKey(f, if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (playing) "Pausar" else "Reproduzir", Modifier.weight(1.32f), animate,
                state?.canToggle == true, primary = true) { send { room?.player?.toggle() } }
            ClassicKey(f, Icons.Rounded.SkipNext, "Próxima faixa", Modifier.weight(1f), animate,
                state?.hasNext == true) { send { room?.player?.next() } }
        }
        Spacer(Modifier.height(14.dp))
        val buttons: @Composable RowScope.() -> Unit = {
            ClassicKey(f, Icons.Rounded.Shuffle, "Aleatório", Modifier.weight(1f), animate,
                state?.canShuffle == true, state?.shuffle == true) { send { room?.player?.shuffle() } }
            if (state?.external == true) {
                ClassicKey(f, Icons.Rounded.Album, "Abrir estojo", Modifier.weight(1f), animate, desk != null) {
                    send { if (room != null && desk != null) desk.go(DiscPage.BOX, desk.playing(room.track, room.model.discShelf.value)) }
                }
            } else {
                ClassicKey(f, if (selected) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    if (selected) "Desfavoritar" else "Favoritar", Modifier.weight(1f), animate, room != null, selected) {
                    send { if (room != null) room.model.save { favorite(room.track) } }
                }
            }
            ClassicKey(f, Icons.Rounded.Lyrics, "Letras sincronizadas", Modifier.weight(1f), animate, room != null) {
                send { room?.activate(DeckAction.LYRICS) }
            }
        }
        val tail: @Composable RowScope.() -> Unit = {
            ClassicKey(f, Icons.AutoMirrored.Rounded.QueueMusic, "Fila", Modifier.weight(1f), animate, room != null) {
                send { room?.queue?.invoke() }
            }
            val one = state?.repeat == Player.REPEAT_MODE_ONE
            val repeat = state != null && state.repeat != Player.REPEAT_MODE_OFF
            ClassicKey(f, if (one) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                if (one) "Repetir faixa" else "Repetir fila", Modifier.weight(1f), animate, state?.canRepeat == true, repeat) {
                send { room?.player?.repeat() }
            }
        }
        BoxWithConstraints {
            val gap = Arrangement.spacedBy(6.dp)
            if (maxWidth < 264.dp) {
                Column(verticalArrangement = gap) {
                    Row(Modifier.fillMaxWidth(), gap, content = buttons)
                    Row(Modifier.fillMaxWidth(), gap, content = tail)
                }
            } else Row(Modifier.fillMaxWidth(), gap) { buttons(); tail() }
        }
        Row(Modifier.padding(top = 17.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(1.dp).background(f.ink.copy(.16f)))
            Text("CLASSIC", Modifier.padding(horizontal = 16.dp), fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold, color = f.ink.copy(.72f), letterSpacing = 3.sp)
            Box(Modifier.weight(1f).height(1.dp).background(f.ink.copy(.16f)))
        }
    }
}

@Composable
private fun ClassicKey(f: Finish, icon: ImageVector, label: String, modifier: Modifier,
                       animate: Boolean, enabled: Boolean, active: Boolean? = null, primary: Boolean = false,
                       click: () -> Unit) {
    val input = remember { MutableInteractionSource() }
    val down by input.collectIsPressedAsState()
    val press by animateFloatAsState(if (down) 1f else 0f, tween(if (animate) 80 else 0), label = "Pressão")
    val shape = RoundedCornerShape(f.corner)
    val face = when {
        primary -> f.accent
        active == true -> lerp(f.metal, f.accent, if (f.light) .67f else .22f)
        else -> f.metal
    }
    val ink = when {
        primary -> Color(0xFF141219)
        active == true && !f.light -> f.accent
        else -> f.ink
    }
    val height = when { primary -> 76.dp; active == null -> 62.dp; else -> 51.dp }
    Box(modifier.height(height).semantics { if (active != null) selected = active }
        .clip(shape).background(Color.Black.copy(.62f))
        .clickable(input, indication = null, enabled = enabled, role = Role.Button, onClick = click)
        .padding(start = 1.dp, end = 1.dp, top = 1.dp + 2.dp * press, bottom = 3.dp - 2.dp * press)
        .background(Brush.verticalGradient(listOf(lerp(face, Color.White, .12f - press * .1f),
            lerp(face, Color.Black, .06f + press * .06f))), shape)
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(.35f), Color.Black.copy(.14f))), shape),
        Alignment.Center) {
        Icon(icon, label, Modifier.size(when { primary -> 39.dp; active == null -> 30.dp; else -> 22.dp }),
            tint = ink.copy(alpha = if (enabled) 1f else .42f))
    }
}

@Composable
private fun ListeningRoom.ClassicMenu(close: () -> Unit, studio: () -> Unit) {
    val desk = LocalDiscDesk.current
    val open = LocalCatalog.current
    val album = track.albumRoute(state.remote?.albumArtist)
    val navigation = LocalClassicPlayer.current
    GlassSheet(close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 8.dp)) {
            fun physical(page: DiscPage) {
                if (desk != null) desk.go(page, desk.playing(track, model.discShelf.value))
            }
            val choices = buildList {
                add(Command(Icons.Rounded.Person, "Abrir artista") { open(track.artistRoute()) })
                if (album != null) add(Command(Icons.Rounded.Album, "Abrir álbum") { open(album) })
                if (navigation != null) add(Command(Icons.Rounded.Favorite, "Favoritas do Astraly", perform = navigation.favorites))
                if (desk != null) {
                    add(Command(Icons.Rounded.Album, "Abrir estojo") { physical(DiscPage.BOX) })
                    add(Command(Icons.Rounded.MenuBook, "Folhear encarte") { physical(DiscPage.BOOK) })
                }
                if (!state.external) {
                    add(Command(Icons.Rounded.Tune, "Áudio e efeitos") { activate(DeckAction.EFFECTS) })
                    add(Command(Icons.Rounded.GraphicEq, "Audio Lab") { activate(DeckAction.LAB) })
                    add(Command(Icons.Rounded.Radio, "Rádio") { activate(DeckAction.RADIO) })
                }
                add(Command(Icons.Rounded.Palette, "Classic Studio", perform = studio))
                add(Command(Icons.Rounded.Album, "Usar Disc Experience") { model.selectInterface(Identity.DISC.id) })
            }
            ActionBoard(choices.map { command ->
                Command(command.icon, command.text) { close(); command.perform() }
            }, Modifier.fillMaxWidth())
        }
    }
}
