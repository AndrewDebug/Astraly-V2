package com.andrewdebug.astraly.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.andrewdebug.astraly.data.*
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private val dayFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")
internal fun LocalDate.displayDay(): String = format(dayFormat)
internal val ListeningPeriod.label: String get() = when (val firstDay = start) {
    null -> "Desde sempre"
    end -> end.displayDay()
    else -> "${firstDay.displayDay()} – ${end.displayDay()}"
}

internal fun listeningTime(ms: Long): String = when {
    ms <= 0 -> "—"
    ms < 1000 -> "< 1 s"
    ms < 60000 -> "${ms / 1000} s"
    ms < 3600000 -> "${ms / 60000} min ${ms / 1000 % 60} s"
    else -> "${ms / 3600000} h ${ms / 60000 % 60} min"
}

@Composable
private fun calendarDay(): LocalDate {
    val owner = LocalLifecycleOwner.current
    val visible = LocalTabVisible.current
    val today by produceState(LocalDate.now(), owner, visible) {
        if (visible) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = LocalDate.now()
                val midnight = value.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                delay((midnight - System.currentTimeMillis()).coerceAtLeast(1000))
            }
        }
    }
    return today
}

@Composable
private fun <T> statsResult(model: MusicViewModel, period: ListeningPeriod, read: suspend (ListeningPeriod) -> T): Result<T>? =
    key(period) {
        val owner = LocalLifecycleOwner.current
        val visible = LocalTabVisible.current
        val result by produceState<Result<T>?>(null, owner, visible) {
            if (visible) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.statsRevision.collectLatest {
                    value = try { Result.success(read(period)) }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { Result.failure(e) }
                }
            }
        }
        result
    }

@Composable
internal fun WeeklyPreview(model: MusicViewModel, open: (Boolean) -> Unit) {
    val today = calendarDay()
    val result = statsResult(model, ListeningPeriod(today.minusDays(6), today), model::weeklySummary)
    val week = result?.getOrNull()
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = LocalSpacing.current.gutter).fillMaxWidth()
        .clip(MaterialTheme.shapes.extraLarge).background(Brush.linearGradient(listOf(
            colors.primary.copy(alpha = .15f), colors.surfaceContainer)))
        .clickable(onClickLabel = "Abrir estatísticas") { open(false) }.padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AstralyStar(Modifier.size(22.dp))
            Text("Seu universo musical", Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.titleMedium)
            Icon(Icons.Rounded.ChevronRight, null)
        }
        Spacer(Modifier.height(12.dp))
        Text(when {
            result == null -> "Últimos 7 dias"
            week == null -> "Resumo indisponível"
            week.ms > 0 -> (if (week.ms < 60000) "< 1" else "${week.ms / 60000}") +
                " min nos últimos 7 dias" + if (week.incomplete) " · parcial" else ""
            week.incomplete -> "Histórico sem tempo medido"
            else -> "Ainda sem reproduções nos últimos 7 dias"
        }, color = colors.primary, style = MaterialTheme.typography.titleLarge)
        week?.artist?.let { Text("Artista em destaque · $it", maxLines = 2, overflow = TextOverflow.Ellipsis) }
        TextButton({ open(true) }, Modifier.align(Alignment.End)) { Text("Astraly Recap  →") }
    }
}

