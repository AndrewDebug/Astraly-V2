package com.andrewdebug.astraly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.ui.WheelKind.*
import com.andrewdebug.astraly.ui.WheelPage.*
import kotlin.math.*

internal fun Modifier.grayAlbum() = drawWithCache {
    val paint = Paint().apply { colorFilter=ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) }
    onDrawWithContent {
        drawContext.canvas.saveLayer(Rect(Offset.Zero,size),paint)
        drawContent()
        drawContext.canvas.restore()
    }
}

@Composable
internal fun WheelPlayer(f: Face,state: PlaybackState,song: Track,model: MusicViewModel?,
                         scrub: Scrub,go: (WheelPage)->Unit) {
    val k = f.kind
    val style = f.style
    val status = when {
        state.failed -> "Indisponível"
        state.buffering -> "Carregando…"
        state.playing -> "Reproduzindo"
        else -> "Em pausa"
    }
    val technical = if(state.external) state.remote?.via else state.audioLabel
    val title = if(f.speed==0) Modifier else Modifier.basicMarquee(iterations=2,initialDelayMillis=1700)
    @Composable fun cover(edge: Dp,radius: Int = 4, extra: Modifier=Modifier) {
        val display = Modifier.size(edge).then(extra)
            .clickable(role=Role.Button,onClickLabel="Opções da faixa"){ go(OPTIONS) }
        Cover(song.cover,if(k==LCD || k==EINK) display.grayAlbum() else display,song.id,RoundedCornerShape(radius.dp))
    }
    @Composable fun details(size: Int,album: Boolean=true) {
        Letter(f,song.title,title,size,strong=true)
        Letter(f,song.artist,title,13,ink=f.signal)
        if(album) song.album?.let { Letter(f,it,title,11,ink=f.quiet) }
    }
    @Composable fun tag(label: String) {
        Letter(f,label,Modifier.background(f.accent,RoundedCornerShape(if(k==PRISM) 8.dp else 2.dp))
            .padding(horizontal=5.dp,vertical=2.dp),10,contrast(f.accent),strong=true)
    }
    @Composable fun module(label: String,value: String) {
        Column(Modifier.fillMaxWidth().background(lerp(f.glass,f.text,.08f),RoundedCornerShape(5.dp))
            .padding(horizontal=6.dp,vertical=3.dp)) {
            if(style.density!=2) Letter(f,label,size=10,ink=f.signal)
            Letter(f,value,title,12,strong=true)
        }
    }
    var meter by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w=(maxWidth-18.dp).coerceAtLeast(55.dp)
        val h=maxHeight
        val small=h<157.dp
        val edge=minOf(w*.398f,(h-78.dp).coerceAtLeast(53.dp))
        val lead=when(k) {
            PRISM, MINIMAL -> minOf(w*.47f,(h-41.dp).coerceAtLeast(73.dp))
            else -> edge
        }
        val gap=if(small) 6.dp else 11.dp
        val integrated=k==PRISM || k==MINIMAL || k==MOD && style.layout==1
        val page = if(k==SILVER && style.glass==0) {
            val ends = if(f.graphite) listOf(Color(0xff18181b),Color(0xff09090b))
                else listOf(Color(0xfff8fafc),Color(0xfff1f5f9))
            Modifier.background(Brush.verticalGradient(ends))
        } else Modifier
        val canDownload = !state.external && !song.id.startsWith("connect:") && w>214.dp
        val sleeve = minOf(edge,w*.27f,90.dp)
        val pulse = model!=null && state.advancing && f.speed>0 && playerMotionEnabled()
        Column(Modifier.fillMaxSize().then(page).verticalScroll(rememberScrollState()).padding(horizontal=9.dp,vertical=4.dp),
            horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.spacedBy(2.dp,Alignment.CenterVertically)) {
            when(k) {
                NANO -> {
                    cover(minOf(112.dp,edge),12)
                    Letter(f,song.title,title,15,strong=true)
                    Letter(f,song.artist,title,12,ink=f.signal)
                    PlaybackRibbon(14,f.accent,pulse)
                }
                EINK, GOLD, ATOMIC -> Row(Modifier.fillMaxWidth().padding(4.dp),
                    horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
                    val trim=if(k==GOLD) Color(0xffd4af37) else f.signal
                    cover(minOf(80.dp,edge),if(k==EINK) 0 else 6,Modifier.border(2.dp,trim,
                        RoundedCornerShape(if(k==EINK) 0.dp else 6.dp)).padding(2.dp))
                    Column(Modifier.weight(1f)) {
                        if(k==GOLD) Letter(f,"◆  "+status,size=10,ink=trim)
                        details(if(k==EINK) 16 else 14)
                        if(k==ATOMIC) PlaybackRibbon(18,trim,pulse)
                    }
                }
                BERRY, CLOUD -> Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                    cover(minOf(80.dp,edge),16,Modifier.border(2.dp,f.accent,RoundedCornerShape(16.dp)).padding(2.dp))
                    Column(Modifier.weight(1f)) {
                        details(14,false)
                        if(k==CLOUD) PlaybackRibbon(12,f.accent,pulse)
                    }
                    if(w>230.dp) HeritageBuddy(f,if(pulse) 1 else 0,Modifier.size(56.dp),cat=true)
                }
                SILVER -> {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(gap)) {
                        cover(sleeve,6,Modifier.border(1.dp,f.edge,RoundedCornerShape(6.dp)))
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                            details(14)
                            if(state.failed || state.buffering || state.external)
                                Letter(f,if(state.advancing) state.remote?.via ?: status else status,size=10,ink=f.quiet)
                        }
                        if(model!=null && canDownload) DownloadButton(model,song)
                    }
                    PlaybackRibbon(18,f.accent,pulse)
                }
                CARBON -> Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(gap)) {
                    cover(sleeve,8,Modifier.border(1.dp,f.accent.copy(.48f),RoundedCornerShape(8.dp)))
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                        Letter(f,song.title,title,14,strong=true)
                        val red = if(style.accent==0 && style.glass==0) Color(0xffff4655) else f.signal
                        Letter(f,song.artist,title,12,ink=red)
                        if(!small) song.album?.let { Letter(f,it,title,11,ink=f.quiet) }
                        if(state.failed || state.buffering) Letter(f,status,size=10,ink=f.quiet)
                        PlaybackRibbon(12,red,pulse)
                    }
                    if(model!=null && canDownload) DownloadButton(model,song)
                }
                LCD -> Row(Modifier.fillMaxWidth().border(1.dp,f.quiet).padding(5.dp),
                    horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically) {
                    if(style.lcdCover && w>195.dp) cover(minOf(w*.245f,edge),0)
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                        if(style.type==0) DotLabel(song.title,color=f.text,scale=1.85.sp)
                        else Letter(f,song.title,title,14,strong=true)
                        Letter(f,song.artist,title,12,strong=true)
                        song.album?.let { Letter(f,it,title,11) }
                    }
                }
                PRISM -> Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(gap)) {
                    cover(lead,14,Modifier.border(1.dp,f.accent.copy(.45f),RoundedCornerShape(14.dp)))
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                        if(!small) tag(status)
                        details(16,!small)
                        if(!small) PlaybackRibbon(14,f.accent,pulse)
                        WheelClock(f,state,model,scrub,true)
                    }
                }
                CLEAR -> Row(Modifier.fillMaxWidth().border(1.dp,f.edge,RoundedCornerShape(9.dp)).padding(5.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                    cover(minOf(w*.29f,edge),6)
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                        Letter(f,song.title,title,14,strong=true)
                        Letter(f,song.artist,title,12,ink=f.signal)
                        if(!small) song.album?.let { module("ÁLBUM",it) }
                        if(!small) PlaybackRibbon(18,f.accent,pulse)
                    }
                }
                HIFI -> {
                    if(!state.external && model!=null && meter) RackMeter(model,state) { go(LAB) }
                    else Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                        Box(Modifier.width(3.dp).height(edge*.85f).background(f.signal))
                        Column(Modifier.weight(1f)) {
                            Letter(f,status.uppercase(),size=10,ink=f.signal)
                            details(14,false)
                            technical?.let { Letter(f,it,title,10,ink=f.quiet) }
                        }
                        cover(minOf(edge,w*.27f),1)
                    }
                }
                TERMINAL -> Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                    listOf("faixa" to song.title,"artista" to song.artist,"álbum" to song.album,
                        "fonte" to (state.remote?.label ?: "Astraly")).forEach { (name,value) ->
                        if(!value.isNullOrBlank()) Row {
                            Letter(f,name.padEnd(8),size=12,ink=f.signal)
                            Box(Modifier.weight(1f)) { Letter(f,value,title,12) }
                        }
                    }
                }
                PIXEL -> Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                    cover(minOf(edge,w*.3f),0,Modifier.border(2.dp,f.signal).padding(4.dp))
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                        if(!small) Letter(f,if(state.playing) "▶ "+status else status,size=10,ink=f.quiet)
                        if(style.type==0) DotLabel(song.title,color=f.signal,scale=1.85.sp)
                        else Letter(f,song.title,title,14,ink=f.signal,strong=true)
                        Letter(f,song.artist,title,13,strong=true)
                        song.album?.let { Letter(f,it,title,11) }
                    }
                }
                MOD -> {
                    Row(horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.CenterVertically) {
                        if(style.layout==0) cover(edge,7)
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                            module("FAIXA",song.title)
                            if(style.layout!=2) module("ARTISTA",song.artist)
                            if(style.layout==1) WheelClock(f,state,model,scrub,true)
                        }
                        if(style.layout==1) cover(minOf(w*.43f,h*.7f),8)
                        if(style.layout==2) Box(Modifier.weight(1f)) { module("ARTISTA",song.artist) }
                    }
                    if(style.density==0) song.album?.let { module("ÁLBUM",it) }
                    if(style.technical && technical!=null) Letter(f,technical,title,11,ink=f.signal)
                }
                MINIMAL -> Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(gap)) {
                    Column(Modifier.weight(1f)) {
                        if(!small) {
                            Letter(f,status.uppercase(),size=10,ink=f.quiet)
                            Spacer(Modifier.padding(vertical=4.dp).width(27.dp).height(1.dp).background(f.text))
                        }
                        Letter(f,song.title,size=if(small) 17 else 21,strong=true,lines=2)
                        Letter(f,song.artist,title,12,ink=f.quiet)
                        WheelClock(f,state,model,scrub,true)
                    }
                    cover(lead,0)
                }
            }
            if(!integrated) WheelClock(f,state,model,scrub)
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(f.edge))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement=Arrangement.spacedBy(10.dp,Alignment.CenterHorizontally)) {
                val extra=when(k) { HIFI -> LAB; MOD -> shortcuts[style.shortcut]; else -> QUEUE }
                listOf(OPTIONS,VERSES,extra).forEach { dest ->
                    val label=when(dest) { OPTIONS -> "Opções"; VERSES -> "Letras"; QUEUE -> "Fila"; else -> dest.title }
                    Box(Modifier.heightIn(min=30.dp).widthIn(min=48.dp).clickable(role=Role.Button){ go(dest) },Alignment.Center) {
                        Letter(f,label,size=12,ink=f.signal,strong=true)
                    }
                }
                if(k==HIFI && !state.external && model!=null)
                    Box(Modifier.heightIn(min=30.dp).clickable(role=Role.Button){ meter=!meter },Alignment.Center) {
                        Letter(f,if(meter) "Faixa" else "Medidor",size=12,ink=f.signal,strong=true)
                    }
            }
        }
    }
}

