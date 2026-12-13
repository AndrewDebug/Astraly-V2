package com.andrewdebug.astraly.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.andrewdebug.astraly.data.Artwork
import com.andrewdebug.astraly.data.Track

@Composable
fun Cover(track: Track, modifier: Modifier) = Cover(track.cover, modifier, track.id)

@Composable
fun Cover(url: String?, modifier: Modifier, trackId: String? = null) {
    val context = LocalContext.current
    val local = trackId?.let { LocalCovers.current[it] }
    val candidates = remember(local, url, trackId) {
        listOfNotNull(local) + Artwork.candidates(url, trackId)
    }
    var index by remember(candidates) { mutableIntStateOf(0) }
    val data = candidates.getOrNull(index)
    if (data == null) {
        Icon(Icons.Default.MusicNote, null, modifier)
        return
    }
    val request = remember(context, data) {
        ImageRequest.Builder(context).data(data)
            .precision(Precision.EXACT)
            .allowRgb565(false)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        modifier = modifier,
        contentScale = ContentScale.Crop,
        filterQuality = FilterQuality.High,
        onError = { if (candidates.getOrNull(index) == data) index++ }
    )
}

@Composable
fun SongLabel(title: String, artist: String, modifier: Modifier) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            artist, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
            color = MaterialTheme.colorScheme.onSurfaceVariant, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun TrackRow(
    model: MusicViewModel,
    track: Track,
    playlist: String? = null,
    onPlay: () -> Unit = { model.playback.playNow(track) },
) {
    var menu by remember(track.id) { mutableStateOf(false) }
    var addPlaylist by remember(track.id) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(start = 16.dp, end = 4.dp)
            .heightIn(min = 68.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(track, Modifier.size(46.dp))
        SongLabel(track.title, track.artist, Modifier.weight(1f).padding(horizontal = 12.dp))
        FavoriteButton(model, track)
        DownloadButton(model, track)
        Box {
            IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Mais ações") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem({ Text("Tocar a seguir") }, {
                    menu = false
                    model.playback.enqueue(track, next = true)
                })
                DropdownMenuItem({ Text("Adicionar à fila") }, {
                    menu = false
                    model.playback.enqueue(track)
                })
                DropdownMenuItem({ Text("Adicionar à playlist") }, {
                    menu = false
                    addPlaylist = true
                })
                if (playlist != null) {
                    DropdownMenuItem({ Text("Remover da playlist") }, {
                        menu = false
                        model.save { removeFromPlaylist(playlist, track.id) }
                    })
                }
            }
        }
    }
    if (addPlaylist) PlaylistDialog(model, track) { addPlaylist = false }
}

@Composable
fun FavoriteButton(model: MusicViewModel, track: Track) {
    val library by model.library.collectAsStateWithLifecycle()
    val selected = library.favorites.any { it.id == track.id }
    IconButton({ model.save { favorite(track) } }) {
        if (selected) Icon(Icons.Default.Favorite, "Desfavoritar", tint = MaterialTheme.colorScheme.primary)
        else Icon(Icons.Outlined.FavoriteBorder, "Favoritar")
    }
}

@Composable
fun DownloadButton(model: MusicViewModel, track: Track) {
    val transfers by model.transfers.collectAsStateWithLifecycle()
    val library by model.library.collectAsStateWithLifecycle()
    val transfer = transfers[track.id]
    val downloaded = library.downloads.any { it.id == track.id }
    var confirm by remember(track.id) { mutableStateOf(false) }
    IconButton({ if (downloaded) confirm = true else model.download(track) }) {
        when {
            downloaded -> Icon(Icons.Default.DownloadDone, "Excluir download", tint = MaterialTheme.colorScheme.primary)
            transfer == null -> Icon(Icons.Default.Download, "Baixar")
            transfer.failed -> Icon(Icons.Default.Refresh, "Tentar baixar novamente")
            else -> Box(contentAlignment = Alignment.Center) {
                if (transfer.percent < 0) CircularProgressIndicator(Modifier.size(38.dp), strokeWidth = 2.dp)
                else CircularProgressIndicator({ transfer.percent / 100f }, Modifier.size(38.dp), strokeWidth = 2.dp)
                Icon(Icons.Default.Close, "Cancelar download", Modifier.size(18.dp))
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Excluir download?") },
            text = { Text(track.title) },
            confirmButton = { TextButton({ confirm = false; model.removeDownload(track) }) { Text("Excluir") } },
            dismissButton = { TextButton({ confirm = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
fun PlaylistDialog(model: MusicViewModel, track: Track? = null, dismiss: () -> Unit) {
    val library by model.library.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    fun select(title: String) {
        model.save { playlist(title, track) }
        dismiss()
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(if (track == null) "Nova playlist" else "Adicionar à playlist") },
        text = {
            Column {
                OutlinedTextField(name, { name = it.take(80) }, singleLine = true, label = { Text("Nova playlist") })
                if (track != null) {
                    LazyColumn(Modifier.heightIn(max = 240.dp)) {
                        items(library.playlists.keys.toList()) { title ->
                            TextButton({ select(title) }, Modifier.fillMaxWidth()) { Text(title) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton({ select(name.trim()) }, enabled = name.isNotBlank() && name.trim() !in library.playlists) {
                Text("Criar")
            }
        },
        dismissButton = { TextButton(dismiss) { Text("Cancelar") } }
    )
}

@Composable
fun Heading(title: String, action: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleLarge)
        action()
    }
}

@Composable
fun Empty(message: String, retry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message)
        if (retry != null) TextButton(retry) { Text("Tentar novamente") }
    }
}
