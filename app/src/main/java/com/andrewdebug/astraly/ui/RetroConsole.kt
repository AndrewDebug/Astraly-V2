package com.andrewdebug.astraly.ui

import android.media.AudioManager
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.ui.RetroKind.*
import com.andrewdebug.astraly.ui.WheelPage.*

private val LocalRetroStudio=staticCompositionLocalOf<()->Unit> { {} }

@Composable
private fun RetroKey(k: RetroKit,label: String,modifier: Modifier,icon: ImageVector?=null,
                     lit: Boolean=false,enabled: Boolean=true,click: ()->Unit) {
    val view=LocalView.current
    val haptic=k.style.feedback && LocalFoundation.current.haptics
    val source=remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val pressure by animateFloatAsState(if(pressed) 1f else 0f,tween(if(k.moving) 84 else 0),label="Tecla")
    val fill=when {
        lit -> k.accent
        k.kind==JUKE -> Color(0xffffeed3)
        k.kind==TAPE || k.kind==REELS -> Color(0xffd6dce2)
        else -> lerp(k.body,k.ink,.11f)
    }
    val shape=RoundedCornerShape(when(k.style.keys) {
        1 -> 3.dp
        2 -> 28.dp
        else -> when(k.kind) { MD,VINYL -> 25.dp; RACK,BOOM,REELS -> 4.dp; else -> 9.dp }
    })
    val color=contrast(fill)
    Box(modifier.heightIn(min=44.dp).graphicsLayer { translationY=pressure*1.6.dp.toPx() }
        .clip(shape).background(lerp(fill,color,.14f*pressure)).border(1.dp,color.copy(.24f),shape)
        .clickable(source,null,enabled,role=Role.Button) {
            if(haptic) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            click()
        }.padding(horizontal=4.dp),Alignment.Center) {
        val ink=color.copy(if(enabled) .92f else .38f)
        if(icon!=null) Icon(icon,label,Modifier.size(if(lit) 29.dp else 22.dp),tint=ink)
        else Letter(k.face,label,size=12,ink=ink,strong=true,center=true,lines=2)
    }
}

@Composable
private fun Transport(k: RetroKit,model: MusicViewModel,state: PlaybackState,routes: WheelNav?) {
    val player=model.playback
    val ready=state.current!=null && routes!=null
    val audio=LocalContext.current.getSystemService(AudioManager::class.java)
    val amp=k.kind==RACK || k.kind==BOOM
    val volume=audio!=null && !audio.isVolumeFixed && routes!=null
    fun adjust(direction: Int) {
        try { audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC,direction,AudioManager.FLAG_SHOW_UI) }
        catch(_: SecurityException) { model.messages.tryEmit("O Android controla este volume.") }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
        if(amp) RetroKey(k,"Diminuir volume",Modifier.weight(1f),Icons.Rounded.Remove,enabled=volume) { adjust(AudioManager.ADJUST_LOWER) }
        else RetroKey(k,"Fila",Modifier.weight(1f),Icons.Rounded.QueueMusic,enabled=routes!=null) { routes?.go(QUEUE) }
        RetroKey(k,"Anterior",Modifier.weight(1f),Icons.Rounded.SkipPrevious,enabled=ready && state.canPrevious,click=player::previous)
        RetroKey(k,if(state.playing) "Pausar" else "Tocar",Modifier.weight(1.42f),
            if(state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,true,ready && state.canToggle,player::toggle)
        RetroKey(k,"Próxima",Modifier.weight(1f),Icons.Rounded.SkipNext,enabled=ready && state.hasNext,click=player::next)
        if(amp) RetroKey(k,"Aumentar volume",Modifier.weight(1f),Icons.Rounded.Add,enabled=volume) { adjust(AudioManager.ADJUST_RAISE) }
        else RetroKey(k,"Letras",Modifier.weight(1f),Icons.Rounded.Lyrics,enabled=ready) { routes?.go(VERSES) }
    }
}

