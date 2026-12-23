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

import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.platform.LocalConfiguration
import kotlin.math.abs

@Composable
internal fun DiscDirectory(desk: DiscDesk, record: DiscRecord?, selected: DiscPage, playing: Boolean, dvd: Boolean) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(Icons.Rounded.MoreHoriz, "Mais opções da Disc") }
        DropdownMenu(open, { open = false },Modifier.heightIn(max=420.dp)) {
            fun enter(page: DiscPage) {
                open = false
                when (page) {
                    DiscPage.BURN -> desk.burn(null)
                    DiscPage.SHELF,DiscPage.CHANGER,DiscPage.PASSPORT -> desk.go(page,null)
                    else -> desk.go(page,record)
                }
            }
            val groups = listOf(
                listOf(DiscPage.SHELF, DiscPage.CHANGER, DiscPage.BURN, DiscPage.PASSPORT),
                if (record != null) listOfNotNull(DiscPage.BOX, DiscPage.DECK, DiscPage.DVD.takeIf { dvd }, DiscPage.BOOK, DiscPage.CREATOR,
                    DiscPage.EDITIONS.takeIf { record.reference() != null }) else emptyList(),
                if (playing) listOf(DiscPage.ROOM,DiscPage.DISPLAY,DiscPage.LYRICS,DiscPage.LAB) else emptyList()
            )
            var expanded by remember { mutableIntStateOf(-1) }
            val sections = listOf("Coleção","Este álbum","Em reprodução")
            groups.forEachIndexed { i, group ->
                if (group.isNotEmpty()) {
                    DropdownMenuItem({ Text(sections[i]) }, { expanded = if (expanded == i) -1 else i },
                        trailingIcon = { Icon(if (expanded == i) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null) })
                    if (expanded == i) group.filterNot { it == selected }.forEach { page ->
                        DropdownMenuItem({ Text(page.label,Modifier.padding(start = 14.dp),color=MaterialTheme.colorScheme.primary) }, { enter(page) })
                    }
                }
            }
            HorizontalDivider()
            DropdownMenuItem({ Text("Disc Studio") },{ open = false; desk.studio = true },
                leadingIcon = { Icon(Icons.Rounded.Tune,null) })
        }
    }
}

@Composable
internal fun galleryLight(): Color {
    val d = LocalDesign.current
    return when (d.disc.stage) {
        1 -> Color(0xffE1D5C8)
        2 -> Color(0xffC2CCDD)
        else -> lerp(MaterialTheme.colorScheme.primary,Color(0xffE5E3DD),.48f)
    }
}

// A single object in the light. Neighbouring albums stay on the shelf below.
@Composable
internal fun Plinth(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val tint = galleryLight()
    val d = LocalDesign.current.disc
    Box(modifier.clipToBounds().drawWithCache {
        val wash = Brush.radialGradient(listOf(tint.copy(.068f + .043f*d.light), Color.Transparent),
            Offset(size.width*(if(d.stage==2) .72f else .32f),size.height*.35f),size.maxDimension*.55f)
        onDrawBehind { drawRect(wash) }
    },Alignment.Center, content=content)
}

