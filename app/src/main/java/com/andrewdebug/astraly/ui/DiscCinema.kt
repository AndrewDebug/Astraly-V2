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

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlinx.coroutines.isActive

internal val directorTitles = listOf("Projeção", "Matinê", "Noite azul", "Cinemascope")
internal val roomTitles = listOf("Sala retrô", "Quarto", "Estúdio", "Galeria", "Cinema", "Órbita", "Noite")

@Composable
internal fun DirectorMenu(desk: DiscDesk, record: DiscRecord, edition: DiscEdition?) {
    val design = LocalDesign.current.disc
    var director by rememberSaveable(design.director) { mutableIntStateOf(design.director) }
    var chapters by rememberSaveable { mutableStateOf(false) }
    var setup by rememberSaveable { mutableStateOf(false) }
    val fallback = MaterialTheme.colorScheme.primary
    var tone by remember(record.cover) { mutableStateOf(fallback) }
    val tick = mechanicalClick()
    val actual = edition?.archive?.media?.any { it.format.contains("DVD", true) } == true
    val scans = localPrints(record,edition) + edition?.archive?.scans.orEmpty()
    val duration = discTime(620)
    val entrance = remember { Animatable(if (duration == 0) 1f else 0f) }
    LaunchedEffect(Unit) { entrance.animateTo(1f,tween(duration*2)) }
    androidx.activity.compose.BackHandler(chapters || setup) { chapters = false; setup = false }
    val tint by animateColorAsState(listOf(tone,Color(0xffD09555),Color(0xff5876D6),Color(0xffA3304F))[director],
        tween(duration),label="Projeção")
    val pages = androidx.compose.foundation.pager.rememberPagerState { record.songs.size }
    val song = record.songs.getOrNull(pages.currentPage)
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().background(Color.Black)) {
        val height = maxHeight
        val center = director == 3
        val photo = scans.firstOrNull { "Front" in it.faces }
        if (photo != null) ScanArt(photo,Modifier.matchParentSize())
        else if (edition == null) Cover(record.cover,Modifier.matchParentSize(),record.coverTrack,RectangleShape,
            onBitmap = { bitmap,_ -> tone=cachedArtworkTint(record.cover ?: record.key,bitmap,fallback) })
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            listOf(Color.Black.copy(.9f),lerp(tint,Color.Black,.65f).copy(.58f),Color.Black.copy(.97f)))))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min=height)
            .padding(horizontal=18.dp,vertical=14.dp),verticalArrangement=Arrangement.SpaceBetween,
            horizontalAlignment=if (center) Alignment.CenterHorizontally else Alignment.Start) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text(if (actual) "EDIÇÃO DVD   /   ÁUDIO" else "MENU INSPIRADO EM DVD   /   ÁUDIO",Modifier.weight(1f),
                    letterSpacing=1.sp,color=Color.White,style=MaterialTheme.typography.labelMedium)
                IconButton({ setup = !setup }) { Icon(Icons.Rounded.Tune,"Director’s Menu",tint=Color.White) }
            }
            AnimatedVisibility(visible=setup, enter=expandVertically(tween(duration)),exit=shrinkVertically(tween(duration))) {
                Column {
                    Strip { directorTitles.forEachIndexed { i,label -> FilterChip(i==director,{ director=i },{ Text(label) }) } }
                    TextButton({ desk.studio = true }) { Text("Personalizar no Studio") }
                }
            }
            Text(record.title,Modifier.padding(vertical=12.dp).graphicsLayer {
                translationX = (1f-entrance.value)*size.width*.13f; alpha=entrance.value
            },style=MaterialTheme.typography.headlineLarge,fontFamily=FontFamily.Serif,color=Color.White,
                textAlign=if (center) TextAlign.Center else TextAlign.Start)
            Text(record.artist,color=Color.White.copy(.9f),letterSpacing=1.sp)
            if (desk.inspect != null) Text("Imagens da tiragem consultada · áudio do catálogo",
                color = Color.White.copy(.85f),style = MaterialTheme.typography.bodySmall)
            Box(Modifier.fillMaxWidth().padding(vertical=18.dp).background(Color.Black.copy(.72f))
                .padding(vertical=8.dp)) {
                androidx.compose.foundation.pager.HorizontalPager(pages,
                    contentPadding=PaddingValues(horizontal=32.dp),pageSpacing=10.dp) { index ->
                    val track = record.songs[index]
                    val preview = scans.firstOrNull { "Tray" in it.faces && "Front" !in it.faces && "Back" !in it.faces }
                    Box(Modifier.fillMaxWidth().heightIn(max=268.dp).aspectRatio(if (center) 2.35f else 1.78f)
                        .clipToBounds().graphicsLayer {
                            if (duration>0) {
                                val offset = pages.currentPage-index+pages.currentPageOffsetFraction
                                alpha=(1f-abs(offset)*.69f).coerceIn(.24f,1f)
                                scaleX=.94f+.06f*entrance.value; scaleY=scaleX
                            }
                        }.clickable(onClickLabel="Reproduzir capítulo") {
                            tick(); desk.play(record,index,journey=true); desk.go(DiscPage.DECK,record)
                        }) {
                        if (!chapters && preview!=null) ScanArt(preview,Modifier.fillMaxSize())
                        else if (photo != null) ScanArt(photo,Modifier.fillMaxSize())
                        else if (edition == null) Cover(track.cover ?: record.cover,Modifier.fillMaxSize(),track.id,RectangleShape)
                        else Foil(Modifier.align(Alignment.Center).fillMaxHeight(.84f))
                        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(.08f),Color.Black.copy(.85f)))))
                        Icon(Icons.Rounded.PlayArrow,"Ouvir",Modifier.align(Alignment.Center).size(44.dp),tint=Color.White)
                        Text("${index+1}   /   ${track.title}",Modifier.align(Alignment.BottomStart).padding(10.dp),
                            color=Color.White,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleMedium)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(),Arrangement.SpaceEvenly,Alignment.CenterVertically) {
                if (song != null) TextButton({ tick();desk.play(record,journey=true);desk.go(DiscPage.DECK,record) }) {
                    Text("Tocar do início",color=Color.White)
                }
                TextButton({ chapters=!chapters; tick() }) { Text(if (chapters) "Voltar" else "Capítulos",color=Color.White) }
            }
            AnimatedVisibility(visible=chapters,enter=fadeIn(tween(duration)),exit=fadeOut(tween(duration))) {
                Column {
                    record.songs.forEachIndexed { i, track ->
                        Row(Modifier.fillMaxWidth().heightIn(min=52.dp).clickable {
                            tick();desk.play(record,i,journey=true);desk.go(DiscPage.DECK,record)
                        },verticalAlignment=Alignment.CenterVertically) {
                            Text("${i+1}   ${track.title}", Modifier.weight(1f), color=Color.White)
                            if (track.durationMs>0) Text(time(track.durationMs),color=Color.White.copy(.8f))
                        }
                    }
                }
            }
            HorizontalDivider(color=Color.White.copy(.27f))
            Strip {
                TextButton({ desk.go(DiscPage.BOOK) }) { Text(if (scans.isEmpty()) "Encarte" else "Galeria · ${scans.size}",color=Color.White) }
                TextButton({ desk.go(DiscPage.EXTRAS) }) { Text("Extras",color=Color.White) }
                if (record.print == null) TextButton({ desk.go(DiscPage.EDITIONS) }) { Text("Edições",color=Color.White) }
            }
            Text("Menu autoral do Astraly · apenas reprodução de áudio",color=Color.White.copy(.76f),style=MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun Booklet(desk: DiscDesk, record: DiscRecord, edition: DiscEdition?) {
    val scans = localPrints(record,edition) + edition?.archive?.scans.orEmpty()
    var pagesOnly by remember { mutableStateOf(false) }
    val leaves = scans.filter { "Booklet" in it.faces || "Liner" in it.faces }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp)) {
        if (desk.inspect == null) PhotoDrawer(desk,record,edition)
        if (scans.isNotEmpty()) {
            if (leaves.isNotEmpty()) FilterChip(pagesOnly, { pagesOnly = !pagesOnly }, { Text("Somente encarte") })
            key(pagesOnly) { PhotoLeaves(if (pagesOnly) leaves else scans) }
        }
        if (leaves.isEmpty() && edition != null) Text("Não há páginas de encarte disponíveis para esta tiragem.")
        if (leaves.isEmpty() && edition == null) {
            Text(if (record.print == null) "Encarte ilustrativo do Astraly" else "Encarte pessoal")
            val pages = remember(record) { record.songs.chunked(6) }
            val motion = discTime(450) > 0
            val pager = androidx.compose.foundation.pager.rememberPagerState { 1 + pages.size }
            androidx.compose.foundation.pager.HorizontalPager(state = pager, pageSpacing = 10.dp,
                modifier = Modifier.fillMaxWidth().heightIn(min = 245.dp)) { page ->
                Column(Modifier.fillMaxWidth().graphicsLayer {
                    if (motion) {
                        val shift = pager.currentPage - page + pager.currentPageOffsetFraction
                        transformOrigin = TransformOrigin(0f, .5f)
                        rotationY = shift * 63f; cameraDistance = density * 13f
                    }
                }.background(Brush.horizontalGradient(listOf(Color(0xffCEBFA7), Color(0xffF6EEDB), Color(0xffF0E9DB))))
                    .padding(20.dp), Arrangement.spacedBy(8.dp)) {
                    Text("${page + 1}  /  ${pages.size + 1}", color = Carbon, fontFamily = FontFamily.Monospace)
                    if (page == 0) {
                        Cover(record.cover, Modifier.size(144.dp), record.coverTrack, RectangleShape)
                        Text(record.title, color = Carbon, style = MaterialTheme.typography.headlineSmall)
                        Text(record.artist, color = Carbon)
                    } else pages[page - 1].forEachIndexed { i, track ->
                        val index = (page - 1) * 6 + i
                        Text("${index + 1}   ${track.title}   /   ${track.artist}", Modifier.fillMaxWidth()
                            .clickable { desk.play(record, index) }.padding(vertical = 8.dp), color = Carbon)
                    }
                }
            }
        }
        if (record.note.isNotBlank()) Text(record.note)
        if (edition != null) { EditionFacts(edition); Credits(edition.archive) }
        else if (record.print == null) OutlinedButton({ desk.go(DiscPage.EDITIONS) }) { Text("Buscar encarte original") }
        TextButton({ desk.go(DiscPage.LYRICS) }) { Text("Letras da faixa atual") }
        DiscTracks(desk, record)
    }
}

