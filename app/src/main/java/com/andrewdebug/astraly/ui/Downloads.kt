package com.andrewdebug.astraly.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import com.andrewdebug.astraly.ui.Identity.*
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.DownloadAction
import com.andrewdebug.astraly.data.OfflineAlbum
import com.andrewdebug.astraly.data.Transfer

@Composable
internal fun DownloadConsent(title: String, dismiss: () -> Unit, accept: () -> Unit) {
    GlassDialog(
        onDismissRequest = dismiss,
        title = { Text("Salvar para ouvir offline?") },
        text = {
            Text("A fonte não informa a permissão de download. Confirme apenas se tiver autorização expressa da fonte e dos titulares para salvar o conteúdo selecionado.\n\n$title")
        },
        confirmButton = { TextButton({ dismiss(); accept() }) { Text("Tenho autorização por escrito") } },
        dismissButton = { TextButton(dismiss) { Text("Cancelar") } }
    )
}

@Composable
internal fun AlbumDownload(model: MusicViewModel, album: OfflineAlbum) {
    val library by model.library.collectAsStateWithLifecycle()
    val jobs by model.transfers.collectAsStateWithLifecycle()
    val albums by model.albums.collectAsStateWithLifecycle()
    val saved = remember(library.downloads) { library.downloads.mapTo(hashSetOf()) { it.id } }
    val tracks = album.tracks
    val done = tracks.count { it.id in saved }
    val pending = tracks.filter { it.id !in saved }
    val failed = pending.filter { jobs[it.id]?.failed == true }
    val missing = pending.count { jobs[it.id] == null }
    val known = albums.any { it.id == album.id }
    var confirm by remember(album.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (known || done > 0) {
            Text("$done de ${tracks.size} faixas disponíveis offline", style = MaterialTheme.typography.labelMedium)
            if (tracks.isNotEmpty()) TransferScale(done.toFloat() / tracks.size, MaterialTheme.colorScheme.primary)
        }
        if (missing > 0 || !known) {
            FilledTonalButton({
                if (missing == 0) model.download(emptyList(), album) else confirm = true
            }) {
                IdentityIcon(Icons.Default.Download, null)
                Spacer(Modifier.width(8.dp))
                Text(if (missing == 0) "Organizar álbum offline" else if (known) "Baixar pendentes" else "Baixar álbum")
            }
        }
        if (failed.isNotEmpty()) {
            TextButton({ failed.forEach { model.controlDownload(it.id, DownloadAction.RESUME) } }) {
                Text("Repetir somente falhas (${failed.size})")
            }
        }
    }
    if (confirm) DownloadConsent("${album.title} • ${trackCount(missing)}", { confirm = false }) {
        model.download(pending.filter { jobs[it.id] == null }, album)
    }
}

private fun sizeLabel(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / 1048576.0)
}