@Composable
internal fun StatisticsScreen(model: MusicViewModel, recapFirst: Boolean, back: () -> Unit) {
    val today = calendarDay()
    var filter by rememberSaveable { mutableIntStateOf(if (recapFirst) 1 else 2) }
    var shift by rememberSaveable { mutableLongStateOf(0L) }
    var from by rememberSaveable { mutableLongStateOf(today.minusDays(29).toEpochDay()) }
    var to by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var privacy by rememberSaveable { mutableStateOf(false) }
    var recap by rememberSaveable { mutableStateOf(recapFirst) }
    var category by rememberSaveable { mutableIntStateOf(0) }
    var limit by rememberSaveable { mutableIntStateOf(1) }
    val limits = listOf(5, 10, 25, 50)
    val month = today.withDayOfMonth(1).minusMonths(shift)
    val year = today.withDayOfYear(1).minusYears(shift)
    val period = when (filter) {
        0 -> ListeningPeriod(today, today)
        1 -> ListeningPeriod(today.minusDays(6), today)
        2 -> ListeningPeriod(today.minusDays(29), today)
        3 -> ListeningPeriod(month, minOf(today, month.plusMonths(1).minusDays(1)))
        4 -> ListeningPeriod(year, minOf(today, year.plusYears(1).minusDays(1)))
        5 -> ListeningPeriod(null, today)
        else -> ListeningPeriod(LocalDate.ofEpochDay(from), LocalDate.ofEpochDay(to))
    }
    val context = LocalContext.current
    fun pick(date: LocalDate, first: LocalDate? = null, done: (LocalDate) -> Unit) {
        DatePickerDialog(context, { _, y, m, d -> done(LocalDate.of(y, m + 1, d)) },
            date.year, date.monthValue - 1, date.dayOfMonth).apply {
            setTitle(if (first == null) "Início do período" else "Fim do período")
            datePicker.minDate = (first ?: LocalDate.of(1970, 1, 1)).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            datePicker.maxDate = System.currentTimeMillis()
        }.show()
    }
    var retry by remember { mutableIntStateOf(0) }
    val result = key(retry) { statsResult(model, period, model::musicReport) }
    val report = result?.getOrNull()
    LaunchedEffect(report?.plays == 0) {
        if (report?.plays == 0) recap = false
    }
    val gutter = LocalSpacing.current.gutter
    val open = LocalCatalog.current
    val colors = MaterialTheme.colorScheme
    val enabled by model.statisticsEnabled.collectAsStateWithLifecycle(true)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomSpace.current + 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar") }
                Text("Seu universo musical", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                IconButton({ privacy = true }) { Icon(Icons.Rounded.Lock, "Privacidade e armazenamento") }
            }
            if (!enabled) Text("Registro de estatísticas pausado", Modifier.padding(horizontal = gutter), color = colors.primary)
        }
        item {
            Filters(listOf("Hoje", "Últimos 7 dias", "Últimos 30 dias", "Este mês", "Este ano", "Desde sempre", "Personalizado"), filter) {
                if (it == 6) pick(LocalDate.ofEpochDay(from)) { start ->
                    pick(maxOf(start, LocalDate.ofEpochDay(to)), start) { end ->
                        from = start.toEpochDay()
                        to = end.toEpochDay()
                        filter = 6
                        recap = false
                    }
                } else {
                    filter = it
                    shift = 0
                    recap = false
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                val calendar = filter == 3 || filter == 4
                if (calendar) IconButton({ shift++ }, enabled = period.start!!.year > 1970 || filter == 3 && month.monthValue > 1) {
                    Icon(Icons.Rounded.ChevronLeft, "Período anterior")
                }
                Text(period.label, Modifier.weight(1f, fill = false).padding(horizontal = gutter), style = MaterialTheme.typography.labelLarge)
                if (calendar) IconButton({ shift-- }, enabled = shift > 0) { Icon(Icons.Rounded.ChevronRight, "Próximo período") }
            }
        }
        when {
            result == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = gutter)) }
            report == null -> item { Empty("Não foi possível ler as estatísticas.") { retry++ } }
            report.plays == 0 -> item { Empty("Sem reproduções neste período. Experimente outra data ou ouça uma música.") }
            else -> {
                item { ListeningSummary(report) { recap = true } }
                if (report.ms > 0) item { ActivityCharts(report) }
                item {
                    Heading("Destaques do período")
                    Filters(listOf("Músicas", "Artistas", "Álbuns"), category) { category = it }
                    Filters(limits.map { "Top $it" }, limit) { limit = it }
                }
                val ranking = when (category) {
                    0 -> report.topSongs
                    1 -> report.topArtists
                    else -> report.topAlbums
                }.take(limits[limit])
                if (ranking.isEmpty()) item { Empty("Sem metadados para este ranking.") }
                if (category == 0) item {
                    FilledTonalButton({ model.saveRanking(report, limits[limit]) }, Modifier.padding(horizontal = gutter)) {
                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null)
                        Text("Salvar ranking como playlist", Modifier.padding(start = 8.dp))
                    }
                }
                itemsIndexed(ranking) { index, row ->
                    val song = row.track
                    Row(Modifier.fillMaxWidth().clickable {
                        when (category) {
                            0 -> model.playback.playNow(song)
                            1 -> open(song.artistRoute())
                            else -> song.albumId?.let { open(CatalogRoute(it, song.album ?: "Álbum", true,
                                song.cover, song.artist, song.artistId)) } ?: run { model.messages.tryEmit("Álbum sem link no catálogo") }
                        }
                    }.padding(horizontal = gutter, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("${index + 1}", color = colors.primary, style = MaterialTheme.typography.titleLarge)
                        Cover(song, Modifier.size(54.dp))
                        Column(Modifier.weight(1f)) {
                            Text(row.title(category), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (category != 1) Text(song.artist, style = MaterialTheme.typography.bodySmall)
                            Text("${row.plays}× · ${listeningTime(row.ms)}" + if (row.legacy > 0) " (parcial)" else "",
                                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(if (category == 0) Icons.Rounded.PlayArrow else Icons.Rounded.ChevronRight, null)
                    }
                }
            }
        }
        item { TextButton({ privacy = true }, Modifier.padding(horizontal = gutter)) { Text("Privacidade e armazenamento") } }
    }
    if (privacy) StatisticsPrivacy(model, enabled) { privacy = false }
    if (recap && report != null && report.plays > 0 && LocalTabVisible.current) {
        AstralyRecap(model, report) { recap = false }
    }
}

