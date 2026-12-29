package com.andrewdebug.astraly.ui

import android.media.AudioManager
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.PlaybackState

private val instruments = buildMap {
    put("sleeve","Estojo e disco")
    put(Identity.DISC.id,"Leitor de CD")
    put(CLASSIC_ID,"Classic Player")
    WheelKind.entries.forEach { put(it.id,"Click Wheel · "+it.title) }
    RetroKind.entries.forEach { put(it.id,it.title) }
}
internal val roomColors=listOf(null,Color(0xfff3a667),Color(0xffb294ff),Color(0xff6cddbb),Color(0xff77bffc))

@Composable
internal fun RoomTools(desk:DiscDesk, preferences:NostalgiaSettings, scene:Int, light:Int,
                       queue:()->Unit) {
    val model=desk.model
    var picking by rememberSaveable { mutableStateOf(false) }
    var adjusting by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.widthIn(max=620.dp).fillMaxWidth().padding(horizontal=12.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable(role=Role.Button,onClickLabel="Escolher aparelho") { picking=true }
            .heightIn(min=52.dp),verticalArrangement=Arrangement.Center) {
            Text("Aparelho  ▾",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
            Text(instruments[preferences.device] ?: "Estojo e disco",style=MaterialTheme.typography.titleMedium)
        }
        TextButton({ adjusting=!adjusting }) {
            Icon(Icons.Rounded.Tune,null)
            Text("Ambiente")
        }
    }
    if(picking) WheelDialog({ picking=false }) {
        Column {
            ReturnStrip("Aparelho da sala",{ picking=false })
            LazyColumn(Modifier.weight(1f)) {
                items(instruments.keys.toList(),key={ it }) { key ->
                    Row(Modifier.fillMaxWidth().clickable(role=Role.RadioButton) {
                        model.save { editNostalgia { copy(device=key) } }
                        picking=false
                    }.heightIn(min=56.dp),verticalAlignment=Alignment.CenterVertically) {
                        RadioButton(preferences.device==key,null,Modifier.padding(12.dp))
                        Text(instruments.getValue(key),Modifier.weight(1f))
                    }
                }
            }
        }
    }
    if(adjusting) Column(Modifier.widthIn(max=620.dp).fillMaxWidth().padding(12.dp)) {
        Text("Cenário",style=MaterialTheme.typography.titleSmall)
        Strip {
            roomTitles.forEachIndexed { i,name ->
                FilterChip(scene==i,{ model.save { editNostalgia { copy(scene=i) } } },{ Text(name) })
            }
        }
        Text("Iluminação",style=MaterialTheme.typography.titleSmall)
        Strip {
            listOf("Suave","Média","Intensa").forEachIndexed { i,name ->
                FilterChip(i==light,{ model.save { editNostalgia { copy(light=i) } } },{ Text(name) })
            }
        }
        Strip {
            listOf("Original","Âmbar","Lilás","Menta","Azul","Da capa").forEachIndexed { i,name ->
                FilterChip(i==preferences.tint,{ model.save { editNostalgia { copy(tint=i) } } },{ Text(name) })
            }
        }
        TextButton({ model.save { editNostalgia { copy(scene=-1,light=-1,tint=0) } } }) {
            Text("Usar ambiente do Disc Studio")
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        TextButton({ desk.go(DiscPage.SHELF,null) }) { Text("Estante") }
        TextButton(queue) { Text("Fila") }
        TextButton({ desk.go(DiscPage.LYRICS) }) { Text("Letras") }
        TextButton({ desk.go(DiscPage.BOX,desk.model.playback.state.value.current?.let {
            desk.playing(it,model.discShelf.value)
        }) }) { Text("Estojo") }
    }
}

@Composable
internal fun RoomDevice(device:String,desk:DiscDesk,state:PlaybackState,record:DiscRecord,edition:DiscEdition?,
                        queue:()->Unit) {
    val model=desk.model
    val player=model.playback
    val song=state.current ?: return
    val shelf=LocalShelves.current[device]
    val moving=nostalgiaMotion()
    val wheel=WheelKind.entries.find { it.id==device }
    val retro=RetroKind.entries.find { it.id==device }
    val collection:()->Unit={ desk.go(DiscPage.SHELF,null) }
    val lyrics={ desk.go(DiscPage.LYRICS) }
    val lab={ desk.go(DiscPage.LAB) }
    fun current():Boolean {
        val live=player.state.value
        return live.current?.id==song.id && live.remote?.identity==state.remote?.identity &&
            live.remote?.packageName==state.remote?.packageName
    }
    fun transport(direction:Int) {
        if(!current()) return
        when(direction) {
            -1 -> if(state.canPrevious) player.previous()
            1 -> if(state.hasNext) player.next()
            else -> if(state.canToggle) player.toggle()
        }
    }
    when {
        retro!=null -> {
            val kit=remember(retro,shelf,moving) { RetroKit(retro,shelf?.retro ?: RetroStyle(),moving,true) }
            Box(Modifier.widthIn(max=430.dp).fillMaxWidth(.89f).padding(vertical=24.dp)) {
                retroDeck(kit,model,state,null,room=desk).Instrument()
            }
        }
        device==CLASSIC_ID -> {
            val style=shelf?.classic ?: classicDefault
            var studio by rememberSaveable { mutableStateOf(false) }
            if(studio) ClassicStudio(model,song) { studio=false }
            BoxWithConstraints(Modifier.widthIn(max=406.dp).fillMaxWidth().aspectRatio(.64f)) {
                val room=ListeningRoom(model,state,song,{ Cover(song,it) },moving,maxHeight,maxWidth,
                    playerTick(),collection,queue,lyrics,collection,lab,lab)
                ClassicFace(style,song,room,home=collection,studio={studio=true},ambient=true) { f ->
                    ClassicNow(f,style.display,song,room,state)
                }
            }
        }
        wheel!=null -> {
            val f=remember(wheel,shelf,moving) { Face(wheel,shelf?.wheel ?: wheel.defaults,moving) }
            val audio=LocalContext.current.getSystemService(AudioManager::class.java)
            val owner=Triple(song.id,state.remote?.packageName,state.remote?.identity)
            val dial=DialActions(owner,{ key -> when(key) {
                DialKey.PLAY -> state.canToggle
                DialKey.NEXT -> state.hasNext
                DialKey.PREVIOUS -> state.canPrevious
                else -> true
            } },{ key -> when(key) {
                DialKey.CENTER -> queue()
                DialKey.MENU -> collection()
                DialKey.PLAY -> transport(0)
                DialKey.PREVIOUS -> transport(-1)
                DialKey.NEXT -> transport(1)
            } },collection,{ n ->
                if(audio==null || audio.isVolumeFixed || !current()) false
                else try {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                        if(n>0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,AudioManager.FLAG_SHOW_UI)
                    true
                } catch(_: SecurityException) { false }
            },accelerating=false,confirm="Abrir fila")
            Box(Modifier.widthIn(max=360.dp).fillMaxWidth(.86f).padding(vertical=16.dp).aspectRatio(.62f)) {
                WheelFace(f,dial,state.playing,preview=true) {
                    Column(Modifier.fillMaxSize().padding(10.dp)) {
                        Letter(f,state.remote?.via ?: "Astraly",size=12,ink=f.signal,strong=true)
                        Row(Modifier.weight(1f).fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            Cover(song,Modifier.fillMaxHeight(.85f).widthIn(max=100.dp).aspectRatio(1f).clip(RoundedCornerShape(5.dp)))
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                                Letter(f,song.title,size=15,strong=true,lines=2)
                                Letter(f,song.artist,size=13,ink=f.quiet,lines=2)
                            }
                        }
                        WheelClock(f,state,model,remember(owner) { Scrub() },inlineClock=true)
                    }
                }
            }
        }
        else -> {
            val out=desk.returnedKey==record.key
            LaunchedEffect(state.playing,song.id) { if(state.playing) desk.returnedKey=null }
            TrayScene(record,edition,out,state.advancing && !state.buffering,
                Modifier.widthIn(max=418.dp).fillMaxWidth(.89f).padding(vertical=22.dp),::transport) {
                if(current()) {
                    if(!out && state.playing && state.canToggle) player.pause()
                    desk.returnedKey=if(out) null else record.key
                }
            }
        }
    }
}
