package com.andrewdebug.astraly.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.ui.RetroKind.*
import com.andrewdebug.astraly.ui.WheelPage.*

@Composable
private fun RetroArtwork(model: MusicViewModel,track: Track,modifier: Modifier) {
    val vault by model.vault.collectAsStateWithLifecycle()
    val shelf by model.discShelf.collectAsStateWithLifecycle()
    val desk=LocalDiscDesk.current
    val record=desk?.playing(track,shelf) ?: discFrom(track)
    val scan=remember(vault,record.key) {
        val edition=vault.edition(record.key)
        val personal=vault.artwork()[record.photoKey(edition)].orEmpty()
        (personal+edition?.archive?.scans.orEmpty()).firstOrNull { "Front" in it.faces }
    }
    // Album artwork belongs to the display, never to an invented physical scan.
    Box(modifier.clip(RoundedCornerShape(4.dp))) {
        FlatPrint(scan,"Front",Panel.FRONT,Modifier.fillMaxSize()) { Cover(track,Modifier.fillMaxSize()) }
    }
}

private fun Modifier.scanLines(k: RetroKit)=if(k.kind!=CRT || !k.style.scanlines) this else drawWithCache {
    val lines=Path()
    var y=0f
    while(y<size.height) {
        lines.moveTo(0f,y); lines.lineTo(size.width,y); y+=3.dp.toPx()
    }
    onDrawWithContent {
        drawContent()
        drawPath(lines,k.phosphor.copy(.055f),style=androidx.compose.ui.graphics.drawscope.Stroke(.7.dp.toPx()))
    }
}

@Composable
private fun Readout(k: RetroKit,model: MusicViewModel,state: PlaybackState,routes: WheelNav?) {
    val song=state.current
    val f=k.face
    val shape=RoundedCornerShape(when(k.kind) { RACK,REELS -> 3.dp; CRT -> 19.dp; MD -> 15.dp; else -> 9.dp })
    val line=when {
        state.failed -> "Indisponível"
        state.buffering -> "Carregando…"
        song==null -> "Buscar música"
        state.advancing -> "Reproduzindo"
        else -> "Em pausa"
    }
    val label=state.remote?.via ?: state.audioLabel ?: "Astraly"
    Column(Modifier.fillMaxWidth().clip(shape).background(k.glass).border(1.dp,f.edge,shape)
        .scanLines(k).padding(horizontal=11.dp,vertical=7.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min=56.dp).clickable(enabled=routes!=null,
            role=Role.Button,onClickLabel=if(song!=null) "Opções da faixa" else "Buscar") {
                routes?.go(if(song!=null) OPTIONS else SEARCH)
            },verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            if(song!=null && k.kind!=CRT) {
                val edge=when(k.kind) { VINYL,JUKE -> 76.dp; MD,RACK -> 52.dp; else -> 58.dp }
                key(song.id) { RetroArtwork(model,song,Modifier.size(edge)) }
            }
            Column(Modifier.weight(1f)) {
                val title=song?.title?.ifBlank { "Título indisponível" } ?: "Escolher música"
                val slide=if(k.moving && routes!=null) Modifier.basicMarquee(iterations=2,initialDelayMillis=1600) else Modifier
                Letter(f,if(k.kind==CRT) "> $title" else title,slide,if(k.kind==VINYL || k.kind==JUKE) 19 else 16,
                    k.phosphor,strong=true)
                Letter(f,song?.artist?.takeIf { it.isNotBlank() } ?: if(song==null) "Álbuns e playlists" else "—",size=13,ink=f.signal)
                Letter(f,"$line  ·  $label",size=11,ink=if(k.kind==CRT) k.phosphor.copy(.8f) else f.quiet)
            }
        }
        if(song!=null) {
            WheelClock(f,state,if(routes==null) null else model,remember(song.id,state.remote?.identity) { Scrub() },inlineClock=true)
        }
        if(k.kind==RACK && !state.external) state.audioInfo?.takeIf { it.isNotBlank() }?.let {
            Letter(f,it,size=11,ink=f.quiet,lines=2)
        }
    }
}

