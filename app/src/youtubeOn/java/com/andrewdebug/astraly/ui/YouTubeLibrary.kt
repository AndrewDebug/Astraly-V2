package com.andrewdebug.astraly.ui

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp

internal data class ImportedPlaylist(val playlist: ChannelPlaylist, val videos: List<YouTubeVideo>)

// Keep authorized metadata out of the music catalog, backups, playback and download queues.
internal object ImportedPlaylists {
    private const val TTL = 6 * 60 * 60 * 1000L
    private val main = Handler(Looper.getMainLooper())
    private val expire = Runnable { clear() }
    private var owner: String? = null
    private var deadline = 0L
    var lists by mutableStateOf(emptyList<ImportedPlaylist>())
        private set

    fun connect(channel: String?) {
        if (owner != channel) clear()
        owner = channel
    }

    fun clear() {
        main.removeCallbacks(expire)
        owner = null
        lists = emptyList()
        deadline = 0L
    }

    fun prune() {
        if (deadline > 0 && SystemClock.elapsedRealtime() >= deadline) clear()
    }

    fun put(channel: String, entry: ChannelPlaylist, items: List<YouTubeVideo>) {
        prune()
        connect(channel)
        val rest = lists.filterNot { it.playlist.id == entry.id }
        check(rest.sumOf { it.videos.size } + items.size <= 20000)
        if (deadline == 0L) {
            deadline = SystemClock.elapsedRealtime() + TTL
            main.postDelayed(expire, TTL)
        }
        lists = listOf(ImportedPlaylist(entry, items)) + rest
    }

    fun remove(id: String) {
        lists = lists.filterNot { it.playlist.id == id }
        if (lists.isEmpty()) clear()
    }
}

@Composable
internal fun YouTubeLibrary(query: String) {
    val lists = ImportedPlaylists.lists
    if (lists.isEmpty()) return
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ -> ImportedPlaylists.prune() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val filtered = remember(lists, query) { lists.filter { it.playlist.title.contains(query, true) } }
    if (filtered.isEmpty()) return
    var show by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf<String?>(null) }
    TextButton({ current = null; show = true }, Modifier.padding(horizontal = 12.dp)) {
        Text("YouTube · Playlists importadas (${filtered.size})")
    }
    if (!show) return
    val selected = filtered.find { it.playlist.id == current }
    val context = LocalContext.current
    val handler = LocalUriHandler.current
    GlassSheet({ if (selected != null) current = null else show = false }) {
        key(current) {
            LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    Heading("YouTube") {
                        IconButton({ show = false }) { Icon(Icons.Rounded.Close, "Fechar") }
                    }
                }
                if (selected == null) {
                    items(filtered) { row ->
                        ListItem(headlineContent = { Text(row.playlist.title) },
                            supportingContent = { Text("${row.videos.size} vídeos") },
                            modifier = Modifier.clickable { current = row.playlist.id })
                    }
                } else {
                    item {
                        AudioNote(selected.playlist.title)
                        Row(Modifier.padding(horizontal = 12.dp)) {
                            TextButton({ current = null }) { Text("Voltar") }
                            TextButton({ ImportedPlaylists.remove(selected.playlist.id); current = null }) {
                                Text("Remover da Biblioteca")
                            }
                        }
                    }
                    items(selected.videos) { video ->
                        ListItem(headlineContent = { Text(video.title) },
                            trailingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Abrir no YouTube") },
                            modifier = Modifier.clickable {
                                try { handler.openUri("https://www.youtube.com/watch?v=" + Uri.encode(video.id)) }
                                catch (_: IllegalArgumentException) {
                                    Toast.makeText(context, "Não foi possível abrir o YouTube.", Toast.LENGTH_SHORT).show()
                                }
                            })
                    }
                }
            }
        }
    }
}
