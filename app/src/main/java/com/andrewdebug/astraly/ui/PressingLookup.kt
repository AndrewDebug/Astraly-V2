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
import android.os.SystemClock
import java.io.IOException
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
    var filling = false
    var job: Job? = null
    var retire: Job? = null
}

// Lives above the navigation host. Opening the sleeve only adds a reader
// to the same album task. Position, cover changes and track IDs on a known
// album are not discovery keys.
@Composable
internal fun SessionAlbumArt(desk: DiscDesk, state: com.andrewdebug.astraly.playback.PlaybackState) {
    val session = state.remote ?: return
    val song = state.current ?: return
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    if (session.identity == null || !lifecycle.isAtLeast(Lifecycle.State.RESUMED)) return
    val credit = session.albumArtist ?: song.artist
    if (credit.isBlank() || song.title.isBlank() && song.album.isNullOrBlank()) return
    val vault by desk.model.vault.collectAsStateWithLifecycle()
    val record = remember(credit,song.album,song.id.takeIf { song.album.isNullOrBlank() }) {
        discFrom(song.copy(artist=credit))
    }
    key(session.packageName,session.identity,record.key) {
        locatePressing(desk,record,vault,sessionOwner=true)
    }
}

@Composable
internal fun locatePressing(desk: DiscDesk?, record: DiscRecord, vault: DiscVault,
    enabled: Boolean = true, run: Int = 0, failedBacks: Set<String> = emptySet(),
    sessionOwner: Boolean = false, refresh: (String) -> Unit = {}): String? {
    val context = LocalContext.current.applicationContext
    if (!vault.restored || record.reference()==null) return null
    if (desk == null || !enabled || !LocalTabVisible.current) return null
    val id = record.key
    val original = vault.selections[id]
    val saved = vault.usableSelection(id)
    val replacing = original != null && saved == null
    val trace = remember(id) { ArtTrace.album(id) }
    val task = remember(desk,id) { desk.lookups.getOrPut(id) { SleeveTask() } }
    val scope = desk.model.viewModelScope
    DisposableEffect(task) {
        task.retire?.cancel()
        task.readers++
        onDispose {
            if (--task.readers==0) task.retire = scope.launch {
                if (!record.fromSession) delay(5000) else kotlinx.coroutines.yield()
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
    // A restored selection is authoritative even after the last reader has
    // retired. Never tie discovery to a track change or an in-memory shortlist.
    LaunchedEffect(task,run,visible,pin) {
        if (!visible) { task.job?.cancel(); task.message=null; return@LaunchedEffect }
        val recent = !replacing && System.currentTimeMillis()-(vault.compared[id] ?: 0L) in 0 until PhysicalEditions.NEGATIVE_TTL
        val known = saved?.archive?.scans.orEmpty().isNotEmpty()
        val complete = known && saved?.archive?.artChecked != 0L && listOf("Front","Back","Medium").all { side ->
            saved?.archive?.scans?.any { side in it.roles() } == true
        }
        if (pinned && task.job?.isActive == true && !force) task.job?.cancel()
        if (!force && (task.job?.isActive==true || recent && known || complete || pinned && known)) {
            if (known) trace.note("Descoberta","Manifesto local · ${saved?.pressing?.id}")
            return@LaunchedEffect
        }
        task.job?.cancel()
        task.job = scope.launch {
            if (!force && !known) {
                // Check local matches even if an earlier discovery found nothing.
                val alias = withContext(Dispatchers.Default) { PhysicalEditions.reusable(record,vault) }
                if (alias != null) {
                    desk.model.updatePressing {
                        if (selections[id] != original || replacing && id !in automatic ||
                            id in personal || id in manualOnly ||
                            !photographs[record.photoKey(null)].isNullOrEmpty()) this
                        else copy(automatic=automatic+id,selections=selections+(id to alias),
                            compared=compared+(id to System.currentTimeMillis()))
                    }
                    trace.note("Descoberta","Edição local · ${alias.pressing.id}")
                    return@launch
                }
                if (recent) return@launch
                delay(140)
            }
            val started = SystemClock.elapsedRealtime()
            if (force) trace.reset()
            var first: String? = null
            suspend fun publish(candidate: DiscEdition, partial: Boolean) {
                desk.model.updatePressing {
                    val old = selections[id]
                    val same = old?.pressing?.id == candidate.pressing.id
                    if (partial && (same || old != original)) return@updatePressing this
                    if (first != null && candidate.pressing.id != first) return@updatePressing this
                    if (id in personal || id in manualOnly || !photographs[record.photoKey(null)].isNullOrEmpty() ||
                        (old!=null && old.pressing.id!=original?.pressing?.id && old.pressing.id!=first) ||
                        (original!=null && old==null) || (old!=null && !same &&
                            (id !in automatic || !photographs[record.photoKey(old)].isNullOrEmpty() ||
                                !additions[record.photoKey(old)].isNullOrEmpty()))) return@updatePressing this
                    if (!pinned && !candidate.cdFor(record.title)) return@updatePressing this
                    val chosen = when {
                        partial -> candidate.copy(archive=candidate.archive.copy(artChecked=0,detailsPending=false))
                        same -> old.copy(archive=old.archive.copy(
                            scans=(old.archive.scans+candidate.archive.scans).distinctBy { it.original },
                            artChecked=candidate.archive.artChecked, detailsPending=old.archive.detailsPending ||
                                old.archive.media.isEmpty() || force,unavailable=false))
                        else -> candidate
                    }
                    val auto = if (pinned || old!=null && id !in automatic) automatic else automatic+id
                    val selected = chosen.copy(artist=record.artist,album=record.title)
                    copy(automatic=auto,selections=selections+(id to selected),
                        compared=if (partial) compared-id else compared+(id to System.currentTimeMillis()))
                }
            }
            task.message=if (known) null else "Buscando artes do álbum…"
            val alternatives = mutableListOf<DiscEdition>()
            val lookup = PhysicalEditions.Lookup(trace,force) { if (!known) task.message=it }
            // Shortlist only. Never hold back the provisional sleeve for probes.
            val budget = kotlinx.coroutines.sync.Semaphore(1)
            var remaining=2
            lookup.sample = probe@{ scan,role ->
                if (first == null || scan.original.contains("/$first/")) return@probe null
                if (remaining<=0 || role !in listOf("Medium","Booklet","Back") || pinned) return@probe null
                remaining--
                val face=when(role) { "Medium" -> Panel.LABEL; "Back" -> Panel.BACK; else -> Panel.LEAF }
                val bitmap=kotlinx.coroutines.withTimeoutOrNull(1600) {
                    loadPrint(context,scan.url,512,face,null,false,budget,persist=false) {}
                } ?: return@probe null
                try { ScanNormalizer.analyze(context,scan,role,bitmap,trace,force) }
                catch (cancel: CancellationException) { throw cancel }
                catch (error:Exception) {
                    trace.note("Amostra · $role","Falha local · ${error.javaClass.simpleName}")
                    null
                }
            }
            try {
                // If only surfaces are missing, refresh the known manifest in place.
                // An explicit new search may compare other pressings.
                val choice = if (saved != null && !force) {
                    val fresh = PhysicalEditions.art(context,saved.pressing,lookup)
                    saved.copy(archive=fresh)
                } else PhysicalEditions.discover(context,record,lookup,failedBacks,pin,alternatives) { provisional ->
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
                val retain = saved!=null && choice!=null && saved.pressing.id!=choice.pressing.id &&
                    (if (saved.conventional != choice.conventional) choice.conventional
                     else PhysicalEditions.quality(context,saved.archive.scans)>=PhysicalEditions.quality(context,choice.archive.scans))
                val picked = if (retain) saved else choice
                if (picked==null) {
                    if (saved == null) desk.model.updatePressing {
                        if (id in selections) this else copy(compared=compared+(id to System.currentTimeMillis()))
                    }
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
            } finally {
                trace.note("Descoberta","${SystemClock.elapsedRealtime()-started} ms · chave $id")
            }
        }
    }

    // The session owner remains mounted across sleeve and player transitions.
    if (record.fromSession && !sessionOwner) return task.message?.takeUnless { saved != null && it.endsWith("…") }

    // Give the visible artwork first use of the network. Fill the other surfaces of
    // only the selected release, one at a time, while a reader is in the foreground.
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val foreground = lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(task,saved?.pressing?.id,saved?.archive?.scans,saved?.archive?.artChecked,visible,foreground) {
        if (!visible || !foreground || saved == null || saved.archive.artChecked == 0L || task.filling) return@LaunchedEffect
        task.filling = true
        try {
            val epoch = PhysicalArtVault.generation
            delay(1100)
            val slots = kotlinx.coroutines.sync.Semaphore(1)
            val used = mutableSetOf<String>()
            for (scan in saved.archive.scans.sortedBy { it.faces.size }.distinctBy { it.original }) {
                if (epoch != PhysicalArtVault.generation) break
                if (scan.personal || scan.designed) continue
                val role = scan.roles().firstOrNull { it=="Booklet" || it !in used } ?: continue
                used += role
                if (withContext(Dispatchers.IO) { PhysicalArtVault.present(context,scan) }) continue
                val face = when (role) {
                    "Medium" -> Panel.LABEL
                    "Booklet" -> Panel.LEAF
                    else -> Panel.entries.firstOrNull { it.name.equals(role,true) } ?: continue
                }
                preparedScan(context,scan,role,face,1024,trace,false,slots)
            }
        } finally { task.filling = false }
    }

    // Enrich only after publishing the manifest. No second CAA request.
    if (visible && saved != null && saved.archive.detailsPending && foreground) {
        LaunchedEffect(id,saved) {
            try {
                val details = PhysicalEditions.details(context,saved.pressing,record,saved.archive,
                    PhysicalEditions.Lookup(trace,force))
                if (!details.detailsPending) desk.model.updatePressing {
                    val updated = saved.copy(archive=details.copy(matches=details.matches && !saved.conventional,packaging=saved.archive.packaging.ifBlank {
                        saved.pressing.packageName
                    }))
                    if (selections[id]!=saved || id in automatic && !updated.cdFor(record.title)) this
                    else copy(selections=selections+(id to updated))
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { trace.note("Detalhes pendentes",error.javaClass.simpleName) }
        }
    }
    return task.message?.takeUnless { saved != null && it.endsWith("…") }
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
                    if (!edition.conventional && edition.archive.detailsPending) Text("Detalhes da gravação pendentes")
                    Text("Manifesto · ${scans.size} imagens · ${scans.count { it.roles().isEmpty() }} apenas na galeria")
                }
                Text("Chave · ${record.key}")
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