@Composable
internal fun DiscShop(desk: DiscoveryDesk, model: MusicViewModel) {
    val navigator = LocalDiscDesk.current
    val collection by model.discShelf.collectAsStateWithLifecycle()
    val vault by model.vault.collectAsStateWithLifecycle()
    val state by model.playback.state.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val spacing = LocalSpacing.current.gutter
    var store by rememberSaveable { mutableStateOf(false) }
    var chapterId by rememberSaveable { mutableStateOf("albums") }
    var departments by remember { mutableStateOf(false) }
    val library by model.library.collectAsStateWithLifecycle()
    var selection by rememberSaveable { mutableStateOf("Estante") }
    val shelf = remember(collection,selection,vault.stars,vault.personal,vault.groups,library.favorites) {
        val likes = library.favorites.mapTo(hashSetOf()) { it.id }
        when(selection) {
            "Estante" -> collection
            "Favoritos" -> collection.filter { album -> album.key in vault.stars || album.songs.any { it.id in likes } }
            "Meus CDs" -> collection.filter { it.print!=null || it.key in vault.personal }
            else -> collection.filter { it.key in vault.groups[selection].orEmpty() }
        }
    }
    val local = !store && (collection.isNotEmpty() || selection != "Estante")
    val fallback = desk.chapters.firstOrNull { it.id == "albums" && it.entries.isNotEmpty() }
        ?: desk.chapters.firstOrNull { it.entries.isNotEmpty() } ?: desk.chapter("albums")
    val chapter = if (store) desk.chapter(chapterId) else fallback
    val capacity = if (local) shelf.size else chapter.entries.size
    val style = LocalDesign.current
    val list = rootListState()
    val height = (LocalConfiguration.current.screenHeightDp.dp * .46f).coerceIn(242.dp,450.dp)
    val animated = discTime(480) > 0
    val tick = mechanicalClick()
    val scope = rememberCoroutineScope()
    val pager = key(local,chapter.id,selection) { rememberPagerState { capacity } }
    val focus = pager.currentPage.coerceIn(0,(capacity-1).coerceAtLeast(0))
    val album = if (local) shelf.getOrNull(focus) else null
    val item = if (local) null else chapter.entries.getOrNull(focus)
    val rail = rememberLazyListState()
    LaunchedEffect(focus,capacity,selection) {
        if (capacity>0) {
            if (animated && abs(rail.firstVisibleItemIndex-focus)<8) rail.animateScrollToItem(focus)
            else rail.scrollToItem(focus)
        }
    }
    CompositionLocalProvider(LocalAlbumPhotos provides remember(vault) { vault.artwork() }) {
        LazyColumn(state = list, modifier = Modifier.fillMaxSize(),contentPadding = deskPadding(),
            horizontalAlignment=Alignment.CenterHorizontally) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal=spacing), verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        Row(Modifier.heightIn(min=48.dp).clickable { departments=true },verticalAlignment=Alignment.CenterVertically) {
                            Text(if (store) chapter.short else selection,Modifier.weight(1f,fill=false),
                                style=MaterialTheme.typography.headlineSmall,fontFamily=FontFamily.Serif,
                                maxLines=1,overflow=TextOverflow.Ellipsis)
                            Icon(Icons.Rounded.ExpandMore,"Escolher coleção")
                        }
                        DropdownMenu(departments,{ departments=false },Modifier.heightIn(max=380.dp)) {
                            if (store) desk.chapters.forEach { section ->
                                DropdownMenuItem({ Text(section.title) }, { chapterId=section.id; departments=false })
                            } else {
                                (listOf("Estante","Favoritos","Meus CDs")+vault.groups.keys).distinct().forEach { name ->
                                    DropdownMenuItem({ Text(name) }, { selection=name; departments=false })
                                }
                                DropdownMenuItem({ Text("Ver toda a coleção") }, { departments=false; navigator?.go(DiscPage.SHELF,null) })
                            }
                        }
                    }
                    TextButton({ store=!store }) { Text(if (store) "Coleção" else "Loja") }
                    if (navigator != null) DiscDirectory(navigator,album,DiscPage.BOX,state.current!=null,album?.let { vault.edition(it.key) }.hasDvd())
                }
            }
            if (capacity == 0) item {
                Plinth(Modifier.fillMaxWidth().height(height)) {
                    Column(Modifier.fillMaxWidth(.77f)) {
                        if (local) TextButton({ selection="Estante" }) { Text("Sem discos aqui · voltar à estante") }
                        else if (chapter.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else {
                            Text("Encontre um álbum para abrir a estante.", style=MaterialTheme.typography.titleLarge)
                            TextButton(desk.search) { Text("Buscar música") }
                            chapter.Refresh()
                        }
                    }
                }
            } else {
                item {
                    Plinth(Modifier.fillMaxWidth().height(height)) {
                        HorizontalPager(pager,Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=if (capacity>1) (LocalConfiguration.current.screenWidthDp.dp*.093f).coerceAtMost(82.dp) else 0.dp),key = { i -> if (local) shelf[i].key else "$i-${chapter.entries[i].id}" }) { i ->
                            val record = if (local) shelf[i] else null
                            val entry = if (local) null else chapter.entries[i]
                            val selected = record?.let { vault.edition(it.key) }
                            val form = selected.geometry(style.disc.box)
                            val ratio = when (style.arrangement) { 1 -> .85f; 2 -> .65f; else -> .76f }
                            Box(Modifier.fillMaxSize(), Alignment.Center) {
                                val pose = Modifier.heightIn(max=height*ratio).widthIn(max=height*ratio*form.ratio)
                                    .fillMaxWidth(.84f).graphicsLayer {
                                        val delta = if (animated) (pager.currentPage - i) + pager.currentPageOffsetFraction else 0f
                                        cameraDistance = 14f*density
                                        rotationY = -10f + delta * 14f
                                        rotationX = -4f
                                        translationY = abs(delta) * size.height * .08f
                                    }.shadow(10.dp, RoundedCornerShape(3.dp))
                                if (record != null && i==focus && navigator!=null && navigator.current == null) {
                                    PhysicalObject(record,selected,{
                                        val fraction = if (animated) pager.currentPageOffsetFraction else 0f
                                        ObjectPose(-12f+fraction*43f,-7f,zoom=ratio/.725f)
                                    },Modifier.fillMaxSize().clickable(onClickLabel="Abrir estojo") {
                                        tick(); navigator.go(DiscPage.BOX,record)
                                    },closedPreview=true) { Box(Modifier.fillMaxSize(),Alignment.Center) { Sleeve(record,selected,pose) } }
                                } else if (record!=null) Sleeve(record,selected,pose.clickable { navigator?.go(DiscPage.BOX,record) }) else if (entry != null) Jewel(pose.choose(entry), form) { entry.Art(it, RectangleShape) }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal=spacing),horizontalArrangement=Arrangement.spacedBy(14.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { if (album != null) navigator?.go(DiscPage.BOX,album) else item?.open?.invoke() }) {
                            Text(album?.title ?: item?.title.orEmpty(),style=MaterialTheme.typography.headlineSmall,
                                fontFamily=FontFamily.Serif,maxLines=2,overflow=TextOverflow.Ellipsis)
                            Text(album?.artist ?: item?.subtitle.orEmpty(),style=MaterialTheme.typography.bodyMedium,
                                color=colors.onSurfaceVariant,maxLines=2,overflow=TextOverflow.Ellipsis)
                        }
                        if (album != null && album.songs.isNotEmpty()) FilledIconButton({
                            tick(); navigator?.play(album,journey=true)
                        },Modifier.size(52.dp)) { Icon(Icons.Rounded.PlayArrow,"Tocar em ordem") }
                        else if (item != null) {
                            item.Options()
                            IconButton(item.open) { Icon(if (item.trackId != null) Icons.Rounded.PlayArrow else Icons.Rounded.ChevronRight, "Abrir") }
                        }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal=spacing),verticalAlignment=Alignment.CenterVertically) {
                        if (local && album != null) {
                            TextButton({ navigator?.go(DiscPage.BOX,album) }) { Text("Abrir estojo") }
                            Spacer(Modifier.weight(1f))
                            TextButton({ navigator?.go(DiscPage.SHELF,null) }) { Text("Ver coleção") }
                        } else {
                            Text("Descobertas",style=MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.weight(1f))
                            chapter.Refresh()
                        }
                    }
                    LazyRow(state=rail,contentPadding=PaddingValues(horizontal=(LocalConfiguration.current.screenWidthDp.dp*.5f-42.dp).coerceIn(10.dp,428.dp),vertical=16.dp),
                        horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                        items(capacity) { i ->
                            val record = if (local) shelf[i] else null
                            val entry = if (local) null else chapter.entries[i]
                            val pick = i == focus
                            val pop = animateFloatAsState(if (pick) 1f else 0f,tween(if (animated) 310 else 0),label="Escolha")
                            val breadth = when(style.disc.rack) { 1 -> 22.dp; 2 -> 54.dp; else -> 44.dp }
                            val width by animateDpAsState(if(pick) 84.dp else breadth,tween(if (animated) 320 else 0),label="Lombada")
                            Box(Modifier.width(width).height(90.dp)
                                .graphicsLayer { translationY = -9.dp.toPx()*pop.value; alpha = .67f + .33f*pop.value }
                                .clickable {
                                    if (pick && record != null) navigator?.go(DiscPage.BOX,record)
                                    else scope.launch { if (animated && abs(i-focus)<5) pager.animateScrollToPage(i) else pager.scrollToPage(i) }
                                }.semantics { contentDescription = record?.title ?: entry?.title.orEmpty(); selected = pick },
                                Alignment.BottomCenter) {
                                val edge = Modifier.requiredWidth(80.dp).graphicsLayer {
                                    cameraDistance = 16f*density
                                    rotationY = when(style.disc.rack) { 1 -> -74f; 2 -> -49f; else -> -59f } * (1f-pop.value)
                                }.shadow(3.dp)
                                if (record!=null) Sleeve(record,vault.edition(record.key),edge)
                                else if (entry!=null) Jewel(edge) { entry.Art(it,RectangleShape) }
                            }
                        }
                    }
                    Box(Modifier.padding(horizontal=spacing)) {
                        Strip {
                            if (local) TextButton({ navigator?.go(DiscPage.BOX,shelf.random()) }) { Text("Disco surpresa") }
                            TextButton({ navigator?.burn(null) }) { Text("Criar CD") }
                        }
                    }
                }
            }
            if (store) item { StoreCounter(desk,spacing) }
            item { desk.summary() }
        }
    }
}
