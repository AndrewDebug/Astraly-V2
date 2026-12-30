package com.andrewdebug.astraly.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.collectIsDraggedAsState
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
    val backs = mutableMapOf<Any,()->Unit>()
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
internal fun WheelIcon(f: Face, code: Int, ink: Color) {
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
internal fun WheelList(options: List<Option>, directory: Boolean = false, empty: String = "Nenhum item", context: List<Track> = emptyList()) {
    LocalRetroDeck.current?.let { return it.Directory(options,empty) }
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
    val dragged by state.interactionSource.collectIsDraggedAsState()
    var manualScroll by remember { mutableStateOf(false) }
    LaunchedEffect(dragged,state.isScrollInProgress) {
        if(dragged) manualScroll=true
        if(!state.isScrollInProgress && manualScroll) {
            manualScroll=false
            val info=state.layoutInfo
            val visible=info.visibleItemsInfo.filter {
                it.offset.y>=info.viewportStartOffset && it.offset.y+it.size.height<=info.viewportEndOffset
            }
            if(visible.isNotEmpty() && visible.none { it.index==index }) cursor=visible.first().index
        }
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
        val covers = options.any { it.symbol==11 || it.art!=null || it.song!=null }
        val nativeSplit = when(k) {
            SILVER -> true
            BERRY, PRISM, CLEAR -> directory || covers
            MOD -> !directory && f.style.layout!=2 && covers
            MINIMAL, HIFI -> !directory && covers
            else -> !directory && options.any { it.symbol==11 && (it.art!=null || it.song!=null) }
        }
        // The compact Classic already scrolls both panes. Font scaling and
        // keyboard height must not silently turn the two-column OS into a list.
        val split = when {
            f.style.menuMode==2 -> false
            k==SILVER -> true
            else -> maxWidth>=248.dp*scale && maxHeight>=109.dp*scale &&
                (f.style.menuMode==1 || nativeSplit)
        }
        val grid = !split && directory && maxWidth>=228.dp*scale &&
            (k==PIXEL || k==MOD || k==CLEAR) && f.style.menuMode==0
        val columns = if(!grid) 1 else if(k==PIXEL && maxWidth>=257.dp*scale) 3 else 2
        val gutter = when(k) { PRISM -> 6; PIXEL, MOD, CLEAR -> 4; MINIMAL -> 9; else -> 0 }.dp
        val gap = if(grid || k==PRISM || k==MOD || k==CLEAR) 3.dp else 0.dp
        // Fit whole directory rows in the horizontal screen, including separators.
        val target = when(k) { SILVER, CARBON, LCD -> 28; PRISM -> 35; MINIMAL -> 40; else -> 31 }
        val available = (maxHeight-gutter*2+gap).coerceAtLeast(0.dp)
        val count = (available/((target.dp+gap)*scale)).toInt().coerceIn(1,options.size)
        val menuHeight = if(k==SILVER || k==CARBON) 28.dp
            else (available/count-gap).coerceIn(target.dp,target.dp+7.dp)
        val left = when(k) { BERRY -> .66f; PRISM -> .56f; CLEAR -> .55f; SILVER -> .5f; MINIMAL -> .53f; else -> .57f }
        Row(Modifier.fillMaxSize()) {
            LazyVerticalGrid(GridCells.Fixed(columns),Modifier.weight(if(split) left else 1f).fillMaxHeight(),state,
                contentPadding=PaddingValues(horizontal=gutter,
                    vertical=if(k==SILVER || k==CARBON) 4.dp else gutter), horizontalArrangement=Arrangement.spacedBy(gap),
                verticalArrangement=Arrangement.spacedBy(gap)) {
                items(options.size) { i ->
                    val item = options[i]
                    SelectionRow(f,item,i,index==i,grid,split,directory,menuHeight) {
                        cursor=i
                        item.run()
                    }
                }
            }
            if(split) {
                Spacer(Modifier.width(1.dp).fillMaxHeight().background(f.edge))
                if(k==BERRY && directory) HeritageBuddy(f,index,Modifier.weight(1f-left).fillMaxHeight())
                else SleevePanel(screen,options,index,directory,context,Modifier.weight(1f-left).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun SelectionRow(f: Face,item: Option,i: Int,on: Boolean,grid: Boolean,split: Boolean,
                         directory: Boolean,menuHeight: Dp,choose: ()->Unit) {
    val k=f.kind
    val card = k==MOD || k==CLEAR || k==PIXEL && grid
    val fill = when {
        on && k==TERMINAL -> lerp(f.glass,f.accent,.16f)
        on && k==HIFI -> lerp(f.glass,f.accent,.13f)
        on -> f.accent
        card -> lerp(f.glass,f.text,.075f)
        else -> f.glass
    }
    val transition = when(k) {
        PIXEL -> androidx.compose.animation.core.Easing { step -> (step*4).toInt()/4f }
        LCD, TERMINAL -> androidx.compose.animation.core.LinearEasing
        else -> androidx.compose.animation.core.FastOutSlowInEasing
    }
    val bg by animateColorAsState(fill,tween(f.speed,easing=transition),label="Seleção")
    val ink = when {
        on && (k==SILVER || k==PRISM) -> contrast(f.accent)
        on && (k==HIFI || k==TERMINAL) -> f.signal
        on || bg!=fill -> contrast(bg)
        item.enabled -> f.text
        else -> f.quiet
    }
    val shape = if(k==BERRY) RoundedCornerShape(topEnd=18.dp,bottomEnd=18.dp) else RoundedCornerShape(when(k){ PRISM -> 12; MOD -> 5; CLEAR -> 7; else -> 0 }.dp)
    val treatment = when {
        on && k==SILVER && f.style.accent==0 -> Modifier.background(Brush.verticalGradient(
            listOf(Color(0xff2b7fff),Color(0xff155dfc))))
        on && k==PRISM -> Modifier.background(Brush.horizontalGradient(listOf(f.accent,lerp(f.accent,Color.White,.14f))))
        else -> Modifier.background(bg)
    }
    val base = Modifier.fillMaxWidth().clip(shape).then(treatment)
        .then(if(k==CLEAR || k==PIXEL && on) Modifier.border(1.dp,if(on) f.signal else f.edge,shape) else Modifier)
    val caption = if(directory && (split || grid)) when(item.title) {
        WheelPage.QUEUE.title -> "Fila"
        WheelPage.VERSES.title -> "Letras"
        WheelPage.CONNECT.title -> "Connect"
        WheelPage.STUDIO.title -> "Studio"
        WheelPage.COLLECTION.title -> "Coleção"
        WheelPage.SONGS.title -> "Músicas"
        WheelPage.NOW.title -> if(grid && k==PIXEL) "Tocando" else item.title
        else -> item.title
    } else item.title
    val tap = Modifier.semantics {
        selected=on
        if(on) liveRegion=LiveRegionMode.Polite
        if(caption!=item.title || k==LCD) contentDescription=item.title
    }.clickable(enabled=item.enabled,role=Role.Button,onClick=choose)
    if(grid) {
        Column(base.then(tap).heightIn(min=when(k){ PIXEL -> 53; MOD -> 67-f.style.density*8; else -> 57 }.dp)
            .padding(horizontal=5.dp,vertical=4.dp),horizontalAlignment=if(k==PIXEL) Alignment.CenterHorizontally else Alignment.Start,
            verticalArrangement=Arrangement.spacedBy(3.dp,Alignment.CenterVertically)) {
            if(k==MOD) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Letter(f,(i+1).toString().padStart(2,'0'),size=10,ink=ink,strong=true)
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(6.dp).background(if(on) ink else f.quiet,RoundedCornerShape(2.dp)))
            }
            else WheelIcon(f,item.symbol,ink)
            Letter(f,caption,size=if(k==PIXEL) 11 else 13,ink=ink,strong=true,lines=2,center=k==PIXEL)
            if(k==MOD && f.style.density==0) item.note?.let { Letter(f,it,size=11,ink=ink) }
        }
        return
    }
    val ruled = k==HIFI || k==MINIMAL
    val rowHeight = if(directory) menuHeight-(if(ruled) 1.dp else 0.dp) else when {
        item.more!=null -> 44
        k==SILVER || k==CARBON -> 28
        k==MINIMAL -> 40
        k==MOD -> 44-5*f.style.density
        k==LCD -> 28
        k==PRISM -> 34
        else -> 31
    }.dp
    val font = when(k) {
        MINIMAL -> if(split) 15 else 18
        CARBON -> if(split) 12 else 13
        SILVER -> if(split) 12 else 14
        TERMINAL, HIFI -> if(split) 12 else 13
        else -> 13
    }
    val margin = when(k) {
        SILVER -> 10.dp
        CARBON -> 12.dp
        else -> if(split) 7.dp else 10.dp
    }
    val expanded = LocalDensity.current.fontScale >= 1.3f || LocalTouchExploration.current
    Column(base) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            if(k==HIFI) Spacer(Modifier.width(3.dp).height(23.dp).background(if(on) f.signal else f.glass))
            Row(Modifier.weight(1f).then(tap).heightIn(min=if(expanded) maxOf(rowHeight,48.dp) else rowHeight)
                .padding(horizontal=margin,vertical=3.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(if(split) 5.dp else 8.dp)) {
                when {
                    k.heritage && on -> Letter(f,when(k) {
                        BERRY -> "♥"; CLOUD -> "★"; GOLD -> "◆"; ATOMIC -> "◀"; else -> "▸"
                    },size=11,ink=ink)
                    k==TERMINAL -> Letter(f,if(on) "›" else "·",size=15,ink=ink,strong=on)
                    k==MINIMAL || k==HIFI -> Letter(f,(i+1).toString().padStart(2,'0'),size=10,ink=ink,strong=k==HIFI)
                    k==LCD -> Letter(f,if(on) "▶" else "□",size=11,ink=ink)
                    !split && item.art!=null && k!=CARBON -> Cover(item.art,Modifier.size(31.dp),item.song?.id)
                    k==PRISM || k==PIXEL || k==CLEAR -> WheelIcon(f,item.symbol,ink)
                }
                Column(Modifier.weight(1f)) {
                    if(k==LCD && f.style.type==0) DotLabel(caption,color=ink,scale=1.8.sp)
                    else Letter(f,caption,if(on && f.speed>0 && !directory) Modifier.basicMarquee(
                        iterations=1,initialDelayMillis=1400) else Modifier,
                        size=font,ink=ink,strong=on && k!=MINIMAL && k!=SILVER,
                        lines=if(!expanded && (directory || split || k==TERMINAL)) 1 else 2)
                    if(!split && !directory && (k!=MOD || f.style.density!=2)) item.note?.let {
                        Letter(f,it,size=11,ink=if(on || bg!=fill) ink else f.quiet)
                    }
                }
                if(on && k==TERMINAL && !split && item.more==null) {
                    Letter(f,"["+(i+1).toString().padStart(2,'0')+"]",size=11,ink=f.signal)
                }
                if(item.more==null && k==SILVER) Canvas(Modifier.size(12.dp)) {
                    val u = size.width/12
                    val mark = Path().apply { moveTo(4.5f*u,3*u); lineTo(7.5f*u,6*u); lineTo(4.5f*u,9*u) }
                    drawPath(mark,ink.copy(.75f),style=androidx.compose.ui.graphics.drawscope.Stroke(
                        u*1.25f,cap=StrokeCap.Round,join=StrokeJoin.Round))
                } else if(item.more==null && (on && k==CARBON || k==PRISM && !split))
                    Letter(f,if(k==CARBON) "▸" else "›",size=13,ink=ink)
            }
            item.more?.let { action ->
                Box(Modifier.size(width=if(split) 35.dp else 48.dp,height=44.dp)
                    .clickable(role=Role.Button,onClick=action),Alignment.Center) {
                    Icon(Icons.Rounded.MoreHoriz,"Opções de "+item.title,Modifier.size(18.dp),tint=ink)
                }
            }
        }
        if(ruled) Spacer(Modifier.fillMaxWidth().height(1.dp).background(f.edge))
    }
}