@Composable
internal fun TransferRow(model: MusicViewModel, transfer: Transfer) {
    val song = transfer.track
    var details by remember(song.id, transfer.failed) { mutableStateOf(false) }
    if (details) DownloadErrorDialog(transfer) { details = false }
    val resume = transfer.failed || transfer.paused
    val colors = MaterialTheme.colorScheme
    val tint = when {
        transfer.failed -> colors.error
        transfer.paused -> colors.secondary
        transfer.active -> colors.primary
        else -> colors.onSurfaceVariant
    }
    val row = if (transfer.failed) Modifier.clickable(onClickLabel = "Detalhes do erro") {
        details = true
    } else Modifier
    val ui = LocalIdentity.current
    val type = MaterialTheme.typography
    val line = row.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter, vertical = 8.dp)
    val percent = transfer.percent.takeIf { it >= 0 }?.coerceAtMost(100)
    val state = transfer.stage + if (percent == null) "" else " • $percent%"
    val volume = remember(transfer.bytes, transfer.total) {
        sizeLabel(transfer.bytes) + if (transfer.total > 0) " / ${sizeLabel(transfer.total)}" else ""
    }
    val rate = if (transfer.rate <= 0) "" else buildString {
        append(" • ${sizeLabel(transfer.rate)}/s")
        if (transfer.total > transfer.bytes) append(" • ~${time((transfer.total - transfer.bytes) * 1000 / transfer.rate)} restantes")
    }
    val title: @Composable (Modifier) -> Unit = { bounds ->
        Text(song.title, bounds, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = if (ui == AURORA || ui == VAPOR) type.titleLarge else type.titleSmall)
    }
    val status: @Composable () -> Unit = { Text(state, color = tint, style = type.bodySmall) }
    val progress: @Composable () -> Unit = {
        if (percent != null) TransferScale(percent / 100f, tint)
        Text(volume + rate, style = if (ui == HIFI || ui == PIXEL) type.labelMedium else type.bodySmall,
            color = if (ui == HIFI) Phosphor else colors.onSurfaceVariant)
    }
    val commands: @Composable () -> Unit = {
        val primary = if (resume) DownloadAction.RESUME else DownloadAction.PAUSE
        val icon = when {
            transfer.failed -> Icons.Default.Refresh
            resume -> Icons.Default.PlayArrow
            else -> Icons.Default.Pause
        }
        val label = when {
            transfer.failed -> "Tentar novamente"
            resume -> "Retomar"
            else -> "Pausar"
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TransferKey(ui, { model.controlDownload(song.id, primary) }) { IdentityIcon(icon, label) }
            TransferKey(ui, { model.controlDownload(song.id, DownloadAction.CANCEL) }) {
                IdentityIcon(Icons.Default.Close, "Cancelar download")
            }
        }
    }
    val report: @Composable () -> Unit = {
        transfer.reason?.let { Text(it, style = type.bodySmall, color = tint) }
        if (transfer.failed) Text("Detalhes do erro", color = colors.primary,
            style = type.labelLarge, modifier = Modifier.padding(top = 6.dp))
    }
    when (ui) {
        DISC, LUMEN -> Column(line.housing().padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (ui == DISC) Jewel(Modifier.width(52.dp)) { Cover(song, it) }
                else Cover(song, Modifier.size(48.dp).clip(petal()))
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) { title(Modifier); status() }
                commands()
            }
            progress()
            report()
        }
        NEBULA -> Column(line) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(song, Modifier.size(44.dp))
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) { title(Modifier); status() }
                commands()
            }
            report()
            progress()
        }
        AURORA -> Row(line, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Cover(song.cover, Modifier.fillMaxWidth().aspectRatio(.83f), song.id, RectangleShape)
                commands()
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(song.artist, style = type.labelMedium, color = colors.primary)
                title(Modifier)
                status()
                progress()
                report()
            }
        }
        MONOLITH -> Column(line.housing().padding(top = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (percent != null) Text("$percent%", Modifier.padding(end = 8.dp),
                    style = type.titleMedium, fontFamily = FontFamily.Monospace, color = tint)
                Text(transfer.stage, Modifier.weight(1f), style = type.labelMedium, color = tint)
                commands()
            }
            title(Modifier.fillMaxWidth())
            progress()
            report()
        }
        MOSAIC -> Column(line.housing().padding(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(song, Modifier.size(60.dp))
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) { title(Modifier); status() }
            }
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).background(colors.background, MaterialTheme.shapes.medium).padding(10.dp)) {
                    progress()
                }
                commands()
            }
            report()
        }
        CASSETTE -> Column(line.housing().padding(5.dp), Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth().paperStrip().padding(start = 17.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Cover(song.cover, Modifier.size(39.dp), song.id, RectangleShape)
                Text(song.title, Modifier.weight(1f).padding(start = 9.dp),
                    style = type.titleMedium, color = Carbon, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            progress()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(state, Modifier.weight(1f).padding(end = 5.dp), style = type.labelLarge, color = tint)
                commands()
            }
            report()
        }
        PIXEL -> Column(line.housing().padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DotSymbol(if (transfer.failed) Sprite.CLOSE else if (transfer.active) Sprite.SAVE else Sprite.HOUR, color = tint)
                title(Modifier.weight(1f).padding(start = 9.dp))
            }
            progress()
            Row(verticalAlignment = Alignment.CenterVertically) {
                DotLabel(state, Modifier.weight(1f), color = tint)
                commands()
            }
            report()
        }
        HIFI -> Column(line.rack().padding(horizontal = 15.dp, vertical = 10.dp)) {
            Column(Modifier.fillMaxWidth().inspectionGlass().padding(9.dp)) {
                title(Modifier)
                progress()
                report()
            }
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Pilot(transfer.active)
                Text(state, Modifier.weight(1f).padding(horizontal = 6.dp), color = tint, style = type.labelMedium)
                commands()
            }
        }
        VAPOR -> VaporWindow(state, line) {
            Row(Modifier.fillMaxWidth().padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    title(Modifier)
                    progress()
                    report()
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Cover(song.cover, Modifier.size(64.dp, 76.dp), song.id, Portal)
                    commands()
                }
            }
        }
    }
}

@Composable
private fun TransferKey(ui: Identity, action: () -> Unit, icon: @Composable () -> Unit) {
    when (ui) {
        CASSETTE -> DeckSwitch(Modifier.size(48.dp), false, true, action, content = icon)
        HIFI -> SelectorButton(false, action, Modifier.width(48.dp), content = icon)
        MOSAIC -> Box(Modifier.size(48.dp).padding(2.dp).background(MaterialTheme.colorScheme.background, CircleShape)) {
            IconButton(action, content = icon)
        }
        else -> IconButton(action, content = icon)
    }
}

@Composable
private fun TransferScale(fraction: Float, color: Color) {
    val ui = LocalIdentity.current
    if (ui == NEBULA) LinearProgressIndicator(progress = { fraction }, color = color,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
    else Box(Modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) }) {
        PositionScale(ui, fraction)
    }
}

@Composable
private fun DownloadErrorDialog(transfer: Transfer, dismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val report = transfer.diagnostic ?: buildString {
        // Legacy tickets have no measurements. Do not copy arbitrary stored text.
        val code = Regex("""HTTP (\d{3})\b""").find(transfer.reason.orEmpty())?.groupValues?.get(1)
        if (code != null) appendLine("HTTP $code")
        appendLine("Parcial salvo • ${transfer.bytes} bytes")
        append("Esta falha foi registrada antes do diagnóstico detalhado.")
    }
    var copied by remember(report) { mutableStateOf(false) }
    GlassDialog(
        onDismissRequest = dismiss,
        title = { Text("Detalhes do erro") },
        text = {
            Text(report, modifier = Modifier.verticalScroll(rememberScrollState()),
                style = MaterialTheme.typography.bodyMedium)
        },
        confirmButton = {
            TextButton(onClick = {
                clipboard.setText(AnnotatedString(report))
                copied = true
            }) { Text(if (copied) "Copiado" else "Copiar relatório") }
        },
        dismissButton = { TextButton(dismiss) { Text("Fechar") } }
    )
}
