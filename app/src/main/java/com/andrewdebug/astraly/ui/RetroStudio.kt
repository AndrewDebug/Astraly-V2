package com.andrewdebug.astraly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.text.style.TextOverflow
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

// The small facsimile uses the entire player at a fixed reference density.
// Its measured parent owns clipping and touch. Labels outside retain system scale.
@Composable
internal fun RetroPreview(model: MusicViewModel,kit: RetroKit,state: PlaybackState,modifier: Modifier) {
    BoxWithConstraints(modifier.clipToBounds().clearAndSetSemantics {},Alignment.Center) {
        val factor=minOf(maxWidth/384.dp,maxHeight/856.dp)
        if(factor>0f) {
            val density=LocalDensity.current.density*factor
            CompositionLocalProvider(LocalDensity provides Density(density,1f),
                LocalStudioMotion provides true,LocalDisplay provides null) {
                Box(Modifier.size(384.dp,856.dp).clipToBounds()) {
                    val deck=retroDeck(kit,model,state,null)
                    deck.Navigation(DeckKey.HOME,"",{}) { deck.Surface() }
                }
            }
        }
    }
}

@Composable
internal fun RetroTile(model: MusicViewModel,kind: RetroKind,portrait: Track?,active: Boolean,open: ()->Unit) {
    val style=LocalShelves.current[kind.id]?.retro ?: RetroStyle()
    val kit=remember(kind,style) { RetroKit(kind,style,false,true) }
    val live by model.playback.state.collectAsStateWithLifecycle()
    val state=if(live.current!=null) live else PlaybackState(current=portrait,duration=portrait?.durationMs ?: 0)
    val shape=RoundedCornerShape(16.dp)
    val c=MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clip(shape).background(c.surfaceContainer)
        .border(1.dp,if(active) c.primary else c.outlineVariant,shape)
        .clickable(role=Role.Button,onClickLabel="Abrir no Retro Studio",onClick=open)) {
        RetroPreview(model,kit,state,Modifier.fillMaxWidth().aspectRatio(.51f).background(Color(0xff0b0c10)))
        Row(Modifier.fillMaxWidth().heightIn(min=56.dp).padding(horizontal=10.dp,vertical=7.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
            Text(kind.title,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
            if(active) Icon(Icons.Rounded.CheckCircle,"Em uso",Modifier.size(18.dp),tint=c.primary)
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun PickRetro(label: String,choices: List<String>,selected: Int,
                      swatches: List<Color> = emptyList(),select: (Int)->Unit) {
    val colors=MaterialTheme.colorScheme
    Text(label,style=MaterialTheme.typography.titleSmall,modifier=Modifier.padding(top=13.dp,bottom=4.dp))
    // Wrap choices at larger font sizes. All options remain in the same vertical scroll.
    FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        choices.forEachIndexed { index,value ->
            val active=index==selected
            val shape=RoundedCornerShape(11.dp)
            val ink=if(active) colors.onPrimaryContainer else colors.onSurface
            Row(Modifier.heightIn(min=48.dp).selectable(active,role=Role.RadioButton) { select(index) }
                .padding(vertical=4.dp).background(if(active) colors.primaryContainer else colors.surfaceContainer,shape)
                .border(1.dp,if(active) colors.primary else colors.outlineVariant,shape)
                .padding(horizontal=11.dp,vertical=8.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                swatches.getOrNull(index)?.let { color ->
                    Spacer(Modifier.size(16.dp).background(color,CircleShape).border(1.dp,ink.copy(.34f),CircleShape))
                }
                Text(value,style=MaterialTheme.typography.labelLarge,color=ink)
            }
        }
    }
}

@Composable
private fun RetroToggle(label: String,on: Boolean,toggle: (Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable(role=Role.Switch) { toggle(!on) }
        .semantics(mergeDescendants=true) { stateDescription=if(on) "Ativado" else "Desativado" },
        verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f).padding(end=8.dp))
        Switch(on,null)
    }
}

@Composable
private fun RetroSettings(kind: RetroKind,draft: RetroStyle,change: (RetroStyle)->Unit) {
    val colors=remember(kind) { List(4) { RetroKit(kind,RetroStyle(finish=it),false,true).body } }
    val displays=remember(kind) { List(4) { RetroKit(kind,RetroStyle(screen=it),false,true).glass } }
    val accents=remember(kind) { (listOf(RetroKit(kind,RetroStyle(),false,true).palette.accent)+retroColors).map { Color(it) } }
    PickRetro("Acabamento",listOf("Original","Grafite","Marfim","Oceano"),draft.finish,colors) { change(draft.copy(finish=it)) }
    PickRetro("Destaque",listOf("Original","Âmbar","Menta","Coral","Gelo","Lilás","Creme"),draft.color,accents) { change(draft.copy(color=it)) }
    PickRetro("Display",listOf("Original","Preto","Papel","Petróleo"),draft.screen,displays) { change(draft.copy(screen=it)) }
    PickRetro("Textura",listOf("Lisa","Carbono","Grade","Diagonal","Pontos","Losangos"),draft.pattern) { change(draft.copy(pattern=it)) }
    PickRetro("Teclas",listOf("Originais","Retas","Ovais"),draft.keys) { change(draft.copy(keys=it)) }
    Text("Iluminação · ${draft.light}%",Modifier.padding(top=14.dp),style=MaterialTheme.typography.titleSmall)
    Slider(draft.light.toFloat(),{ change(draft.copy(light=it.roundToInt())) },
        Modifier.semantics { contentDescription="Iluminação" },valueRange=0f..100f)
    HorizontalDivider()
    val speeds=listOf(0,50,75,100,125,150)
    PickRetro("Movimento",listOf("Desligado","50%","75%","100%","125%","150%"),speeds.indexOf(draft.speed)) {
        change(draft.copy(speed=speeds[it]))
    }
    RetroToggle("Resposta háptica",draft.feedback) { change(draft.copy(feedback=it)) }
    if(kind==TAPE) RetroToggle("Lados A e B",draft.sides) { change(draft.copy(sides=it)) }
    if(kind==CRT) RetroToggle("Linhas de varredura",draft.scanlines) { change(draft.copy(scanlines=it)) }
    RetroToggle("Medidor e visualização",draft.meters) { change(draft.copy(meters=it)) }
    TextButton({ change(RetroStyle()) },Modifier.fillMaxWidth()) { Text("Restaurar este aparelho") }
}

@Composable
internal fun RetroStudio(model: MusicViewModel,kind: RetroKind,portrait: Track?,close: ()->Unit) {
    val shelf=LocalShelves.current[kind.id] ?: StudioShelf()
    var draft by rememberSaveable(kind,stateSaver=retroSaver) { mutableStateOf(shelf.retro ?: RetroStyle()) }
    val state by model.playback.state.collectAsStateWithLifecycle()
    val sample=if(state.current==null) PlaybackState(current=portrait,duration=portrait?.durationMs ?: 0) else state
    val active=model.interfaceId==kind.id
    var large by rememberSaveable { mutableStateOf(false) }
    val scroll=rememberScrollState()
    Dialog(close,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        Surface(Modifier.fillMaxSize()) {
            val motion=nostalgiaMotion()
            val kit=remember(kind,draft,motion) { RetroKit(kind,draft,motion,true) }
            Column(Modifier.fillMaxSize().discSafeBounds().padding(horizontal=14.dp),
                horizontalAlignment=Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().heightIn(min=52.dp),verticalAlignment=Alignment.CenterVertically) {
                    IconButton(close) { Icon(Icons.Rounded.Close,"Fechar Retro Studio") }
                    Column(Modifier.weight(1f).padding(horizontal=5.dp)) {
                        Text("Retro Studio",style=MaterialTheme.typography.labelMedium,
                            color=MaterialTheme.colorScheme.primary,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text(kind.title,style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                    IconButton({ large=!large }) {
                        Icon(if(large) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                            if(large) "Voltar aos ajustes" else "Ampliar prévia")
                    }
                }
                // Only the middle pane flexes. Neither scaled content nor the scroller
                // is allowed to draw over the fixed, safe-area action below.
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                    val preview: @Composable (Modifier)->Unit = { m ->
                        RetroPreview(model,kit,sample,m.clip(RoundedCornerShape(16.dp)).background(Color(0xff0b0c10)))
                    }
                    val settings: @Composable (Modifier)->Unit = { m ->
                        Column(m.clipToBounds().verticalScroll(scroll).padding(bottom=14.dp)) {
                            RetroSettings(kind,draft) { draft=it }
                        }
                    }
                    when {
                        large -> preview(Modifier.fillMaxSize())
                        maxWidth>=580.dp || maxWidth>maxHeight -> Row(Modifier.fillMaxSize(),
                            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            preview(Modifier.weight(.41f).fillMaxHeight())
                            settings(Modifier.weight(.59f).fillMaxHeight())
                        }
                        else -> Column(Modifier.fillMaxSize()) {
                            preview(Modifier.fillMaxWidth().weight(.46f))
                            settings(Modifier.fillMaxWidth().weight(.54f))
                        }
                    }
                }
                Button({
                    val updated=shelf.copy(retro=draft.bounded())
                    model.save {
                        saveStudio(kind.id,updated)
                        if(!active) model.selectInterface(kind.id)
                    }
                    close()
                },Modifier.widthIn(max=540.dp).fillMaxWidth().padding(top=8.dp).heightIn(min=52.dp)) {
                    Text(if(active) "Salvar" else "Aplicar interface")
                }
            }
        }
    }
}
