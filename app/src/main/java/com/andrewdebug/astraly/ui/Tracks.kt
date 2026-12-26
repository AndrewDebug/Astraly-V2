package com.andrewdebug.astraly.ui

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.size.Precision
import com.andrewdebug.astraly.data.Artwork
import com.andrewdebug.astraly.data.DownloadAction
import com.andrewdebug.astraly.data.PlayEvent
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
        if (trackId?.startsWith("connect:") == true || url?.startsWith("connect-art:") == true)
            listOfNotNull(url)
        else listOfNotNull(local) + Artwork.candidates(url, trackId)
    }
    var index by remember(candidates) { mutableIntStateOf(0) }
    val data = candidates.getOrNull(index)
    val sampleColor = onBitmap != null
    Box(modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainer), Alignment.Center) {
        if (data == null) {
            EmptySleeve(Modifier.fillMaxSize())
            return@Box
        }
        val request = remember(context, data, sampleColor, previousArtwork) {
            val external = data.startsWith("connect-art:")
            val source = if (external) (context.applicationContext as com.andrewdebug.astraly.Astraly).connect.image(data) else data
            ImageRequest.Builder(context).data(source)
                .apply { if (external) diskCachePolicy(coil.request.CachePolicy.DISABLED) }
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
            contentScale = if (LocalIdentity.current == Identity.DISC) ContentScale.Fit else ContentScale.Crop,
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
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            artist, if (track != null) Modifier.artistLink(track) else Modifier, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
            color = MaterialTheme.colorScheme.onSurfaceVariant, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun TrackRow(
    model: MusicViewModel,
    track: Track,
    playlist: String? = null,
    event: PlayEvent? = null,
    onPlay: () -> Unit = { model.playback.playNow(track) },
) {
    var menu by remember(track.id) { mutableStateOf(false) }
    if (LocalIdentity.current != Identity.NEBULA) {
        InterfaceTrack(model, track, onPlay) { menu = true }
    } else Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Reproduzir", onClick = onPlay)
            .padding(start = LocalSpacing.current.gutter, end = LocalSpacing.current.tiny)
            .heightIn(min = 68.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(track, Modifier.size(48.dp).artistLink(track))
        SongLabel(track.title, track.artist, Modifier.weight(1f).padding(horizontal = LocalSpacing.current.medium), track)
        FavoriteButton(model, track)
        DownloadButton(model, track)
        IconButton({ menu = true }) { IdentityIcon(Icons.Default.MoreVert, "Mais ações") }
    }
    if (menu) TrackActions(model, track, playlist, { menu = false }, event, onPlay)
}

private val versionSuffix = Regex(
    """(?i)\s*[\[(](?:live|ao vivo|acoustic|acústic[oa]|demo|remaster|official video)[^\])]*[\])]\s*$"""
)

@Composable
internal fun TrackActions(
    model: MusicViewModel, track: Track, playlist: String?, dismiss: () -> Unit, event: PlayEvent? = null, play: () -> Unit
) {
    val open = LocalCatalog.current
    val versions = LocalVersions.current
    var radio by remember(track.id) { mutableStateOf(false) }
    if (radio) {
        RadioDialog(model, com.andrewdebug.astraly.data.RadioSeed(track), dismiss)
        return
    }
    var picker by remember(track.id) { mutableStateOf(false) }
    if (picker) {
        PlaylistDialog(model, track, dismiss = dismiss)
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
            val commands = buildList {
                add(Command(Icons.Default.Person, "Abrir artista") { dismiss(); open(track.artistRoute()) })
                track.albumId?.let { id ->
                    add(Command(Icons.Default.Album, "Abrir álbum") {
                        dismiss()
                        open(CatalogRoute(id, track.album ?: "Álbum", true, track.cover, track.artist, track.artistId))
                    })
                }
                add(Command(Icons.Default.Radio, "Iniciar rádio") { radio = true })
                add(Command(Icons.Default.Search, "Encontrar outras versões") {
                    dismiss()
                    val base = track.title.replace(versionSuffix, "").trim().ifBlank { track.title }
                    versions("${track.artist} $base".trim())
                })
                add(Command(Icons.Default.SkipNext, "Tocar a seguir") { dismiss(); model.playback.enqueue(track, next = true) })
                add(Command(Icons.Default.Add, "Adicionar à fila") { dismiss(); model.playback.enqueue(track) })
                add(Command(Icons.Default.LibraryMusic, "Adicionar à playlist") { picker = true })
                if (event != null) add(Command(Icons.Default.Delete, "Remover do histórico") {
                    dismiss()
                    model.save { removeHistory(event) }
                })
                if (playlist != null) add(Command(Icons.Default.RemoveCircleOutline, "Remover da playlist") {
                    dismiss()
                    model.save { removeFromPlaylist(playlist, track.id) }
                })
            }
            ActionBoard(commands, Modifier.padding(horizontal = LocalSpacing.current.small))
        }
    }
}

@Composable
fun FavoriteButton(model: MusicViewModel, track: Track) {
    if (track.id.startsWith("connect:")) return
    val library by model.library.collectAsStateWithLifecycle()
    val selected = library.favorites.any { it.id == track.id }
    IconButton({ model.save { favorite(track) } }) {
        if (selected) IdentityIcon(Icons.Default.Favorite, "Desfavoritar", tint = MaterialTheme.colorScheme.primary)
        else IdentityIcon(Icons.Outlined.FavoriteBorder, "Favoritar")
    }
}

@Composable
fun DownloadButton(model: MusicViewModel, track: Track) {
    if (track.id.startsWith("connect:")) return
    val transfers by model.transfers.collectAsStateWithLifecycle()
    val library by model.library.collectAsStateWithLifecycle()
    val transfer by remember(track.id) { derivedStateOf { transfers[track.id] } }
    val job = transfer
    val downloaded = library.downloads.any { it.id == track.id }
    var confirm by remember(track.id) { mutableStateOf(false) }
    var authorize by remember(track.id) { mutableStateOf(false) }
    if (authorize) DownloadConsent(track.title, { authorize = false }) { model.download(listOf(track)) }
    IconButton({
        when {
            downloaded -> confirm = true
            job == null -> authorize = true
            job.failed || job.paused -> model.controlDownload(track.id, DownloadAction.RESUME)
            else -> model.controlDownload(track.id, DownloadAction.PAUSE)
        }
    }) {
        when {
            downloaded -> IdentityIcon(Icons.Default.DownloadDone, "Excluir download", tint = MaterialTheme.colorScheme.primary)
            job == null -> IdentityIcon(Icons.Default.Download, "Baixar")
            job.paused -> IdentityIcon(Icons.Default.PlayArrow, "Retomar download")
            job.failed -> IdentityIcon(Icons.Default.Refresh, "Tentar baixar novamente", tint = MaterialTheme.colorScheme.error)
            !job.active -> IdentityIcon(Icons.Default.Schedule, "Na fila • pausar download",
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> Box(contentAlignment = Alignment.Center) {
                if (job.percent < 0) CircularProgressIndicator(Modifier.size(38.dp), strokeWidth = 2.dp)
                else CircularProgressIndicator({ job.percent / 100f }, Modifier.size(38.dp), strokeWidth = 2.dp)
                IdentityIcon(Icons.Default.Pause, "Pausar download", Modifier.size(18.dp))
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
fun PlaylistDialog(model: MusicViewModel, track: Track? = null, batch: List<Track> = listOfNotNull(track), dismiss: () -> Unit) {
    val library by model.library.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    fun select(title: String) {
        model.save { addSongs(title, batch) }
        dismiss()
    }
    GlassDialog(
        onDismissRequest = dismiss,
        title = { Text(if (batch.isEmpty()) "Nova playlist" else "Adicionar à playlist") },
        text = {
            Column {
                CaptionField("Nova playlist", name) { name = it.take(80) }
                if (batch.isNotEmpty()) {
                    LazyColumn(Modifier.heightIn(max = 240.dp)) {
                        items(library.playlists.keys.toList()) { title ->
                            if (LocalIdentity.current == Identity.NEBULA)
                                TextButton({ select(title) }, Modifier.fillMaxWidth()) { Text(title) }
                            else ActionBoard(listOf(Command(Icons.Default.LibraryMusic, title) { select(title) }))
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
    val label = "Tocar tudo"
    when (LocalIdentity.current) {
        Identity.HIFI -> SelectorButton(false, onClick, Modifier.width(58.dp)) { Icon(Icons.Default.PlayArrow, label) }
        Identity.CASSETTE -> DeckSwitch(Modifier.size(54.dp), false, true, onClick) { Icon(Icons.Default.PlayArrow, label) }
        Identity.PIXEL -> IconButton(onClick) { DotSymbol(Sprite.PLAY, label) }
        Identity.VAPOR -> IconButton(onClick) { Icon(Icons.Default.PlayArrow, label, tint = Midnight) }
        Identity.MOSAIC -> FilledIconButton(onClick) { Icon(Icons.Default.PlayArrow, label) }
        Identity.MONOLITH -> IconButton(onClick) { Icon(Icons.Default.PlayArrow, label) }
        Identity.AURORA -> TextButton(onClick) { Text("Tocar", style = MaterialTheme.typography.titleLarge) }
        Identity.DISC, Identity.LUMEN, Identity.NEBULA -> FilledTonalButton(onClick) {
            IdentityIcon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
            Spacer(Modifier.width(LocalSpacing.current.tiny))
            Text(label)
        }
    }
}

@Composable
fun Heading(title: String, page: Boolean = false, action: @Composable () -> Unit = {}) {
    val spacing = LocalSpacing.current
    val ui = LocalIdentity.current
    if (ui != Identity.NEBULA) {
        if (ui == Identity.VAPOR) {
            // TextButton reads the scheme directly, even inside a dark LocalContentColor.
            val surface = MaterialTheme.colorScheme
            val ribbon = remember(surface) { surface.copy(primary = Midnight, onPrimary = Lagoon,
                onSurface = Midnight, onSurfaceVariant = Midnight, secondary = Midnight) }
            EditionHeading(title, page) { MaterialTheme(colorScheme = ribbon) { action() } }
        } else EditionHeading(title, page, action)
        return
    }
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
    Vacant(message, retry)
}
