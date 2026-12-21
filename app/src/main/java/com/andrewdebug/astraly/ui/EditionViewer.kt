package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.PlaybackState
import kotlinx.coroutines.launch

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import coil.compose.SubcomposeAsyncImage
import kotlinx.coroutines.CancellationException

@Composable
internal fun WishEntry(desk: DiscDesk, item: Pressing) {
    val link = LocalUriHandler.current
    Column {
        Text(item.name, style = MaterialTheme.typography.titleMedium)
        Text(item.description)
        Strip {
            TextButton({ runCatching { link.openUri("https://musicbrainz.org/release/${item.id}") } }) { Text("MusicBrainz") }
            TextButton({ desk.model.collectDisc { copy(wanted = wanted - item.id) } }) { Text("Retirar dos desejos") }
        }
    }
}

@Composable
internal fun EditionViewer(desk: DiscDesk, record: DiscRecord, vault: DiscVault) {
    val song = record.reference() ?: return
    val context = LocalContext.current.applicationContext
    val preferred = vault.selections[record.key]
    val saved = vault.pressings[record.key].orEmpty()
    var request by remember { mutableStateOf(preferred?.pressing) }
    var archive by remember(request) { mutableStateOf(preferred?.takeIf { it.pressing.id == request?.id }?.archive) }
    var reference by remember { mutableStateOf(song) }
    var barcode by remember { mutableStateOf("") }
    var author by rememberSaveable { mutableStateOf(song.artist.removeSuffix(" - Topic")) }
    var title by rememberSaveable { mutableStateOf(song.album.orEmpty()) }
    var code by rememberSaveable { mutableStateOf("") }
    var refine by rememberSaveable { mutableStateOf(false) }
    var editions by remember { mutableStateOf(emptyList<Pressing>()) }
    var offset by remember { mutableIntStateOf(0) }
    var more by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    var retry by remember { mutableIntStateOf(0) }
    var backPhoto by remember(request) { mutableIntStateOf(-1) }
    var filter by rememberSaveable { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    val selected = request
    LaunchedEffect(selected, offset, retry, reference, barcode) {
        failed = false
        busy = true
        try {
            val lookup = PhysicalEditions.Lookup(ArtTrace.album(record.key),retry > 0)
            if (selected != null) {
                val previous = archive
                if (previous == null || previous.unavailable || retry > 0) {
                    val fresh = PhysicalEditions.art(context,selected,lookup)
                    if (previous != null && previous.scans.isNotEmpty() && fresh.scans.isEmpty()) {
                        failed = true // Offline or archive unavailable. Keep the last known photos.
                    } else {
                        archive = if (previous == null) fresh else previous.copy(
                            scans=fresh.scans,artChecked=fresh.artChecked,detailsPending=true,unavailable=false)
                    }
                }
                val ready = archive
                if (ready != null && ready.detailsPending) {
                    try {
                        archive = PhysicalEditions.details(context,selected,record,ready,lookup)
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) { lookup.trace.note("Detalhes pendentes",error.javaClass.simpleName) }
                }
                val updated = archive
                if (previous != null && updated != null && updated != previous && updated.matches) desk.model.collectDisc {
                    if (selections[record.key]?.pressing?.id != selected.id) this
                    else copy(selections=selections+(record.key to DiscEdition(selected,updated)))
                }
            } else {
                val (page, hasNext) = PhysicalEditions.search(context, reference, offset, barcode,lookup)
                editions = (editions + page).distinctBy { it.id }
                more = hasNext
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            failed = true
        } finally { busy = false }
    }
    val back = { request = null; retry = 0; offset = 0 }
    androidx.activity.compose.BackHandler(selected != null, back)
    val book = archive
    if (book != null && backPhoto in book.scans.indices) ScanViewer(book.scans, backPhoto) { backPhoto = -1 }
    key(selected?.id) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text("Collector’s Mode", style = MaterialTheme.typography.headlineSmall)
                Text("MusicBrainz  /  Cover Art Archive  ·  Consulta de edições físicas. A coleção é virtual.",
                    style = MaterialTheme.typography.bodySmall)
                if (selected != null) TextButton(back) { Text("Ver outras edições") }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed) TextButton({ retry++ }) { Text("Consulta indisponível · Tentar novamente") }
            }
            if (selected == null) {
                item {
                    Column(verticalArrangement=Arrangement.spacedBy(7.dp)) {
                        AlbumLine("Ajustar busca ou usar código de barras",refine) { refine = !refine }
                        if (refine) {
                            OutlinedTextField(title,{ title=it.take(160) },Modifier.fillMaxWidth(),singleLine=true,label={ Text("Álbum") })
                            OutlinedTextField(author,{ author=it.take(160) },Modifier.fillMaxWidth(),singleLine=true,label={ Text("Artista") })
                            OutlinedTextField(code,{ code=it.filter(Char::isDigit).take(14) },Modifier.fillMaxWidth(),singleLine=true,
                                label={ Text("Código de barras · opcional") })
                            Text("O código tem prioridade. A gravação original continua sendo a referência do áudio.",
                                style=MaterialTheme.typography.bodySmall)
                            FilledTonalButton({
                                editions=emptyList(); more=false; offset=0; filter=""
                                reference=song.copy(artist=author.trim(),album=title.trim().ifBlank { null })
                                barcode=code; retry++; refine=false
                            },enabled=author.isNotBlank() && (code.isEmpty() || code.length in 8..14)) { Text("Pesquisar tiragens") }
                        }
                    }
                }
                if (saved.isNotEmpty()) item {
                    Text("Tiragens catalogadas", style = MaterialTheme.typography.titleMedium)
                    saved.forEach { entry ->
                        TextButton({ request = entry }) { Text(entry.name + "  /  " + entry.description) }
                    }
                }
                if (!busy && editions.isEmpty() && !failed) item {
                    Text("Nenhuma edição localizada para esta referência. O estojo continua ilustrativo.")
                }
                if (editions.isNotEmpty()) item {
                    OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Ano, país, embalagem ou formato") })
                }
                items(editions.filter { ("${it.name} ${it.description}").contains(filter, true) }, key = { it.id }) { pressing ->
                    Column(Modifier.fillMaxWidth().clickable { request = pressing }.padding(vertical = 9.dp)) {
                        Text(pressing.name, style = MaterialTheme.typography.titleMedium)
                        Text(pressing.description, color = MaterialTheme.colorScheme.primary)
                        Text("MBID  ·  ${pressing.id}", style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                }
                if (more && !busy && !failed) item { OutlinedButton({ offset += 60 }) { Text("Próximas tiragens") } }
            } else {
                item {
                    Text(selected.name, style = MaterialTheme.typography.titleLarge)
                    Text(selected.description)
                    val marked = saved.any { it.id == selected.id }
                    FilterChip(marked, {
                        desk.model.collectDisc {
                            val items = pressings[record.key].orEmpty()
                            val newList = if (marked) items.filterNot { it.id == selected.id }
                                else (items + selected).distinctBy { it.id }
                            keep(record).copy(pressings = pressings + (record.key to newList))
                        }
                    }, { Text(if (marked) "Catalogada" else "Catalogar esta tiragem") })
                    val wished = selected.id in vault.wanted
                    FilterChip(wished, { desk.model.collectDisc {
                        copy(wanted = if (selected.id in wanted) wanted - selected.id else wanted + (selected.id to selected))
                    } }, { Text(if (wished) "Nos desejos" else "Desejar edição") })
                }
                if (book != null) {
                    item {
                        val chosen = preferred?.pressing?.id == selected.id && record.key !in vault.automatic && record.key !in vault.personal
                        Text(if (book.detailsPending) "Artes da tiragem. Detalhes das faixas pendentes."
                            else if (book.matches) "Faixas compatíveis encontradas. Confira a tiragem antes de escolher."
                            else "Edição alternativa ou gravação não confirmada. As imagens abaixo pertencem apenas a esta tiragem.")
                        val backIndex = book.scans.indexOfFirst { "Back" in it.faces }
                        Strip {
                            TextButton({ desk.go(DiscPage.BOX,record,DiscEdition(selected,book)) }) { Text("Examinar estojo") }
                            if (backIndex >= 0) TextButton({ backPhoto = backIndex }) { Text("Ampliar contracapa") }
                        }
                        if (backIndex < 0 && book.scans.isNotEmpty()) Text("Sem contracapa identificada nesta tiragem.",
                            style = MaterialTheme.typography.bodySmall)
                        if (book.matches || chosen) FilledTonalButton({
                            desk.model.collectDisc {
                                keep(record).copy(personal = personal - record.key, automatic = automatic - record.key,
                                    manualOnly = if (chosen) manualOnly + record.key else manualOnly - record.key,
                                    selections = if (chosen) selections - record.key
                                    else selections + (record.key to DiscEdition(selected, book)))
                            }
                        }) { Text(if (chosen) "Retirar da estante física" else "Usar edição na estante") }
                        EditionFacts(DiscEdition(selected, book))
                    }
                    item {
                        if (book.scans.isNotEmpty()) PhotoLeaves(book.scans)
                        else {
                            Text(if (book.unavailable) "Arquivo de imagens indisponível." else "Sem imagens aprovadas.")
                            Sleeve(record, null, Modifier.width(150.dp))
                            Text("Ilustração baseada no catálogo")
                        }
                        if (!busy) TextButton({ retry++ }) { Text("Atualizar imagens da tiragem") }
                    }
                    item { MediumSelector(desk, record, book) }
                    item { Credits(book) }
                }
            }
        }
    }
}

