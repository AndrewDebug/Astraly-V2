package com.andrewdebug.astraly.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import kotlinx.coroutines.CancellationException

internal data class TidalSearch(
    val reference: Track? = null, val submitted: Boolean = false,
    val rows: List<TidalItem> = emptyList(), val loading: Boolean = false,
    val more: Boolean = false, val error: String? = null
)

private val Connection.label get() = when (this) {
    Connection.UNCONFIGURED -> "Integração sem autorização configurada"
    Connection.CONNECTED -> "Conta conectada"
    Connection.CONNECTING -> "Aguardando autorização"
    Connection.EXPIRED -> "Sessão expirada"
    Connection.FAILED -> "A autorização não foi concluída"
    Connection.DISCONNECTED -> "Conta desconectada"
}

@Composable
internal fun TidalSetting(model: MusicViewModel) {
    val client = model.tidal
    val connection by client.connection.collectAsStateWithLifecycle()
    val options by model.tidalAudio.collectAsStateWithLifecycle(TidalSettings())
    val context = LocalContext.current
    var show by remember { mutableStateOf(false) }
    Setting(Icons.Rounded.LibraryMusic, "TIDAL", connection.label, Modifier.clickable { show = true }) {
        Icon(Icons.Rounded.ChevronRight, null)
    }
    if (!show) return
    fun update(edit: TidalSettings.() -> TidalSettings) = model.save { updateTidal(edit) }
    GlassSheet({ show = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Heading("TIDAL") { IconButton({ show = false }) { Icon(Icons.Rounded.Close, "Fechar") } }
            AudioNote(connection.label)
            if (connection == Connection.UNCONFIGURED) {
                AudioNote("Esta build não possui acesso ao catálogo do TIDAL. O player continua usando o YouTube Music.")
            } else {
                AudioNote("Autorização no navegador do TIDAL. A sessão fica só na memória e será encerrada quando expirar ou o processo terminar.")
                val connected = connection == Connection.CONNECTED
                val cancel = connection == Connection.CONNECTING
                FilledTonalButton({
                    if (connected || cancel) {
                        model.clearTidal()
                        client.disconnect()
                    } else client.connect(context)
                }, Modifier.padding(horizontal = LocalSpacing.current.gutter)) {
                    Text(if (connected) "Desconectar e apagar sessão" else if (cancel) "Cancelar conexão" else "Conectar ao TIDAL")
                }
                if (!client.native) AudioNote("Acesso ao catálogo. Reprodução no Astraly indisponível nesta build.")
            }
            if (client.native) {
                SettingsSection("Qualidade solicitada")
                AudioNote("O formato depende da conta, da gravação e da autorização do aplicativo. O player aceita apenas faixas integrais compatíveis.")
                AudioNote("Wi-Fi")
                Choices(TidalQuality.entries, options.wifi, { it.label }) { update { copy(wifi = it) } }
                AudioNote("Dados móveis e outras redes")
                Choices(TidalQuality.entries, options.mobile, { it.label }) { update { copy(mobile = it) } }
                Toggle(Icons.Rounded.HighQuality, "Modo Hi-Fi",
                    "Suspende efeitos internos e sobreposições em faixas TIDAL, inclusive se houver fallback para AAC. O Android ainda pode processar o sinal.",
                    options.hifi) { update { copy(hifi = it) } }
                Toggle(Icons.Rounded.Star, "Priorizar TIDAL",
                    "Em Buscar no TIDAL, prioriza edições sem perdas com metadados equivalentes. Você confirma a gravação.",
                    options.prefer) { update { copy(prefer = it) } }
            }
            TidalLink("https://tidal.com/", "Visitar TIDAL")
        }
    }
}

@Composable
private fun TidalLink(url: String, label: String) {
    val browser = LocalUriHandler.current
    val context = LocalContext.current
    TextButton({
        try { browser.openUri(url) } catch (_: RuntimeException) {
            android.widget.Toast.makeText(context, "Não foi possível abrir o TIDAL.", android.widget.Toast.LENGTH_SHORT).show()
        }
    }, Modifier.padding(horizontal = LocalSpacing.current.gutter)) {
        Text(label)
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.padding(start = 6.dp).size(16.dp))
    }
}

@Composable
internal fun tidalSection(model: MusicViewModel): LazyListScope.() -> Unit {
    val state = model.tidalSearch
    val connected by model.tidal.connection.collectAsStateWithLifecycle()
    val options by model.tidalAudio.collectAsStateWithLifecycle(TidalSettings())
    val sorted = remember(state.rows, state.reference, options.prefer) {
        val ref = state.reference
        if (ref == null) state.rows else state.rows.sortedByDescending { row ->
            val score = row.score(ref)
            if (options.prefer && score >= 95 && row.lossless) score + 10 else score
        }
    }
    LaunchedEffect(connected) {
        if (connected == Connection.CONNECTED && state.submitted && state.rows.isEmpty() && state.error == null)
            model.moreTidal()
    }
    return {
        if (connected != Connection.CONNECTED) item { TidalSetting(model) }
        else {
            item {
                SettingsSection("TIDAL")
                if (state.reference != null) AudioNote("Compare a edição, o álbum e a duração antes de escolher.")
                if (!model.tidal.native) AudioNote("Somente catálogo · reprodução no Astraly indisponível.")
            }
            items(sorted, key = { "tidal:${it.kind}:${it.id}" }) { TidalRow(model, it) }
            if (state.loading) item { TrackSkeleton() }
            if (state.error != null) item { AudioNote(state.error) }
            if (state.submitted && sorted.isEmpty() && !state.loading && state.error == null)
                item { AudioNote("Nenhum resultado do TIDAL nesta seleção.") }
            if (state.more && !state.loading) item {
                TextButton(model::moreTidal, Modifier.padding(horizontal = 16.dp)) {
                    Text(if (state.error != null) "Tentar novamente" else "Mais do TIDAL")
                }
            }
        }
    }
}

