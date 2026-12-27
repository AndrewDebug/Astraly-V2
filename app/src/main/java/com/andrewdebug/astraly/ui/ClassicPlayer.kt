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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.PlaybackState

internal const val CLASSIC_ID = "classic"
internal class ClassicNavigation(val favorites: () -> Unit)
internal val LocalClassicPlayer = compositionLocalOf<ClassicNavigation?> { null }
internal val classicAccents = listOf(0xFFA78BFA, 0xFF79DCD2, 0xFFFFBD70, 0xFFF19BAF, 0xFFB2D3FF).map { Color(it) }

// All surfaces are opaque inks. Keep the housing, key bed and display in the same hue family.
private class Finish(style: ClassicStyle) {
    val light = style.finish == 1 || style.finish == 3
    val body: Color
    val contour: Color
    val ink: Color
    val bed: Color
    private val panel: Color
    init {
        when (style.finish) {
            1 -> {
                body = Color(0xFFD8E1EC)
                contour = Color(0xFF8C9DB3)
                ink = Color(0xFF182C42)
                bed = Color(0xFFF4F8FF)
                panel = Color(0xFF10243A)
            }
            2 -> {
                body = Color(0xFF111214)
                contour = Color(0xFF54565D)
                ink = Color(0xFFF1F1EE)
                bed = Color(0xFF222427)
                panel = Color(0xFF030405)
            }
            3 -> {
                body = Color(0xFFF2E9D5)
                contour = Color(0xFFB4A283)
                ink = Color(0xFF3F3027)
                bed = Color(0xFFE5D6B9)
                panel = Color(0xFF28221F)
            }
            else -> {
                body = Color(0xFF272836)
                contour = Color(0xFF626478)
                ink = Color(0xFFF4F2FF)
                bed = Color(0xFF37394A)
                panel = Color(0xFF10111C)
            }
        }
    }
    val accent = classicAccents[style.accent]
    val display = if (style.display == 1) Color(0xFF101C18) else panel
    val text = when {
        style.display == 1 -> Color(0xFFCBE8D3)
        style.finish == 3 -> Color(0xFFFFF6E4)
        else -> Color(0xFFF6F7FF)
    }
    val signal = if (style.display == 1) text else accent
    val selectedInk = if (light) lerp(ink, accent, .20f) else accent
    val keyStyle = style.keys
}