@Composable
internal fun EditionFacts(edition: DiscEdition) {
    val a = edition.archive
    val id = edition.pressing.id
    val uri = LocalUriHandler.current
    Text((listOf(a.date, a.group) + a.labels + a.genres).filter(String::isNotBlank).distinct().joinToString("  ·  "))
    Text(listOf(a.packaging.ifBlank { edition.pressing.packageName },a.barcode.ifBlank { edition.pressing.barcode }).filter(String::isNotBlank).joinToString(" · "))
    Text("${a.media.size} mídias ópticas  ·  MBID $id", style = MaterialTheme.typography.bodySmall)
    TextButton({ runCatching { uri.openUri("https://musicbrainz.org/release/$id") } }) { Text("Ficha original no MusicBrainz") }
}

@Composable
internal fun Credits(book: SleeveArchive) {
    val uri = LocalUriHandler.current
    var expanded by remember { mutableStateOf(false) }
    val tracks = remember(book) { book.media.flatMap { it.tracks }.filter { it.credits.isNotEmpty() || it.links.isNotEmpty() } }
    if (book.credits.isNotEmpty() || tracks.isNotEmpty()) {
        TextButton({ expanded = !expanded }) { Text(if (expanded) "Fechar créditos" else "Créditos e produção") }
        if (expanded) {
            book.credits.forEach { Text(it) }
            tracks.forEach { item ->
                Text(item.title, color = MaterialTheme.colorScheme.primary)
                item.credits.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                item.links.forEach { link ->
                    TextButton({ runCatching { uri.openUri(link) } }) { Text("Abrir referência no YouTube") }
                }
            }
        }
    }
}

