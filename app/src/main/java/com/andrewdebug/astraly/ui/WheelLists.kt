package com.andrewdebug.astraly.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.ui.WheelKind.*

internal data class Option(
    val title: String, val note: String? = null, val symbol: Int = 1,
    val art: String? = null, val song: Track? = null, val enabled: Boolean = true,
    val more: (() -> Unit)? = null, val run: () -> Unit
)

internal class WheelSelection(val turn: (Int) -> Boolean, val confirm: () -> Unit)
internal class Selector {
    private val pages = mutableMapOf<Any, WheelSelection>()
    fun attach(owner: Any, item: WheelSelection) { pages[owner] = item }
    fun detach(owner: Any, item: WheelSelection) { pages.remove(owner, item) }
    operator fun get(owner: Any) = pages[owner]
}
internal class Display(val face: Face, val selector: Selector, val owner: Any, val song: Track?)
internal val LocalDisplay = staticCompositionLocalOf<Display?> { null }

// Pixel glyphs are original seven-column masks, drawn at integer multiples of one pixel.
private val masks = listOf(
    listOf(32,48,56,60,56,48,32), listOf(15,9,9,9,57,59,3),
    listOf(56,68,68,68,58,2,1), listOf(8,8,42,28,8,65,127),
    listOf(126,0,126,0,120,3,7), listOf(119,85,119,0,42,42,119),
    listOf(8,40,42,107,42,40,8), listOf(28,34,8,42,8,34,28),
    listOf(8,42,28,119,28,42,8), listOf(0,54,127,127,62,28,8),
    listOf(62,65,73,77,65,65,62), listOf(28,34,73,85,73,34,28),
    listOf(28,34,34,28,0,62,65)
)

@Composable
private fun WheelIcon(f: Face, code: Int, ink: Color) {
    val icons = remember { listOf(Icons.Rounded.PlayArrow, Icons.Rounded.MusicNote, Icons.Rounded.Search,
        Icons.Rounded.Download, Icons.Rounded.QueueMusic, Icons.Rounded.Lyrics, Icons.Rounded.GraphicEq,
        Icons.Rounded.Cast, Icons.Rounded.Settings, Icons.Rounded.Favorite, Icons.Rounded.History,
        Icons.Rounded.Album, Icons.Rounded.Person) }
    if (f.kind == PIXEL) Canvas(Modifier.size(23.dp)) {
        val unit = (size.minDimension / 7).toInt().coerceAtLeast(1).toFloat()
        masks[code].forEachIndexed { y, line ->
            for(x in 0..6) if (line and (64 shr x) != 0) drawRect(ink, Offset(x*unit,y*unit), Size(unit,unit))
        }
    } else Icon(icons[code],null,Modifier.size(21.dp),tint=ink)
}

@Composable
internal fun Letter(f: Face, value: String, mod: Modifier = Modifier, size: Int = 14,
                    ink: Color = f.text, strong: Boolean = false, lines: Int = 1, center: Boolean = false) {
    Text(value, mod, color=ink, fontFamily=f.type, fontSize=size.sp, lineHeight=(size+4).sp,
        letterSpacing=when (f.kind) { HIFI -> .7.sp; CLEAR -> .35.sp; MINIMAL -> (-.3).sp; else -> 0.sp },
        fontWeight=if(strong) FontWeight.Bold else if(f.kind==PRISM) FontWeight.Medium else FontWeight.Normal,
        textAlign=if(center) TextAlign.Center else TextAlign.Start, maxLines=lines, overflow=TextOverflow.Ellipsis)
}

@Composable
internal fun WheelList(options: List<Option>, directory: Boolean = false, empty: String = "Nenhum item") {
    val screen = checkNotNull(LocalDisplay.current)
    val f = screen.face
    val k = f.kind
    if (options.isEmpty()) {
        Box(Modifier.fillMaxSize(),Alignment.Center) { Letter(f,empty,Modifier.padding(14.dp),lines=4) }
        return
    }
    val state = rememberLazyGridState()
    var cursor by rememberSaveable { mutableIntStateOf(0) }
    val index = cursor.coerceIn(options.indices)
    val current by rememberUpdatedState(options)
    val binding = remember(screen.owner) {
        WheelSelection({ steps ->
            val before = cursor.coerceIn(current.indices)
            cursor = (before + steps).coerceIn(current.indices)
            cursor != before
        }, { current.getOrNull(cursor.coerceIn(current.indices))?.takeIf { it.enabled }?.run?.invoke() })
    }
    DisposableEffect(binding) {
        screen.selector.attach(screen.owner,binding)
        onDispose { screen.selector.detach(screen.owner,binding) }
    }
    LaunchedEffect(index,options.size) {
        if (state.layoutInfo.visibleItemsInfo.isEmpty()) withFrameNanos { }
        val info = state.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == index }
        if (item == null || item.offset.y < info.viewportStartOffset) state.scrollToItem(index)
        else if (item.offset.y + item.size.height > info.viewportEndOffset)
            state.scrollToItem(index, (item.size.height - info.viewportEndOffset).coerceAtMost(0))
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val preview = k == SILVER && maxWidth >= 271.dp * scale && directory
        val grid = directory && maxWidth >= 235.dp * scale && (k == PIXEL || k == MOD || k == CLEAR)
        val columns = if (!grid) 1 else if (k == PIXEL && maxWidth > 289.dp * scale) 3 else 2
        val gutter = when (k) { PRISM -> 9; PIXEL, MOD, CLEAR -> 6; MINIMAL -> 13; else -> 0 }.dp
        val gap = if (grid || k==PRISM || k==MOD || k==CLEAR) 5.dp else 0.dp
        Row(Modifier.fillMaxSize()) {
            LazyVerticalGrid(GridCells.Fixed(columns), Modifier.weight(if(preview) .58f else 1f).fillMaxHeight(), state,
                contentPadding=PaddingValues(gutter), horizontalArrangement=Arrangement.spacedBy(gap),
                verticalArrangement=Arrangement.spacedBy(gap)) {
                items(options.size) { i ->
                    val item = options[i]
                    SelectionRow(f,item,i,index==i,grid,preview) {
                        cursor = i
                        item.run()
                    }
                }
            }
            if (preview) {
                val chosen = options[index]
                val song = chosen.song ?: screen.song
                Column(Modifier.weight(.42f).fillMaxHeight().background(lerp(f.glass,f.text,.052f))
                    .padding(10.dp).verticalScroll(rememberScrollState()), horizontalAlignment=Alignment.CenterHorizontally,
                    verticalArrangement=Arrangement.spacedBy(6.dp,Alignment.CenterVertically)) {
                    if (song != null) Cover(song,Modifier.fillMaxWidth().aspectRatio(1f))
                    WheelIcon(f,chosen.symbol,f.signal)
                    if(song!=null) Letter(f,chosen.title,size=11,ink=f.signal,center=true)
                    Letter(f,song?.title ?: chosen.title,size=14,strong=true,lines=2,center=true)
                    Letter(f,song?.artist ?: chosen.note ?: f.kind.brand,size=12,ink=f.quiet,lines=2,center=true)
                }
            }
        }
    }
}

