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
internal fun DiscDirectory(desk: DiscDesk, record: DiscRecord?, selected: DiscPage, playing: Boolean) {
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
                if (record != null) listOfNotNull(DiscPage.BOX, DiscPage.DECK, DiscPage.DVD, DiscPage.BOOK, DiscPage.CREATOR,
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
        1 -> Color(0xffFF8740)
        2 -> Color(0xffAFE6BA)
        else -> lerp(MaterialTheme.colorScheme.primary,Color(0xffFFD9A4),.48f)
    }
}

// A single object in the light. Neighbouring albums stay on the shelf below.
@Composable
internal fun Plinth(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val tint = galleryLight()
    val d = LocalDesign.current.disc
    Box(modifier.clipToBounds().drawWithCache {
        val wash = Brush.radialGradient(listOf(tint.copy(.15f + .075f*d.light), Color.Transparent),
            Offset(size.width*.4f,size.height*.34f),size.maxDimension*.60f)
        val floor = size.height*.85f
        val shelf = Brush.verticalGradient(listOf(tint.copy(.19f),tint.copy(.04f),Color.Transparent),floor,size.height)
        onDrawBehind {
            drawRect(wash)
            drawRect(shelf,Offset(0f,floor),Size(size.width,size.height-floor))
            drawLine(tint.copy(.26f),Offset(size.width*.06f,floor),Offset(size.width*.94f,floor))
            for (i in 0..6) {
                val w = size.width*(.48f+i*.046f)
                val h = size.height*(.021f+i*.013f)
                drawOval(Color.Black.copy(.12f),Offset((size.width-w)/2,floor+.042f*size.height-h/2),Size(w,h))
            }
        }
    },Alignment.Center, content=content)
}