@Composable
internal fun MediumSelector(desk: DiscDesk, record: DiscRecord, archive: SleeveArchive) {
    var index by remember(archive) { mutableIntStateOf(0) }
    val medium = archive.media.getOrNull(index) ?: return
    val mapped = remember(record, medium, archive.matches) {
        if (archive.matches) medium.tracks.mapNotNull { t -> record.songs.firstOrNull { it.id == t.playableId } }
        else emptyList()
    }
    Strip {
        archive.media.forEachIndexed { i, disc ->
            FilterChip(i == index, { index = i }, { Text("${disc.format} ${disc.number}  ${disc.title}") })
        }
    }
    if (mapped.isNotEmpty()) TextButton({
        desk.play(record.copy(songs = mapped, ordered = false), journey = true)
    }) { Text("Tocar correspondências  ·  ${mapped.size} de ${medium.tracks.size}") }
    medium.tracks.forEach { t ->
        val i = mapped.indexOfFirst { it.id == t.playableId }
        Text("${t.number}   ${t.title}", Modifier.fillMaxWidth().clickable(enabled = i >= 0) {
            desk.play(record.copy(songs = mapped, ordered = false), i)
        }.padding(vertical = 10.dp), color = if (i >= 0) MaterialTheme.colorScheme.primary else LocalContentColor.current)
    }
}

