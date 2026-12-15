package com.andrewdebug.astraly.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.andrewdebug.astraly.data.LyricSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.andrewdebug.astraly.data.LyricsQuery
import com.andrewdebug.astraly.data.LyricsRecord
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException

private enum class Tool { MENU, TIME, SEARCH }

@Composable
internal fun LyricsTools(model: MusicViewModel, query: LyricsQuery, sources: Set<LyricSource>, revision: String?, offset: Int, refresh: () -> Unit, change: (Int) -> Unit) {
    var tool by remember { mutableStateOf<Tool?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importLyrics(query, uri)
    }
    IconButton({ tool = Tool.MENU }) { Icon(Icons.Rounded.Tune, "Opções da letra") }
    fun dismiss() { tool = null }
    when (tool) {
        Tool.MENU -> GlassSheet(::dismiss) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (revision != null) DropdownMenuItem(
                    { Text("Ajustar sincronização") }, { tool = Tool.TIME }, leadingIcon = { Icon(Icons.Rounded.Timer, null) }
                )
                if (LyricSource.LRCLIB in sources) DropdownMenuItem({ Text("Buscar outra letra") }, { tool = Tool.SEARCH },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) })
                if (LyricSource.LOCAL in sources) DropdownMenuItem({ Text("Importar LRC ou TTML para esta faixa") }, {
                    dismiss()
                    picker.launch(arrayOf("*/*"))
                }, leadingIcon = { Icon(Icons.Rounded.FileOpen, null) })
                val imported by produceState(false, query.id) { value = model.hasImport(query.id) }
                if (imported && query.selection >= 0 && LyricSource.LOCAL in sources)
                    DropdownMenuItem({ Text("Usar arquivo importado") }, {
                        model.save { chooseLyrics(query.id, -1) }
                        dismiss()
                    })
                if (imported) DropdownMenuItem({ Text("Excluir letra importada") }, {
                    model.removeImport(query.id, refresh)
                    dismiss()
                })
                if (query.selection != 0L) DropdownMenuItem({ Text("Restaurar seleção automática") }, {
                    model.save { chooseLyrics(query.id, 0) }
                    dismiss()
                })
            }
        }
        Tool.TIME -> if (revision != null) GlassSheet(::dismiss) {
            Calibration(offset, change) { ms -> model.save { calibrate(query.id, revision, ms) } }
        }
        Tool.SEARCH -> GlassSheet(::dismiss) {
            Alternatives(model, query) { id ->
                model.save { chooseLyrics(query.id, id) }
                dismiss()
            }
        }
        null -> Unit
    }
}

@Composable
private fun Calibration(ms: Int, change: (Int) -> Unit, save: (Int) -> Unit) {
    var pending by remember { mutableStateOf<Int?>(null) }
    fun commit() {
        pending?.let(save)
        pending = null
    }
    DisposableEffect(Unit) { onDispose { pending?.let(save) } }
    fun set(value: Int, finish: Boolean) {
        val next = value.coerceIn(-10000, 10000)
        change(next)
        pending = next
        if (finish) commit()
    }
    val seconds = String.format(Locale.forLanguageTag("pt-BR"), "%.1f s", abs(ms) / 1000f)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = LocalSpacing.current.gutter),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Ajustar sincronização", style = MaterialTheme.typography.titleLarge)
        Text(when {
            ms > 0 -> "Adiantada em $seconds"
            ms < 0 -> "Atrasada em $seconds"
            else -> "Sincronização original"
        }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Slider(ms / 100f, { set(it.roundToInt() * 100, false) },
            Modifier.semantics { contentDescription = "Ajuste em décimos de segundo" },
            valueRange = -100f..100f, steps = 199, onValueChangeFinished = ::commit)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf(-1000 to "−1 s", -100 to "−0,1 s", 100 to "+0,1 s", 1000 to "+1 s").forEach { (step, label) ->
                OutlinedButton({ set(ms + step, true) }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text(label)
                }
            }
        }
        Text("Use + se a letra chegar tarde. Se o atraso aumentar ao longo da música, confira a gravação em Buscar outra letra.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton({ set(0, true) }) { Text("Restaurar sincronização original") }
    }
}

@Composable
private fun Alternatives(model: MusicViewModel, query: LyricsQuery, choose: (Long) -> Unit) {
    var records by remember { mutableStateOf<List<LyricsRecord>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(query, attempt) {
        failed = false
        try { records = model.alternatives(query) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    Heading("Buscar outra letra")
    Text("${query.artist} • ${time(query.seconds * 1000L)} • LRCLIB",
        Modifier.padding(horizontal = LocalSpacing.current.gutter), style = MaterialTheme.typography.bodyMedium)
    TextButton({ choose(0) }, Modifier.padding(horizontal = 12.dp)) {
        Text(if (query.selection == 0L) "Seleção automática ativa" else "Restaurar seleção automática")
    }
    when {
        failed -> Empty("Não foi possível consultar o LRCLIB.") { attempt++ }
        records == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
        records.isNullOrEmpty() -> Empty("Nenhuma outra letra encontrada.")
        else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
            items(records.orEmpty(), key = { it.id }) { record ->
                val compatible = query.copy(selection = record.id).matches(record)
                val type = when {
                    record.hasWordSync -> "Por palavra"
                    record.hasSyncedLyrics -> "Sincronizada"
                    else -> "Sem sincronização"
                }
                ListItem(
                    headlineContent = { Text(record.trackName) },
                    supportingContent = {
                        Text(listOf(record.artistName, record.albumName).filter(String::isNotBlank).joinToString(" • ") +
                            "\n${time((record.duration * 1000).toLong())} • $type" +
                            if (compatible) "" else " • Gravação incompatível")
                    },
                    trailingContent = { RadioButton(record.id == query.selection, null, enabled = compatible) },
                    modifier = Modifier.clickable(enabled = compatible) { choose(record.id) }
                )
            }
        }
    }
}
