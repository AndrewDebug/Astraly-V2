package com.andrewdebug.astraly.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.andrewdebug.astraly.data.AudioOrigin
import com.andrewdebug.astraly.data.MusicReport
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun ActivityCharts(data: MusicReport) {
    val start = data.period.start ?: data.daily.keys.minOrNull() ?: return
    val end = data.period.end
    var page by rememberSaveable(data.period.label) { mutableLongStateOf(0L) }
    val month = maxOf(YearMonth.from(start), YearMonth.from(end).minusMonths(page))
    val from = maxOf(start, month.atDay(1))
    val to = minOf(end, month.atEndOfMonth())
    if (to < from) return
    val dates = List((to.toEpochDay() - from.toEpochDay() + 1).toInt()) { from.plusDays(it.toLong()) }
    val values = dates.map { data.daily[it] ?: 0L }
    val days = dates.map { it.displayDay() }
    val colors = MaterialTheme.colorScheme
    val motion = playerMotionEnabled()
    val progress = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(motion) {
        if (motion) progress.animateTo(1f, tween(390)) else progress.snapTo(1f)
    }
    val stage = if (LocalIdentity.current == Identity.NEBULA) Modifier else Modifier.housing().padding(10.dp)
    Column(Modifier.padding(horizontal = LocalSpacing.current.gutter).then(stage), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Ritmo de escuta", style = MaterialTheme.typography.titleLarge)
        data.previousMs?.takeIf { it > 0 }?.let { last ->
            val change = (data.ms.toDouble() / last - 1) * 100
            val delta = String.format(Locale.forLanguageTag("pt-BR"), "%+.1f%%", change)
            Text("$delta de tempo medido em relação aos ${data.period.days} dias anteriores (${listeningTime(last)}).",
                style = MaterialTheme.typography.bodyMedium, color = colors.primary)
        } ?: Text(if (data.period.start == null) "Selecione um intervalo para comparar períodos."
            else "Sem medição no período anterior de mesma duração.", style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ page++ }, enabled = month > YearMonth.from(start)) { IdentityIcon(Icons.Rounded.ChevronLeft, "Mês anterior") }
            Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.forLanguageTag("pt-BR"))),
                Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            IconButton({ page-- }, enabled = page > 0) { IdentityIcon(Icons.Rounded.ChevronRight, "Mês seguinte") }
        }
        Text("Minutos por dia", style = MaterialTheme.typography.titleMedium)
        Bars(days, values, "${from.dayOfMonth}", "${to.dayOfMonth}") { progress.value }
        Text("Calendário de atividade", style = MaterialTheme.typography.titleMedium)
        CalendarGrid(dates, values)
        HorizontalDivider()
        Text("Horários do período", style = MaterialTheme.typography.titleMedium)
        Bars(List(24) { "$it h – ${it + 1} h" }, data.hourly, "0 h", "24 h") { progress.value }
        Text("Origem do áudio", style = MaterialTheme.typography.titleMedium)
        val sources = AudioOrigin.entries.filter { it in data.sources }
        val names = sources.map { when (it) {
            AudioOrigin.STREAM -> "Online"
            AudioOrigin.FILE -> "Offline"
            AudioOrigin.UNKNOWN -> "Sem identificação"
        } }
        val parts = sources.map { data.sources.getValue(it) }
        val inks = listOf(colors.primary, colors.secondary, colors.onSurfaceVariant)
        val ends = parts.runningFold(0L, Long::plus).map { it.toFloat() / data.ms }
        InspectableChart(names, parts, 36, { offset ->
            parts.indices.firstOrNull { offset.x < ends[it + 1] } ?: parts.lastIndex
        }) { chosen ->
            parts.indices.forEach { i ->
                val left = ends[i] * size.width
                val width = (ends[i + 1] - ends[i]) * size.width
                drawRoundRect(inks[i].copy(alpha = if (chosen == i) 1f else .55f),
                    Offset(left, 0f), Size((width - 2.dp.toPx()).coerceAtLeast(1f), size.height),
                    CornerRadius(8.dp.toPx()))
            }
        }
        parts.forEachIndexed { i, ms ->
            Text("${names[i]} · ${listeningTime(ms)} · ${ms * 100 / data.ms}%", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun HourPrint(hourly: List<Long>) {
    if (hourly.size == 24 && hourly.any { it > 0L }) {
        Text("Horários de escuta", style = MaterialTheme.typography.labelMedium)
        Bars(List(24) { "$it h – ${it + 1} h" }, hourly, "0 h", "24 h") { 1f }
    }
}

@Composable
private fun Bars(labels: List<String>, values: List<Long>, first: String, last: String, amount: () -> Float) {
    val colors = MaterialTheme.colorScheme
    val ui = LocalIdentity.current
    val highest = values.maxOrNull()?.coerceAtLeast(1) ?: return
    InspectableChart(labels, values, 124, { (it.x * values.size).toInt().coerceIn(values.indices) }) { selected ->
        val dx = size.width / values.size
        drawLine(colors.outlineVariant, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        values.forEachIndexed { i, value ->
            if (value > 0L) {
                val height = (size.height * value / highest * amount()).coerceAtLeast(2f)
                val width = (dx * .75f).coerceAtMost(44.dp.toPx())
                val x = dx * (i + .5f)
                val top = size.height - height
                val ink = colors.primary.copy(alpha = if (selected == i) 1f else .55f)
                when (ui) {
                    Identity.PIXEL, Identity.HIFI -> {
                        val unit = 6.dp.toPx()
                        var y = 0f
                        while (y < height) {
                            val h = minOf(unit * .79f, height - y)
                            drawRect(ink, Offset(x - width / 2, size.height - y - h), Size(width, h))
                            y += unit
                        }
                    }
                    Identity.CASSETTE, Identity.MONOLITH -> {
                        val weight = if (ui == Identity.MONOLITH) 1.5.dp.toPx() else 3.dp.toPx()
                        drawLine(ink, Offset(x, size.height), Offset(x, top), minOf(width, weight))
                        drawLine(ink, Offset(x - width / 2, top), Offset(x + width / 2, top), 2.dp.toPx())
                    }
                    Identity.VAPOR -> {
                        drawRect(ink, Offset(x - width / 2, top), Size(width, height))
                        drawLine(Coral, Offset(x - width / 2, top), Offset(x + width / 2, top), 2.dp.toPx())
                    }
                    else -> drawRoundRect(ink, Offset(x - width / 2, top), Size(width, height),
                        CornerRadius(if (ui == Identity.MOSAIC) width * .14f else width / 3))
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(first, style = MaterialTheme.typography.labelSmall)
        if (first != last) Text(last, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun CalendarGrid(dates: List<LocalDate>, values: List<Long>) {
    val colors = MaterialTheme.colorScheme
    val ui = LocalIdentity.current
    val indent = dates.first().dayOfWeek.value - 1
    val rows = (indent + dates.size + 6) / 7
    val peak = values.max().coerceAtLeast(1L)
    Row {
        "STQQSSD".forEach { day ->
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(day.toString(), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    InspectableChart(dates.map { it.displayDay() }, values, rows * 36, {
        (it.y * rows).toInt() * 7 + (it.x * 7).toInt() - indent
    }) { chosen ->
        val dx = size.width / 7
        val dy = size.height / rows
        val pad = 3.dp.toPx()
        values.forEachIndexed { i, value ->
            val corner = Offset(dx * ((indent + i) % 7) + pad, dy * ((indent + i) / 7) + pad)
            val cell = Size(dx - pad * 2, dy - pad * 2)
            val ink = if (value == 0L) colors.surfaceContainerHighest
                else colors.primary.copy(alpha = .16f + .84f * value / peak)
            val radius = when (ui) {
                Identity.MONOLITH, Identity.PIXEL, Identity.CASSETTE -> 0f
                Identity.HIFI -> 2.dp.toPx()
                Identity.AURORA, Identity.VAPOR -> cell.minDimension / 2
                else -> 6.dp.toPx()
            }
            val round = CornerRadius(radius)
            if (ui == Identity.HIFI || ui == Identity.PIXEL) {
                // Activity uses the same lamp pitch as the transport scale.
                val strips = if (ui == Identity.HIFI) 5 else 3
                val h = cell.height / strips
                repeat(strips) { strip ->
                    drawRect(ink, corner + Offset(0f, strip * h), Size(cell.width, h * .8f))
                }
            } else drawRoundRect(ink, corner, cell, round)
            if (i == chosen) drawRoundRect(colors.onSurface, corner, cell, round,
                style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
        }
    }
}

@Composable
private fun InspectableChart(labels: List<String>, values: List<Long>, height: Int, hit: (Offset) -> Int,
                             plot: DrawScope.(Int) -> Unit) {
    if (values.isEmpty() || labels.size != values.size) return
    var index by remember(labels) { mutableIntStateOf(values.indices.maxBy { values[it] }) }
    val detail = labels[index] + "  ·  " + if (values[index] == 0L) "Sem tempo registrado" else listeningTime(values[index])
    val locate by rememberUpdatedState(hit)
    Canvas(Modifier.fillMaxWidth().height(height.dp).pointerInput(labels) {
        detectTapGestures { point ->
            val i = locate(Offset(point.x / size.width, point.y / size.height))
            if (i in labels.indices) index = i
        }
    }.semantics {
        contentDescription = detail
        if (labels.size > 1) {
            progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..labels.lastIndex.toFloat(), labels.size - 2)
            setProgress { index = it.toInt().coerceIn(labels.indices); true }
        }
    }.instrumentKeys(labels.size > 1, step = { index = (index + it).coerceIn(labels.indices) })) { plot(index) }
    Text(detail, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
}