@Composable
private fun Signal(k: RetroKit,model: MusicViewModel,state: PlaybackState,routes: WheelNav?,modifier: Modifier) {
    val session by model.playback.telemetry.session.collectAsStateWithLifecycle()
    val granted=ContextCompat.checkSelfPermission(LocalContext.current,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
    val resume by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    var visible by remember { mutableStateOf(false) }
    val real=visible && routes!=null && !state.external && granted && state.advancing && !state.buffering && session.id>0 &&
        resume==Lifecycle.State.RESUMED && LocalTabVisible.current && LocalWindowInfo.current.isWindowFocused && k.moving
    val analog=k.kind==REELS
    Box(modifier.onGloballyPositioned { visible=!it.boundsInWindow().isEmpty }.clip(RoundedCornerShape(7.dp)).background(Color(0xff080d0e)).scanLines(k)
        .clickable(enabled=routes!=null,role=Role.Button,onClickLabel=if(state.external) "Fonte" else "Audio Lab") {
            routes?.go(if(state.external) CONNECT else LAB)
        },Alignment.Center) {
        if(real) LiveCanvas(session.id,remember(k.kind) {
            AudioLabSettings(style=if(k.kind==CRT) LabStyle.WAVEFORM else LabStyle.BARS,glow=0)
        },k.accent,if(k.kind==CRT) k.accent else Color(0xfffbc476),analog=analog)
        else {
            if(analog) AnalogMeter { null }
            val status=when {
                state.external -> state.remote?.via.orEmpty()
                routes==null -> "Audio Lab"
                !granted -> "Ativar no Audio Lab"
                !k.moving -> "Movimento reduzido"
                else -> "Sem sinal"
            }
            Letter(k.face,status,Modifier.background(Color(0xe0091012),RoundedCornerShape(4.dp)).padding(5.dp),
                12,k.accent,center=true)
        }
    }
}

@Composable
private fun EqualizerStrip(k: RetroKit,model: MusicViewModel,state: PlaybackState,routes: WheelNav?) {
    if(state.external) {
        Letter(k.face,"Áudio gerenciado por "+state.remote?.label,Modifier.fillMaxWidth(),12,k.ink,center=true)
        return
    }
    val settings by model.audio.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth().background(Color(0xff101419),RoundedCornerShape(5.dp))
        .clickable(enabled=routes!=null,role=Role.Button,onClickLabel="Ajustar equalizador") { routes?.audio=true }
        .heightIn(min=46.dp).padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically) {
        Letter(k.face,if(settings.equalizer) "EQ  •  ON" else "EQ  •  OFF",Modifier.padding(end=13.dp),11,k.accent,true)
        Canvas(Modifier.weight(1f).height(32.dp).semantics { contentDescription="Ganhos configurados do equalizador" }) {
            val step=size.width/settings.gains.size.coerceAtLeast(1)
            settings.gains.forEachIndexed { i,db ->
                val x=step*(i+.5f)
                val y=size.height*(.5f-db.coerceIn(-12,12)/30f)
                drawLine(Color.White.copy(.22f),Offset(x,0f),Offset(x,size.height),2f)
                drawLine(if(settings.equalizer) k.accent else Color.LightGray,Offset(x-step*.29f,y),
                    Offset(x+step*.29f,y),3.dp.toPx(),StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun JukeCatalog(k: RetroKit,model: MusicViewModel,routes: WheelNav?) {
    val shelf by model.discShelf.collectAsStateWithLifecycle()
    val records=remember(shelf) { shelf.filter { it.print==null && it.songs.isNotEmpty() }.take(24) }
    var pair by rememberSaveable { mutableIntStateOf(0) }
    val page=pair.coerceIn(0,(records.size-1).coerceAtLeast(0)/2)
    val open=LocalCatalog.current
    Crossfade(page,animationSpec=tween(k.duration),label="Cartões") { group ->
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
            repeat(2) { i ->
                val n=group*2+i
                val disc=records.getOrNull(n)
                val route=disc?.songs?.firstOrNull()?.albumRoute(disc.artist)
                val label=disc?.title ?: if(i==0) "Descobrir" else "Favoritos"
                Column(Modifier.weight(1f).background(Color(0xffffeac6),RoundedCornerShape(5.dp))
                    .clickable(enabled=routes!=null,role=Role.Button) {
                        if(route!=null) open(route) else routes?.go(if(disc!=null) ALBUMS else if(i==0) SEARCH else LIKES)
                    }.padding(7.dp)) {
                    Letter(k.face,"№ "+(n+1).toString().padStart(2,'0')+"   •   "+(disc?.artist ?: "Astraly"),
                        size=11,ink=Color(0xff81233e))
                    Letter(k.face,label,size=14,ink=Color(0xff331326),strong=true)
                }
            }
        }
    }
    if(records.size>2) Letter(k.face,"Outras seleções   ›",Modifier.fillMaxWidth().clickable {
        pair=if((page+1)*2<records.size) page+1 else 0
    }.padding(vertical=7.dp),13,k.ink,true,center=true)
}

@Composable
internal fun RetroPlayer(k: RetroKit,model: MusicViewModel,state: PlaybackState,routes: WheelNav?) {
    val kind=k.kind
    var loaded by rememberSaveable(kind) { mutableStateOf(true) }
    var side by rememberSaveable(kind) { mutableStateOf(false) }
    val b=k.style.sides && side
    val analog=kind==REELS && k.style.meters
    val eq=kind==BOOM || kind==RACK
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val reserve=when {
            analog -> 292
            kind==RACK -> 299
            eq -> 254
            kind==JUKE -> 304
            else -> 203
        }
        val height=(maxHeight-reserve.dp).coerceIn(95.dp,maxOf(95.dp,maxWidth/kind.ratio))
        val stage=Modifier.fillMaxWidth().height(height)
        val width=minOf(maxWidth,height*kind.ratio)
        val actual=width/kind.ratio
        val gap=((maxHeight-height-reserve.dp)/5+7.dp).coerceIn(6.dp,19.dp)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min=maxHeight),
            verticalArrangement=Arrangement.spacedBy(gap,Alignment.CenterVertically)) {
            val first=kind==MD || kind==RACK || kind==BOOM
            if(first) Readout(k,model,state,routes)
            Box(stage,Alignment.Center) {
                RetroMechanism(k,if(routes==null) null else model,state,Modifier.fillMaxSize(),loaded,b)
                if((kind==TAPE || kind==MD) && loaded) {
                    val md=kind==MD
                    val fraction=if(md) .835f else .166f
                    val label=state.current?.album ?: state.current?.title ?: "ASTRALY"
                    if(actual>=136.dp) Letter(k.face,(if(!md && k.style.sides) (if(b) "B   /   " else "A   /   ") else "")+label,
                        Modifier.width(width*(if(md) .5f else .68f)).offset(y=actual*fraction-actual/2),
                        11,if(md) Color.White else Color(0xff152033),true,center=true)
                }
                if(kind==CRT || kind==RACK) {
                    if(k.style.meters) Signal(k,model,state,routes,Modifier.fillMaxWidth(.82f).fillMaxHeight(.66f))
                    else Letter(k.face,if(kind==CRT) "ASTRALY  /  CRT" else "ASTRALY  •  HI-FI",size=15,ink=k.accent,strong=true)
                }
            }
            if(kind==JUKE) JukeCatalog(k,model,routes)
            if(analog) Signal(k,model,state,routes,Modifier.fillMaxWidth().height(78.dp))
            if(eq) EqualizerStrip(k,model,state,routes)
            if(kind==RACK) {
                val level=if(routes!=null && LocalWindowInfo.current.isWindowFocused)
                    mediaVolume(LocalContext.current.getSystemService(android.media.AudioManager::class.java)) else null
                Row(Modifier.fillMaxWidth().background(k.glass,RoundedCornerShape(4.dp)),
                    verticalAlignment=Alignment.CenterVertically) {
                    Letter(k.face,"AMP   /   VOL  "+(level ?: "—"),Modifier.weight(1f).padding(start=9.dp),12,k.face.signal,true)
                    Letter(k.face,"Fila   ›",Modifier.clickable(enabled=routes!=null) { routes?.go(QUEUE) }.padding(10.dp),12,k.face.text)
                }
            }
            if(!first) Readout(k,model,state,routes)
            DeckActions(k,state,routes,loaded,{ loaded=!loaded },b,{ side=!side })
            if(kind in setOf(TAPE,MD,REELS,VINYL,BOOM)) Letter(k.face,
                if(!loaded) "Compartimento aberto · áudio independente" else "Representação ilustrativa",
                Modifier.fillMaxWidth(),11,k.ink.copy(.8f),center=true,lines=2)
        }
    }
}
