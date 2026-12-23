package com.andrewdebug.astraly.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.graphics.Insets
import androidx.compose.ui.unit.dp
import com.andrewdebug.astraly.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*

// Full-window dialogs own their own edges. Padding values read the full insets even
// if the launcher (or a Compose parent) has consumed its copy of the navigation bar.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun discInsets(): WindowInsets {
    val view = LocalView.current
    val context = LocalContext.current
    // Some dialog decor views dispatch already-consumed bar insets to Compose.
    // Read the stable system footprint on both roots, taking the max, never the sum.
    val host = remember(context) {
        var owner = context
        while (owner is android.content.ContextWrapper && owner !is android.app.Activity)
            owner = owner.baseContext
        (owner as? android.app.Activity)?.window?.decorView
    }
    var bars by remember(view,host) { mutableStateOf(Insets.NONE) }
    DisposableEffect(view,host) {
        fun footprint(root: android.view.View?) = root?.let { ViewCompat.getRootWindowInsets(it) }
            ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout()) ?: Insets.NONE
        fun update() { bars = Insets.max(footprint(view),footprint(host)) }
        val listener = android.view.ViewTreeObserver.OnGlobalLayoutListener { update() }
        view.viewTreeObserver.addOnGlobalLayoutListener(listener)
        update()
        onDispose { view.viewTreeObserver.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(listener) }
    }
    return WindowInsets(bars.left,bars.top,bars.right,bars.bottom)
        .union(WindowInsets.safeDrawing).union(WindowInsets.navigationBarsIgnoringVisibility)
        .union(WindowInsets.mandatorySystemGestures).union(WindowInsets.ime)
}

@Composable
internal fun Modifier.discSafeBounds(): Modifier {
    val edges = discInsets().asPaddingValues()
    return padding(edges).consumeWindowInsets(edges).padding(bottom=12.dp)
}

// Share discovery during player / sleeve handoff. A brief grace period
// avoids aborting an in-flight manifest each time a dialog takes focus.
internal class SleeveTask {
    var message by mutableStateOf<String?>(null)
    var alternatives by mutableStateOf(emptyList<DiscEdition>())
    var readers = 0
    var job: Job? = null
    var retire: Job? = null
}

