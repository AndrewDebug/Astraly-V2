package com.andrewdebug.astraly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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

private fun Modifier.grayAlbum() = drawWithCache {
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
        Cover(song.cover,if(k==LCD) display.grayAlbum() else display,song.id,RoundedCornerShape(radius.dp))
    }
    @Composable fun details(size: Int,center: Boolean=false,album: Boolean=true) {
        Column(Modifier.fillMaxWidth(),horizontalAlignment=if(center) Alignment.CenterHorizontally else Alignment.Start,
            verticalArrangement=Arrangement.spacedBy(3.dp)) {
            Letter(f,song.title,title,size,strong=true)
            Letter(f,song.artist,size=14,ink=f.signal,lines=2,center=center)
            if(album) song.album?.let { Letter(f,it,size=12,ink=f.quiet) }
        }
    }
    @Composable fun clock() = WheelClock(f,state,model,scrub)
    @Composable fun module(label: String, value: String) {
        Column(Modifier.fillMaxWidth().background(lerp(f.glass,f.text,.075f),RoundedCornerShape(6.dp)).padding(9.dp)) {
            Letter(f,label,size=10,ink=f.signal,strong=true)
            Letter(f,value,title,15,strong=true)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = (maxWidth-24.dp).coerceAtLeast(80.dp)
        val h = maxHeight
        val large = minOf(w*.85f,(h-184.dp).coerceAtLeast(126.dp))
        val compact = minOf(w*.36f,h*.42f).coerceAtLeast(62.dp)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=12.dp,vertical=8.dp),
            horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.spacedBy(9.dp,Alignment.CenterVertically)) {
            when(k) {
                SILVER -> {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        cover(minOf(w*.44f,h*.5f),6)
                        Column(Modifier.weight(1f)) {
                            Letter(f,status,size=11,ink=f.quiet)
                            details(18)
                        }
                    }
                    clock()
                }
                CARBON -> {
                    Row(Modifier.fillMaxWidth().background(f.accent).padding(7.dp)) {
                        Letter(f,status.uppercase(),size=12,ink=contrast(f.accent),strong=true)
                    }
                    cover(minOf(w*.68f,(h-209.dp).coerceAtLeast(108.dp)),0)
                    details(17)
                    clock()
                }
                LCD -> {
                    DotLabel(status.uppercase(),color=f.text,scale=2.5.sp)
                    Row(Modifier.fillMaxWidth().border(1.dp,f.quiet).padding(9.dp),
                        horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
                        if(style.lcdCover && w>210.dp) cover(w*.28f,0)
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            DotLabel(song.title,color=f.text,scale=2.4.sp)
                            Letter(f,song.artist,size=14,strong=true,lines=2)
                            song.album?.let { Letter(f,it,size=12) }
                        }
                    }
                    clock()
                }
                PRISM -> {
                    cover(large,22,Modifier.border(1.dp,f.accent.copy(.5f),RoundedCornerShape(22.dp)))
                    details(20,true,false)
                    Letter(f,status+"  ·  "+(song.album ?: "Astraly"),size=11,ink=f.quiet)
                    clock()
                }
                CLEAR -> {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        cover(w*.4f,10)
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            module("FONTE",state.remote?.label ?: "Astraly")
                            module("ESTADO",status)
                        }
                    }
                    Box(Modifier.border(1.dp,f.edge,RoundedCornerShape(8.dp)).padding(9.dp)) { details(17) }
                    clock()
                }
                HIFI -> {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        cover(minOf(72.dp,w*.25f),1)
                        Column(Modifier.weight(1f)) {
                            Letter(f,status.uppercase(),size=10,ink=f.signal)
                            details(16,album=false)
                        }
                    }
                    technical?.let { Letter(f,it,size=11,ink=f.signal,lines=2) }
                    if(model!=null && !state.external) RackMeter(model,state) { go(LAB) }
                    clock()
                }
                TERMINAL -> {
                    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                        Letter(f,"["+status+"]",ink=f.signal,strong=true)
                        listOf("faixa" to song.title,"artista" to song.artist,"álbum" to song.album,
                            "fonte" to (state.remote?.label ?: "Astraly")).forEach { (name,value) ->
                            if(!value.isNullOrBlank()) Row {
                                Letter(f,name.padEnd(8),size=13,ink=f.quiet)
                                Letter(f,value,Modifier.weight(1f),13,lines=3)
                            }
                        }
                    }
                    clock()
                }
                PIXEL -> {
                    DotLabel(status,color=f.signal,scale=2.sp)
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        cover(compact,0,Modifier.border(2.dp,f.signal).padding(5.dp))
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            DotLabel(song.title,color=f.text,scale=2.sp)
                            Letter(f,song.artist,ink=f.signal,lines=2)
                            song.album?.let { Letter(f,it,size=12) }
                        }
                    }
                    clock()
                }
                MOD -> {
                    when(style.layout) {
                        0 -> Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                            cover(compact,7)
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                module("FAIXA",song.title)
                                module("ARTISTA",song.artist)
                            }
                        }
                        1 -> { cover(large,12); details(18,true,style.density!=2) }
                        else -> { module("FAIXA",song.title); module("ARTISTA",song.artist) }
                    }
                    if(style.density==0) song.album?.let { module("ÁLBUM",it) }
                    if(style.technical && technical!=null) module("ÁUDIO",technical)
                    clock()
                }
                MINIMAL -> {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                        Letter(f,status,size=12)
                        Letter(f,"—",size=12)
                    }
                    cover(minOf(w,large*1.05f),0)
                    Letter(f,song.title,Modifier.fillMaxWidth(),25,strong=true,lines=2)
                    Letter(f,song.artist,Modifier.fillMaxWidth(),15,ink=f.quiet)
                    clock()
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement=Arrangement.spacedBy(15.dp,Alignment.CenterHorizontally)) {
                val extra = when(k) { HIFI -> LAB; MOD -> shortcuts[style.shortcut]; else -> QUEUE }
                listOf(OPTIONS,VERSES,extra).forEach { dest ->
                    val label = when(dest) { OPTIONS -> "Opções"; VERSES -> "Letras"; QUEUE -> "Fila"; else -> dest.title }
                    Box(Modifier.heightIn(min=48.dp).widthIn(min=48.dp).clickable(role=Role.Button){ go(dest) },Alignment.Center) {
                        Letter(f,label,size=13,ink=f.signal,strong=true)
                    }
                }
            }
        }
    }
}