@Composable
internal fun DvdExtras(desk: DiscDesk, record: DiscRecord, edition: DiscEdition?) {
    val find = LocalVersions.current
    val catalog = LocalCatalog.current
    Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp), Arrangement.spacedBy(12.dp)) {
        Text("Além das faixas", style = MaterialTheme.typography.headlineMedium)
        Text("Seleção do Astraly com referências da edição e buscas no catálogo.")
        if (edition != null) {
            Text(edition.pressing.description)
            EditionFacts(edition)
            Credits(edition.archive)
            if (edition.archive.scans.isNotEmpty()) PhotoLeaves(edition.archive.scans)
        } else if (record.print == null) {
            TextButton({ desk.go(DiscPage.EDITIONS) }) { Text("Consultar edição, créditos e imagens") }
        }
        TextButton({ desk.go(DiscPage.BOOK) }) { Text("Folhear encarte") }
        TextButton({ desk.go(DiscPage.LYRICS) }) { Text("Letras da música em reprodução") }
        record.songs.firstOrNull()?.let { first ->
            TextButton({ catalog(first.artistRoute()) }) { Text("Explorar ${first.artist} e artistas relacionados") }
        }
        Text("Buscar apresentações ao vivo", style = MaterialTheme.typography.titleMedium)
        record.songs.forEach { track ->
            TextButton({ find("${track.artist} ${track.title} live") }) { Text(track.title) }
        }
    }
}