// A single continuous outline. The slight waist sits at the display / transport junction.
private fun Modifier.enclosure(f: Finish, waistFromBottom: Dp) = drawWithCache {
    val stroke = 1.dp.toPx().coerceAtLeast(1f)
    val w = size.width - stroke
    val h = size.height - stroke
    val r = minOf(w * .102f, h * .14f, 44.dp.toPx())
    val base = r * 1.23f
    val y = h - waistFromBottom.toPx()
    val notch = r * .56f
    val inset = r * .15f
    val waist = waistFromBottom > 0.dp && y in (r + notch)..(h - base - notch)
    val path = Path().apply {
        moveTo(r, 0f)
        lineTo(w - r, 0f)
        cubicTo(w - r * .448f, 0f, w, r * .448f, w, r)
        if (waist) {
            lineTo(w, y - notch)
            cubicTo(w, y - inset, w - inset, y - inset, w - inset, y)
            cubicTo(w - inset, y + inset, w, y + inset, w, y + notch)
        }
        lineTo(w, h - base)
        cubicTo(w, h - base * .448f, w - base * .448f, h, w - base, h)
        lineTo(base, h)
        cubicTo(base * .448f, h, 0f, h - base * .448f, 0f, h - base)
        if (waist) {
            lineTo(0f, y + notch)
            cubicTo(0f, y + inset, inset, y + inset, inset, y)
            cubicTo(inset, y - inset, 0f, y - inset, 0f, y - notch)
        }
        lineTo(0f, r)
        cubicTo(0f, r * .448f, r * .448f, 0f, r, 0f)
        close()
        translate(Offset(stroke / 2, stroke / 2))
    }
    onDrawBehind {
        drawPath(path, f.body)
        drawPath(path, f.contour, style = Stroke(stroke))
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

// The studio uses this exact layout with a read-only snapshot. Only the live player
// owns a clock, lyric lookup and command handlers.
@Composable
internal fun ClassicFace(style: ClassicStyle, track: Track?, room: ListeningRoom? = null,
                         menu: () -> Unit = {}, connect: () -> Unit = {},
                         snapshot: PlaybackState? = null, samplePosition: Long? = null, sampleFavorite: Boolean = false) {
    val f = remember(style) { Finish(style) }
    val state = room?.state ?: snapshot?.takeIf { it.current != null }
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val animate = room?.motion == true && LocalMotion.current == Motion.NORMAL && power?.isPowerSaveMode != true
    val view = LocalView.current
    val vibrate = style.haptics && LocalFoundation.current.haptics
    val tick: () -> Unit = {
        if (vibrate) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }
    CompositionLocalProvider(LocalTextStyle provides androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.SansSerif)) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0B0B0F)), contentAlignment = Alignment.Center) {
            val split = maxWidth >= 610.dp && maxWidth > maxHeight
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val gutter = (maxWidth * .044f).coerceIn(10.dp, 24.dp)
            val width = minOf((maxWidth - gutter * 2).coerceAtLeast(1.dp), if (split) 900.dp else 460.dp)
            val inset = (width * .04f).coerceIn(10.dp, 18.dp)
            val deckWidth = if (split) (width - inset * 3) * .47f else width - inset * 2
            val keyHeight = (deckWidth * .215f).coerceIn(58.dp, 82.dp)
            val auxHeight = if (deckWidth < 240.dp) 96.dp else 48.dp
            val gap = (width * .055f).coerceIn(14.dp, 22.dp)
            val deckHeight = keyHeight + auxHeight + 9.dp + inset
            val margin = (maxHeight * .022f).coerceIn(10.dp, 24.dp)
            val allowance = maxHeight - margin * 2 - deckHeight - gap - 106.dp -
                182.dp * scale - (if (style.display == 3) 54.dp * scale else 0.dp)
            val compact = style.display == 2 || split || allowance < 118.dp
            val side = minOf((width - inset * 2 - 34.dp).coerceAtLeast(1.dp), allowance.coerceAtLeast(96.dp))
            val display: @Composable () -> Unit = {
                ClassicDisplay(f, style.display, track, room, state, samplePosition, compact, side, connect)
            }
            val transport: @Composable () -> Unit = { ClassicControls(f, room, state, animate, tick, keyHeight, sampleFavorite) }
            val header: @Composable () -> Unit = { ClassicHeader(f, room, menu) }
            val waist = if (split) 0.dp else deckHeight + gap / 2
            Column(Modifier.width(width).verticalScroll(rememberScrollState(), enabled = room != null)
                .padding(vertical = margin).enclosure(f, waist).padding(horizontal = inset).padding(bottom = inset)) {
                if (split) {
                    Row(Modifier.fillMaxWidth().padding(top = inset), Arrangement.spacedBy(inset), Alignment.CenterVertically) {
                        Box(Modifier.weight(.53f)) { display() }
                        Column(Modifier.weight(.47f)) {
                            header()
                            Spacer(Modifier.height(8.dp))
                            transport()
                        }
                    }
                } else {
                    header()
                    display()
                    Spacer(Modifier.height(gap))
                    transport()
                }
            }
        }
    }
}

