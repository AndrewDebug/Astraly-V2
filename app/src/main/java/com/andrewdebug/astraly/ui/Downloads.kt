package com.andrewdebug.astraly.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
            LinearProgressIndicator(progress = { done.toFloat() / tracks.size }, modifier = Modifier.padding(vertical = 8.dp))
        }
        if (missing > 0 || !known) {
            FilledTonalButton({
                if (missing == 0) model.download(emptyList(), album) else confirm = true
            }) {
                Icon(Icons.Default.Download, null)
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
    val resume = transfer.failed || transfer.paused
    val colors = MaterialTheme.colorScheme
    val tint = when {
        transfer.failed -> colors.error
        transfer.paused -> colors.secondary
        transfer.active -> colors.primary
        else -> colors.onSurfaceVariant
    }
    Column(Modifier.padding(horizontal = LocalSpacing.current.gutter, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cover(song, Modifier.size(44.dp))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(song.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(transfer.stage + if (transfer.percent >= 0) " • ${transfer.percent}%" else "",
                    style = MaterialTheme.typography.bodySmall, color = tint)
            }
            IconButton({ model.controlDownload(song.id, if (resume) DownloadAction.RESUME else DownloadAction.PAUSE) }) {
                when {
                    transfer.failed -> Icon(Icons.Default.Refresh, "Tentar novamente")
                    resume -> Icon(Icons.Default.PlayArrow, "Retomar")
                    else -> Icon(Icons.Default.Pause, "Pausar")
                }
            }
            IconButton({ model.controlDownload(song.id, DownloadAction.CANCEL) }) { Icon(Icons.Default.Close, "Cancelar download") }
        }
        transfer.reason?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = tint) }
        if (transfer.percent >= 0) LinearProgressIndicator(
            progress = { transfer.percent / 100f }, color = tint, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
        )
        Text(buildString {
            append(sizeLabel(transfer.bytes))
            if (transfer.total > 0) append(" / ${sizeLabel(transfer.total)}")
            if (transfer.rate > 0) {
                append(" • ${sizeLabel(transfer.rate)}/s")
                if (transfer.total > transfer.bytes) append(" • ~${time((transfer.total - transfer.bytes) * 1000 / transfer.rate)} restantes")
            }
        }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