@Composable
internal fun DiscShop(desk: DiscoveryDesk, model: MusicViewModel) {
    val navigator = LocalDiscDesk.current
    val shelf by model.discShelf.collectAsStateWithLifecycle()
    val vault by model.vault.collectAsStateWithLifecycle()
    val state by model.playback.state.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val spacing = LocalSpacing.current.gutter
    var store by rememberSaveable { mutableStateOf(false) }
    var chapterId by rememberSaveable { mutableStateOf("albums") }
    var departments by remember { mutableStateOf(false) }
    val local = !store && shelf.isNotEmpty()
    val fallback = desk.chapters.firstOrNull { it.id == "albums" && it.entries.isNotEmpty() }
        ?: desk.chapters.firstOrNull { it.entries.isNotEmpty() } ?: desk.chapter("albums")
    val chapter = if (store) desk.chapter(chapterId) else fallback
    val capacity = if (local) shelf.size else chapter.entries.size
    val style = LocalDesign.current
    val list = rootListState()
    val height = (LocalConfiguration.current.screenHeightDp.dp * .406f).coerceIn(220.dp,420.dp)
    val animated = discTime(480) > 0
    val tick = mechanicalClick()
    val scope = rememberCoroutineScope()
    val pager = key(local,chapter.id) { rememberPagerState { capacity } }
    val focus = pager.currentPage.coerceIn(0,(capacity-1).coerceAtLeast(0))
    val album = if (local) shelf.getOrNull(focus) else null
    val item = if (local) null else chapter.entries.getOrNull(focus)
    val rail = rememberLazyListState()
    LaunchedEffect(focus,capacity) {
        if (capacity > 0 && rail.layoutInfo.visibleItemsInfo.none { it.index == focus }) rail.scrollToItem(focus)
    }
    CompositionLocalProvider(LocalAlbumPhotos provides remember(vault) { vault.artwork() }) {
        LazyColumn(state = list, modifier = Modifier.fillMaxSize(),contentPadding = deskPadding(),
            horizontalAlignment=Alignment.CenterHorizontally) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal=spacing), verticalAlignment=Alignment.CenterVertically) {
                    Text(if (store) "Loja de discos" else "Minha discoteca",Modifier.weight(1f),
                        style=MaterialTheme.typography.headlineSmall,fontFamily=FontFamily.Serif)
                    if (navigator != null) DiscDirectory(navigator,album,DiscPage.SHELF,state.current != null)
                }
                Row(Modifier.fillMaxWidth().padding(horizontal=spacing),verticalAlignment=Alignment.CenterVertically) {
                    if (store) Box(Modifier.weight(1f)) {
                        TextButton({ departments = true }) { Text(chapter.short); Icon(Icons.Rounded.ExpandMore,null) }
                        DropdownMenu(departments,{ departments = false }) {
                            desk.chapters.forEach { section ->
                                DropdownMenuItem({ Text(section.title) }, {
                                    chapterId = section.id; departments = false
                                })
                            }
                        }
                    } else Text(if (local) "$capacity na estante" else "Escolha seu primeiro disco",
                        Modifier.weight(1f),color=colors.onSurfaceVariant,style = MaterialTheme.typography.labelLarge)
                    TextButton({ store = !store }) { Text(if (store) "Minha coleção" else "Loja") }
                }
            }
            if (capacity == 0) item {
                Plinth(Modifier.fillMaxWidth().height(height)) {
                    Column(Modifier.fillMaxWidth(.77f)) {
                        if (chapter.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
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
                        HorizontalPager(pager,Modifier.fillMaxSize(),key = { i -> if (local) shelf[i].key else "$i-${chapter.entries[i].id}" }) { i ->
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
                                if (record != null && i==focus && navigator!=null) {
                                    PhysicalObject(record,selected,{
                                        val fraction = if (animated) pager.currentPageOffsetFraction else 0f
                                        ObjectPose(-23f+fraction*33f,-12f,zoom=ratio/.8f)
                                    },Modifier.fillMaxSize().clickable(onClickLabel="Abrir estojo") {
                                        tick(); navigator.go(DiscPage.BOX,record)
                                    }) { Box(Modifier.fillMaxSize(),Alignment.Center) { Sleeve(record,selected,pose) } }
                                } else if (record!=null) Sleeve(record,selected,pose) else if (entry != null) Jewel(pose.choose(entry), form) { entry.Art(it, RectangleShape) }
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
                            if (album != null) Text(if (album.key in vault.personal) "Minha edição" else vault.edition(album.key)?.pressing?.description ?: album.subtitle,
                                style=MaterialTheme.typography.labelMedium,color=colors.primary,maxLines=1,overflow=TextOverflow.Ellipsis)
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
                if (album != null && navigator!=null) item {
                    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),Arrangement.SpaceEvenly) {
                        TextButton({ navigator.go(DiscPage.BOX,album) }) { Text("Abrir estojo") }
                        TextButton({ navigator.go(DiscPage.CREATOR,album) }) { Text("Criar arte") }
                        TextButton({ navigator.go(DiscPage.DECK,album) }) { Text("Player") }
                    }
                }
                item {
                    LazyRow(state=rail,contentPadding=PaddingValues(horizontal=spacing,vertical=18.dp),
                        horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                        items(capacity) { i ->
                            val record = if (local) shelf[i] else null
                            val entry = if (local) null else chapter.entries[i]
                            val pick = i == focus
                            val pop = animateFloatAsState(if (pick) 1f else 0f,tween(if (animated) 310 else 0),label="Escolha")
                            Box(Modifier.width(if (style.disc.rack == 2) 62.dp else 86.dp).height(92.dp)
                                .graphicsLayer { translationY = -6.dp.toPx()*pop.value; alpha = .68f + .32f*pop.value }
                                .clickable {
                                    if (pick && record != null) navigator?.go(DiscPage.BOX,record)
                                    else scope.launch { if (animated && abs(i-focus)<5) pager.animateScrollToPage(i) else pager.scrollToPage(i) }
                                }.semantics { contentDescription = record?.title ?: entry?.title.orEmpty(); selected = pick },
                                Alignment.BottomCenter) {
                                if (record != null) Sleeve(record,vault.edition(record.key),Modifier.fillMaxWidth())
                                else if (entry != null) Jewel(Modifier.fillMaxWidth()) { entry.Art(it,RectangleShape) }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal=spacing), Arrangement.SpaceBetween,Alignment.CenterVertically) {
                        TextButton({ navigator?.go(DiscPage.SHELF,null) }) { Text("Estante") }
                        TextButton({ navigator?.burn(null) }) { Text("Criar CD") }
                        if (store || !local) chapter.Refresh() else TextButton({ navigator?.go(DiscPage.BOX,shelf.random()) }) {
                            Text("Surpreenda-me")
                        }
                    }
                }
            }
            if (store) item { StoreCounter(desk,spacing) }
            item { desk.summary() }
        }
    }
}