@Composable
private fun ClassicHeader(f: Finish, room: ListeningRoom?, menu: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ room?.activate(DeckAction.HIDE) }, enabled = room != null) {
            Icon(Icons.Rounded.KeyboardArrowDown, "Minimizar", tint = f.ink)
        }
        Row(Modifier.weight(1f), Arrangement.Center, Alignment.CenterVertically) {
            Canvas(Modifier.size(18.dp)) {
                val star = Path().apply {
                    val r = size.minDimension / 2
                    moveTo(r, 0f)
                    quadraticBezierTo(r * 1.12f, r * .88f, 2 * r, r)
                    quadraticBezierTo(r * 1.12f, r * 1.12f, r, r * 2)
                    quadraticBezierTo(r * .88f, r * 1.12f, 0f, r)
                    quadraticBezierTo(r * .88f, r * .88f, r, 0f)
                    close()
                }
                drawPath(star, f.selectedInk)
            }
            Text("Astraly", Modifier.padding(start = 5.dp), color = f.ink, fontWeight = FontWeight.ExtraBold,
                fontStyle = FontStyle.Italic, fontSize = 19.sp, letterSpacing = (-.65).sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (LocalDensity.current.fontScale <= 1.2f) {
                Text("CLASSIC", Modifier.padding(start = 9.dp), color = f.ink.copy(.76f), fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.4.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        IconButton(menu, enabled = room != null) { Icon(Icons.Rounded.MoreHoriz, "Menu da faixa", tint = f.ink) }
    }
}

@Composable
private fun ClassicDisplay(f: Finish, mode: Int, track: Track?, room: ListeningRoom?, state: PlaybackState?,
                           samplePosition: Long?, compact: Boolean, side: Dp, connect: () -> Unit) {
    val album = remember(track, state?.remote?.albumArtist) { track?.albumRoute(state?.remote?.albumArtist) }
    val open = LocalCatalog.current
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.fillMaxWidth().background(f.display, shape).border(1.dp, f.contour, shape)
        .padding(horizontal = 16.dp, vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val status = when {
                state?.failed == true -> "Falha ao tocar"
                state?.buffering == true -> "Carregando"
                state?.advancing == true -> "Tocando"
                state?.current != null -> "Em pausa"
                else -> "Prévia"
            }
            Canvas(Modifier.size(14.dp)) {
                val signal = if (state?.advancing == true) f.signal else f.text.copy(.6f)
                for (i in 0..3) {
                    val x = size.width * (i + .5f) / 4f
                    val extent = size.height * (if (state?.advancing != true) .12f else
                        when (i) { 1 -> .43f; 2 -> .23f; 3 -> .32f; else -> .16f })
                    drawLine(signal, Offset(x, center.y - extent), Offset(x, center.y + extent),
                        size.width * .135f, StrokeCap.Round)
                }
            }
            Text(status, Modifier.weight(1f).padding(start = 7.dp), color = f.text,
                fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Box(Modifier.weight(1.1f).clickable(enabled = room != null, role = Role.Button,
                onClickLabel = "Escolher fonte", onClick = connect).heightIn(min = 48.dp), Alignment.CenterEnd) {
                Row(Modifier.background(lerp(f.display, f.signal, .12f), CircleShape)
                    .padding(start = 10.dp, end = 5.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(state?.remote?.via ?: "Astraly", Modifier.weight(1f, fill = false), color = f.signal,
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(17.dp), tint = f.signal)
                }
            }
        }
        val cover: @Composable (Dp) -> Unit = { size ->
            val bounds = Modifier.size(size).clip(RoundedCornerShape(12.dp))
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
                Cover(track.cover, art, track.id, RoundedCornerShape(12.dp))
            }
        }
        val info: @Composable () -> Unit = {
            val align = if (compact) TextAlign.Start else TextAlign.Center
            Text(track?.title ?: "Classic Player", Modifier.fillMaxWidth(), color = f.text, fontWeight = FontWeight.Bold,
                letterSpacing = (-.55).sp, fontSize = if (compact) 19.sp else 24.sp, lineHeight = if (compact) 23.sp else 28.sp,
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
            Spacer(Modifier.height(14.dp))
            info()
        }
        key(track?.id, state?.remote?.identity) {
            ClassicClock(room, f.signal, f.text, mode == 3, state?.duration ?: track?.durationMs ?: 0L, samplePosition)
        }
    }
}

@Composable
private fun ClassicControls(f: Finish, room: ListeningRoom?, state: PlaybackState?,
                            animate: Boolean, tick: () -> Unit, keyHeight: Dp, sampleFavorite: Boolean) {
    val preview = room == null
    val desk = LocalDiscDesk.current
    val selected = if (room != null && !room.state.external) {
        val library by room.model.library.collectAsStateWithLifecycle()
        library.favorites.any { it.id == room.track.id }
    } else sampleFavorite
    fun send(action: () -> Unit) {
        if (room == null) return
        val live = room.player.state.value
        if (live.current?.id != room.track.id || live.remote?.identity != room.state.remote?.identity) return
        tick()
        action()
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val shape = RoundedCornerShape(when (f.keyStyle) {
            1 -> 8.dp
            2 -> keyHeight / 2
            else -> keyHeight * .35f
        })
        Row(Modifier.fillMaxWidth().height(keyHeight).clip(shape).background(f.bed)
            .border(1.dp, f.contour, shape).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            TransportKey(f, TransportGlyph.PREVIOUS, "Faixa anterior", Modifier.weight(1f), animate,
                state?.canPrevious != false, preview) { send { room?.player?.previous() } }
            val playing = state?.playing == true
            TransportKey(f, if (playing) TransportGlyph.PAUSE else TransportGlyph.PLAY,
                if (playing) "Pausar" else "Reproduzir", Modifier.weight(1.34f), animate,
                state?.canToggle != false, preview) { send { room?.player?.toggle() } }
            TransportKey(f, TransportGlyph.NEXT, "Próxima faixa", Modifier.weight(1f), animate,
                state?.hasNext != false, preview) { send { room?.player?.next() } }
        }
        Spacer(Modifier.height(9.dp))
        val buttons: @Composable RowScope.() -> Unit = {
            ClassicKey(f, Icons.Rounded.Shuffle, "Aleatório", Modifier.weight(1f), animate, preview,
                state?.canShuffle != false, state?.shuffle == true) { send { room?.player?.shuffle() } }
            if (state?.external == true) {
                ClassicKey(f, Icons.Rounded.Album, "Abrir estojo", Modifier.weight(1f), animate, preview, preview || desk != null) {
                    send { if (room != null && desk != null) desk.go(DiscPage.BOX, desk.playing(room.track, room.model.discShelf.value)) }
                }
            } else {
                ClassicKey(f, if (selected) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    if (selected) "Desfavoritar" else "Favoritar", Modifier.weight(1f), animate, preview, true, selected) {
                    send { if (room != null) room.model.save { favorite(room.track) } }
                }
            }
            ClassicKey(f, Icons.Rounded.Lyrics, "Letras sincronizadas", Modifier.weight(1f), animate, preview, true) {
                send { room?.activate(DeckAction.LYRICS) }
            }
        }
        val tail: @Composable RowScope.() -> Unit = {
            ClassicKey(f, Icons.AutoMirrored.Rounded.QueueMusic, "Fila", Modifier.weight(1f), animate, preview, true) {
                send { room?.queue?.invoke() }
            }
            val one = state?.repeat == Player.REPEAT_MODE_ONE
            val repeat = state != null && state.repeat != Player.REPEAT_MODE_OFF
            ClassicKey(f, if (one) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                if (one) "Repetir faixa" else "Repetir fila", Modifier.weight(1f), animate, preview, state?.canRepeat != false, repeat) {
                send { room?.player?.repeat() }
            }
        }
        BoxWithConstraints {
            if (maxWidth < 240.dp) {
                Column {
                    Row(Modifier.fillMaxWidth(), content = buttons)
                    Row(Modifier.fillMaxWidth(), content = tail)
                }
            } else Row(Modifier.fillMaxWidth()) { buttons(); tail() }
        }
    }
}

// The three touch targets are independent even though their outlines form one band.
private enum class TransportGlyph { PREVIOUS, PLAY, PAUSE, NEXT }

@Composable
private fun TransportKey(f: Finish, glyph: TransportGlyph, label: String, modifier: Modifier,
                         animate: Boolean, enabled: Boolean, preview: Boolean, action: () -> Unit) {
    val input = remember { MutableInteractionSource() }
    val down by input.collectIsPressedAsState()
    val press by animateFloatAsState(if (down) 1f else 0f, tween(if (animate) 95 else 0), label = "Tecla")
    val main = glyph == TransportGlyph.PLAY || glyph == TransportGlyph.PAUSE
    val ink = if (main) Color(0xFF12111A) else f.ink
    val shade = if (enabled) 1f else .38f
    Box(modifier.fillMaxHeight().semantics { contentDescription = label }
        .clickable(input, indication = null, enabled = enabled && !preview, role = Role.Button, onClick = action)
        .drawWithCache {
            val w = size.width
            val h = size.height
            val bow = when (f.keyStyle) { 1 -> .05f; 2 -> .5f; else -> .27f } * minOf(h, w)
            val button = Path().apply {
                moveTo(bow, 0f)
                lineTo(w - bow, 0f)
                cubicTo(w - bow * .30f, 0f, w, h * .23f, w, h / 2)
                cubicTo(w, h * .77f, w - bow * .30f, h, w - bow, h)
                lineTo(bow, h)
                cubicTo(bow * .30f, h, 0f, h * .77f, 0f, h / 2)
                cubicTo(0f, h * .23f, bow * .30f, 0f, bow, 0f)
                close()
            }
            onDrawBehind {
                if (main) drawPath(button, lerp(f.bed, f.accent, shade * (1f - press * .19f)))
                else if (press > 0f) drawRect(f.ink.copy(.10f * press))
            }
        }, Alignment.Center) {
        // Rounded triangle and bars share a unit grid, independent of the font and icon theme.
        Box(Modifier.fillMaxHeight(if (main) .46f else .35f).aspectRatio(1f).drawWithCache {
            val u = size.minDimension / 32
            val triangle = Path().apply {
                moveTo(7 * u, 5 * u)
                quadraticBezierTo(7 * u, 1 * u, 11 * u, 3 * u)
                lineTo(28 * u, 13.5f * u)
                quadraticBezierTo(32 * u, 16 * u, 28 * u, 18.5f * u)
                lineTo(11 * u, 29 * u)
                quadraticBezierTo(7 * u, 31 * u, 7 * u, 27 * u)
                close()
            }
            val color = ink.copy(shade)
            onDrawBehind {
                val factor = 1f - press * .1f
                val direction = if (glyph == TransportGlyph.PREVIOUS) -1f else 1f
                scale(direction * factor, factor) {
                    when (glyph) {
                        TransportGlyph.PAUSE -> {
                            drawLine(color, Offset(10 * u, 6 * u), Offset(10 * u, 26 * u), 7 * u, StrokeCap.Round)
                            drawLine(color, Offset(22 * u, 6 * u), Offset(22 * u, 26 * u), 7 * u, StrokeCap.Round)
                        }
                        TransportGlyph.PLAY -> drawPath(triangle, color)
                        else -> {
                            translate(-4 * u) { scale(.87f, .92f) { drawPath(triangle, color) } }
                            drawLine(color, Offset(27 * u, 5 * u), Offset(27 * u, 27 * u), 4 * u, StrokeCap.Round)
                        }
                    }
                }
            }
        })
    }
}

@Composable
private fun ClassicKey(f: Finish, icon: ImageVector, label: String, modifier: Modifier,
                       animate: Boolean, preview: Boolean, enabled: Boolean, active: Boolean? = null,
                       click: () -> Unit) {
    val input = remember { MutableInteractionSource() }
    val down by input.collectIsPressedAsState()
    val press by animateFloatAsState(if (down) 1f else 0f, tween(if (animate) 90 else 0), label = "Atalho")
    val ink = if (active == true) f.selectedInk else f.ink
    Box(modifier.height(48.dp).semantics { if (active != null) selected = active }
        .clickable(input, indication = null, enabled = enabled && !preview, role = Role.Button, onClick = click)
        .drawBehind {
            if (press > 0f) drawCircle(ink.copy(.1f * press), size.minDimension * .45f)
            if (active == true && enabled) {
                val y = size.height - 4.dp.toPx()
                drawLine(ink, Offset(center.x - 5.dp.toPx(), y), Offset(center.x + 5.dp.toPx(), y),
                    2.dp.toPx(), StrokeCap.Round)
            }
        }, Alignment.Center) {
        Icon(icon, label, Modifier.size(22.dp), tint = ink.copy(if (enabled) 1f else .38f))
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