// Stage coordinates use fractions of the viewport. Foreground, back wall and light
// are separate layers, shared by the room, display and Studio preview.
@Composable
internal fun ListeningSet(room: Int, lighting: Int, modifier: Modifier) {
    val tint = listOf(0xffDB9556, 0xff9896DB, 0xff6E9EA3, 0xffDCDAD2, 0xffC64A49,
        0xffB08CFA, 0xffA97147)[room].let { Color(it) }
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val ink = Color(0xff0B0E15)
        val focus = Offset(w * .5f, h * .37f)
        drawRect(Brush.radialGradient(listOf(lerp(ink, tint, .26f + .15f * lighting), ink), focus, w * .8f))
        val floor = h * .73f
        drawRect(Brush.verticalGradient(listOf(tint.copy(.28f), ink), floor, h), Offset(0f, floor), Size(w, h-floor))
        when (room) {
            0, 2 -> for (x in listOf(.035f, .795f)) {
                drawRect(if (room == 0) Color(0xff724630) else Color(0xff252D33), Offset(x*w,h*.32f), Size(.17f*w,h*.41f))
                drawRect(ink, Offset((x+.009f)*w,h*.331f), Size(.152f*w,h*.388f))
                val bass = Offset((x+.085f)*w,h*.58f)
                drawCircle(Brush.radialGradient(listOf(Color.Black, tint.copy(.43f), Color.Black), bass, .075f*w), .075f*w, bass)
                drawCircle(tint.copy(.6f), .028f*w, Offset(bass.x,h*.404f))
                if (room == 2) for (i in 1..6) drawLine(tint.copy(.28f), Offset((x+i*.022f)*w,.16f*h), Offset((x+i*.022f)*w,.27f*h))
            }
            1 -> {
                drawRect(Color(0xff172241), Offset(.58f*w,.10f*h), Size(w*.36f,h*.5f))
                drawCircle(Color(0xffFBEDD5), .053f*w, Offset(.84f*w,.24f*h))
                drawLine(ink, Offset(.76f*w,.1f*h), Offset(.76f*w,.6f*h), w*.012f)
                drawLine(ink, Offset(.58f*w,.36f*h), Offset(.94f*w,.36f*h), w*.012f)
            }
            3 -> drawRect(tint.copy(.21f), Offset(.18f*w,.12f*h), Size(.64f*w,.61f*h))
            4 -> for (i in 0..6) for (x in listOf(i * .028f, 1f - i * .028f)) {
                drawLine(Brush.horizontalGradient(listOf(ink,tint,ink), (x-.015f)*w, (x+.015f)*w),
                    Offset(x*w,0f), Offset(x*w,h), w*.03f)
            }
            5 -> {
                repeat(56) { i -> drawCircle(Color.White.copy(.62f), 1.8f, Offset((i*73%99)*w/100, (i*31%91)*h/100)) }
                rotate(-18f) { drawOval(tint.copy(.49f), Offset(.07f*w,.23f*h), Size(.86f*w,.44f*h), style = Stroke(2f)) }
            }
            else -> {
                val bulb = Offset(w*.15f, h*.27f)
                drawLine(Color.Black, Offset(bulb.x,0f), bulb, 3f)
                drawCircle(Brush.radialGradient(listOf(Color(0xffFFDEA5),Color.Transparent),bulb,.23f*w),.23f*w,bulb)
                drawCircle(Color(0xffFFEACB),w*.038f,bulb)
            }
        }
        drawOval(Color.Black.copy(.54f), Offset(.19f*w,.69f*h), Size(.62f*w,.09f*h))
    }
}