@Composable
internal fun WheelClock(f: Face,state: PlaybackState,model: MusicViewModel?,scrub: Scrub,inlineClock: Boolean=false) {
    val player = model?.playback
    val clock = if(player!=null) player.position.collectAsStateWithLifecycle(player.positionMs).value else 0L
    val length = state.duration
    val known = state.remote?.positionKnown!=false && player!=null
    val preview = scrub.pending
    val ms = preview ?: clock
    val fraction = if(length>0) (ms.toFloat()/length).coerceIn(0f,1f) else 0f
    val enabled = player!=null && state.canSeek
    val k = f.kind
    fun commit(target: Long) {
        val live = player?.state?.value ?: return
        if(live.current?.id==state.current?.id && live.remote?.identity==state.remote?.identity &&
            live.remote?.packageName==state.remote?.packageName && live.canSeek) player.seek(target.coerceIn(0L,live.duration))
    }
    val touch = if(!enabled) Modifier else Modifier.semantics {
        contentDescription="Progresso"
        progressBarRangeInfo=ProgressBarRangeInfo(fraction,0f..1f)
        setProgress { commit((length*it).toLong()); true }
    }.instrumentKeys(step = { commit(ms + it * 5000L) })
        .pointerInput(scrub,length,state.current?.id,state.remote?.packageName,state.remote?.identity) {
        awaitEachGesture {
            val down = awaitFirstDown()
            var moved = false
            try {
                while(true) {
                    val event = awaitPointerEvent().changes.singleOrNull() ?: break
                    if(event.id!=down.id || event.isConsumed) break
                    val delta = event.position-down.position
                    if(!moved && abs(delta.y)>viewConfiguration.touchSlop) break
                    if(abs(delta.x)>viewConfiguration.touchSlop) moved=true
                    if(moved || !event.pressed) {
                        event.consume()
                        val value = (length*(event.position.x/size.width).coerceIn(0f,1f)).toLong()
                        scrub.pending=value
                        if(!event.pressed) { commit(value); break }
                    }
                }
            } finally { scrub.pending=null }
        }
    }
    Column(Modifier.fillMaxWidth().then(touch).heightIn(min=48.dp),verticalArrangement=Arrangement.Center) {
        if(inlineClock && scrub.adjusting) Letter(f,"Progresso",size=10,ink=f.signal)
        Canvas(Modifier.fillMaxWidth().height(10.dp)) {
            val blocks = when(k) { LCD -> 28; PIXEL -> 20; TERMINAL -> 34; HIFI -> 48; else -> 1 }
            val active = if(k==CARBON || k==SILVER) f.accent else f.signal
            val step = size.width/blocks
            if(blocks>1) for(i in 0 until blocks) {
                drawRect(if(i+1<=fraction*blocks) active else f.edge,Offset(i*step,0f),Size(step*.78f,size.height))
            } else {
                val line = (if(k==MINIMAL) 1.5f else 4f).dp.toPx()
                drawLine(f.edge,Offset(0f,center.y),Offset(size.width,center.y),line,StrokeCap.Round)
                drawLine(active,Offset(0f,center.y),Offset(size.width*fraction,center.y),line,StrokeCap.Round)
                if(enabled) drawCircle(active,size.height*.39f,Offset(size.width*fraction,center.y))
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Letter(f,if(known || preview!=null) time(ms) else "–:––",size=12,strong=true)
            if(enabled && !inlineClock) Letter(f,if(scrub.adjusting) "◎ Progresso" else "◎ Volume",size=11,ink=f.signal)
            Letter(f,if(length>0) time(length) else "–:––",size=12)
        }
    }
}

// Decorative play-state cue from RetroAnimatedParts and eq-bar-dance.
// One frame time for all columns, sampled only in DrawScope. No audio capture.
@Composable
private fun PlaybackRibbon(count: Int, paint: Color, active: Boolean) {
    val elapsed = remember { mutableLongStateOf(0L) }
    LaunchedEffect(active) {
        if(active) {
            val start = withFrameMillis { it }
            while(true) withFrameMillis { elapsed.longValue=it-start }
        }
    }
    val times = remember { floatArrayOf(0f,.2f,.45f,.7f,.85f,1f) }
    val heights = remember { floatArrayOf(.2f,.92f,.44f,.98f,.55f,.2f) }
    Canvas(Modifier.fillMaxWidth().height(14.dp)) {
        val tick = if(active) elapsed.longValue else 0L
        val step = size.width/count
        repeat(count) { i ->
            val delay = i*137%700
            val period = 520+i*53%45*10
            val t = ((tick-delay).coerceAtLeast(0L)%period).toFloat()/period
            val segment = (times.indexOfFirst { it>t }-1).coerceIn(0,4)
            val fraction = (t-times[segment])/(times[segment+1]-times[segment])
            val reach = heights[segment]+(heights[segment+1]-heights[segment])*FastOutSlowInEasing.transform(fraction)
            val bar = size.height*(if(active) reach else .18f)
            drawRoundRect(paint,Offset(i*step,size.height-bar),Size(step*.77f,bar),CornerRadius(step*.085f))
        }
    }
}
