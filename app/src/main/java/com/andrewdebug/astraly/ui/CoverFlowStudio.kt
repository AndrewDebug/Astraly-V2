package com.andrewdebug.astraly.ui

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.andrewdebug.astraly.data.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

@Composable
internal fun rememberFlowStyle(): MutableState<FlowStyle> {
    val context=LocalContext.current.applicationContext
    val store=remember(context) { context.getSharedPreferences("cover_flow",Context.MODE_PRIVATE) }
    val style=remember(store) {
        mutableStateOf(try { Json.decodeFromString<FlowStyle>(store.getString("style","{}") ?: "{}").safe() }
            catch(_: IllegalArgumentException) { FlowStyle() })
    }
    LaunchedEffect(style.value) { store.edit().putString("style",Json.encodeToString(style.value)).apply() }
    return style
}

@Composable
internal fun CoverFlowStudio(style: FlowStyle,albums: List<DiscRecord>,vault: DiscVault,index: Int,
                             close: ()->Unit, save: (FlowStyle)->Unit) {
    var draft by remember { mutableStateOf(style) }
    var selected by remember { mutableIntStateOf(index) }
    Dialog(close,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().discSafeBounds().padding(horizontal=16.dp)) {
                ReturnStrip("Cover Flow Studio",close)
                Box(Modifier.fillMaxWidth().weight(1f).clipToBounds(),Alignment.Center) {
                    if(albums.isNotEmpty()) FlowStage(albums,vault,draft,selected,{selected=it},{},Modifier.fillMaxSize(),true)
                    else Text("Adicione um álbum para ver a prévia")
                }
                Column(Modifier.fillMaxWidth().weight(1.2f).clipToBounds().verticalScroll(rememberScrollState())) {
                    @Composable fun adjust(title: String,value: Int,min: Int,max: Int,set: (Int)->Unit) {
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                            Text(title,Modifier.weight(1f)); Text(value.toString(),color=MaterialTheme.colorScheme.primary)
                        }
                        Slider(value.toFloat(),{ set(it.roundToInt()) },modifier=Modifier.semantics { contentDescription=title },valueRange=min.toFloat()..max.toFloat())
                    }
                    adjust("Tamanho · %",draft.size,38,86) { draft=draft.copy(size=it) }
                    adjust("Perspectiva · °",draft.angle,0,72) { draft=draft.copy(angle=it) }
                    adjust("Distância",draft.spacing,35,85) { draft=draft.copy(spacing=it) }
                    adjust("Reflexo · %",draft.reflection,0,35) { draft=draft.copy(reflection=it) }
                    adjust("Profundidade",draft.depth,0,50) { draft=draft.copy(depth=it) }
                    adjust("Transição · ms",draft.speed,100,550) { draft=draft.copy(speed=it) }
                    adjust("Sensibilidade",draft.sensitivity,60,175) { draft=draft.copy(sensitivity=it) }
                    adjust("Capas por lado",draft.density,1,4) { draft=draft.copy(density=it) }
                    TextButton({ draft=draft.copy(background=(draft.background+1)%4) }) {
                        Text("Fundo · "+listOf("Interface","Preto","Papel","Índigo")[draft.background])
                    }
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("Resposta háptica",Modifier.weight(1f))
                        Switch(draft.feedback,{ draft=draft.copy(feedback=it) },Modifier.semantics { contentDescription="Resposta háptica" })
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical=6.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                    TextButton({ draft=FlowStyle() },Modifier.weight(1f)) { Text("Padrão") }
                    Button({ save(draft) },Modifier.weight(1f)) { Text("Aplicar") }
                }
            }
        }
    }
}