@Composable
internal fun ListeningSpace(desk: DiscDesk, record: DiscRecord, edition: DiscEdition?, state: PlaybackState, full: Boolean) {
    val style = LocalDesign.current.disc
    var room by rememberSaveable(style.room) { mutableIntStateOf(style.room) }
    var view by rememberSaveable(style.exhibit) { mutableIntStateOf(style.exhibit) }
    var words by rememberSaveable { mutableStateOf(false) }
    var spectrum by rememberSaveable { mutableStateOf(false) }
    var controls by rememberSaveable(full) { mutableStateOf(!full) }
    val song = state.current ?: return
    val model = desk.model
    val options by model.visualizer.collectAsStateWithLifecycle(AudioLabSettings())
    val session by model.playback.telemetry.session.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val active = LocalWindowInfo.current.isWindowFocused && lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    val enabled = androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val duration = discTime(620)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = height),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height((height * if (full && !controls) .68f else .48f).coerceIn(200.dp, 520.dp))
                .clickable { if (full) controls = !controls else view = (view + 1) % 3 }, Alignment.Center) {
                Crossfade(room, Modifier.fillMaxSize(), animationSpec = tween(duration), label = "Luz") {
                    ListeningSet(it, style.light, Modifier.fillMaxSize())
                }
                if (view != 1) Sleeve(record, edition, Modifier.fillMaxWidth(if (view == 0) .48f else .58f)
                    .graphicsLayer { translationX = if (view == 0) -size.width * .15f else 0f; rotationY = -9f; cameraDistance = 15f * density })
                if (view != 2) Optical(record, edition, Modifier.fillMaxWidth(if (view == 0) .36f else .56f)
                    .graphicsLayer {
                        translationX = if (view == 0) size.width * .39f else 0f
                        translationY = if (view == 0) size.height * .12f else 0f
                    }, state.advancing && active)
            }
            Text(song.title, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleLarge,
                maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
            Text(song.artist, color = MaterialTheme.colorScheme.primary)
            if (words && active) RoomLines(model, state, song)
            if (spectrum && enabled && active && session.id > 0 && state.advancing)
                Box(Modifier.fillMaxWidth().height(130.dp)) {
                    LiveCanvas(session.id, options, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
                }
            if (controls) {
                Strip {
                    roomTitles.forEachIndexed { i, label -> FilterChip(i == room, { room = i }, { Text(label) }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ model.playback.previous() }) { Icon(Icons.Rounded.SkipPrevious, "Anterior") }
                    PlayButton(model.playback, state)
                    IconButton({ model.playback.next() }) { Icon(Icons.Rounded.SkipNext, "Próxima") }
                    IconButton({ if (full) controls = false else desk.go(DiscPage.DISPLAY) }) { Icon(Icons.Rounded.Fullscreen, "Exposição") }
                    if (full) IconButton(desk::back) { Icon(Icons.Rounded.Close, "Voltar") }
                }
                Strip {
                    TextButton({ view = (view + 1) % 3 }) { Text("Enquadramento") }
                    FilterChip(words, { words = !words }, { Text("Letras") })
                    FilterChip(spectrum, { if (enabled) spectrum = !spectrum else desk.go(DiscPage.LAB) }, { Text("Visualizador") })
                    TextButton({ desk.go(DiscPage.LAB) }) { Text("Audio Lab") }
                }
            }
        }
    }
}

