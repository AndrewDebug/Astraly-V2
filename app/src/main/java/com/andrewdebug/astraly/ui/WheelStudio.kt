package com.andrewdebug.astraly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.ui.WheelPage.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString

private val wheelSaver = Saver<WheelStyle,String>({ Json.encodeToString(it) },{ Json.decodeFromString<WheelStyle>(it).bounded() })

@Composable
internal fun WheelTile(k: WheelKind,song: Track?,active: Boolean,open: () -> Unit) {
    val style = LocalShelves.current[k.id]?.wheel ?: k.defaults
    val face = remember(k,style) { Face(k,style,false) }
    Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable(role=Role.Button,onClick=open)) {
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(.65f).background(Color(0xff0c0c11))
            .clearAndSetSemantics {}) {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density*(maxWidth/355.dp),1f)) {
                WheelPreview(face,PlaybackState(current=song),false,false)
            }
            // Thumbnails are not nested gesture targets. Keep scrolling with the gallery.
            Box(Modifier.matchParentSize().clickable(onClick=open))
        }
        Text((if(active) "✓ " else "")+k.title,Modifier.heightIn(min=48.dp).padding(7.dp),
            style=MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun WheelPreview(f: Face,state: PlaybackState,interactive: Boolean,player: Boolean) {
    val selector = remember { Selector() }
    var p by remember(player) { mutableStateOf(if(player) NOW else HOME) }
    fun visit(dest: WheelPage) {
        if(interactive) p = when(dest) {
            MUSIC -> MUSIC
            NOW -> NOW
            else -> dest
        }
    }
    val dial = DialActions(p,{ interactive && it in listOf(DialKey.CENTER,DialKey.MENU) },{ key ->
        when(key) {
            DialKey.MENU -> p=HOME
            DialKey.CENTER -> if(p==NOW) p=HOME else selector[p]?.confirm?.invoke()
            else -> Unit
        }
    },{ p=HOME },{ n -> interactive && selector[p]?.turn?.invoke(n)==true })
    WheelFace(f,dial,state.playing,preview=true) {
        CompositionLocalProvider(LocalDisplay provides Display(f,selector,p,state.current)) {
            Column {
                DisplayBar(f,p.title,p==HOME,state,{ p=HOME },{ visit(NOW) },preview=true)
                key(p) {
                    if(p==NOW) {
                        val song = state.current
                        if(song==null) WheelList(emptyList(),empty="Escolha uma faixa para visualizar o player")
                        else WheelPlayer(f,state,song,null,remember { Scrub() },::visit)
                    } else if(p==HOME || p==MUSIC) WheelList(directoryOptions(p,f,state,::visit),true)
                    else WheelList(listOf(Option(p.title,"Prévia · voltar ao menu",p.icon){ p=HOME }))
                }
            }
        }
    }
}

private val pigments = listOf("Original" to 0L,"Grafite" to 0xff252732,"Gelo" to 0xffc3ebf8,
    "Pérola" to 0xfff1eee7,"Preto" to 0xff090b0e,"Rubi" to 0xffcf0023,"Íris" to 0xffb39afb,
    "Âmbar" to 0xffffbc57,"Jade" to 0xff84e8ae,"Azul" to 0xff235dbb,"Ardósia" to 0xff586074)

@Composable
private fun Swatches(label: String, value: Int, change: (Int)->Unit) {
    Text(label,Modifier.padding(start=14.dp,top=9.dp),style=MaterialTheme.typography.titleMedium)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=6.dp)) {
        pigments.forEach { (name,code) ->
            val active = code.toInt()==value
            val color = if(code==0L) MaterialTheme.colorScheme.surfaceContainerHigh else Color(code)
            Box(Modifier.size(48.dp).semantics { selected=active; contentDescription=name }
                .clickable(role=Role.RadioButton){ change(code.toInt()) },Alignment.Center) {
                Box(Modifier.size(33.dp).background(color,CircleShape)
                    .border(if(active) 2.dp else 1.dp,if(active) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant,CircleShape),Alignment.Center) {
                    Text(if(active) "✓" else if(code==0L) "↺" else "",color=contrast(color))
                }
            }
        }
    }
}

@Composable
private fun Gauge(name: String,value: Int,range: ClosedFloatingPointRange<Float>,change: (Int)->Unit) {
    Column(Modifier.padding(horizontal=15.dp)) {
        Text("$name  $value%",style=MaterialTheme.typography.labelLarge)
        Slider(value.toFloat(),{ change(it.toInt()) },Modifier.semantics { contentDescription=name },valueRange=range)
    }
}

@Composable
private fun Choice(label: String,labels: List<String>,index: Int,select: (Int)->Unit) {
    Text(label,Modifier.padding(start=14.dp,top=9.dp),style=MaterialTheme.typography.titleMedium)
    StudioChoices(labels,index,select=select)
}