@Composable
internal fun PhotoLeaves(scans: List<PrintScan>) {
    if (scans.isEmpty()) return
    val pager = androidx.compose.foundation.pager.rememberPagerState { scans.size }
    var detail by remember(scans) { mutableStateOf(false) }
    if (detail) ScanViewer(scans,pager.currentPage) { detail = false }
    val scope = rememberCoroutineScope()
    val motion = discTime(420) > 0
    val scroll = rememberLazyListState()
    var zoom by remember(scans) { mutableFloatStateOf(1f) }
    var pan by remember(scans) { mutableStateOf(Offset.Zero) }
    val current = scans[pager.currentPage.coerceIn(scans.indices)]
    LaunchedEffect(pager.currentPage) {
        pan = Offset.Zero; zoom = 1f
        scroll.scrollToItem(pager.currentPage)
    }
    Text("${pager.currentPage + 1} / ${scans.size}    ${current.label()}   ·   ${if (current.designed) "Disc Creator" else if (current.personal) "Foto pessoal" else "Cover Art Archive"}", style = MaterialTheme.typography.labelMedium)
    androidx.compose.foundation.pager.HorizontalPager(state = pager, pageSpacing = 10.dp,
        userScrollEnabled = zoom <= 1f, modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp).aspectRatio(1f)) { i ->
        val scan = scans[i]
        val panGesture = if (zoom <= 1f) Modifier else Modifier.pointerInput(scan) {
            detectTransformGestures { _, delta, scale, _ ->
                zoom = (zoom * scale).coerceIn(1f, 4f)
                val limit = (zoom - 1) * .5f
                pan = Offset((pan.x + delta.x).coerceIn(-size.width * limit, size.width * limit),
                    (pan.y + delta.y).coerceIn(-size.height * limit, size.height * limit))
            }
        }
        Box(Modifier.fillMaxSize().clipToBounds().then(panGesture).pointerInput(scan) {
            detectTapGestures(onDoubleTap = { zoom = if (zoom > 1f) 1f else 2f; pan = Offset.Zero })
        }) {
            SubcomposeAsyncImage(scan.large, scan.label(), printLoader(LocalContext.current,scan.large), contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    if (motion) {
                        val d = pager.currentPage - i + pager.currentPageOffsetFraction
                        transformOrigin = TransformOrigin(if (d >= 0) 1f else 0f, .5f)
                        rotationY = d * 48f; cameraDistance = 14f * density
                    }
                    if (i == pager.currentPage) {
                        scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y
                    }
                }, loading = { Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() } },
                error = { ScanArt(scan, Modifier.fillMaxSize()) })
        }
    }
    if (current.caption.isNotBlank()) Text(current.caption, style = MaterialTheme.typography.bodySmall)
    TextButton({ detail = true }) { Text("Examinar em tela cheia") }
    LazyRow(state = scroll, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        itemsIndexed(scans) { i, scan ->
            FilterChip(i == pager.currentPage, {
                scope.launch { if (motion) pager.animateScrollToPage(i) else pager.scrollToPage(i) }
            }, label = { Text(scan.label()) })
        }
    }
}
