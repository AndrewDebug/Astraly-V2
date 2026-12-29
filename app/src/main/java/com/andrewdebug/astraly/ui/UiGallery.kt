package com.andrewdebug.astraly.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.compose.rememberNavController
import com.andrewdebug.astraly.playback.PlaybackState
import kotlinx.coroutines.*
import java.util.UUID

private data class InstalledUi(val id: String,val name: String,val version: String?,val backup:Boolean)
private data class UiReview(val doc: UiDocument,val installed: Boolean,val restoring:Boolean=false)

@Composable
internal fun UiGallery(model:MusicViewModel,initial:String,close:()->Unit) {
    Dialog(close,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        Surface(Modifier.fillMaxSize()) { UiManager(model,initial,close) }
    }
}

@Composable
private fun UiManager(model: MusicViewModel,initial:String,close: ()->Unit) {
    val context=LocalContext.current.applicationContext
    val files=remember(context) { UiPackages(context) }
    val scope=rememberCoroutineScope()
    var installed by remember { mutableStateOf(emptyList<InstalledUi>()) }
    var review by remember { mutableStateOf<UiReview?>(null) }
    var remove by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    val active=model.interfaceId
    fun apply(doc: UiDocument) {
        model.selectInterface(doc.pack.key+":"+UUID.randomUUID())
        close()
    }
    suspend fun refresh() {
        installed=withContext(Dispatchers.IO) {
            files.library.ids().map { id ->
                try {
                    val meta=files.library.load(id).manifest
                    InstalledUi(id,meta.name,meta.version,files.library.hasPrevious(id))
                } catch(e: CancellationException) { throw e }
                catch(_: Exception) { InstalledUi(id,id,null,files.library.hasPrevious(id)) }
            }
        }
        loaded=true
    }
    fun runJob(operation: suspend ()->Unit) {
        if(busy) return
        busy=true
        status=""
        scope.launch {
            try { operation() }
            catch(e: CancellationException) { throw e }
            catch(_: Exception) { status="Falha na operação. Confira o formato v1, os recursos, as permissões e o espaço disponível." }
            finally { busy=false }
        }
    }
    LaunchedEffect(files,initial) {
        runJob {
            refresh()
            if(initial.isNotEmpty()) review=UiReview(withContext(Dispatchers.IO) { files.load(initial) },true)
        }
    }
    fun inspect(existing: Boolean=false,load: ()->UiDocument) {
        runJob { review=UiReview(withContext(Dispatchers.IO) { load() },existing) }
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) inspect { files.readUri(uri) }
    }
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val doc=review?.doc
        if(uri!=null && doc!=null) runJob {
            withContext(Dispatchers.IO) { files.export(uri,doc) }
            status="Interface exportada"
        }
    }
    fun back() {
        if(busy) return
        if(review!=null) { review=null; status="" } else close()
    }
    BackHandler { back() }
    val current=review
    val scroll=key(current?.doc?.pack?.key,current?.restoring) { rememberScrollState() }
    Column(Modifier.fillMaxSize().discSafeBounds().padding(horizontal=16.dp)) {
        ReturnStrip(if(current==null) "Minhas interfaces" else "Prévia",::back)
        if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if(status.isNotBlank()) Text(status,Modifier.padding(vertical=8.dp))
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            if(current==null) {
                Button({ picker.launch(arrayOf("*/*")) },enabled=loaded && !busy) { Text("Importar .astralyui") }
                Text("Instaladas",style=MaterialTheme.typography.titleLarge)
                if(loaded && installed.isEmpty()) Text("Nenhuma interface importada.")
                installed.forEach { item ->
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        TextButton({ inspect(true) { files.load(item.id) } },Modifier.weight(1f),enabled=!busy) {
                            Text((if(packId(active)==item.id) "✓ " else "")+item.name+" · "+(item.version ?: "Indisponível"))
                        }
                        TextButton({ remove=item.id },enabled=!busy) { Text("Remover") }
                    }
                    if(item.backup) TextButton({
                        runJob {
                            review=UiReview(withContext(Dispatchers.IO) { files.previous(item.id) },false,true)
                        }
                    },enabled=!busy) { Text("Ver versão anterior de "+item.name) }
                }
                Text("Exemplos",style=MaterialTheme.typography.titleLarge)
                listOf("aurora" to "Aurora · painéis","orbita" to "Órbita · roda e menus").forEach { (id,name) ->
                    OutlinedButton({ inspect { files.demo(id) } },enabled=!busy) { Text(name) }
                }
                Text("A exportação inclui apenas o pacote declarativo. As interfaces nativas permanecem no aplicativo.")
            } else {
                val doc=current.doc
                val m=doc.pack.manifest
                val old=installed.find { it.id==m.id }
                Text(m.name,style=MaterialTheme.typography.headlineMedium)
                Text(m.author+" · "+m.version+" · "+m.category)
                Text(m.description)
                Text(m.id+" · Engine "+m.minEngine,style=MaterialTheme.typography.labelMedium)
                if(m.requires.isNotEmpty()) Text(m.requires.joinToString(" · "))
                PackagePreview(model,doc)
                if(!current.installed && old!=null)
                    Text("O identificador já existe. Atualizar substituirá "+old.name+" ("+(old.version ?: "—")+").")
                if(current.installed) {
                    Button({ apply(doc) },enabled=!busy) { Text("Aplicar interface") }
                } else {
                    val update=old!=null
                    val label=if(current.restoring) "Restaurar" else if(update) "Atualizar" else "Instalar"
                    fun install(activate: Boolean) {
                        runJob {
                            withContext(Dispatchers.IO) { files.library.install(doc.pack,update) }
                            refresh()
                            if(activate) apply(doc)
                            else { review=null; status="Interface salva" }
                        }
                    }
                    Button({ install(true) },enabled=!busy) { Text("$label e aplicar") }
                    if(packId(active)!=m.id) TextButton({ install(false) },enabled=!busy) { Text(label) }
                }
                OutlinedButton({ export.launch(m.id+".astralyui") },enabled=!busy) { Text("Exportar .astralyui") }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
    remove?.let { id ->
        AlertDialog(onDismissRequest={ remove=null },title={ Text("Remover interface?") },
            text={ Text("Somente o pacote $id será removido. Se estiver ativo, o Astraly voltará à Nebula.") },
            confirmButton={ TextButton({
                remove=null
                runJob {
                    withContext(Dispatchers.IO) { files.library.remove(id) }
                    model.save { editNostalgia { forget("pack:"+id) } }
                    if(packId(model.interfaceId)==id) model.selectInterface(Identity.NEBULA.id)
                    refresh()
                }
            }) { Text("Remover") } },
            dismissButton={ TextButton({ remove=null }) { Text("Cancelar") } })
    }
}

