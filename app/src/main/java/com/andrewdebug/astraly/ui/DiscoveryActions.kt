package com.andrewdebug.astraly.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.andrewdebug.astraly.data.Mix
import com.andrewdebug.astraly.data.RadioSeed
import com.andrewdebug.astraly.data.Track
import kotlinx.coroutines.CancellationException

@Composable
internal fun RadioDialog(model: MusicViewModel, seed: RadioSeed, dismiss: () -> Unit) {
    var tracks by remember(seed) { mutableStateOf<List<Track>?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(seed, attempt) {
        tracks = null
        tracks = try { model.radioTracks(seed) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { emptyList() }
    }
    GlassDialog(dismiss, title = { Text("Iniciar rádio") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(seed.name, style = MaterialTheme.typography.titleMedium)
            when {
                tracks == null -> Text("Procurando músicas relacionadas…")
                tracks.isNullOrEmpty() -> Text("Nenhuma recomendação disponível. A fila foi mantida.")
                else -> Text("A rádio substituirá a fila atual. Você pode adicionar, mover e remover músicas normalmente.")
            }
        }
    }, confirmButton = {
        val songs = tracks
        if (songs != null && songs.isEmpty()) TextButton({ attempt++ }) { Text("Tentar novamente") }
        else TextButton({
            model.startRadio(seed, songs.orEmpty())
            dismiss()
        }, enabled = !songs.isNullOrEmpty()) { Text("Iniciar rádio") }
    }, dismissButton = { TextButton(dismiss) { Text("Cancelar") } })
}

@Composable
internal fun ArtistActions(model: MusicViewModel, route: CatalogRoute, dismiss: () -> Unit) {
    val open = LocalCatalog.current
    var radio by remember(route) { mutableStateOf(false) }
    if (radio) RadioDialog(model, RadioSeed(route.name, route.id), dismiss)
    else GlassSheet(dismiss) {
        Heading(route.name)
        DropdownMenuItem({ Text("Abrir artista") }, { dismiss(); open(route) })
        DropdownMenuItem({ Text("Iniciar rádio") }, { radio = true }, leadingIcon = { Icon(Icons.Rounded.Radio, null) })
    }
}

@Composable
internal fun MixShelf(model: MusicViewModel, mixes: List<Mix>) {
    val spacing = LocalSpacing.current
    var selected by remember { mutableStateOf<Mix?>(null) }
    Heading("Seus mixes")
    LazyRow(contentPadding = PaddingValues(horizontal = spacing.gutter),
        horizontalArrangement = Arrangement.spacedBy(spacing.medium)) {
        items(mixes, key = { it.name }) { mix ->
            Column(Modifier.width(148.dp).clickable { selected = mix }) {
                MixCover(mix)
                Text(mix.name, Modifier.padding(top = spacing.small), style = MaterialTheme.typography.titleSmall)
                Text(mix.description, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    selected?.let { mix ->
        val player = model.playback
        GlassSheet({ selected = null }) {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 640.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    Heading(mix.name)
                    Text(mix.description, Modifier.padding(horizontal = spacing.gutter))
                    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically) {
                        Button({ player.playAll(mix.tracks); selected = null }) { Text("Tocar") }
                        IconButton({ player.playAll(mix.tracks.shuffled()); selected = null }) {
                            Icon(Icons.Rounded.Shuffle, "Reprodução aleatória")
                        }
                        IconButton({
                            val queue = player.state.value
                            val used = queue.upcoming.mapTo(hashSetOf()) { it.track.id }
                            queue.current?.let { used.add(it.id) }
                            val additions = mix.tracks.filter { used.add(it.id) }
                            additions.forEach { player.enqueue(it) }
                            model.messages.tryEmit(if (additions.isEmpty()) "O mix já está na fila" else "Mix adicionado à fila")
                            selected = null
                        }) { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, "Adicionar à fila") }
                        IconButton({
                            model.save {
                                val title = saveMix(mix.name, mix.tracks)
                                model.messages.tryEmit("Playlist salva • $title")
                            }
                            selected = null
                        }) { Icon(Icons.Rounded.LibraryAdd, "Salvar como playlist") }
                    }
                }
                itemsIndexed(mix.tracks, key = { _, track -> track.id }) { index, track ->
                    TrackRow(model, track) { player.playAll(mix.tracks, index); selected = null }
                }
            }
        }
    }
}

@Composable
internal fun MixCover(mix: Mix) {
    val images = remember(mix) { mix.tracks.filter { it.cover != null }.distinctBy { it.cover }.take(4) }
    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.medium), Alignment.Center) {
        when (images.size) {
            0 -> AstralyStar(Modifier.size(54.dp))
            1 -> Cover(images.first(), Modifier.fillMaxSize())
            else -> Column {
                repeat(2) { row ->
                    Row(Modifier.weight(1f)) {
                        repeat(2) { col ->
                            val track = images[(row * 2 + col) % images.size]
                            Cover(track.cover, Modifier.weight(1f).fillMaxHeight(), track.id, RectangleShape)
                        }
                    }
                }
            }
        }
    }
}
