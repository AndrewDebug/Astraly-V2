package com.andrewdebug.astraly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.ui.RetroKind.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

private val retroSaver=Saver<RetroStyle,String>({ Json.encodeToString(it) },{ Json.decodeFromString<RetroStyle>(it).bounded() })

@Composable
internal fun RetroTile(kind: RetroKind,active: Boolean,open: ()->Unit) {
    val style=LocalShelves.current[kind.id]?.retro ?: RetroStyle()
    val k=remember(kind,style) { RetroKit(kind,style,false) }
    val shape=RoundedCornerShape(15.dp)
    Column(Modifier.fillMaxWidth().clip(shape).clickable(role=Role.Button,onClick=open)) {
        Column(Modifier.fillMaxWidth().then(vectorShell(k.body,k.edge,k.ink,style.pattern,34,105,kind.radius))
            .padding(10.dp).clearAndSetSemantics {}) {
            Letter(k.face,kind.code,size=11,ink=k.ink,strong=true)
            RetroMechanism(k,null,PlaybackState(),Modifier.fillMaxWidth().aspectRatio(1.42f))
            Row(Modifier.fillMaxWidth().height(12.dp),horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                repeat(5) { i -> Spacer(Modifier.weight(if(i==2) 1.42f else 1f).fillMaxHeight()
                    .background(if(i==2) k.accent else k.glass,RoundedCornerShape(3.dp))) }
            }
        }
        Text((if(active) "✓ " else "")+kind.title,Modifier.heightIn(min=48.dp).padding(7.dp),
            style=MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun PickRetro(label: String,choices: List<String>,selected: Int,select: (Int)->Unit) {
    Text(label,style=MaterialTheme.typography.labelLarge,modifier=Modifier.padding(top=10.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        choices.forEachIndexed { i,value -> FilterChip(i==selected,{select(i)},{Text(value)}) }
    }
}

@Composable
private fun RetroToggle(label: String,on: Boolean,toggle: (Boolean)->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f))
        Switch(on,toggle,Modifier.semantics { contentDescription=label })
    }
}

@Composable
internal fun RetroStudio(model: MusicViewModel,kind: RetroKind,portrait: Track?,close: ()->Unit) {
    val shelf=LocalShelves.current[kind.id] ?: StudioShelf()
    var draft by rememberSaveable(kind,stateSaver=retroSaver) { mutableStateOf(shelf.retro ?: RetroStyle()) }
    val state by model.playback.state.collectAsStateWithLifecycle()
    val active=model.interfaceId==kind.id
    var large by rememberSaveable { mutableStateOf(false) }
    Dialog(close,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(horizontal=14.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                ReturnStrip("Retro Studio · "+kind.title,close)
                BoxWithConstraints(Modifier.fillMaxWidth().weight(if(large) 1f else .51f),Alignment.Center) {
                    val density=LocalDensity.current
                    val scale=minOf(maxWidth/344.dp,maxHeight/550.dp).coerceIn(.1f,1.35f)
                    CompositionLocalProvider(LocalDensity provides Density(density.density*scale,1f),
                        LocalStudioMotion provides true,LocalDisplay provides null) {
                        val motion=retroMotion()
                        val kit=remember(kind,draft,motion) { RetroKit(kind,draft,motion) }
                        val sample=if(state.current==null) PlaybackState(current=portrait,duration=portrait?.durationMs ?: 0) else state
                        Box(Modifier.size(344.dp,550.dp)) {
                            RetroConsole(kit,model,sample,null,WheelPage.HOME,{}) { RetroPlayer(kit,model,sample,null) }
                        }
                    }
                }
                if(!large) Column(Modifier.fillMaxWidth().weight(.49f).verticalScroll(rememberScrollState())) {
                    PickRetro("Acabamento",listOf("Original","Grafite","Marfim","Oceano"),draft.finish) { draft=draft.copy(finish=it) }
                    PickRetro("Destaque",listOf("Original","Âmbar","Menta","Coral","Gelo","Lilás","Creme"),draft.color) { draft=draft.copy(color=it) }
                    PickRetro("Display",listOf("Original","Preto","Papel","Petróleo"),draft.screen) { draft=draft.copy(screen=it) }
                    PickRetro("Textura",listOf("Lisa","Carbono","Grade","Diagonal","Pontos","Losangos"),draft.pattern) { draft=draft.copy(pattern=it) }
                    PickRetro("Teclas",listOf("Originais","Retas","Ovais"),draft.keys) { draft=draft.copy(keys=it) }
                    Text("Iluminação · ${draft.light}%")
                    Slider(draft.light.toFloat(),{ draft=draft.copy(light=it.roundToInt()) },valueRange=0f..100f)
                    val speeds=listOf(0,50,75,100,125,150)
                    PickRetro("Movimento",listOf("Desligado","50%","75%","100%","125%","150%"),speeds.indexOf(draft.speed)) {
                        draft=draft.copy(speed=speeds[it])
                    }
                    RetroToggle("Resposta háptica",draft.feedback) { draft=draft.copy(feedback=it) }
                    if(kind==TAPE) RetroToggle("Lados A e B",draft.sides) { draft=draft.copy(sides=it) }
                    if(kind==CRT) RetroToggle("Linhas de varredura",draft.scanlines) { draft=draft.copy(scanlines=it) }
                    if(kind in setOf(CRT,RACK,REELS)) RetroToggle("Medidor e visualização",draft.meters) { draft=draft.copy(meters=it) }
                    TextButton({ draft=RetroStyle() }) { Text("Restaurar este aparelho") }
                }
                Row(Modifier.fillMaxWidth().padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
                    TextButton({ large=!large }) { Text(if(large) "Ajustar" else "Ampliar") }
                    Button({
                        val updated=shelf.copy(retro=draft.bounded())
                        model.save {
                            saveStudio(kind.id,updated)
                            if(!active) model.selectInterface(kind.id)
                        }
                        close()
                    },Modifier.weight(1f)) { Text(if(active) "Salvar" else "Aplicar interface") }
                }
            }
        }
    }
}
