package com.andrewdebug.astraly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.ui.Identity.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class Load { LOADING, FAILED, MISSING }

@Composable
internal fun CatalogScreen(model: MusicViewModel, route: CatalogRoute, back: () -> Unit) {
    if (route.id.startsWith("resolve:")) {
        var target by remember(route) { mutableStateOf<CatalogRoute?>(null) }
        var failed by remember(route) { mutableStateOf(false) }
        var attempt by remember(route) { mutableIntStateOf(0) }
        val search = LocalVersions.current
        LaunchedEffect(route,attempt) {
            failed = false
            target = try { model.resolver.resolve(route) }
                catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { null }
            failed = target == null
        }
        val resolved = target
        if (resolved != null) CatalogContent(model,resolved,back,route.name)
        else Column(Modifier.fillMaxSize()) {
            ReturnStrip(route.name,back)
            if (!failed) TrackSkeleton() else {
                Text("Não foi possível confirmar uma correspondência no catálogo.",Modifier.padding(16.dp))
                TextButton({ search(listOfNotNull(route.artist,route.name).joinToString(" ")) }) { Text("Pesquisar no catálogo") }
                TextButton({ attempt++ }) { Text("Tentar novamente") }
            }
        }
    } else CatalogContent(model,route,back)
}

@Composable
private fun CatalogContent(model: MusicViewModel, route: CatalogRoute, back: () -> Unit, requested: String? = null) {
    var flow by remember(route) { mutableStateOf(false) }
    if(flow) return CoverFlowBrowser(model,route) { flow=false }
    val repo = model.metadata
    val playback by model.playback.state.collectAsStateWithLifecycle()
    var radio by remember(route.id) { mutableStateOf<RadioSeed?>(null) }
    radio?.let { RadioDialog(model, it) { radio = null } }
    val scope = rememberCoroutineScope()
    var detail by remember(route) { mutableStateOf(repo.cached(route.id)) }
    var initial by remember(route) { mutableStateOf(Load.LOADING) }
    var attempt by remember(route) { mutableIntStateOf(0) }
    val loads = remember(route) { mutableStateMapOf<Int, Load>() }
    val open = LocalCatalog.current
    val spacing = LocalSpacing.current

    LaunchedEffect(route, attempt) {
        initial = Load.LOADING
        try {
            val credit = route.artistId?.let { Credit(route.artist ?: return@let null, it) }
            detail = repo.load(route.id, route.album, route.name, credit)
        } catch (e: CancellationException) {
            throw e
        } catch (_: CatalogRepository.MissingArtist) {
            initial = Load.MISSING
        } catch (_: Exception) {
            initial = Load.FAILED
        }
    }

    fun loadMore(index: Int) {
        val current = detail ?: return
        if (loads[index] == Load.LOADING) return
        loads[index] = Load.LOADING
        scope.launch {
            try {
                detail = repo.more(route.id, current, index)
                loads.remove(index)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                loads[index] = Load.FAILED
            }
        }
    }

    val page = detail
    LaunchedEffect(page?.canonicalAlbum) {
        val canonical = page?.canonicalAlbum ?: return@LaunchedEffect
        try {
            repo.enrichAlbum(route.id, canonical)?.let { detail = it }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Optional header failed. Keep the already playable edition.
        }
    }
    val sections = page?.sections.orEmpty()
    val main = sections.firstOrNull { it.kind in listOf(SectionKind.TRACKS, SectionKind.TOP, SectionKind.SONGS) }
    val tracks = remember(main, page?.name, page?.cover) {
        val songs = main?.tracks.orEmpty()
        if (!route.album) songs else songs.map {
            it.copy(album = page?.name ?: route.name, albumId = it.albumId ?: route.id, cover = it.cover ?: page?.cover)
        }
    }
    val complete = !route.album || main?.next == null
    // Album playback must include all pages. Discography pages load on demand.
    LaunchedEffect(main?.next, page != null) {
        if (main?.next != null && (route.album || tracks.isEmpty())) loadMore(sections.indexOf(main))
    }
    if (LocalDisplay.current != null) {
        if (page != null) WheelCatalog(model, route, page, tracks, complete, playback.external,
            route.album && requested != null && requested.editionTag() != page.name.editionTag(), ::loadMore)
        else if (initial == Load.LOADING) WheelList(emptyList(), empty = "Carregando…")
        else WheelList(listOf(Option("Tentar novamente", route.name) { attempt++ }))
        return
    }
    val ui = LocalIdentity.current
    val classic = LocalClassicOS.current != null
    val split = !route.album && sections.size > 1
    val panel = split && (ui == CASSETTE || ui == HIFI || ui == PIXEL || ui == VAPOR)
    val folding = split && ui == MONOLITH
    var focused by rememberSaveable(route.id) { mutableStateOf<String?>(null) }
    fun sectionId(index: Int) = "$index/${sections[index].kind.name}"
    val shown = sections.indices.firstOrNull { sectionId(it) == focused }
        ?: if (folding && focused == "") -1 else sections.indexOf(main).coerceAtLeast(0)
    val lanes = trackColumns()
    val list = rememberLazyListState()
    var expanded by rememberSaveable(route.id) { mutableIntStateOf(-1) }
    val selected = sections.getOrNull(expanded)
    fun selectCard(card: CatalogCard, related: Boolean) {
        open(CatalogRoute(card.id, card.name, !related, card.cover,
            page?.name.takeUnless { related }, page?.artists?.firstOrNull()?.id.takeUnless { related }))
    }
    if (selected != null) {
        val sectionIndex = expanded
        BackHandler(LocalTabVisible.current) { expanded = -1 }
        LaunchedEffect(sectionIndex) {
            if (selected.visited.isEmpty() && selected.next != null) loadMore(sectionIndex)
        }
        if (ui != NEBULA) {
            Discography(selected, back = { expanded = -1 }, open = { selectCard(it, false) }) {
                if (selected.next != null) MoreButton(loads[sectionIndex]) { loadMore(sectionIndex) }
            }
            return
        }
        Column {
            ReturnStrip(selected.kind.title, { expanded = -1 })
            LazyVerticalGrid(
                columns = GridCells.Adaptive(132.dp),
                contentPadding = PaddingValues(start = spacing.gutter, end = spacing.gutter,
                    bottom = LocalBottomSpace.current + spacing.section),
                horizontalArrangement = Arrangement.spacedBy(spacing.medium),
                verticalArrangement = Arrangement.spacedBy(spacing.large)
            ) {
                items(selected.cards, key = { it.id }) { card ->
                    CatalogTile(card, false) { selectCard(card, false) }
                }
                if (selected.next != null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        MoreButton(loads[sectionIndex]) { loadMore(sectionIndex) }
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = LocalBottomSpace.current + spacing.section)
    ) {
        item("header") {
            if (classic) ClassicRecord(route, page, tracks)
            else CatalogHeader(route, page, tracks, complete, back)
            if(!route.album && page!=null) TextButton({ flow=true }) { Text("Cover Flow · Discografia") }
            if (requested != null || playback.external) {
                val variant = if (route.album && requested != null && requested.editionTag() != (page?.name ?: route.name).editionTag())
                    " · edição convencional" else ""
                Text("Catálogo · YouTube Music$variant",Modifier.padding(horizontal=spacing.gutter),
                    style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (page != null && tracks.isNotEmpty()) {
                Box(Modifier.padding(horizontal = spacing.gutter)) {
                    if (playback.external) {
                        val credit = page.artists.firstOrNull()?.name ?: route.artist ?: tracks.first().artist
                        val target = if (route.album) MediaIdentity(Subject.ALBUM,page.name,credit,page.name,
                            albumArtist=credit,year=page.year,nativeId=route.id)
                            else MediaIdentity(Subject.ARTIST,page.name,page.name,nativeId=route.id)
                        if (classic) ClassicRow("Ouvir · ${playback.remote?.via}", highlighted = true, enabled = target.valid) {
                            model.playback.request(target)
                        } else TextButton({ model.playback.request(target) },enabled=target.valid) {
                            Text("Ouvir · ${playback.remote?.via}",maxLines=1,overflow=TextOverflow.Ellipsis)
                        }
                    } else if (classic) {
                        Column {
                            ClassicRow(if (complete) "Tocar em ordem" else "Carregando faixas…", highlighted = true,
                                enabled = complete) { model.playback.playAll(tracks) }
                            ClassicRow("Aleatório", enabled = complete) { model.playback.playAll(tracks.shuffled()) }
                            if (!route.album) ClassicRow("Rádio") {
                                if (model.playback.nativeOnly()) radio = RadioSeed(page.name, page.artists.firstOrNull()?.id ?: route.id)
                            } else ClassicRow("Adicionar à fila", enabled = complete) {
                                if (model.playback.nativeOnly()) tracks.forEach { model.playback.enqueue(it) }
                            }
                        }
                    } else CollectionTransport(complete, play = { model.playback.playAll(tracks) },
                        mix = { model.playback.playAll(tracks.shuffled()) }, radio = !route.album) {
                        if (!model.playback.nativeOnly()) return@CollectionTransport
                        if (route.album) {
                            tracks.forEach { model.playback.enqueue(it) }
                            model.messages.tryEmit("Álbum adicionado à fila")
                        } else radio = RadioSeed(page.name, page.artists.firstOrNull()?.id ?: route.id)
                    }
                }
                if (route.album && complete && (page.expectedTracks == null || page.expectedTracks <= tracks.size)) {
                    if (ui == Identity.DISC) Box(Modifier.padding(horizontal = spacing.gutter)) {
                        DiscLinks(com.andrewdebug.astraly.data.DiscRecord("album:${route.id}", page.name,
                            page.artists.firstOrNull()?.name ?: tracks.first().artist, page.cover ?: tracks.first().cover,
                            tracks, page.year.orEmpty(), ordered = true))
                    }
                    if (!playback.external) AlbumDownload(model, OfflineAlbum(route.id, page.name, tracks))
                }
            }
        }
        if (page == null) {
            when (initial) {
                Load.LOADING -> items(5) { TrackSkeleton() }
                Load.FAILED -> item { Empty("Não foi possível carregar esta página.") { attempt++ } }
                Load.MISSING -> item { Empty("O catálogo não informou um identificador para este artista.") }
            }
        } else if (sections.isEmpty()) {
            item { Empty("O catálogo não disponibilizou lançamentos ou músicas deste artista.") }
        } else {
            if (panel) item("directory") {
                ProgrammeSelector(sections, shown) { target -> focused = sectionId(target) }
            }
            sections.forEachIndexed { index, section ->
                if (panel && index != shown) return@forEachIndexed
                val kind = section.kind
                if (folding) {
                    item("fold:$index") {
                        SectionFold(kind.title, shown == index) {
                            focused = if (shown == index) "" else sectionId(index)
                            scope.launch {
                                withFrameNanos { }
                                // The collapsed headings precede the open chapter.
                                list.scrollToItem(index + 1)
                            }
                        }
                    }
                    if (shown != index) return@forEachIndexed
                }
                val status = loads[index]
                val songs = if (playback.external && route.album && section == main) tracks else section.tracks
                val canExpand = !classic && kind != SectionKind.RELATED && section.cards.isNotEmpty()
                if (kind != SectionKind.TRACKS && (!folding && !panel || canExpand)) {
                    item("title:$index") {
                        val more: @Composable () -> Unit = {
                            if (canExpand) TextButton({ expanded = index }) { Text("Ver tudo") }
                        }
                        if (panel || folding) Box(Modifier.fillMaxWidth().padding(horizontal = spacing.gutter), Alignment.CenterEnd) {
                            more()
                        } else if (classic) ClassicLabel(kind.title) else Heading(kind.title) { more() }
                    }
                }
                val inRows = ui == MONOLITH || ui == PIXEL || ui == CASSETTE || ui == HIFI
                val inGrid = ui == MOSAIC || ui == VAPOR
                if (classic) {
                    items(section.cards) { card ->
                        ClassicRow(card.name, card.year, art = { Cover(card.cover, it) }) {
                            selectCard(card, kind == SectionKind.RELATED)
                        }
                    }
                } else if (section.cards.isNotEmpty() && (inRows || inGrid)) {
                    releaseRows(section.cards, ui, "releases:$index", if (inGrid) lanes.coerceAtLeast(1) else 1) {
                        selectCard(it, kind == SectionKind.RELATED)
                    }
                } else if (section.cards.isNotEmpty()) {
                    item("cards:$index") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = spacing.gutter),
                            horizontalArrangement = Arrangement.spacedBy(spacing.medium)
                        ) {
                            items(section.cards, key = { it.id }) { card ->
                                val related = kind == SectionKind.RELATED
                                CatalogTile(card, related) { selectCard(card, related) }
                            }
                            if (section.next != null) {
                                item { MoreButton(status) { loadMore(index) } }
                            }
                        }
                    }
                }
                val play: (Int) -> Unit = { position ->
                    if (playback.external || route.album && !complete) model.playback.playNow(songs[position])
                    else model.playback.playAll(songs, position)
                }
                if (classic) itemsIndexed(songs) { i, song -> ClassicSong(model, song) { play(i) } }
                else programme(ui, model, songs, lanes, "section:$index", play)
                if ((classic || section.cards.isEmpty() || inRows || inGrid) && section.next != null) {
                    item("more:$index") {
                        Box(Modifier.fillMaxWidth(), Alignment.Center) {
                            MoreButton(status) { loadMore(index) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoreButton(status: Load?, more: () -> Unit) {
    Box(Modifier.padding(12.dp), contentAlignment = Alignment.Center) {
        if (status == Load.LOADING) CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.dp)
        else FilledTonalButton(more) { Text(if (status == Load.FAILED) "Tentar novamente" else "Ver mais") }
    }
}

@Composable
private fun CatalogTile(card: CatalogCard, related: Boolean, open: () -> Unit) {
    val size = if (LocalIdentity.current == AURORA) {
        if (related) 162.dp else 205.dp
    } else if (related) 128.dp else 152.dp
    if (LocalIdentity.current != Identity.NEBULA) {
        CollectionArt(card.name, card.year, Modifier.width(size).clickable(onClick = open),
            index = card.id.hashCode(), small = true) { bounds -> Cover(card.cover, bounds.sharedCover(card.id)) }
        return
    }
    Column(
        Modifier.width(size).clickable(onClick = open),
        horizontalAlignment = if (related) Alignment.CenterHorizontally else Alignment.Start
    ) {
        Cover(card.cover, Modifier.fillMaxWidth().aspectRatio(1f).sharedCover(card.id),
            shape = if (related) CircleShape else MaterialTheme.shapes.medium)
        Spacer(Modifier.height(LocalSpacing.current.small))
        Text(card.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = if (related) TextAlign.Center else TextAlign.Start)
        card.year?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CatalogHeader(
    route: CatalogRoute, detail: CatalogDetail?, tracks: List<Track>, complete: Boolean, back: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val spacing = LocalSpacing.current
    val open = LocalCatalog.current
    val art = remember(route) { PlayerArtworkState() }
    val black = colors.background == Color.Black
    val url = detail?.cover ?: route.cover
    val name = detail?.name ?: route.name
    Box(Modifier.fillMaxWidth().playerBackground(art, black, playerMotionEnabled())) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = if (LocalIdentity.current == AURORA) 0.dp else spacing.gutter).padding(top = spacing.section),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.small)
        ) {
            val identity = LocalIdentity.current
            val shape = when {
                identity == Identity.VAPOR -> Portal
                identity != Identity.NEBULA -> MaterialTheme.shapes.small
                route.album -> MaterialTheme.shapes.large
                else -> CircleShape
            }
            val side = if (route.album) 190.dp else 152.dp
            val artSlot: @Composable (Modifier) -> Unit = { size ->
                Cover(url, size.sharedCover(route.id), shape = shape,
                    onBitmap = if (black || url == null) null else { bitmap, _ ->
                        art.tint = cachedArtworkTint(url, bitmap, colors.primary)
                    })
            }
            val metadata: @Composable ColumnScope.() -> Unit = {
                Text(name, style = if (identity == Identity.NEBULA || identity == Identity.AURORA)
                    MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                    textAlign = if (identity == Identity.NEBULA) TextAlign.Center else TextAlign.Start)
                if (route.album) {
                    val artists = detail?.artists.orEmpty()
                    artists.forEach { artist ->
                        Text(artist.name, Modifier.clickable { open(CatalogRoute(artist.id, artist.name)) },
                            style = MaterialTheme.typography.titleMedium, color = colors.primary)
                    }
                    if (artists.isEmpty()) {
                        val artist = route.artist ?: tracks.firstOrNull()?.artist
                        if (!artist.isNullOrBlank()) {
                            val link = when {
                                route.artistId != null -> Modifier.clickable { open(CatalogRoute(route.artistId, artist)) }
                                tracks.isNotEmpty() -> Modifier.artistLink(tracks.first())
                                else -> Modifier
                            }
                            Text(artist, link, color = colors.primary)
                        }
                    }
                    if (detail != null) {
                        val count = detail.expectedTracks ?: tracks.size.takeIf { complete }
                        val duration = if (complete && count == tracks.size && tracks.isNotEmpty() && tracks.all { it.durationMs > 0 })
                            time(tracks.sumOf { it.durationMs }) else null
                        Text(listOfNotNull(detail.year, count?.let(::trackCount), duration).joinToString("  •  "),
                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        if (complete && count != null && count > tracks.size) {
                            Text("O catálogo disponibilizou ${trackCount(tracks.size)}.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (identity == DISC && route.album && detail != null && tracks.isNotEmpty() && complete &&
                (detail.expectedTracks == null || detail.expectedTracks <= tracks.size)) {
                val desk = LocalDiscDesk.current
                val record = DiscRecord("album:${route.id}",name,detail.artists.firstOrNull()?.name ?: tracks.first().artist,
                    url ?: tracks.first().cover,tracks,detail.year.orEmpty(),ordered=true)
                val vault = desk?.model?.vault?.collectAsStateWithLifecycle()?.value
                CompositionLocalProvider(LocalAlbumPhotos provides vault?.artwork().orEmpty()) {
                    Plinth(Modifier.fillMaxWidth().height(270.dp)) {
                        Sleeve(record,vault?.edition(record.key),Modifier.widthIn(max=265.dp).heightIn(max=217.dp)
                            .fillMaxWidth(.78f).clickable(onClickLabel="Examinar álbum") { desk?.go(DiscPage.BOX,record) })
                    }
                }
                metadata()
            } else if (LocalIdentity.current == Identity.NEBULA) {
                artSlot(Modifier.size(side))
                metadata()
            } else {
                Spacer(Modifier.height(32.dp))
                RecordLayout(art = artSlot, info = metadata)
            }
        }
        IconButton(back, Modifier.padding(spacing.small)) { IdentityIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar") }
    }
}
