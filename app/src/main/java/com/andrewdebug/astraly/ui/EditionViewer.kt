package com.andrewdebug.astraly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.data.Motion

import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.SubcomposeAsyncImage
import com.andrewdebug.astraly.data.PhysicalEditions
import com.andrewdebug.astraly.data.Pressing
import com.andrewdebug.astraly.data.PrintScan
import com.andrewdebug.astraly.data.SleeveArchive
import com.andrewdebug.astraly.data.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// Only fetch on explicit request, never on automatic changes of track or in gallery samples.
@Composable
internal fun EditionButton(track: Track) {
    var show by rememberSaveable(track.id, track.album) { mutableStateOf(false) }
    TextButton({ show = true }, enabled = track.artist.isNotBlank()) { Text("Edições físicas") }
    if (show && LocalTabVisible.current) key(track.id, track.album) {
        GlassSheet({ show = false }) {
            EditionViewer(track) { show = false }
        }
    }
}

@Composable
private fun EditionViewer(song: Track, dismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val c = MaterialTheme.colorScheme
    val t = MaterialTheme.typography
    var retry by remember { mutableIntStateOf(0) }
    var list by remember { mutableStateOf<List<Pressing>?>(null) }
    var requested by rememberSaveable { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf(false) }
    val edition = list?.firstOrNull { it.id == requested } ?: list?.firstOrNull()
    var book by remember(edition) { mutableStateOf<SleeveArchive?>(null) }
    LaunchedEffect(retry, edition) {
        failure = false
        try {
            if (list == null) list = PhysicalEditions.search(context, song)
            else if (edition != null) book = PhysicalEditions.open(context, edition, song)
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { failure = true }
    }
    LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(.88f), contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Edições físicas", Modifier.weight(1f), style = t.headlineSmall)
                IconButton(dismiss) { Icon(Icons.Rounded.Close, "Fechar") }
            }
            Text(song.album ?: song.title, style = t.titleLarge)
            Text(song.artist, color = c.primary)
            Text("MusicBrainz  ·  Cover Art Archive", style = t.labelMedium, color = c.onSurfaceVariant)
        }
        if (edition != null) item {
            Text("Possíveis lançamentos", style = t.labelLarge)
            Text("Escolha a tiragem para conferir a faixa e as imagens. A edição do áudio digital pode ser diferente.",
                style = t.bodySmall, color = c.onSurfaceVariant)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
                items(list.orEmpty(), key = { it.id }) { record ->
                    Column(Modifier.width(200.dp).housing().clickable { requested = record.id; failure = false }
                        .padding(10.dp)) {
                        if (record == edition) Icon(Icons.Rounded.Check, "Selecionada", tint = c.primary)
                        Text(record.name, style = t.titleMedium)
                        Text(record.description, style = t.bodySmall)
                        Text("MBID  " + record.id.take(8), style = t.labelSmall, color = c.onSurfaceVariant)
                    }
                }
            }
        }
        val current = book
        when {
            failure -> item {
                Text("O catálogo não respondeu. Sua música continua disponível.")
                TextButton({ retry++ }) { Text("Tentar novamente") }
            }
            list?.isEmpty() == true -> item { Text("Não encontramos uma edição física com esses dados.") }
            current == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            !current.matches -> item { Text("A faixa não pôde ser confirmada nesta tiragem. Tente outra edição.") }
            current.scans.isEmpty() -> item { Text("Faixa localizada. A edição não tem imagens aprovadas no arquivo.") }
            else -> item { key(edition?.id) { PhotoLeaves(current.scans) } }
        }
        if (current == null || current.scans.isEmpty()) item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                val dvd = edition?.format?.contains("DVD", ignoreCase = true) == true
                Jewel(Modifier.width(if (dvd) 142.dp else 196.dp), if (dvd) KeepCase else JewelBox) {
                    Cover(song, it)
                }
                Text("Representação ilustrativa • capa do catálogo", style = t.bodySmall)
            }
        }
        if (edition != null) item {
            val uri = androidx.compose.ui.platform.LocalUriHandler.current
            TextButton({ runCatching { uri.openUri("https://musicbrainz.org/release/${edition.id}") } }) {
                Text("Ver ficha no MusicBrainz")
            }
        }
    }
}

private fun PrintScan.label() = faces.map {
    when (it) {
        "Front" -> "Frente"
        "Back" -> "Contracapa"
        "Medium" -> "Mídia"
        "Booklet" -> "Encarte"
        "Tray" -> "Bandeja"
        "Spine" -> "Lombada"
        "Liner" -> "Interior"
        "Raw/Unedited" -> "Original"
        "Obi" -> "Obi"
        "Other" -> "Outra imagem"
        else -> it
    }
}.joinToString(" · ").ifBlank { "Imagem da edição" }

@Composable
private fun PhotoLeaves(scans: List<PrintScan>) {
    val pager = androidx.compose.foundation.pager.rememberPagerState { scans.size }
    val scope = rememberCoroutineScope()
    val motion = LocalMotion.current == Motion.NORMAL
    val scroll = rememberLazyListState()
    LaunchedEffect(pager.currentPage) { scroll.scrollToItem(pager.currentPage) }
    Text("Faixa localizada  ·  ${pager.currentPage + 1} / ${scans.size}", style = MaterialTheme.typography.labelLarge)
    androidx.compose.foundation.pager.HorizontalPager(state = pager, pageSpacing = 12.dp,
        modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp).aspectRatio(1f)) { index ->
        val scan = scans[index]
        SubcomposeAsyncImage(model = scan.url, contentDescription = scan.label(), contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                if (motion) {
                    val delta = pager.currentPage - index + pager.currentPageOffsetFraction
                    rotationY = delta * 18f
                    cameraDistance = 14 * density
                }
            },
            loading = { Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() } },
            error = { Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Imagem indisponível") } })
    }
    LazyRow(state = scroll, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        itemsIndexed(scans) { i, scan ->
            FilterChip(i == pager.currentPage, {
                scope.launch { if (motion) pager.animateScrollToPage(i) else pager.scrollToPage(i) }
            }, label = { Text(scan.label()) })
        }
    }
}