@Composable
internal fun locatePressing(desk: DiscDesk?, record: DiscRecord, vault: DiscVault,
    enabled: Boolean = true, run: Int = 0, failedBacks: Set<String> = emptySet(),
    refresh: (String) -> Unit = {}): String? {
    val context = LocalContext.current.applicationContext
    val reference = record.reference() ?: return null
    if (desk == null || !enabled || !LocalTabVisible.current) return null
    val id = record.key
    val saved = vault.selections[id]
    val trace = remember(id) { ArtTrace.album(id) }
    val task = remember(desk,id) { desk.lookups.getOrPut(id) { SleeveTask() } }
    val scope = desk.model.viewModelScope
    DisposableEffect(task) {
        task.retire?.cancel()
        task.readers++
        onDispose {
            if (--task.readers==0) task.retire = scope.launch {
                delay(5000)
                if (task.readers==0) {
                    task.job?.cancel()
                    desk.lookups.remove(id,task)
                }
            }
        }
    }
    val visible = id !in vault.personal && id !in vault.manualOnly &&
        vault.photographs[record.photoKey(null)].isNullOrEmpty()
    val force = run > 0 && failedBacks.isEmpty()
    val pinned = saved != null && (id !in vault.automatic ||
        !vault.photographs[record.photoKey(saved)].isNullOrEmpty() ||
        !vault.additions[record.photoKey(saved)].isNullOrEmpty())
    val pin = if (pinned) saved?.pressing else null
    LaunchedEffect(task,reference,run,failedBacks,visible,pin) {
        if (!visible) { task.job?.cancel(); task.message=null; return@LaunchedEffect }
        val nextBack = saved != null && saved.pressing.id in failedBacks && !pinned
        val recent = System.currentTimeMillis()-(vault.compared[id] ?: 0L) in 0 until PhysicalEditions.NEGATIVE_TTL
        if (!force && !nextBack && (task.job?.isActive==true || recent && saved!=null &&
                task.alternatives.isNotEmpty())) return@LaunchedEffect
        task.job?.cancel()
        task.job = scope.launch {
            if (!force) delay(480)
            if (!nextBack) trace.reset()
            var first: String? = null
            fun publish(candidate: DiscEdition, partial: Boolean) {
                desk.model.collectDisc {
                    val old = selections[id]
                    val same = old?.pressing?.id == candidate.pressing.id
                    if (id in personal || id in manualOnly || !photographs[record.photoKey(null)].isNullOrEmpty() ||
                        (old!=null && old.pressing.id!=saved?.pressing?.id && old.pressing.id!=first) ||
                        (saved!=null && old==null) || (old!=null && !same &&
                            (id !in automatic || !photographs[record.photoKey(old)].isNullOrEmpty() ||
                                !additions[record.photoKey(old)].isNullOrEmpty()))) return@collectDisc this
                    val chosen = when {
                        partial -> candidate.copy(archive=candidate.archive.copy(artChecked=0,detailsPending=false))
                        same && old!=null -> old.copy(archive=old.archive.copy(
                            scans=(candidate.archive.scans+old.archive.scans).distinctBy { it.original },
                            artChecked=candidate.archive.artChecked, detailsPending=old.archive.detailsPending ||
                                old.archive.media.isEmpty() || force,unavailable=false))
                        else -> candidate
                    }
                    val auto = if (pinned || old!=null && id !in automatic) automatic
                        else (automatic-id).toList().takeLast(31).toSet()+id
                    val expire = (automatic-auto).filter { key -> key !in personal &&
                        photographs.keys.none { it.startsWith("$key|") } && additions.keys.none { it.startsWith("$key|") } }
                    copy(automatic=auto,selections=(selections-expire)+(id to chosen),
                        compared=if (partial || chosen.archive.artChecked==0L) compared-id
                            else (compared-expire)+(id to System.currentTimeMillis()))
                }
            }
            task.message="Localizando edição física…"
            val alternatives = mutableListOf<DiscEdition>()
            val lookup = PhysicalEditions.Lookup(trace,force) { task.message=it }
            // Shortlist only. Never hold back the provisional sleeve for probes.
            val budget = kotlinx.coroutines.sync.Semaphore(1)
            var remaining=4
            lookup.sample = probe@{ scan,role ->
                if (remaining<=0 || role !in listOf("Medium","Booklet","Back") || pinned) return@probe null
                remaining--
                val face=when(role) { "Medium" -> Panel.LABEL; "Back" -> Panel.BACK; else -> Panel.LEAF }
                val bitmap=kotlinx.coroutines.withTimeoutOrNull(3200) {
                    loadPrint(context,scan.url,512,face,null,false,budget) {}
                } ?: return@probe null
                try { ScanNormalizer.analyze(context,scan,role,bitmap,trace,force) }
                catch (cancel: CancellationException) { throw cancel }
                catch (error:Exception) {
                    trace.note("Amostra · $role","Falha local · ${error.javaClass.simpleName}")
                    null
                }
            }
            try {
                val choice = PhysicalEditions.discover(context,record,lookup,failedBacks,pin,alternatives) { provisional ->
                    if (saved==null) {
                        first=provisional.pressing.id
                        publish(provisional,true)
                    }
                } ?: if (pin!=null) {
                    val result = PhysicalEditions.art(context,pin,lookup)
                    if (result.scans.isEmpty()) null else DiscEdition(pin,result)
                } else null
                currentCoroutineContext().ensureActive()
                task.alternatives=alternatives.toList()
                val retain = saved!=null && choice!=null && !nextBack && saved.pressing.id!=choice.pressing.id &&
                    PhysicalEditions.quality(context,saved.archive.scans)>=PhysicalEditions.quality(context,choice.archive.scans)
                val picked = if (retain) saved else choice
                if (picked==null) {
                    task.message="Algumas artes não foram encontradas."
                } else {
                    trace.note("Tiragem localizada",picked.pressing.id)
                    if (force && task.readers>0) refresh(picked.pressing.id)
                    publish(picked,false)
                    task.message=if (picked.archive.artChecked==0L) "Algumas artes não foram encontradas." else null
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (busy: ArtBusy) {
                trace.note("Espera","${busy.provider} · ${busy.waitMs} ms · limite de tentativas")
                task.message="Algumas artes não foram encontradas."
            }
            catch (_: IOException) { task.message="Consulta interrompida. As artes salvas foram preservadas." }
            catch (error: Exception) {
                trace.note("Consulta",error.javaClass.simpleName)
                task.message="Não foi possível conferir esta edição."
            }
        }
    }

    // Enrich only after publishing the manifest. No second CAA request.
    if (visible && saved != null && saved.archive.detailsPending) {
        LaunchedEffect(id,saved,reference) {
            try {
                val details = PhysicalEditions.details(context,saved.pressing,record,saved.archive,
                    PhysicalEditions.Lookup(trace,force))
                if (!details.detailsPending) desk.model.collectDisc {
                    if (selections[id]!=saved) this
                    else copy(selections=selections+(id to saved.copy(archive=details)))
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { trace.note("Detalhes pendentes",error.javaClass.simpleName) }
        }
    }
    return task.message
}

@Composable
internal fun ArtReport(record: DiscRecord, edition: DiscEdition?, personalArt: Boolean, retry: () -> Unit) {
    var open by remember(record.key) { mutableStateOf(false) }
    TextButton({ open=true }) { Text("Diagnóstico das artes") }
    if (!open) return
    val trace = remember(record.key) { ArtTrace.album(record.key) }
    val lines by trace.lines.collectAsState()
    val personal = localPrints(record,edition)
    val scans = edition?.archive?.scans.orEmpty()
    AlertDialog(onDismissRequest={ open=false }, title={ Text("Artes físicas") },
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                Text("${edition?.pressing?.name ?: record.title} · ${record.artist}")
                if (edition != null) {
                    Text("MBID  ${edition.pressing.id}\nreleaseGroupId  ${edition.pressing.groupId.ifBlank { "—" }}")
                    if (edition.archive.detailsPending) Text("Detalhes da gravação pendentes")
                    Text("Manifesto · ${scans.size} imagens · ${scans.count { it.roles().isEmpty() }} apenas na galeria")
                }
                Text("Álbum consultado · ${record.title} / ${record.artist}")
                for (face in listOf("Front","Back","Medium","Left","Right","Booklet","Liner","Tray")) {
                    val scan = scans.firstOrNull { face in it.roles() }
                    val source = when {
                        personal.any { face in it.faces && it.designed } -> "Disc Creator"
                        personal.any { face in it.faces } -> "Fotografia pessoal"
                        scan!=null && scan.sourceEdition.isNotBlank() -> "Complemento · ${scan.sourceLabel}"
                        scan!=null -> "Candidata da edição"
                        face=="Front" && record.cover!=null -> "Capa do catálogo"
                        face=="Booklet" -> "Encarte digital ou interior"
                        else -> "Ilustração / material"
                    }
                    Text("${faceLabels[face]} · $source",style=MaterialTheme.typography.bodySmall)
                }
                if (personalArt) Text("Sua edição pessoal e suas fotos têm prioridade. A consulta não as substitui.")
                if (lines.isEmpty()) Text("Sem medições nesta sessão.")
                lines.forEach { (key,value) ->
                    Column {
                        Text(key,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                        Text(value,style=MaterialTheme.typography.bodySmall)
                    }
                }
                Text("Apenas dados desta sessão. URLs sem parâmetros.",style=MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton={ TextButton({ open=false }) { Text("Fechar") } },
        dismissButton={ TextButton({ retry(); open=false }) { Text("Forçar nova busca (ignorar cache)") } })
}
