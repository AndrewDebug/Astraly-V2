package com.andrewdebug.astraly.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.andrewdebug.astraly.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class ShelfItem(val key: String, val mix: Mix, val info: PlaylistInfo?, val offline: Int) {
    val smart get() = info == null
    val status get() = when {
        offline == 0 -> trackCount(mix.tracks.size)
        offline == mix.tracks.size -> "Offline • " + trackCount(offline)
        else -> "$offline de ${mix.tracks.size} offline"
    }
}

@Composable
internal fun rememberShelf(library: Library): List<ShelfItem> {
    val result by produceState(emptyList<ShelfItem>(), library) {
        value = withContext(Dispatchers.Default) {
            val offline = library.downloads.mapTo(hashSetOf()) { it.id }
            fun item(key: String, mix: Mix, info: PlaylistInfo?) =
                ShelfItem(key, mix, info, mix.tracks.count { it.id in offline })
            library.playlists.map { (name, tracks) ->
                val info = library.playlistInfo[name] ?: PlaylistInfo()
                item("p$name", Mix(name, info.description, tracks), info)
            } + Taste(library).smartLists().mapIndexed { index, mix -> item("s$index", mix, null) }
        }
    }
    return result
}

@Composable
internal fun PlaylistArt(row: ShelfItem, modifier: Modifier) {
    Box(modifier.aspectRatio(1f)) {
        val image = row.info?.image
        if (image != null) Cover(image, Modifier.fillMaxSize(), shape = MaterialTheme.shapes.medium)
        else MixCover(row.mix)
        if (row.info?.pinned == true) Surface(Modifier.align(Alignment.TopEnd), shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.primaryContainer) {
            IdentityIcon(Icons.Rounded.PushPin, "Fixada", Modifier.padding(4.dp).size(16.dp))
        }
    }
}

