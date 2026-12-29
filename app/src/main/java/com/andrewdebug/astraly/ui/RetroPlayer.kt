package com.andrewdebug.astraly.ui

import android.Manifest
import android.media.AudioManager
import android.view.HapticFeedbackConstants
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
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.roundToInt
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

internal fun Modifier.scanLines(k: RetroKit)=if(k.kind!=CRT || !k.style.scanlines) this else drawWithCache {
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

// Disabled clickable nodes can consume taps on the parent gallery tile.
private fun Modifier.deviceAction(routes: WheelNav?,label: String,run: (WheelNav)->Unit)=
    if(routes==null) this else clickable(role=Role.Button,onClickLabel=label) { run(routes) }

@Composable
private fun Signal(k: RetroKit,model: MusicViewModel,state: PlaybackState,routes: WheelNav?,modifier: Modifier,inRoom:Boolean=false) {
    val session by model.playback.telemetry.session.collectAsStateWithLifecycle()
    val granted=ContextCompat.checkSelfPermission(LocalContext.current,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
    val resume by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    var visible by remember { mutableStateOf(false) }
    val real=visible && (routes!=null || inRoom) && !state.external && granted && state.advancing && !state.buffering && session.id>0 &&
        resume==Lifecycle.State.RESUMED && LocalTabVisible.current && LocalWindowInfo.current.isWindowFocused && k.moving
    val analog=k.kind in setOf(TAPE,REELS,VINYL,JUKE)
    Box(modifier.onGloballyPositioned { visible=!it.boundsInWindow().isEmpty }.clip(RoundedCornerShape(7.dp)).background(if(k.kind==CRT) Color.Transparent else Color(0xff080d0e))
        .deviceAction(routes,if(state.external) "Fonte" else "Audio Lab") {
            it.go(if(state.external) CONNECT else LAB)
        },Alignment.Center) {
        if(real) LiveCanvas(session.id,remember(k.kind) {
            AudioLabSettings(style=LabStyle.BARS,glow=0)
        },if(k.kind==CRT) k.phosphor else k.accent,if(k.kind==CRT) k.phosphor else Color(0xfffbc476),analog=analog)
        else {
            if(analog) {
                AnalogMeter { null }
                return@Box
            }
            RestingDisplay(k)
            val status=when {
                state.external -> state.remote?.via.orEmpty()
                routes==null && !inRoom -> "Audio Lab"
                !granted -> "Ativar no Audio Lab"
                !k.moving -> "Movimento reduzido"
                else -> "Sem sinal"
            }
            Letter(k.face,status,Modifier.background(Color(0xe0091012),RoundedCornerShape(4.dp)).padding(5.dp),
                12,k.accent,lines=2,center=true)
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
        .deviceAction(routes,"Ajustar equalizador") { it.audio=true }
        .heightIn(min=48.dp).padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically) {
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
    val open=if(routes!=null) LocalCatalog.current else null
    Crossfade(page,animationSpec=tween(k.duration),label="Cartões") { group ->
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
            repeat(2) { i ->
                val n=group*2+i
                val disc=records.getOrNull(n)
                val route=disc?.songs?.firstOrNull()?.albumRoute(disc.artist)
                val label=disc?.title ?: if(i==0) "Descobrir" else "Favoritos"
                Column(Modifier.weight(1f).heightIn(min=48.dp).background(Color(0xffffeac6),RoundedCornerShape(5.dp))
                    .deviceAction(routes,label) {
                        if(route!=null) open?.invoke(route) else it.go(if(disc!=null) ALBUMS else if(i==0) SEARCH else LIKES)
                    }.padding(7.dp)) {
                    Letter(k.face,"№ "+(n+1).toString().padStart(2,'0')+"   •   "+(disc?.artist ?: "Astraly"),
                        size=11,ink=Color(0xff81233e))
                    Letter(k.face,label,size=14,ink=Color(0xff331326),strong=true)
                }
            }
        }
    }
    if(records.size>2) Letter(k.face,"Outras seleções   ›",Modifier.fillMaxWidth().deviceAction(routes,"Outras seleções") {
        pair=if((page+1)*2<records.size) page+1 else 0
    }.heightIn(min=48.dp).padding(vertical=12.dp),13,k.ink,true,center=true)
}

@Composable
internal fun retroDeck(k: RetroKit,model: MusicViewModel,state: PlaybackState,routes: WheelNav?,
                       room:DiscDesk?=null,studio: ()->Unit={}): RetroDeck {
    val kind=k.kind
    var loaded by rememberSaveable(kind) { mutableStateOf(true) }
    var side by rememberSaveable(kind) { mutableStateOf(false) }
    val sideB=k.style.sides && side
    val song=state.current
    val view=LocalView.current
    val preview=routes==null && room==null
    var effects by remember { mutableStateOf(false) }
    if(effects && !state.external) AudioCenter(model) { effects=false }
    LaunchedEffect(state.external) { effects=false }
    val feedback=!preview && k.style.feedback && LocalFoundation.current.haptics
    val audio=LocalContext.current.getSystemService(AudioManager::class.java)
    val player=model.playback
    val focused=LocalWindowInfo.current.isWindowFocused
    val level=if(!preview && focused)
        mediaVolume(audio) else null
    val status=when {
        state.failed -> "Indisponível"
        state.buffering -> "Carregando…"
        song==null -> "Buscar"
        state.advancing -> "Reproduzindo"
        else -> "Em pausa"
    }
    val library by model.library.collectAsStateWithLifecycle()
    val transfers by model.transfers.collectAsStateWithLifecycle()
    val saved=song!=null && library.downloads.any { it.id==song.id }
    val pending=song!=null && transfers.containsKey(song.id)
    fun tab(page:WheelPage) {
        routes ?: return
        routes.clear()
        if(routes.nav.currentDestination?.route!=page.name) routes.nav.navigate(page.name) {
            popUpTo(HOME.name)
            launchSingleTop=true
        }
    }
    fun press(button: DeckKey) {
        if(preview) return
        if(button in setOf(DeckKey.PLAY,DeckKey.NEXT,DeckKey.PREV,DeckKey.DOWNLOAD,DeckKey.SHUFFLE,DeckKey.REPEAT)) {
            val live=player.state.value
            if(live.current?.id!=song?.id || live.remote?.identity!=state.remote?.identity ||
                live.remote?.packageName!=state.remote?.packageName) return
        }
        if(feedback) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        if(room!=null && song!=null) {
            when(button) {
                DeckKey.LYRICS -> room.go(DiscPage.LYRICS)
                DeckKey.SONG -> room.go(DiscPage.BOX,room.playing(song,model.discShelf.value))
                else -> Unit
            }
        }
        when(button) {
            DeckKey.HOME -> routes?.go(HOME)
            DeckKey.SETTINGS -> tab(SETTINGS)
            DeckKey.SHUFFLE -> player.shuffle()
            DeckKey.REPEAT -> player.repeat()
            DeckKey.DOWNLOAD -> if(saved || pending) routes?.go(FILES)
                else if(song!=null && !state.external) model.download(listOf(song))
            DeckKey.PLAY -> player.toggle()
            DeckKey.PREV -> player.previous()
            DeckKey.NEXT -> player.next()
            DeckKey.EJECT -> loaded=!loaded
            DeckKey.SIDE -> side=!side
            DeckKey.STUDIO -> studio()
            DeckKey.GALLERY -> routes?.go(GALLERY)
            DeckKey.MENU -> tab(MUSIC)
            DeckKey.SONG -> routes?.go(if(song==null) SEARCH else OPTIONS)
            DeckKey.SOURCE -> routes?.go(CONNECT)
            DeckKey.QUEUE -> routes?.go(QUEUE)
            DeckKey.LYRICS -> routes?.go(VERSES)
            DeckKey.ALBUMS -> routes?.go(ALBUMS)
            DeckKey.PLAYLISTS -> routes?.go(MIXES)
            DeckKey.ARTISTS -> routes?.go(ARTISTS)
            DeckKey.FLOW -> routes?.go(FLOW)
            DeckKey.FILES -> routes?.go(FILES)
            DeckKey.LAB -> routes?.go(LAB)
            DeckKey.SEARCH -> tab(SEARCH)
            DeckKey.LESS, DeckKey.MORE -> try {
                val dir=if(button==DeckKey.MORE) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC,dir,AudioManager.FLAG_SHOW_UI)
            } catch(_: SecurityException) { model.messages.tryEmit("O Android controla este volume.") }
        }
    }
    return RetroDeck(k,preview,loaded,sideB,state.playing,song!=null,
        song!=null && state.advancing && !state.failed && !state.buffering,
        song?.title?.ifBlank { "Título indisponível" } ?: "Escolher música",
        song?.artist?.takeIf { it.isNotBlank() } ?: if(song==null) "Álbuns e playlists" else "—",
        song?.album.orEmpty(),state.remote?.via ?: "Astraly",status,
        if(state.external) null else state.audioInfo,level,state.shuffle,state.repeat,state.external,saved || pending,
        inRoom=room!=null,
        enabled={ button -> when(button) {
            DeckKey.SHUFFLE -> song!=null && state.canShuffle
            DeckKey.REPEAT -> song!=null && state.canRepeat
            DeckKey.DOWNLOAD -> song!=null && !state.external && !song.id.startsWith("connect:")
            DeckKey.PLAY -> song!=null && state.canToggle
            DeckKey.PREV -> song!=null && state.canPrevious
            DeckKey.NEXT -> song!=null && state.hasNext
            DeckKey.LYRICS -> song!=null
            DeckKey.MORE,DeckKey.LESS -> audio!=null && !audio.isVolumeFixed
            else -> true
        } },press=::press,
        setLevel={ fraction ->
            if(!preview && audio!=null && !audio.isVolumeFixed) try {
                val stream=AudioManager.STREAM_MUSIC
                val step=(audio.getStreamMaxVolume(stream)*fraction.coerceIn(0f,1f)).roundToInt()
                if(step!=audio.getStreamVolume(stream)) audio.setStreamVolume(stream,step,0)
            } catch(_: SecurityException) { model.messages.tryEmit("O Android controla este volume.") }
        },
        art={ mod ->
            if(song!=null) key(song.id) {
                if(preview) Cover(song,mod) else RetroArtwork(model,song,mod)
            }
        },
        clock={
            if(song!=null) WheelClock(k.face,state,if(preview) null else model,
                remember(song.id,state.remote?.identity) { Scrub() },inlineClock=true)
        },
        signal={ mod ->
            val touch=if(room==null) mod else mod.clickable(role=Role.Button,onClickLabel="Audio Lab") { room.go(DiscPage.LAB) }
            Signal(k,model,state,routes,touch,room!=null)
        },
        equalizer={
            if(room!=null && !state.external) Box(Modifier.clickable(role=Role.Button,onClickLabel="Equalizador") { effects=true }) {
                EqualizerStrip(k,model,state,null)
            } else EqualizerStrip(k,model,state,routes)
        },
        catalogue={ JukeCatalog(k,model,routes) },
        queue={ retroIndex(model,state,routes) },
        verses={ if(song!=null) key(song.id) { RetroLine(k,model,state,song) } },
        playbackRate=state.remote?.speed?.takeIf { it.isFinite() && it>0f } ?: 1f,
        position={
            val tick=if(!preview && state.duration>0 && state.remote?.positionKnown!=false)
                player.position.collectAsStateWithLifecycle(player.positionMs) else null
            remember(tick,state.duration) {
                derivedStateOf { ((tick?.value ?: 0L).toFloat()/state.duration.coerceAtLeast(1)).coerceIn(0f,1f) }
            }
        })
}

// Only project a short window into the existing queue. "Abrir fila" exposes
// both lists when an Astraly plan and an external queue exist at the same time.
@Composable
private fun retroIndex(model:MusicViewModel,state:PlaybackState,routes:WheelNav?):List<DeckTrack> {
    val player=model.playback
    val remote=state.remote
    val view=if(remote!=null && routes!=null) player.connect.order.view.collectAsStateWithLifecycle().value else null
    val plan=view?.plan?.takeIf { it.source==remote?.packageName &&
        view.active && view.phase!=com.andrewdebug.astraly.playback.QueuePhase.LOADING }
    fun current():Boolean {
        val live=player.state.value
        return routes!=null && live.current?.id==state.current?.id &&
            live.remote?.identity==remote?.identity && live.remote?.packageName==remote?.packageName
    }
    fun item(song:Track,active:Boolean=false,select:()->Unit)=DeckTrack(song.title,song.artist,active,select) {
        Cover(song,it)
    }
    return remember(state.current,state.upcoming,remote,view,routes) {
        buildList {
            state.current?.let { add(item(it,true) { if(current()) routes?.go(OPTIONS) }) }
            when {
                routes==null -> Unit
                remote==null -> state.upcoming.take(11).forEach { entry ->
                    add(item(entry.track) {
                        if(current() && entry in player.state.value.upcoming) player.playIndex(entry.index)
                    })
                }
                plan!=null -> for(i in plan.cursor+1 until minOf(plan.order.size,plan.cursor+12)) {
                    add(item(plan.tracks[plan.order[i]]) {
                        if(current() && player.connect.order.view.value==view) player.connect.order.select(i)
                    })
                }
                else -> {
                    val entries=remote.queue.orEmpty()
                    val ids=entries.groupingBy { it.id }.eachCount()
                    entries.asSequence().filter { it.id!=remote.activeItem }.take(11).forEach { song ->
                        val select:(()->Unit)?=if(!remote.actions.queue || song.id==-1L || ids[song.id]!=1) null
                            else ({ if(current()) player.select(song,remote) })
                        add(DeckTrack(song.title ?: "Faixa",song.artist.orEmpty(),false,select) {})
                    }
                }
            }
        }
    }
}

@Composable
private fun RetroLine(k:RetroKit,model:MusicViewModel,state:PlaybackState,track:Track) {
    val choice by remember(track.id) { model.lyricChoice(track.id) }.collectAsStateWithLifecycle(initialValue=null)
    val sources by model.sources.collectAsStateWithLifecycle(initialValue=null)
    val length=state.duration.takeIf { it>0 } ?: track.durationMs
    val query=remember(track,length,choice) { LyricsQuery.from(track,length)?.copy(selection=choice ?: 0L) }
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var result by remember(query,sources) { mutableStateOf<LyricsState>(LyricsState.Loading) }
    var offset by remember(query,sources) { mutableIntStateOf(0) }
    LaunchedEffect(query,sources,choice,lifecycle) {
        val policy=sources ?: return@LaunchedEffect
        if(choice==null) return@LaunchedEffect
        if(query==null) { result=LyricsState.Missing; return@LaunchedEffect }
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if(result is LyricsState.Ready) return@repeatOnLifecycle
            kotlinx.coroutines.delay(240)
            val found=model.lyricsFor(query,false,policy)
            if(found is LyricsState.Ready) offset=model.calibration(track.id,found.revision)
            result=found
        }
    }
    val lyrics=(result as? LyricsState.Ready)?.lyrics
    val position=model.playback.position.collectAsStateWithLifecycle(model.playback.positionMs)
    val line by remember(lyrics,position,state.remote?.positionKnown,offset) {
        derivedStateOf {
            if(lyrics?.synced==true && state.remote?.positionKnown!=false) lyrics.indexAt(position.value+offset) else -1
        }
    }
    val lines=lyrics?.lines.orEmpty()
    Column(Modifier.fillMaxWidth().padding(vertical=7.dp)) {
        if(lines.isEmpty()) Letter(k.face,when(result) {
            LyricsState.Loading -> "Buscando letra…"
            LyricsState.Instrumental -> "Instrumental"
            else -> "Letra indisponível"
        },size=13)
        else for(i in maxOf(0,line-1)..minOf(lines.lastIndex,maxOf(0,line)+1)) {
            Letter(k.face,lines[i].text,Modifier.fillMaxWidth(),if(i==line) 16 else 13,
                if(i==line) k.face.signal else k.face.quiet,i==line,lines=2)
        }
    }
}