@Composable
private fun WheelClock(f: Face,state: PlaybackState,model: MusicViewModel?,scrub: Scrub) {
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
    }.pointerInput(scrub,length,state.current?.id) {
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
        Canvas(Modifier.fillMaxWidth().height(13.dp)) {
            val blocks = when(k) { LCD -> 28; PIXEL -> 20; TERMINAL -> 34; HIFI -> 48; else -> 1 }
            val step = size.width/blocks
            if(blocks>1) for(i in 0 until blocks) {
                drawRect(if(i+1<=fraction*blocks) f.signal else f.edge,Offset(i*step,0f),Size(step*.78f,size.height))
            } else {
                val line = (if(k==MINIMAL) 1.5f else 4f).dp.toPx()
                drawLine(f.edge,Offset(0f,center.y),Offset(size.width,center.y),line,StrokeCap.Round)
                drawLine(f.signal,Offset(0f,center.y),Offset(size.width*fraction,center.y),line,StrokeCap.Round)
                if(enabled) drawCircle(f.signal,size.height*.39f,Offset(size.width*fraction,center.y))
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Letter(f,if(known || preview!=null) time(ms) else "–:––",size=12,strong=true)
            if(enabled) Letter(f,if(scrub.adjusting) "◎ Progresso" else "◎ Volume",size=11,ink=f.signal)
            Letter(f,if(length>0) time(length) else "–:––",size=12)
        }
    }
}
