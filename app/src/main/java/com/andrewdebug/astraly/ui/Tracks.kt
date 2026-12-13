package com.andrewdebug.astraly.ui

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.size.Precision
import com.andrewdebug.astraly.data.Artwork
import com.andrewdebug.astraly.data.Track

@Composable
fun Cover(track: Track, modifier: Modifier) = Cover(track.cover, modifier, track.id)

@Composable
fun Cover(
    url: String?,
    modifier: Modifier,
    trackId: String? = null,
    shape: Shape = MaterialTheme.shapes.small,
    previousArtwork: MemoryCache.Key? = null,
    onBitmap: ((Bitmap, MemoryCache.Key?) -> Unit)? = null,
) {
    val context = LocalContext.current
    val local = trackId?.let { LocalCovers.current[it] }
    val candidates = remember(local, url, trackId) {
        listOfNotNull(local) + Artwork.candidates(url, trackId)
    }
    var index by remember(candidates) { mutableIntStateOf(0) }
    val data = candidates.getOrNull(index)
    val sampleColor = onBitmap != null
    Box(modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainer), Alignment.Center) {
        if (data == null) {
            AstralyStar(Modifier.fillMaxSize(.48f))
            return@Box
        }
        val request = remember(context, data, sampleColor, previousArtwork) {
            ImageRequest.Builder(context).data(data)
                .precision(Precision.EXACT)
                .allowRgb565(false)
                .apply {
                    if (sampleColor) allowHardware(false)
                    if (previousArtwork != null) {
                        placeholderMemoryCacheKey(previousArtwork)
                        crossfade(200)
                    }
                }
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.High,
            onSuccess = { state ->
                val bitmap = (state.result.drawable as? BitmapDrawable)?.bitmap
                if (bitmap != null) onBitmap?.invoke(bitmap, state.result.memoryCacheKey)
            },
            onError = { if (candidates.getOrNull(index) == data) index++ }
        )
    }
}

@Composable
fun SongLabel(title: String, artist: String, modifier: Modifier, track: Track? = null) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            artist, if (track != null) Modifier.artistLink(track) else Modifier, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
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
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Reproduzir", onClick = onPlay)
            .padding(start = LocalSpacing.current.gutter, end = LocalSpacing.current.tiny)
            .heightIn(min = 68.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(track, Modifier.size(48.dp).artistLink(track))
        SongLabel(track.title, track.artist, Modifier.weight(1f).padding(horizontal = LocalSpacing.current.medium), track)
        FavoriteButton(model, track)
        DownloadButton(model, track)
        IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Mais ações") }
    }
    if (menu) TrackActions(model, track, playlist, { menu = false }, onPlay)
}

@Composable
internal fun TrackActions(
    model: MusicViewModel, track: Track, playlist: String?, dismiss: () -> Unit, play: () -> Unit
) {
    val open = LocalCatalog.current
    var picker by remember(track.id) { mutableStateOf(false) }
    if (picker) {
        PlaylistDialog(model, track, dismiss)
        return
    }
    GlassSheet(onDismissRequest = dismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = LocalSpacing.current.large)) {
            Row(
                Modifier.fillMaxWidth().clickable { dismiss(); play() }.padding(horizontal = LocalSpacing.current.large),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Cover(track, Modifier.size(52.dp))
                SongLabel(track.title, track.artist, Modifier.weight(1f).padding(horizontal = LocalSpacing.current.medium))
                FavoriteButton(model, track)
                DownloadButton(model, track)
            }
            Spacer(Modifier.height(LocalSpacing.current.medium))
            DropdownMenuItem({ Text("Abrir artista") }, { dismiss(); open(track.artistRoute()) })
            track.albumId?.let { id ->
                DropdownMenuItem({ Text("Abrir álbum") }, {
                    dismiss()
                    open(CatalogRoute(id, "Álbum", true, track.cover, track.artist, track.artistId))
                })
            }
            DropdownMenuItem({ Text("Tocar a seguir") }, { dismiss(); model.playback.enqueue(track, next = true) })
            DropdownMenuItem({ Text("Adicionar à fila") }, { dismiss(); model.playback.enqueue(track) })
            DropdownMenuItem({ Text("Adicionar à playlist") }, { picker = true })
            if (playlist != null) {
                DropdownMenuItem({ Text("Remover da playlist") }, {
                    dismiss()
                    model.save { removeFromPlaylist(playlist, track.id) }
                })
            }
        }
    }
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
        GlassDialog(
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
    GlassDialog(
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
internal fun PlayAllButton(onClick: () -> Unit) {
    FilledTonalButton(onClick) {
        Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
        Spacer(Modifier.width(LocalSpacing.current.tiny))
        Text("Tocar tudo")
    }
}

@Composable
fun Heading(title: String, page: Boolean = false, action: @Composable () -> Unit = {}) {
    val spacing = LocalSpacing.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = spacing.gutter).heightIn(min = if (page) 72.dp else 56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title, Modifier.weight(1f).semantics { heading() }, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = if (page) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge
        )
        action()
    }
}

@Composable
fun Empty(message: String, retry: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().padding(LocalSpacing.current.section),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(LocalSpacing.current.small)
    ) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (retry != null) FilledTonalButton(retry) { Text("Tentar novamente") }
    }
}
