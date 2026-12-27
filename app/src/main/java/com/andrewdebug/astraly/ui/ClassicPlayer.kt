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
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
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
internal val LocalClassicOS = compositionLocalOf<ClassicNavigation?> { null }
internal val classicFinishes = listOf("Graphite", "Silver", "Obsidian", "Ivory", "Stealth Carbon")
// Indexes 0–4 retain saved choices. Only the new automatic option follows the finish.
internal val classicDefault = ClassicStyle(accent = 5)
internal fun ClassicStyle.highlight(): Color = when (accent) {
    0 -> Color(0xFFA78BFA)
    1 -> Color(0xFF79DCD2)
    2 -> Color(0xFFFFBD70)
    3 -> Color(0xFFF19BAF)
    4 -> Color(0xFFB2D3FF)
    else -> when (finish) {
        1 -> Color(0xFF006966)
        2, 4 -> Color(0xFFDA0821)
        3 -> Color(0xFF9D4824)
        else -> Color(0xFF155EDD)
    }
}
internal fun ClassicStyle.onHighlight() = if (accent == 5) Color.White else Color(0xFF11121A)

// All surfaces are opaque inks. Keep the housing, key bed and display in the same hue family.
internal class Finish(style: ClassicStyle) {
    val label = classicFinishes[style.finish]
    val monoType = style.finish == 2 || style.finish == 4 || style.display == 1
    val light = style.finish == 1 || style.finish == 3
    val body: Color
    val contour: Color
    val ink: Color
    val bed: Color
    private val panel: Color
    init {
        when (style.finish) {
            4 -> {
                body = Color(0xFF101116)
                contour = Color(0xFF45464D)
                ink = Color(0xFFF5F4F7)
                bed = Color(0xFF202128)
                panel = Color(0xFF020204)
            }
            1 -> {
                body = Color(0xFFD8E1EC)
                contour = Color(0xFF8C9DB3)
                ink = Color(0xFF182C42)
                bed = Color(0xFFF4F8FF)
                panel = Color(0xFF10243A)
            }
            2 -> {
                body = Color(0xFF17171C)
                contour = Color(0xFF414149)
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
                body = Color(0xFF242429)
                contour = Color(0xFF494950)
                ink = Color(0xFFF4F2FF)
                bed = Color(0xFF111115)
                panel = Color(0xFF09090B)
            }
        }
    }
    val accent = style.highlight()
    val onAccent = style.onHighlight()
    val selectionInk = if (style.display == 1) Color(0xFF101C18) else onAccent
    val selection = if (style.display == 1) Color(0xFFCBE8D3) else accent
    val display = if (style.display == 1) Color(0xFF101C18) else panel
    val text = when {
        style.display == 1 -> Color(0xFFCBE8D3)
        style.finish == 3 -> Color(0xFFFFF6E4)
        else -> Color(0xFFF6F7FF)
    }
    val signal = when {
        style.display == 1 -> text
        style.accent == 5 -> when (style.finish) {
            1 -> Color(0xFF80DED3)
            2, 4 -> Color(0xFFFF6671)
            3 -> Color(0xFFFFBC91)
            else -> Color(0xFF8EB6FF)
        }
        else -> accent
    }
    val selectedInk = if (light) lerp(ink, accent, .20f) else signal
    val keyStyle = style.keys
}