internal fun Ranked.title(category: Int) = when (category) {
    0 -> track.title
    1 -> track.artist
    else -> track.album ?: "Álbum sem título"
}

internal fun MusicViewModel.saveRanking(report: MusicReport, count: Int) = save {
    val title = saveMix("Astraly Recap · ${report.period.label}", report.topSongs.take(count).map { it.track })
    messages.tryEmit("Playlist salva · $title")
}

@Composable
private fun ListeningSummary(data: MusicReport, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = LocalSpacing.current.gutter).fillMaxWidth()
        .clip(MaterialTheme.shapes.extraLarge)
        .background(Brush.verticalGradient(listOf(colors.primary.copy(alpha = .2f), colors.surfaceContainer)))
        .padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (data.legacy > 0) "Tempo medido · parcial" else "Tempo ouvido", color = colors.primary)
        Text(listeningTime(data.ms), style = MaterialTheme.typography.displaySmall)
        if (data.ms > 0) Text("${listeningTime(data.average)} por dia · ${data.streak} dias seguidos")
        Text("${data.plays} reproduções · ${data.songs} músicas")
        Text("${data.artists} artistas · ${data.albums} álbuns")
        if (data.ms > 0) Text("${data.completed} concluídas · ${data.skipped} puladas", style = MaterialTheme.typography.bodySmall)
        if (data.legacy > 0) Text("${data.legacy} reproduções anteriores sem medição de tempo ou conclusão. " +
            "Os gráficos usam apenas tempo registrado." + if (data.undated > 0) " ${data.undated} sem data." else "",
            style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        listOf(data.topSongs, data.topArtists, data.topAlbums).forEachIndexed { index, rows ->
            rows.firstOrNull()?.let {
                Text(listOf("Música", "Artista", "Álbum")[index] + "  ·  " + it.title(index),
                    maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Button(open, Modifier.fillMaxWidth()) { Text("Ver Astraly Recap") }
    }
}

@Composable
private fun StatisticsPrivacy(model: MusicViewModel, enabled: Boolean, close: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    GlassSheet(close) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Heading("Privacidade e armazenamento")
            Text("Neste dispositivo, o Astraly guarda faixa, artista, álbum, hora local, tempo ouvido, origem do áudio e conclusão em SQLite. " +
                "Uma reprodução conta após o áudio avançar. O ranking usa reproduções e desempata por tempo. " +
                "Desativar a medição mantém o histórico da Biblioteca e as recomendações.",
                Modifier.padding(horizontal = LocalSpacing.current.gutter))
            Setting(Icons.Rounded.Equalizer, "Registrar estatísticas", "Somente neste dispositivo",
                Modifier.toggleable(enabled, role = Role.Switch) { model.save { recordStatistics(it) } }) {
                Switch(enabled, null)
            }
            TextButton({ confirm = true }, Modifier.padding(horizontal = LocalSpacing.current.gutter)) {
                Text("Limpar estatísticas", color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (confirm) GlassDialog({ confirm = false }, { Text("Limpar estatísticas?") },
        { Text("Todos os períodos e retrospectivas serão apagados. Seu histórico, playlists, favoritos e downloads serão mantidos.") },
        { TextButton({ model.playback.clearStatistics(); close() }) { Text("Apagar") } },
        { TextButton({ confirm = false }) { Text("Cancelar") } })
}
