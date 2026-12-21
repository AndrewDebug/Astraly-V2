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
    var message by remember(id, run) { mutableStateOf<String?>(null) }
    val visible = id !in vault.personal && id !in vault.manualOnly &&
        vault.photographs[record.photoKey(null)].isNullOrEmpty()
    val force = run > 0 && failedBacks.isEmpty()
    val pinned = saved != null && (id !in vault.automatic ||
        !vault.photographs[record.photoKey(saved)].isNullOrEmpty())
    LaunchedEffect(id, reference, run, failedBacks, visible, if (pinned) saved?.pressing?.id else null) {
        message = null
        val stale = saved != null && !pinned && saved.archive.scans.none { "Back" in it.faces } &&
            System.currentTimeMillis() - saved.archive.artChecked !in 0 until PhysicalEditions.NEGATIVE_TTL
        val nextBack = saved != null && saved.pressing.id in failedBacks && !pinned
        if (!force && (!visible || (saved != null && !stale && !nextBack))) return@LaunchedEffect
        if (!force) delay(480)
        val lookup = PhysicalEditions.Lookup(trace,force) { message = it }
        if (!nextBack) trace.reset()
        message = "Localizando a edição física…"
        try {
            val choice = if (pinned && saved != null) {
                trace.note("Escolha preservada",saved.pressing.id)
                val fresh = PhysicalEditions.art(context,saved.pressing,lookup)
                if (fresh.scans.isEmpty()) null else saved.copy(archive=saved.archive.copy(
                    scans=fresh.scans,detailsPending=true,artChecked=fresh.artChecked,unavailable=false))
            } else PhysicalEditions.discover(context,record,lookup,failedBacks)
            if (choice == null || (saved?.archive?.scans?.any { "Back" in it.faces } == true &&
                    choice.archive.scans.none { "Back" in it.faces })) {
                message = "Nenhuma nova arte confirmada. Confira as tiragens."
                return@LaunchedEffect
            }
            trace.note("Tiragem localizada",choice.pressing.id)
            if (force && visible) refresh(choice.pressing.id)
            message = null
            desk.model.collectDisc {
                // Never replace a selection or a photo chosen while a request was in flight.
                if (selections[id]?.pressing?.id != saved?.pressing?.id || id in personal || id in manualOnly ||
                    !photographs[record.photoKey(null)].isNullOrEmpty() ||
                    (saved != null && saved.pressing.id != choice.pressing.id &&
                        (id !in automatic || !photographs[record.photoKey(saved)].isNullOrEmpty()))) this
                else if (pinned) copy(selections=selections+(id to choice))
                else {
                    val next = (automatic-id).toList().takeLast(31).toSet() + id
                    val expired = (automatic-next).filter { key ->
                        key !in personal && photographs.keys.none { it.startsWith("$key|") }
                    }
                    copy(automatic=next,selections=(selections-expired)+(id to choice))
                }
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (busy: ArtBusy) { message = "${busy.provider} em espera. Tente em ${(busy.waitMs+999)/1000} s." }
        catch (_: IOException) { message = "Falha ao consultar as artes. Confira o diagnóstico." }
        catch (error: Exception) {
            trace.note("Consulta",error.javaClass.simpleName)
            message = "Não foi possível conferir esta edição."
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
    return message
}

@Composable
internal fun ArtReport(record: DiscRecord, edition: DiscEdition?, personalArt: Boolean, retry: () -> Unit) {
    var open by remember(record.key) { mutableStateOf(false) }
    TextButton({ open=true }) { Text("Diagnóstico das artes") }
    if (!open) return
    val trace = remember(record.key) { ArtTrace.album(record.key) }
    val lines by trace.lines.collectAsState()
    AlertDialog(onDismissRequest={ open=false }, title={ Text("Artes físicas") },
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                Text("${edition?.pressing?.name ?: record.title} · ${record.artist}")
                if (edition != null) {
                    Text("MBID  ${edition.pressing.id}\nreleaseGroupId  ${edition.pressing.groupId.ifBlank { "—" }}")
                    if (edition.archive.detailsPending) Text("Detalhes da gravação pendentes")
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
