package com.andrewdebug.astraly.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.andrewdebug.astraly.data.LyricSource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import com.andrewdebug.astraly.ui.Identity.*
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
import com.andrewdebug.astraly.data.LyricOption
import com.andrewdebug.astraly.data.isImport
import com.andrewdebug.astraly.data.syncLabel
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextOverflow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException

private enum class Tool { MENU, TIME, SEARCH }

@Composable
internal fun LyricsTools(
    model: MusicViewModel, query: LyricsQuery, sources: Set<LyricSource>, revision: String?,
    offset: Int, badge: String?, activeId: Long?, activeSource: LyricSource?,
    sheetTop: (Float?) -> Unit, refresh: () -> Unit, change: (Int) -> Unit
) {
    var tool by remember { mutableStateOf<Tool?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importLyrics(query, uri)
    }
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Opções da letra") { tool = Tool.MENU }
        .heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center) {
        Text(badge ?: "Opções da letra", Modifier.weight(1f, fill = false), maxLines = 2,
            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        IdentityIcon(Icons.Rounded.Tune, "Opções da letra", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
    }
    fun dismiss() { tool = null }
    if (tool == null) return
    DisposableEffect(Unit) { onDispose { sheetTop(null) } }
    GlassSheet(::dismiss) {
        // The modal lives in a separate window. Measure its visible top in screen coordinates.
        Column(Modifier.fillMaxWidth().onGloballyPositioned { coordinates ->
            val top = (coordinates.parentLayoutCoordinates ?: coordinates).localToScreen(Offset.Zero).y
            if (top.isFinite()) sheetTop(top)
        }) {
            when (tool) {
                Tool.MENU -> {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        val imported by produceState(false, query.id) { value = model.hasImport(query.id) }
                        val commands = buildList {
                            if (revision != null) add(Command(Icons.Rounded.Timer, "Ajustar sincronização") { tool = Tool.TIME })
                            if (sources.any { it != LyricSource.LOCAL }) {
                                add(Command(Icons.Rounded.Search, "Buscar outra letra") { tool = Tool.SEARCH })
                            }
                            if (LyricSource.LOCAL in sources) {
                                add(Command(Icons.Rounded.FileOpen, "Importar LRC ou TTML para esta faixa") {
                                    dismiss()
                                    picker.launch(arrayOf("*/*"))
                                })
                                if (imported && !query.selection.isImport) {
                                    add(Command(Icons.Rounded.Lyrics, "Usar arquivo importado") {
                                        model.save { chooseLyrics(query.id, -1) }
                                        dismiss()
                                    })
                                }
                            }
                            if (imported) add(Command(Icons.Rounded.Delete, "Excluir letra importada") {
                                model.removeImport(query.id, refresh)
                                dismiss()
                            })
                            if (query.selection != 0L) add(Command(Icons.Rounded.Restore, "Restaurar seleção automática") {
                                model.save { chooseLyrics(query.id, 0) }
                                dismiss()
                            })
                        }
                        if (commands.isEmpty()) {
                            Vacant("Ative um fornecedor de letras nos Ajustes para buscar ou importar uma letra.", null)
                        } else ActionBoard(commands, Modifier.padding(10.dp))
                    }
                }
                Tool.TIME -> if (revision != null) {
                    Calibration(offset, change) { ms -> model.save { calibrate(query.id, revision, ms) } }
                }
                Tool.SEARCH -> {
                    Alternatives(model, query, sources, activeId, activeSource) { id ->
                        model.save { chooseLyrics(query.id, id) }
                        dismiss()
                    }
                }
                null -> Unit
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
        InstrumentSlider(ms / 100f, { set(it.roundToInt() * 100, false) },
            Modifier.semantics { contentDescription = "Ajuste em décimos de segundo" },
            valueRange = -100f..100f, steps = 199, onValueChangeFinished = ::commit)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf(-1000 to "−1 s", -100 to "−0,1 s", 100 to "+0,1 s", 1000 to "+1 s").forEach { (step, label) ->
                val tap = { set(ms + step, true) }
                val key = Modifier.widthIn(min = 58.dp).heightIn(min = 48.dp)
                when (LocalIdentity.current) {
                    CASSETTE -> DeckSwitch(key.padding(2.dp), false, true, tap) { Text(label) }
                    PIXEL -> Box(key.clickable(onClick = tap).background(LcdInk).padding(6.dp), Alignment.Center) {
                        DotLabel(label.replace("−", "-"), scale = 1.5.sp)
                    }
                    HIFI -> SelectorButton(false, tap, Modifier.width(72.dp)) { Text(label) }
                    VAPOR -> Box(key.windowFrame().clickable(onClick = tap).padding(6.dp), Alignment.Center) {
                        Text(label, color = Lagoon)
                    }
                    MONOLITH -> TextButton(tap, key) { Text(label) }
                    MOSAIC -> FilledTonalButton(tap, key, contentPadding = PaddingValues(horizontal = 9.dp)) { Text(label) }
                    LUMEN, DISC, AURORA, NEBULA -> OutlinedButton(tap, key, contentPadding = PaddingValues(horizontal = 6.dp)) {
                        Text(label)
                    }
                }
            }
        }
        Text("Use + se a letra chegar tarde. Se o atraso aumentar ao longo da música, confira a gravação em Buscar outra letra.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton({ set(0, true) }) { Text("Restaurar sincronização original") }
    }
}

@Composable
private fun Alternatives(model: MusicViewModel, query: LyricsQuery, sources: Set<LyricSource>,
                         activeId: Long?, activeSource: LyricSource?, choose: (Long) -> Unit) {
    var records by remember { mutableStateOf<List<LyricOption>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(query, sources, attempt) {
        failed = false
        try { records = model.alternatives(query, sources) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    // Keep source selection and the automatic reset reachable with a short
    // window or large text. Only the list scrolls, including its heading.
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
        item {
            Heading("Buscar outra letra")
            Text("${query.artist} • ${time(query.seconds * 1000L)}",
                Modifier.padding(horizontal = LocalSpacing.current.gutter), style = MaterialTheme.typography.bodyMedium)
            TextButton({ choose(0) }, Modifier.padding(horizontal = 12.dp)) {
                Text(if (query.selection == 0L) "Seleção automática ativa" else "Restaurar seleção automática")
            }
        }
        when {
            failed -> item { Empty("Não foi possível consultar as fontes selecionadas.") { attempt++ } }
            records == null -> item {
                if (LocalIdentity.current == NEBULA) LinearProgressIndicator(Modifier.fillMaxWidth())
                else EditionSkeleton(Modifier.fillMaxWidth())
            }
            records.isNullOrEmpty() -> item { Empty("Nenhuma outra letra encontrada.") }
            else -> items(records.orEmpty(), key = { it.selection }) { option ->
                val record = option.record
                val compatible = option.compatible
                val current = option.source == activeSource && record.id == activeId
                val checked = current || activeId == null && option.selection == query.selection
                val type = listOfNotNull(option.source.title, syncLabel(option.detail),
                    record.duration.takeIf { it > 0 }?.let { time((it * 1000).toLong()) }).joinToString(" · ")
                val detail = listOf(record.artistName, record.albumName).filter(String::isNotBlank).joinToString(" • ") +
                    "\n$type" + when {
                        current -> " • Em uso"
                        compatible -> ""
                        else -> " • Gravação incompatível"
                    }
                val key = Modifier.selectable(checked, enabled = compatible, role = Role.RadioButton) {
                    choose(option.selection)
                }
                if (LocalIdentity.current == NEBULA) ListItem(
                    headlineContent = { Text(record.trackName) },
                    supportingContent = { Text(detail) },
                    trailingContent = { RadioButton(checked, null, enabled = compatible) },
                    colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    modifier = key
                ) else EditionSetting(Icons.Rounded.Lyrics, record.trackName, detail, key) {
                    when (LocalIdentity.current) {
                        HIFI -> Pilot(checked)
                        PIXEL -> DotSymbol(if (checked) Sprite.CHECK else Sprite.BOX)
                        else -> if (checked) Icon(Icons.Rounded.Check, null)
                    }
                }
            }
        }
    }
}
