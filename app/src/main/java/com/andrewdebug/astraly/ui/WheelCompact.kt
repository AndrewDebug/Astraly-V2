package com.andrewdebug.astraly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import kotlinx.coroutines.*

internal val LocalWheelRoutes=staticCompositionLocalOf<WheelNav?> { null }

@Composable
internal fun BindWheel(turn: (Int)->Boolean, confirm: ()->Unit) {
    val display=LocalDisplay.current ?: return
    val rotate by rememberUpdatedState(turn)
    val click by rememberUpdatedState(confirm)
    DisposableEffect(display.selector,display.owner) {
        val handler=WheelSelection({ rotate(it) },{ click() })
        display.selector.attach(display.owner,handler)
        onDispose { display.selector.detach(display.owner,handler) }
    }
}

@Composable
internal fun WheelBack(enabled: Boolean, action: ()->Unit) {
    val display=LocalDisplay.current ?: return
    val latest by rememberUpdatedState(action)
    if(enabled) {
        BackHandler { latest() }
        DisposableEffect(display.selector,display.owner) {
            val handler: ()->Unit={ latest() }
            display.selector.backs[display.owner]=handler
            onDispose { display.selector.backs.remove(display.owner,handler) }
        }
    }
}

@Composable
internal fun WheelBar(label: String,action: ()->Unit) {
    val f=checkNotNull(LocalDisplay.current).face
    val retro=LocalRetroDeck.current!=null
    Box(Modifier.fillMaxWidth().background(f.edge).clickable(role=Role.Button,onClick=action)
        .heightIn(min=if(retro) 48.dp else 28.dp).padding(horizontal=7.dp),Alignment.Center) {
        Letter(f,label,size=if(retro) 14 else 12,ink=f.signal,strong=true,lines=if(retro) 2 else 1)
    }
}

// The provisional order is visual only. Reorder is committed once by ID
// after confirmation. The store checks membership against concurrent changes.
@Composable
private fun WheelMove(tracks: List<Track>,source: Int,cancel: ()->Unit,save: (Int)->Unit) {
    val f=checkNotNull(LocalDisplay.current).face
    val retro=LocalRetroDeck.current!=null
    var pos by remember(tracks,source) { mutableIntStateOf(source) }
    val list=rememberLazyListState()
    BindWheel({ n ->
        val old=pos
        pos=(pos+n).coerceIn(tracks.indices)
        old!=pos
    },{ save(pos) })
    LaunchedEffect(pos) { list.scrollToItem((pos-1).coerceAtLeast(0)) }
    Column {
        WheelBar(if(retro) "Salvar na posição ${pos+1} de ${tracks.size}" else "↕  ${pos+1} / ${tracks.size}   ·   Centro salva   ·   MENU cancela") { save(pos) }
        LazyColumn(Modifier.weight(1f),state=list) {
            items(tracks.size) { i ->
                val track=tracks[when {
                    i==pos -> source
                    i in source until pos -> i+1
                    i>pos && i<=source -> i-1
                    else -> i
                }]
                val active=i==pos
                Letter(f,"${i+1}   "+track.title,Modifier.fillMaxWidth()
                    .background(if(active) f.accent else f.glass).clickable { if(active && !retro) save(pos) else pos=i }
                    .heightIn(min=if(retro) 48.dp else 0.dp).padding(7.dp),13,if(active) contrast(f.accent) else f.text,strong=active)
            }
        }
        WheelBar("Cancelar",cancel)
    }
}