@Composable
internal fun RetroConsole(k: RetroKit,model: MusicViewModel,state: PlaybackState,routes: WheelNav?,
                          page: WheelPage?,back: ()->Unit,screen: @Composable ()->Unit) {
    var studio by rememberSaveable { mutableStateOf(false) }
    if(studio) RetroStudio(model,k.kind,state.current) { studio=false }
    val preview=routes==null
    val playing=page==HOME || page==NOW
    val typing=!preview && WindowInsets.ime.getBottom(LocalDensity.current)>0
    BoxWithConstraints(Modifier.fillMaxSize(),Alignment.Center) {
        val w=minOf(maxWidth*(if(preview) 1f else .934f),if(k.kind==BOOM || k.kind==RACK) 552.dp else 464.dp)
        val h=if(preview || typing || maxHeight<560.dp) maxHeight else minOf(maxHeight*.93f,w*1.96f)
        val small=h<390.dp || typing
        val shell=vectorShell(k.body,k.edge,k.ink,k.style.pattern,34,105,k.kind.radius)
        Column(Modifier.size(w,h),verticalArrangement=Arrangement.spacedBy(if(small) 0.dp else 9.dp)) {
            if(!preview && !small) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Letter(k.face,k.kind.title,Modifier.weight(1f),19,Color(0xfff4f3f7),strong=true,lines=2)
                RetroKey(k,"Retro Studio",Modifier.width(48.dp),Icons.Rounded.Tune) { studio=true }
                Spacer(Modifier.width(6.dp))
                RetroKey(k,"Interfaces",Modifier.width(49.dp),Icons.Rounded.Layers,true) { routes?.go(GALLERY) }
            }
            Column(Modifier.fillMaxWidth().weight(1f).then(shell)
                .padding(horizontal=if(small) 8.dp else 14.dp,vertical=if(small) 4.dp else 12.dp),
                verticalArrangement=Arrangement.spacedBy(if(small) 3.dp else 8.dp)) {
                if(!typing) Row(Modifier.fillMaxWidth().heightIn(min=34.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                    val root=page==HOME
                    Box(Modifier.widthIn(min=44.dp).heightIn(min=38.dp)
                        .clickable(enabled=!preview,role=Role.Button,onClickLabel=if(root) "Menu" else "Voltar") {
                            if(root) routes?.go(MUSIC) else back()
                        },Alignment.Center) {
                        Letter(k.face,if(root) "MENU" else "‹ VOLTAR",size=11,ink=k.ink,strong=true)
                    }
                    Spacer(Modifier.size(7.dp).background(
                        if(state.advancing) k.light else k.edge,RoundedCornerShape(50)))
                    Letter(k.face,if(playing) "ASTRALY  /  "+k.kind.code else page?.title ?: "Catálogo",
                        Modifier.weight(1f).clickable(enabled=!preview) { routes?.go(HOME) },12,k.ink,strong=true,center=true)
                    Box(Modifier.widthIn(min=46.dp,max=104.dp).heightIn(min=38.dp)
                        .clickable(enabled=!preview,role=Role.Button) {
                            if(playing) routes?.go(CONNECT) else routes?.go(HOME)
                        },Alignment.Center) {
                        Spacer(Modifier.size(7.dp).background(
                        if(state.advancing) k.light else k.edge,RoundedCornerShape(50)))
                    Letter(k.face,if(playing) state.remote?.via ?: "Fonte" else "Player",size=12,ink=k.ink,strong=true)
                    }
                }
                val shape=RoundedCornerShape(if(k.kind==CRT) 22.dp else if(k.kind==RACK) 4.dp else 11.dp)
                val bezel=if(playing) Modifier else Modifier.clip(shape).background(k.glass).border(1.dp,k.edge,shape).padding(6.dp)
                CompositionLocalProvider(LocalRetroStudio provides { studio=true }) {
                    Box(Modifier.weight(1f).fillMaxWidth().then(bezel)) { screen() }
                }
                if(!typing && (playing || !small)) Transport(k,model,state,routes)
            }
        }
    }
}

@Composable
internal fun RetroPage(k: RetroKit,model: MusicViewModel,state: PlaybackState,routes: WheelNav,page: WheelPage) {
    val customize=LocalRetroStudio.current
    when(page) {
        MUSIC -> WheelList(buildList {
            val order=when(k.kind) {
                JUKE -> listOf(ARTISTS,ALBUMS,QUEUE,LIKES)
                BOOM -> listOf(MIXES,FILES,SEARCH)
                RACK -> listOf(QUEUE,LAB,ALBUMS)
                VINYL -> listOf(FLOW,ALBUMS,ARTISTS)
                else -> listOf(SEARCH,SONGS,MIXES)
            }
            val pages=(order+musicMenu+listOf(SEARCH,FILES,FLOW,QUEUE,VERSES,LAB,CONNECT,OPTIONS,SETTINGS)).distinct()
            pages.forEachIndexed { i,p ->
                val label=when(k.kind) {
                    JUKE -> ('A'+i/5).toString()+(i%5+1)+"   "+p.title
                    CRT -> (i+1).toString().padStart(2,'0')+"  "+p.title.uppercase()
                    else -> p.title
                }
                add(Option(label,symbol=p.icon) { routes.go(p) })
            }
        },directory=true)
        SETTINGS -> WheelList(buildList {
            add(Option("Retro Studio",k.kind.title,8,run=customize))
            add(Option("Todas as interfaces",symbol=8) { routes.go(GALLERY) })
            if(!state.external) add(Option("Equalizador e áudio",symbol=6) { routes.audio=true })
            listOf(CONNECT,PREFERENCES,STATS,ABOUT).forEach { p -> add(Option(p.title,symbol=p.icon) { routes.go(p) }) }
        })
        else -> RetroPlayer(k,model,state,routes)
    }
}

@Composable
internal fun DeckActions(k: RetroKit,state: PlaybackState,routes: WheelNav?,
                         loaded: Boolean,eject: ()->Unit,side: Boolean,flip: ()->Unit) {
    val preview=routes==null
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
        @Composable fun nav(p: WheelPage,label: String=p.title) {
            RetroKey(k,label,Modifier.weight(1f),enabled=!preview) { routes?.go(p) }
        }
        when(k.kind) {
            TAPE,MD -> {
                RetroKey(k,if(loaded) "Ejetar" else "Inserir",Modifier.weight(1f),click=eject)
                if(k.kind==TAPE && k.style.sides)
                    RetroKey(k,if(side) "Lado B" else "Lado A",Modifier.weight(1f),lit=side,click=flip)
                nav(ALBUMS); nav(MIXES)
            }
            VINYL -> { nav(ALBUMS); nav(FLOW); nav(ARTISTS) }
            REELS -> { nav(LAB); nav(MIXES); nav(FILES) }
            CRT -> { nav(MUSIC,"Índice"); nav(SEARCH); nav(LAB,"Sinal") }
            RACK,BOOM -> {
                if(state.external) nav(CONNECT,"Fonte")
                else RetroKey(k,"EQ",Modifier.weight(1f),enabled=!preview) { routes?.audio=true }
                nav(QUEUE,"Fila"); nav(LAB); nav(VERSES,"Letras")
            }
            JUKE -> { nav(ARTISTS,"A · Artistas"); nav(ALBUMS,"B · Álbuns"); nav(QUEUE,"C · Fila") }
        }
    }
}