@Composable
internal fun WheelStudio(model: MusicViewModel, kind: WheelKind, track: Track?, close: ()->Unit) {
    val shelf = LocalShelves.current[kind.id] ?: StudioShelf()
    var draft by rememberSaveable(kind,stateSaver=wheelSaver){ mutableStateOf(shelf.wheel ?: kind.defaults) }
    val state by model.playback.state.collectAsStateWithLifecycle()
    val library by model.library.collectAsStateWithLifecycle()
    val song = state.current ?: track ?: library.history.firstOrNull() ?: library.downloads.firstOrNull()
    var player by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val controls: @Composable ()->Unit = {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Choice("Prévia interativa",listOf("Menu","Player"),if(player) 1 else 0){ player=it==1 }
            if(kind==WheelKind.SILVER) Choice("Paleta Classic",listOf("Silver","Space Gray"),
                if(draft.spaceGray) 1 else 0) { draft=draft.copy(spaceGray=it==1) }
            Choice("Menu no display",listOf("Do modelo","Dividido","Largura total"),draft.menuMode){
                draft=draft.copy(menuMode=it)
            }
            Swatches("Carcaça",draft.body){ draft=draft.copy(body=it) }
            Swatches("Roda",draft.dial){ draft=draft.copy(dial=it) }
            Swatches("Display",draft.glass){ draft=draft.copy(glass=it) }
            Swatches("Destaque",draft.accent){ draft=draft.copy(accent=it) }
            Choice("Tipografia",listOf("Original","Sem serifa","Mono","Serifa"),draft.type){ draft=draft.copy(type=it) }
            Choice("Textura",listOf("Lisa","Carbono","Microquadriculada","Diagonal","Microperfurada","Losangos"),
                draft.pattern){ draft=draft.copy(pattern=it) }
            if(draft.pattern!=0) {
                Swatches("Cor do padrão",draft.ink){ draft=draft.copy(ink=it) }
                Gauge("Intensidade",draft.intensity,0f..100f){ draft=draft.copy(intensity=it) }
                Gauge("Escala",draft.pitch,60f..180f){ draft=draft.copy(pitch=it) }
            }
            Gauge("Sensibilidade da roda",draft.sensitivity,50f..180f){ draft=draft.copy(sensitivity=it) }
            val toggle = listOf("Desativado","Ativado")
            Choice("Aceleração",toggle,if(draft.accelerate) 1 else 0){ draft=draft.copy(accelerate=it==1) }
            Choice("Feedback háptico",toggle,if(draft.feedback) 1 else 0){ draft=draft.copy(feedback=it==1) }
            Choice("Animações",toggle,if(draft.animate) 1 else 0){ draft=draft.copy(animate=it==1) }
            if(kind==WheelKind.LCD) Choice("Capa monocromática",toggle,if(draft.lcdCover) 1 else 0){
                draft=draft.copy(lcdCover=it==1)
            }
            if(kind==WheelKind.MOD) {
                Choice("Módulos",listOf("Lado a lado","Capa ampla","Texto"),draft.layout){ draft=draft.copy(layout=it) }
                Choice("Densidade",listOf("Ampla","Normal","Compacta"),draft.density){ draft=draft.copy(density=it) }
                Choice("Atalho principal",shortcuts.map { it.title },draft.shortcut){ draft=draft.copy(shortcut=it) }
                Choice("Painel de áudio",toggle,if(draft.technical) 1 else 0){ draft=draft.copy(technical=it==1) }
            }
            Text("Restaurar "+kind.title,Modifier.fillMaxWidth().clickable(role=Role.Button){ draft=kind.defaults }
                .padding(17.dp),color=MaterialTheme.colorScheme.primary)
        }
    }
    Dialog(close,DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        Surface(Modifier.fillMaxSize()) {
            val motion = nostalgiaMotion()
            val f = remember(kind,draft,motion){ Face(kind,draft,motion) }
            val preview: @Composable ()->Unit = {
                Box(Modifier.fillMaxSize().clipToBounds()) {
                    WheelPreview(f,if(state.current==null) PlaybackState(current=song) else state,true,player)
                }
            }
            Column(Modifier.fillMaxSize().discSafeBounds()) {
                ReturnStrip(kind.title,close)
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
                    if(expanded) preview()
                    else if(maxWidth>=520.dp && maxWidth>maxHeight) Row {
                        Box(Modifier.weight(1f)) { preview() }
                        Box(Modifier.weight(1f).clipToBounds()) { controls() }
                    } else Column {
                        Box(Modifier.fillMaxWidth().weight(1.5f)) { preview() }
                        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) { controls() }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(if(expanded) "Ajustar" else "Ampliar",Modifier.clickable(role=Role.Button){ expanded=!expanded }
                        .heightIn(min=48.dp).padding(12.dp))
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(13.dp)).background(f.accent)
                        .clickable(role=Role.Button){
                            val revision = shelf.copy(wheel=draft)
                            model.save {
                                saveStudio(kind.id,revision)
                                if(model.interfaceId!=kind.id) model.selectInterface(kind.id)
                            }
                            close()
                        }.heightIn(min=50.dp).padding(9.dp),Alignment.Center) {
                        Text(if(model.interfaceId==kind.id) "Salvar" else "Aplicar "+kind.title,color=contrast(f.accent))
                    }
                }
            }
        }
    }
}
