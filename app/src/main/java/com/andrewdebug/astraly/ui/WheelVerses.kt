package com.andrewdebug.astraly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.*
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.PlaybackState
import kotlinx.coroutines.delay

@Composable
internal fun WheelVerses(model: MusicViewModel,state: PlaybackState,track: Track) {
    val f=checkNotNull(LocalDisplay.current).face
    val style=LocalFoundation.current.lyrics
    val choice by remember(track.id) { model.lyricChoice(track.id) }.collectAsStateWithLifecycle(initialValue=null)
    val sources by model.sources.collectAsStateWithLifecycle(initialValue=null)
    val length=state.duration.takeIf { it>0 } ?: track.durationMs
    val query=remember(track.id,track.title,track.artist,track.album,length,choice) {
        LyricsQuery.from(track,length)?.copy(selection=choice ?: 0L)
    }
    var retry by remember { mutableIntStateOf(0) }
    var result by remember(query,sources,retry) { mutableStateOf<LyricsState>(LyricsState.Loading) }
    var offset by remember(query,sources) { mutableIntStateOf(0) }
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(query,choice,sources,retry,lifecycle) {
        if(choice==null) return@LaunchedEffect
        val policy=sources ?: return@LaunchedEffect
        if(query==null) { result=LyricsState.Missing; return@LaunchedEffect }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if(result is LyricsState.Ready) return@repeatOnLifecycle
            delay(180)
            val loaded=model.lyricsFor(query,retry>0,policy)
            if(loaded is LyricsState.Ready) offset=model.calibration(track.id,loaded.revision)
            result=loaded
        }
    }
    val ready=result as? LyricsState.Ready
    val lyrics=ready?.lyrics
    var tools by remember { mutableStateOf(false) }
    var progress by rememberSaveable { mutableStateOf(true) }
    var manual by remember(ready,style.follow) { mutableIntStateOf(if(style.follow) -1 else 0) }
    val position=model.playback.position.collectAsStateWithLifecycle(model.playback.positionMs)
    val active by remember(lyrics,position,state.remote?.positionKnown,offset) {
        derivedStateOf {
            if(lyrics?.synced==true && state.remote?.positionKnown!=false) lyrics.indexAt(position.value+offset) else -1
        }
    }
    var free by remember { mutableStateOf(false) }
    WheelBack(tools || manual>=0) { free=false; if(tools) tools=false else manual=-1 }
    if(tools) {
        fun adjust(value: Int) {
            if(ready==null) return
            offset=value.coerceIn(-10000,10000)
            val saved=offset
            model.save { calibrate(track.id,ready.revision,saved) }
        }
        Column {
            WheelBar("‹  Voltar à letra   ·   ${offset} ms") { tools=false }
            Box(Modifier.weight(1f)) {
                WheelList(buildList {
                    if(lyrics?.synced==true) {
                        add(Option("Adiantar 100 ms"){ adjust(offset+100) })
                        add(Option("Atrasar 100 ms"){ adjust(offset-100) })
                        add(Option("Zerar ajuste"){ adjust(0) })
                    }
                    add(Option(if(progress) "Ocultar progresso" else "Mostrar progresso"){ progress=!progress })
                    add(Option("Atualizar letra"){ retry++; tools=false })
                })
            }
            if(query!=null) LyricsTools(model,query,sources?.enabled.orEmpty(),ready?.revision,offset,
                "Fontes e versões",lyrics?.sourceId,lyrics?.source,{}, { retry++ }) { offset=it; manual=-1 }
        }
        return
    }
    val lines=lyrics?.lines.orEmpty()
    val cursor=(if(manual>=0) manual else active).coerceIn(0,lines.lastIndex.coerceAtLeast(0))
    BindWheel({ delta ->
        free=false
        val old=if(manual>=0) manual else cursor
        manual=(old+delta).coerceIn(0,lines.lastIndex.coerceAtLeast(0))
        manual!=old
    },{ free=false; if(manual>=0) manual=-1 else tools=true })
    val list=rememberLazyListState()
    val dragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if(dragged) { free=true; manual=cursor } }
    val bg=if(style.black) Color.Black else f.glass
    val ink=contrast(bg)
    val motion=style.motion==Motion.NORMAL && f.speed>0
    BoxWithConstraints(Modifier.fillMaxSize().background(bg)) {
        val font=((maxWidth.value/21f)*(style.size/28f)).toInt().coerceIn(12,20)
        val padding=(maxHeight*.29f).coerceAtMost(64.dp)
        val center=with(LocalDensity.current) { padding.roundToPx() }
        LaunchedEffect(cursor,center,free,lines.size) {
            if(lines.isEmpty() || free) return@LaunchedEffect
            if(motion && manual<0) list.animateScrollToItem(cursor,-center)
            else list.scrollToItem(cursor,-center)
        }
        Column {
            if(lines.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(),Alignment.Center) {
                Letter(f,when(result) {
                    LyricsState.Loading -> "Buscando letra…"
                    LyricsState.Instrumental -> "Instrumental"
                    else -> "Letra indisponível"
                },size=13,ink=ink)
            } else LazyColumn(Modifier.weight(1f),state=list,contentPadding=PaddingValues(vertical=padding)) {
                items(lines.size) { i ->
                    val verse=lines[i]
                    val highlight=i==active
                    val color=when {
                        highlight && style.accent && !style.black -> f.signal
                        highlight || i==manual -> ink
                        else -> ink.copy((style.opacity/100f).coerceIn(.38f,.88f))
                    }
                    Column(Modifier.fillMaxWidth().background(if(i==manual) ink.copy(.13f) else Color.Transparent)
                        .clickable { free=false; manual=if(i==manual) -1 else i }.padding(horizontal=9.dp,vertical=4.dp)) {
                        Letter(f,verse.text,Modifier.fillMaxWidth(),font,color,strong=highlight,lines=8,center=style.centered)
                        if(style.translations) verse.translation?.let { Letter(f,it,size=11,ink=color,lines=4) }
                        if(style.romanization) verse.romanization?.let { Letter(f,it,size=11,ink=color,lines=4) }
                    }
                }
            }
            if(progress && length>0 && state.remote?.positionKnown!=false) Canvas(Modifier.fillMaxWidth().height(2.dp)) {
                drawRect(f.accent,size=size.copy(width=size.width*(position.value.toFloat()/length).coerceIn(0f,1f)))
            }
            WheelBar(if(manual>=0) "Voltar à sincronização" else "Ajustes da letra · ${offset} ms") {
                free=false
                if(manual>=0) manual=-1 else tools=true
            }
        }
    }
}