@Composable
internal fun WheelPlaylist(model: MusicViewModel,routes: WheelNav,library: Library,row: ShelfItem?,
                           mix: String,edit: Boolean,select: (String)->Unit) {
    val f=checkNotNull(LocalDisplay.current).face
    val creating=mix.isEmpty()
    val name=row?.mix?.name.orEmpty()
    val tracks=row?.mix?.tracks.orEmpty()
    var mode by rememberSaveable { mutableStateOf(if(creating) "name" else if(edit) "tools" else "songs") }
    var chosen by rememberSaveable { mutableStateOf("") }
    var rename by rememberSaveable { mutableStateOf("") }
    var advanced by remember { mutableStateOf(false) }
    if(!creating && row==null) return WheelList(listOf(Option("Voltar às playlists"){ routes.back() }))
    val index=tracks.indexOfFirst { it.id==chosen }
    fun back() {
        mode=when(mode) {
            "remove","move" -> "item"
            "item" -> "choose"
            "choose","name","add" -> "tools"
            else -> "songs"
        }
    }
    WheelBack(!creating && mode!="songs",::back)
    if(advanced) WheelDialog({ advanced=false }) {
        PlaylistPage(model,library,row,select) { advanced=false }
    }
    key(mode) {
        when(mode) {
            "name" -> {
                fun submit() {
                    val fresh=rename.trim()
                    if(fresh.isBlank() || fresh!=name && fresh in library.playlists) {
                        model.messages.tryEmit("Escolha um nome disponível.")
                        return
                    }
                    model.save {
                        if(editPlaylist(if(creating) null else name,fresh,row?.info?.description.orEmpty(),row?.info?.image)) {
                            select("p"+fresh)
                            mode="songs"
                        }
                    }
                }
                BindWheel({false},::submit)
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Letter(f,if(creating) "Nova playlist" else "Renomear",Modifier.padding(8.dp),13,strong=true)
                    BasicTextField(rename,{rename=it.take(100)},Modifier.fillMaxWidth().background(f.edge)
                        .semantics { contentDescription="Nome da playlist" }.padding(10.dp),singleLine=true,
                        textStyle=TextStyle(color=f.text,fontFamily=f.type,fontSize=15.sp),cursorBrush=SolidColor(f.signal))
                    WheelBar("Salvar",::submit)
                }
            }
            "tools" -> WheelList(buildList {
                if(row?.smart==false) {
                    add(Option("Adicionar músicas"){ mode="add" })
                    if(tracks.isNotEmpty()) add(Option("Mover ou remover faixa"){ mode="choose" })
                    add(Option("Renomear"){ rename=name; mode="name" })
                    add(Option("Duplicar"){ model.save { duplicatePlaylist(name) } })
                }
                add(Option("Mais opções · janela completa"){ advanced=true })
                add(Option("Voltar às faixas"){ mode="songs" })
            })
            "add" -> {
                val available by produceState<List<Track>>(emptyList(),library,name) {
                    value=withContext(Dispatchers.Default) {
                        val ids=tracks.mapTo(hashSetOf()) { it.id }
                        (library.favorites+library.downloads+library.history+library.playlists.values.flatten())
                            .distinctBy { it.id }.filterNot { it.id in ids || it.id.startsWith("connect:") }
                    }
                }
                WheelList(available.map { song -> Option("+ "+song.title,song.artist,art=song.cover) {
                    model.save { addSongs(name,listOf(song)) }
                } },empty="Nenhuma outra música na biblioteca")
            }
            "choose" -> WheelList(tracks.map { t -> Option(t.title,t.artist,art=t.cover) { chosen=t.id; mode="item" } })
            "item" -> WheelList(listOf(Option(if(LocalRetroDeck.current!=null) "Mudar posição" else "Mover pela roda",tracks.getOrNull(index)?.title,enabled=index>=0){mode="move"},
                Option("Remover da playlist",enabled=index>=0){mode="remove"}))
            "remove" -> WheelList(listOf(Option("Cancelar",tracks.getOrNull(index)?.title){back()},
                Option("Confirmar remoção") { model.save { removeFromPlaylist(name,chosen) }; mode="songs" }))
            "move" -> if(index>=0) WheelMove(tracks,index,::back) { destination ->
                val ids=tracks.map { it.id }.toMutableList()
                ids.add(destination,ids.removeAt(index))
                model.save { reorder(name,ids) }
                mode="songs"
            } else WheelBar("Voltar",::back)
            else -> WheelList(buildList {
                add(Option(name,"Organizar playlist",4){mode="tools"})
                if(tracks.isNotEmpty()) add(Option("Tocar em ordem",trackCount(tracks.size),0){ model.playback.playAll(tracks) })
                tracks.forEachIndexed { i,song ->
                    add(Option(song.title,song.artist,art=song.cover,song=song,
                        more=if(row?.smart==false) ({ chosen=song.id; mode="item" }) else null) {
                        model.playback.playAll(tracks,i)
                    })
                }
            })
        }
    }
}

@Composable
internal fun WheelManageQueue(model: MusicViewModel, rows: List<com.andrewdebug.astraly.playback.QueueItem>) {
    var moving by remember(rows) { mutableIntStateOf(-1) }
    var remove by remember(rows) { mutableIntStateOf(-1) }
    WheelBack(moving>=0 || remove>=0) { moving=-1; remove=-1 }
    if(remove in rows.indices) WheelList(listOf(
        Option("Cancelar",rows[remove].track.title) { remove=-1 },
        Option("Remover da fila") {
            model.playback.remove(rows[remove].index)
            remove=-1
        }
    )) else if(moving>=0) WheelMove(rows.map { it.track },moving,{ moving=-1 }) { to ->
        model.moveUpcoming(moving,to,rows)
        moving=-1
    } else WheelList(rows.mapIndexed { i,item ->
        Option(item.track.title,"Mover · "+item.track.artist,art=item.track.cover,
            more={ remove=i }) { moving=i }
    },empty="Fila vazia")
}

@Composable
internal fun WheelDialog(close: ()->Unit,content: @Composable ()->Unit) {
    androidx.compose.ui.window.Dialog(close,properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalDisplay provides null,LocalRetroDeck provides null,LocalBottomSpace provides 0.dp) {
                Box(Modifier.fillMaxSize().discSafeBounds()) { content() }
            }
        }
    }
}

@Composable
internal fun WheelLab(model: MusicViewModel,state: com.andrewdebug.astraly.playback.PlaybackState,
                      song: Track,artwork: PlayerArtworkState) {
    val f=checkNotNull(LocalDisplay.current).face
    val options by model.visualizer.collectAsStateWithLifecycle(AudioLabSettings())
    val session by model.playback.telemetry.session.collectAsStateWithLifecycle()
    val context=androidx.compose.ui.platform.LocalContext.current
    var controls by remember { mutableStateOf(false) }
    if(controls) WheelDialog({ controls=false }) { AudioLab(model,state,song,artwork) { controls=false } }
    BindWheel({ n ->
        val next=LabStyle.entries[Math.floorMod(options.style.ordinal+n,LabStyle.entries.size)]
        model.save { editVisualizer { copy(style=next) } }
        true
    },{controls=true})
    val allowed=androidx.core.content.ContextCompat.checkSelfPermission(context,android.Manifest.permission.RECORD_AUDIO)==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    val lifecycle by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(1f),Alignment.Center) {
            if(!controls && allowed && session.id>0 && state.advancing && LocalTabVisible.current &&
                lifecycle==androidx.lifecycle.Lifecycle.State.RESUMED)
                LiveCanvas(session.id,options,f.signal,f.text)
            else if(!allowed && LocalRetroDeck.current!=null)
                WheelBar("Configurar visualizador") { controls=true }
            else Letter(f,if(!allowed) "Centro · permitir visualizador" else "Aguardando áudio",size=13)
        }
        WheelBar(options.style.label+" · Ajustar") { controls=true }
    }
}