// The gallery, studio and running OS use the same measured shell. Only the display
// changes destinations, leaving the transport and enclosure mounted throughout.
@Composable
internal fun ClassicFace(
    style: ClassicStyle, track: Track?, room: ListeningRoom? = null,
    snapshot: PlaybackState? = null, samplePosition: Long? = null, sampleFavorite: Boolean = false,
    home: () -> Unit = {}, studio: () -> Unit = {}, display: (@Composable (Finish) -> Unit)? = null
) {
    val f = remember(style) { Finish(style) }
    val state = room?.state ?: snapshot
    val preview = display == null
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val animate = room?.motion == true && LocalMotion.current == Motion.NORMAL && power?.isPowerSaveMode != true
    val view = LocalView.current
    val vibrate = style.haptics && LocalFoundation.current.haptics
    val tick: () -> Unit = {
        if (vibrate) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }
    val family = if (f.monoType) FontFamily.Monospace else FontFamily.SansSerif
    CompositionLocalProvider(LocalTextStyle provides androidx.compose.ui.text.TextStyle(fontFamily = family)) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF09090C)), contentAlignment = Alignment.Center) {
            val split = maxWidth >= 580.dp && maxWidth > maxHeight
            val tight = maxHeight < 430.dp
            val width = maxWidth * (if (tight) .92f else .90f)
            val height = maxHeight * (if (tight) .90f else .86f)
            val inset = (minOf(width, height) * .041f).coerceIn(6.dp, 22.dp)
            val keyHeight = minOf(width * .218f, height * .13f).coerceIn(58.dp, 92.dp)
            val gap = (height * .025f).coerceIn(6.dp, 19.dp)
            val transport: @Composable () -> Unit = {
                ClassicControls(f, room, state, animate, tick, keyHeight, sampleFavorite, preview)
            }
            val screen: @Composable (Modifier) -> Unit = { modifier ->
                val shape = RoundedCornerShape((width * .042f).coerceIn(9.dp, 19.dp))
                Box(modifier.clip(shape).background(f.display).border(1.dp, f.contour, shape).padding(1.dp)) {
                    if (display != null) display(f)
                    else Column(Modifier.fillMaxSize()) {
                        ClassicBar(f, "Astraly OS", state, null, null, null)
                        ClassicNow(f, style.display, track, null, state, samplePosition)
                    }
                }
            }
            Column(Modifier.width(width), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!split && !tight) ClassicHeader(f, preview, home, studio)
                Column(Modifier.fillMaxWidth().height(height).then(classicShell(f, style)).padding(inset)) {
                    if (split && height >= 215.dp) {
                        Row(Modifier.fillMaxSize(), Arrangement.spacedBy(inset), Alignment.CenterVertically) {
                            screen(Modifier.weight(.6f).fillMaxHeight())
                            Column(Modifier.weight(.4f)) {
                                ClassicHeader(f, preview, home, studio, inside = true)
                                transport()
                            }
                        }
                    } else {
                        screen(Modifier.weight(1f).fillMaxWidth())
                        if (!tight) {
                            Spacer(Modifier.height(gap))
                            transport()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassicHeader(f: Finish, preview: Boolean, home: () -> Unit, studio: () -> Unit, inside: Boolean = false) {
    val ink = if (inside) f.ink else if (f.monoType) f.signal else Color(0xFFEEEEF2)
    Row(Modifier.fillMaxWidth().padding(bottom = 7.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        val name = if (f.monoType) f.label.uppercase() + " OS" else "Classic · " + f.label
        Text(name, Modifier.weight(1f).padding(start = 3.dp), color = ink, fontWeight = FontWeight.SemiBold,
            fontSize = if (f.monoType) 14.sp else 17.sp, letterSpacing = if (f.monoType) 1.sp else (-.3).sp,
            lineHeight = 21.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val shape = RoundedCornerShape(11.dp)
        Box(Modifier.size(48.dp).clip(shape).border(1.dp, f.contour, shape)
            .clickable(enabled = !preview, role = Role.Button, onClick = home), Alignment.Center) {
            Icon(Icons.Rounded.Home, "Menu principal", tint = ink)
        }
        Row(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clip(shape).background(f.accent)
            .clickable(enabled = !preview, role = Role.Button, onClick = studio)
            .padding(horizontal = 12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Tune, "Classic Studio", Modifier.size(20.dp), tint = f.onAccent)
            if (!inside && LocalDensity.current.fontScale < 1.25f)
                Text("Studio", Modifier.padding(start = 6.dp), color = f.onAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun ClassicNow(f: Finish, mode: Int, track: Track?, room: ListeningRoom?, state: PlaybackState?,
                        samplePosition: Long? = null) {
    val album = remember(track, state?.remote?.albumArtist) { track?.albumRoute(state?.remote?.albumArtist) }
    val open = LocalCatalog.current
    val divider = lerp(f.display, f.text, .16f)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val reserved = 66.dp + (if (mode == 3) 160.dp else 106.dp) * scale
        val compact = mode == 2 || maxHeight < reserved + 112.dp
        val side = minOf(maxWidth - 34.dp, maxHeight - reserved).coerceAtLeast(1.dp)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState(), enabled = room != null)
            .padding(horizontal = 13.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            val cover: @Composable (Dp) -> Unit = { size ->
                val bounds = Modifier.size(size).clip(RoundedCornerShape(7.dp)).border(1.dp, divider, RoundedCornerShape(7.dp))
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
                Text(track?.title ?: "Classic Player", Modifier.fillMaxWidth(), color = f.text, fontWeight = FontWeight.Bold,
                    letterSpacing = (-.25).sp, fontSize = if (compact) 17.sp else 20.sp,
                    lineHeight = if (compact) 21.sp else 24.sp, maxLines = 2, textAlign = align, overflow = TextOverflow.Ellipsis)
                Text(track?.artist ?: "Astraly", Modifier.fillMaxWidth()
                    .then(if (room != null) Modifier.artistLink(room.track) else Modifier).padding(vertical = 4.dp),
                    color = f.text.copy(.82f), fontSize = 15.sp, lineHeight = 19.sp,
                    maxLines = 1, textAlign = align, overflow = TextOverflow.Ellipsis)
                if (album != null) Text(album.name, Modifier.fillMaxWidth().clickable(enabled = room != null,
                    onClickLabel = "Abrir álbum") { open(album) }, color = f.signal,
                    fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, textAlign = align, overflow = TextOverflow.Ellipsis)
            }
            if (compact) {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    cover(76.dp)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) { info() }
                }
            } else {
                cover(side)
                Spacer(Modifier.height(12.dp))
                info()
            }
            key(track?.id, state?.remote?.identity) {
                ClassicClock(room, f.signal, f.text, mode == 3, state?.duration ?: track?.durationMs ?: 0L, samplePosition)
            }
        }
    }
}

@Composable
private fun ClassicControls(f: Finish, room: ListeningRoom?, state: PlaybackState?,
                            animate: Boolean, tick: () -> Unit, keyHeight: Dp, sampleFavorite: Boolean, preview: Boolean) {
    val loaded = room != null || preview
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
                loaded && state?.canPrevious != false, preview) { send { room?.player?.previous() } }
            val playing = state?.playing == true
            TransportKey(f, if (playing) TransportGlyph.PAUSE else TransportGlyph.PLAY,
                if (playing) "Pausar" else "Reproduzir", Modifier.weight(1.34f), animate,
                loaded && state?.canToggle != false, preview) { send { room?.player?.toggle() } }
            TransportKey(f, TransportGlyph.NEXT, "Próxima faixa", Modifier.weight(1f), animate,
                loaded && state?.hasNext != false, preview) { send { room?.player?.next() } }
        }
        Spacer(Modifier.height(9.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            ClassicKey(f, Icons.Rounded.Shuffle, "Aleatório", Modifier.weight(1f), animate, preview,
                loaded && state?.canShuffle != false, state?.shuffle == true) { send { room?.player?.shuffle() } }
            if (state?.external == true) {
                ClassicKey(f, Icons.Rounded.Album, "Abrir estojo", Modifier.weight(1f), animate, preview, loaded && (preview || desk != null)) {
                    send { if (room != null && desk != null) desk.go(DiscPage.BOX, desk.playing(room.track, room.model.discShelf.value)) }
                }
            } else {
                ClassicKey(f, if (selected) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    if (selected) "Desfavoritar" else "Favoritar", Modifier.weight(1f), animate, preview, loaded, selected) {
                    send { if (room != null) room.model.save { favorite(room.track) } }
                }
            }
            val one = state?.repeat == Player.REPEAT_MODE_ONE
            val repeat = state != null && state.repeat != Player.REPEAT_MODE_OFF
            ClassicKey(f, if (one) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                if (one) "Repetir faixa" else "Repetir fila", Modifier.weight(1f), animate, preview, loaded && state?.canRepeat != false, repeat) {
                send { room?.player?.repeat() }
            }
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
    val ink = if (main) f.onAccent else f.ink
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
internal fun ListeningRoom.ClassicMenu(close: () -> Unit, studio: () -> Unit) {
    val desk = LocalDiscDesk.current
    val open = LocalCatalog.current
    val album = track.albumRoute(state.remote?.albumArtist)
    val navigation = LocalClassicOS.current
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