@Composable
private fun RoomLines(model: MusicViewModel, state: PlaybackState, song: Track) {
    val selection by remember(song.id) { model.lyricChoice(song.id) }.collectAsStateWithLifecycle(initialValue = null)
    val sources by model.sources.collectAsStateWithLifecycle(initialValue = null)
    var line by remember(song.id) { mutableStateOf("") }
    var credit by remember(song.id) { mutableStateOf("") }
    LaunchedEffect(song.id, selection, sources, state.duration) {
        val query = LyricsQuery.from(song, state.duration.takeIf { it > 0 } ?: song.durationMs)
        val policy = sources ?: return@LaunchedEffect
        if (query == null || selection == null) return@LaunchedEffect
        val ready = model.lyricsFor(query.copy(selection = selection ?: 0), false, policy) as? LyricsState.Ready
        if (ready == null || ready.lyrics.lines.none { it.at != null }) {
            line = "Letra sincronizada indisponível"
            return@LaunchedEffect
        }
        val offset = model.calibration(song.id, ready.revision)
        credit = ready.lyrics.credits.joinToString(" · ")
        while (isActive) {
            val index = ready.lyrics.indexAt(model.playback.positionMs + offset)
            line = ready.lyrics.lines.getOrNull(index)?.text.orEmpty()
            delay(if (model.playback.advancing) 120L else 420L)
        }
    }
    Text(line, Modifier.padding(12.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
    if (credit.isNotBlank()) Text(credit, style = MaterialTheme.typography.labelSmall)
}