@Composable
internal fun PlaylistShelf(model: MusicViewModel, library: Library, shelf: List<ShelfItem>, query: String, compact: Boolean, header: @Composable () -> Unit, open: (String) -> Unit) {
    val ui = LocalIdentity.current
    var grid by rememberSaveable(ui.id) {
        mutableStateOf(ui == Identity.MOSAIC || ui == Identity.AURORA || ui == Identity.VAPOR)
    }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var sorting by remember { mutableStateOf(false) }
    var create by remember { mutableStateOf(false) }
    val rows = remember(shelf, query, filter, sort) {
        val filtered = shelf.filter { row ->
            val eligible = when (filter) {
                1 -> !row.smart
                2 -> row.smart
                3 -> row.offline > 0 && row.offline == row.mix.tracks.size
                4 -> row.info?.pinned == true
                else -> true
            }
            eligible && (row.mix.name.contains(query, true) || row.mix.description.contains(query, true) ||
                row.mix.tracks.any { it.matches(query) })
        }
        val sorted = when (sort) {
            1 -> filtered.sortedBy { it.mix.name.lowercase() }
            2 -> filtered.sortedByDescending { it.mix.tracks.size }
            else -> filtered
        }
        sorted.sortedByDescending { it.info?.pinned == true }
    }
    val spacing = LocalSpacing.current
    val tools: @Composable () -> Unit = {
        Heading("Playlists") {
            IconButton({ sorting = true }) { IdentityIcon(Icons.AutoMirrored.Rounded.Sort, "Ordenar playlists") }
            IconButton({ grid = !grid }) { IdentityIcon(if (grid) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView, "Alternar lista e grade") }
            FilledTonalIconButton({ create = true }) { IdentityIcon(Icons.Rounded.Add, "Criar playlist") }
        }
        Filters(listOf("Todas", "Minhas", "Inteligentes", "Offline", "Fixadas"), filter) { filter = it }
    }
    val scrollTools = ui != Identity.NEBULA || compact
    if (!scrollTools) tools()
    val list = key(filter, query, sort, grid) { rootListState() }
    val availableWidth = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
    val columns = if (!grid) 1 else if (ui == Identity.NEBULA && availableWidth >= 278 * fontScale) 2
        else (availableWidth / (145 * fontScale)).toInt().coerceIn(1, 4)
    val groups = remember(rows, columns) { rows.chunked(columns) }
    LazyColumn(state = list, contentPadding = PaddingValues(start = spacing.gutter, end = spacing.gutter,
        top = spacing.small, bottom = LocalBottomSpace.current + 16.dp),
        verticalArrangement = Arrangement.spacedBy(spacing.medium)) {
        if (scrollTools) item("playlist-tools") {
            header()
            tools()
        }
        if (rows.isEmpty()) item { Empty("Nenhuma playlist nesta seleção. Use + para criar uma.") }
        itemsIndexed(groups) { rowIndex, group ->
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.medium)) {
                group.forEachIndexed { slot, row ->
                    val accent = ui == Identity.MOSAIC && rowIndex % columns == slot
                    val action = Modifier.weight(if (accent) 1.22f else 1f).clickable { open(row.key) }
                    if (ui != Identity.NEBULA) CollectionArt(row.mix.name,
                        (if (row.smart) "Inteligente • " else "") + row.status, action,
                        rowIndex * columns + slot, grid) { bounds -> PlaylistArt(row, bounds) }
                    else if (grid) Column(action) {
                        PlaylistArt(row, Modifier.fillMaxWidth())
                        PlaylistLabel(row, Modifier.padding(top = 8.dp))
                    } else Row(action, verticalAlignment = Alignment.CenterVertically) {
                        PlaylistArt(row, Modifier.width(if (ui == Identity.NEBULA) 64.dp else ui.artSize.dp))
                        PlaylistLabel(row, Modifier.weight(1f).padding(start = 14.dp))
                        IdentityIcon(Icons.Rounded.ChevronRight, null)
                    }
                }
                repeat(columns - group.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    if (create) PlaylistEditor(model, library, null, { create = false }) { create = false; open("p$it") }
    if (sorting) ChoiceSheet("Ordenar playlists", listOf("Ordem da biblioteca", "Nome", "Quantidade de faixas"),
        sort, { sorting = false }) { sort = it }
}

@Composable
private fun PlaylistLabel(row: ShelfItem, modifier: Modifier) {
    Column(modifier) {
        Text(row.mix.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
        Text((if (row.smart) "Inteligente • " else "") + row.status, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun PlaylistEditor(model: MusicViewModel, library: Library, old: String?, dismiss: () -> Unit, done: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(old.orEmpty()) }
    val info = library.playlistInfo[old]
    var description by rememberSaveable { mutableStateOf(info?.description.orEmpty()) }
    var image by rememberSaveable { mutableStateOf(info?.image) }
    val resolver = LocalContext.current.contentResolver
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) image = uri.toString()
    }
    val valid = name.trim().isNotEmpty() && (old == name.trim() || name.trim() !in library.playlists)
    GlassDialog(dismiss, title = { Text(if (old == null) "Nova playlist" else "Editar playlist") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (LocalIdentity.current != Identity.NEBULA) {
                val tracks = library.playlists[old].orEmpty()
                CollectionArt(name.ifBlank { if (old == null) "Nova playlist" else old },
                    description.ifBlank { trackCount(tracks.size) }, Modifier.fillMaxWidth()
                        .clickable(onClickLabel = "Escolher capa") { pick.launch(arrayOf("image/*")) }) { bounds ->
                    if (image != null) Cover(image, bounds)
                    else Box(bounds, Alignment.Center) { MixCover(Mix(name, description, tracks)) }
                }
            } else if (image != null) Cover(image, Modifier.size(96.dp).align(Alignment.CenterHorizontally))
            TextButton({ pick.launch(arrayOf("image/*")) }) { Text("Escolher capa") }
            if (image != null) TextButton({ image = null }) { Text("Usar capa automática") }
            val duplicate = name.isNotBlank() && !valid
            CaptionField(if (duplicate) "Nome já usado" else "Nome", name, invalid = duplicate) { name = it.take(80) }
            CaptionField("Descrição", description, lines = 5) { description = it.take(600) }
        }
    }, confirmButton = {
        TextButton({
            val title = name.trim()
            val cover = image
            if (cover != null && cover != info?.image) {
                try {
                    resolver.takePersistableUriPermission(android.net.Uri.parse(cover), Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: SecurityException) {
                    model.messages.tryEmit("Escolha uma imagem com acesso permanente")
                    return@TextButton
                }
            }
            model.save {
                if (editPlaylist(old, title, description.trim(), cover)) done(title)
                else model.messages.tryEmit("Nome de playlist indisponível")
            }
        }, enabled = valid) { Text("Salvar") }
    }, dismissButton = { TextButton(dismiss) { Text("Cancelar") } })
}