private fun TidalItem.route() = CatalogRoute("tidal:$id", title, kind == "albums", cover, artist,
    artistId?.let { "tidal:$it" })

@Composable
private fun TidalRow(model: MusicViewModel, row: TidalItem) {
    val open = LocalCatalog.current
    var details by remember(row) { mutableStateOf(false) }
    val song = row.kind == "tracks"
    val label = when (row.kind) { "artists" -> "Artista"; "albums" -> "Álbum"; else -> "Música" }
    val info = listOfNotNull("TIDAL", label, row.artist.takeIf { it.isNotBlank() },
        row.year, row.duration.takeIf { it > 0 }?.let { time(it) }).joinToString(" · ")
    ListItem(
        headlineContent = { Text(row.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(info, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        leadingContent = {
            Cover(row.cover, Modifier.size(52.dp), shape = if (row.kind == "artists") CircleShape else MaterialTheme.shapes.small)
        },
        trailingContent = { Icon(Icons.Rounded.ChevronRight, null) },
        modifier = Modifier.clickable { if (song) details = true else open(row.route()) }
    )
    if (details) GlassSheet({ details = false }) {
        val track = row.track()
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            Heading(row.title)
            AudioNote(info)
            row.isrc?.let { AudioNote("ISRC · $it") }
            if (row.lossless) AudioNote("Catálogo · " + if ("HIRES_LOSSLESS" in row.tags) "Hi-Res Lossless" else "Lossless")
            if (model.tidal.native) {
                AudioNote("A qualidade efetiva é confirmada no player.")
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button({ details = false; model.playback.playNow(track) }) { Text("Tocar") }
                    IconButton({ details = false; model.playback.enqueue(track) }) { Icon(Icons.Rounded.Add, "Adicionar à fila") }
                    FavoriteButton(model, track)
                }
            } else AudioNote("Acesso ao catálogo. Esta build não reproduz áudio do TIDAL.")
            track.artistId?.let { id ->
                DropdownMenuItem({ Text(track.artist.ifBlank { "Artista" }) }, {
                    details = false
                    open(CatalogRoute(id, track.artist))
                })
            }
            track.albumId?.let { id ->
                DropdownMenuItem({ Text(track.album ?: "Álbum") }, {
                    details = false
                    open(CatalogRoute(id, track.album ?: "Álbum", true, track.cover, track.artist, track.artistId))
                })
            }
            TidalLink(row.link, "Abrir no TIDAL")
        }
    }
}

@Composable
internal fun TidalDetail(model: MusicViewModel, route: CatalogRoute, back: () -> Unit) {
    val connection by model.tidal.connection.collectAsStateWithLifecycle()
    if (connection != Connection.CONNECTED) {
        Column { Heading("TIDAL"); TidalSetting(model); TextButton(back) { Text("Voltar") } }
        return
    }
    val parent = remember(route) {
        TidalItem(if (route.album) "albums" else "artists", route.id.removePrefix("tidal:"), route.name,
            route.artist.orEmpty(), route.cover, route.artistId?.removePrefix("tidal:"), null, null, 0, null, emptySet(), null)
    }
    val cursor = remember(parent) { TidalPages(model.tidal, "", Category.ALL, parent) }
    var rows by remember(cursor) { mutableStateOf(emptyList<TidalItem>()) }
    var loading by remember(cursor) { mutableStateOf(true) }
    var more by remember(cursor) { mutableStateOf(false) }
    var error by remember(cursor) { mutableStateOf<String?>(null) }
    LaunchedEffect(cursor, loading) {
        if (!loading) return@LaunchedEffect
        error = null
        try {
            val page = cursor.next()
            rows = (rows + page).distinctBy { it.kind to it.id }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = (e as? TidalFailure)?.reason ?: "Não foi possível carregar esta página." }
        more = cursor.hasMore
        loading = false
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomSpace.current + 16.dp)) {
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar") }
                    Text(if (route.album) "TIDAL · Álbum" else "TIDAL · Artista")
                }
                Cover(route.cover, Modifier.widthIn(max = 220.dp).fillMaxWidth(.6f).aspectRatio(1f),
                    shape = if (route.album) MaterialTheme.shapes.extraLarge else CircleShape)
                Heading(route.name)
                if (route.album && route.artist != null) {
                    val open = LocalCatalog.current
                    TextButton({ route.artistId?.let { open(CatalogRoute(it, route.artist.orEmpty())) } },
                        enabled = route.artistId != null) { Text(route.artist.orEmpty()) }
                }
                TidalLink(parent.link, "Abrir no TIDAL")
            }
        }
        val songs = rows.filter { it.kind == "tracks" }
        if (songs.isNotEmpty()) {
            item {
                Heading("Músicas") {
                    if (model.tidal.native && (!route.album || !more))
                        FilledTonalButton({ model.playback.playAll(songs.map { it.track() }) }) { Text("Tocar") }
                }
            }
            items(songs) { TidalRow(model, it) }
        }
        val albums = rows.filter { it.kind == "albums" }
        if (albums.isNotEmpty()) {
            item { SettingsSection("Discografia") }
            items(albums) { TidalRow(model, it) }
        }
        if (loading) item { TrackSkeleton() }
        error?.let { item { AudioNote(it) } }
        if (more && !loading) item {
            TextButton({ loading = true }, Modifier.padding(horizontal = 16.dp)) {
                Text(if (error != null) "Tentar novamente" else "Carregar mais")
            }
        }
        if (!loading && rows.isEmpty() && error == null) item { AudioNote("Sem itens disponíveis.") }
    }
}