@Composable
private fun PackagePreview(model: MusicViewModel,doc: UiDocument) {
    val face=remember(doc) { Face(doc.kind,doc.style,false) }
    val preview=doc.pack.manifest.preview?.let { doc.images[it] }
    var poster by remember(doc) { mutableStateOf(false) }
    if(preview!=null) TextButton({ poster=!poster }) {
        Text(if(poster) "Ver layout real" else "Ver imagem do autor")
    }
    Box(Modifier.fillMaxWidth().height(356.dp).clip(RoundedCornerShape(16.dp)).background(face.glass)
        .clearAndSetSemantics { },Alignment.Center) {
        if(preview!=null && poster) Image(preview,null,Modifier.fillMaxSize())
        else {
            val dial=DialActions(Unit,{ false },{},{},{ false })
            val routes=WheelNav(rememberNavController(),doc.kind) {}
            val session=UiSession(doc,model,PlaybackState(),routes,face,dial,null,{}, {},preview=true)
            val density=androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(LocalDisplay provides Display(face,remember { Selector() },"preview",null),
                androidx.compose.ui.platform.LocalDensity provides Density(density.density*.65f,1f)) {
                UiTree(session,doc.pack.pages.getValue(doc.pack.navigation.start),Modifier.fillMaxSize())
            }
        }
    }
}