@Composable
private fun SelectionRow(f: Face, item: Option, i: Int, on: Boolean, grid: Boolean, split: Boolean, choose: () -> Unit) {
    val k = f.kind
    val fill = when {
        on -> f.accent
        k == MOD || k == CLEAR || k == PIXEL && grid -> lerp(f.glass,f.text,.08f)
        else -> f.glass
    }
    val bg by animateColorAsState(fill,tween(f.speed),label="Seleção")
    val ink = if (on || bg!=fill) contrast(bg) else if(item.enabled) f.text else f.quiet
    val shape = RoundedCornerShape(when(k) { PRISM -> 15; MOD -> 7; CLEAR -> 4; else -> 0 }.dp)
    val density = if (k==MOD) f.style.density else 1
    val base = Modifier.fillMaxWidth().clip(shape).background(bg)
        .then(if (k == CLEAR || k == PIXEL && on) Modifier.border(1.dp,if(on) f.signal else f.edge,shape) else Modifier)
    val tap = Modifier.semantics { selected=on }.clickable(enabled=item.enabled,role=Role.Button,onClick=choose)
    if (grid) {
        Column(base.then(tap).heightIn(min=when(k){ PIXEL -> 78; MOD -> 86-density*12; else -> 63 }.dp)
            .padding(7.dp),horizontalAlignment=if(k==PIXEL) Alignment.CenterHorizontally else Alignment.Start,
            verticalArrangement=Arrangement.spacedBy(5.dp,Alignment.CenterVertically)) {
            if (k==MOD) Letter(f,(i+1).toString().padStart(2,'0'),size=11,ink=ink,strong=true)
            else WheelIcon(f,item.symbol,ink)
            Letter(f,item.title,size=if(k==PIXEL) 12 else 14,ink=ink,strong=true,lines=2,center=k==PIXEL)
            if (k==MOD && density==0) item.note?.let { Letter(f,it,size=12,ink=ink) }
        }
        return
    }
    Column(base) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Row(Modifier.weight(1f).then(tap).heightIn(min=if(k==MOD) (64-8*density).dp else 48.dp)
                .padding(horizontal=if(split) 7.dp else 10.dp,vertical=5.dp),
                verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                when {
                    k==TERMINAL -> Letter(f,if(on) ">" else "·",size=15,ink=ink)
                    k==MINIMAL || k==HIFI -> Letter(f,(i+1).toString().padStart(2,'0'),size=10,ink=ink,strong=k==HIFI)
                    k==LCD -> Letter(f,if(on) "▶" else "□",size=12,ink=ink)
                    item.art!=null && k!=CARBON -> Cover(item.art,Modifier.size(34.dp),item.song?.id)
                    k==PRISM || k==PIXEL || k==CLEAR -> WheelIcon(f,item.symbol,ink)
                }
                Column(Modifier.weight(1f)) {
                    if (k==LCD && f.style.type==0) DotLabel(item.title,color=ink,scale=2.sp)
                    else Letter(f,item.title,size=when(k){ MINIMAL -> 20; HIFI -> 13; TERMINAL -> 14; else -> if(split) 14 else 15 },
                        ink=ink,strong=on || k==PRISM,lines=if(k==TERMINAL || k==HIFI) 1 else 2)
                    if (!split && density!=2) item.note?.let { Letter(f,it,size=12,ink=if(on || bg!=fill) ink else f.quiet) }
                }
                if (item.more==null && (k==SILVER || on && k==CARBON || k==PRISM))
                    Letter(f,if(k==CARBON) "▸" else "›",size=18,ink=ink)
            }
            item.more?.let { action ->
                Box(Modifier.size(48.dp).clickable(role=Role.Button,onClick=action),Alignment.Center) {
                    Icon(Icons.Rounded.MoreHoriz,"Opções de "+item.title,Modifier.size(21.dp),tint=ink)
                }
            }
        }
        if (k==MINIMAL || k==HIFI) Spacer(Modifier.fillMaxWidth().height(1.dp).background(f.edge))
    }
}
