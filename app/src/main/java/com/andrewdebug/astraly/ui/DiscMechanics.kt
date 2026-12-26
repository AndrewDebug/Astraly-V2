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

import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import kotlinx.coroutines.isActive

internal fun DiscEdition?.hasDvd() = this!=null && (pressing.format.contains("DVD",true) ||
    archive.media.any { it.format.contains("DVD",true) })

internal fun DiscEdition?.scan(face: String) = this?.archive?.scans?.firstOrNull { face in it.faces }
internal val Digi = CaseGeometry(139f, 125f, 8f, 3f)
internal val BoxSet = CaseGeometry(145f, 132f, 30f, 6f)

internal fun DiscEdition?.geometry(box: Int): CaseGeometry {
    val pack = this?.let { it.archive.packaging.ifBlank { it.pressing.packageName } }.orEmpty().lowercase()
    return when {
        pack.contains("digi") || pack.contains("cardboard") -> Digi
        pack.contains("box") -> BoxSet
        pack.contains("slim") -> caseForm(2)
        pack.contains("jewel") -> JewelBox
        pack.contains("keep case") || this?.pressing?.format?.startsWith("DVD") == true -> KeepCase
        else -> caseForm(box)
    }
}

internal fun caseForm(box: Int): CaseGeometry = when {
    box == 1 -> KeepCase
    box == 3 -> Digi
    box == 4 -> BoxSet
    box == 2 -> CaseGeometry(125f, 125f, 6f, 4f)
    else -> JewelBox
}

@Composable
internal fun Sleeve(record: DiscRecord, edition: DiscEdition?, modifier: Modifier, reverse: Boolean = false,
    interior: Boolean = false) {
    val face = (localPrints(record,edition) + edition?.archive?.scans.orEmpty()).firstOrNull { (if (reverse) "Back" else "Front") in it.faces }
    Jewel(modifier, face?.box?.let(::caseForm) ?: edition.geometry(LocalDesign.current.disc.box)) { bounds ->
        when {
            interior -> Box(bounds.background(Color(0xffE0DAC9)))
            face != null -> FlatPrint(face,if (reverse) "Back" else "Front",if (reverse) Panel.BACK else Panel.FRONT,bounds) {
                if (reverse || record.cover==null) PaperStock(bounds,record)
                else Cover(record.cover, bounds, record.coverTrack, RectangleShape)
            }
            reverse || record.cover==null -> PaperStock(bounds,record)
            else -> Cover(record.cover, bounds, record.coverTrack, RectangleShape)
        }
    }
}

@Composable
internal fun PaperStock(modifier: Modifier, record: DiscRecord? = null) {
    val base = Color(0xFF222221)
    Box(modifier.clipToBounds().background(base)
        .semantics { contentDescription = "Impressão ilustrativa" },Alignment.Center) {
        if (record == null) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Brush.linearGradient(listOf(Color.White.copy(.09f),Color.Transparent)))
                drawLine(Color.White.copy(.32f),Offset(size.width*.1f,size.height*.83f),
                    Offset(size.width*.9f,size.height*.83f),1.dp.toPx())
            }
        } else {
            val page by produceState<android.graphics.Bitmap?>(null,record) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    readingCopy(record,null,JewelBox,null,true)
                }
            }
            page?.let { Image(it.asImageBitmap(),"Ilustração de ${record.title}",Modifier.fillMaxSize(),contentScale=ContentScale.Fit) }
        }
    }
}

@Composable
internal fun DigitalImage(record: DiscRecord, edition: DiscEdition?, form: CaseGeometry,
    face: String, page: Int, modifier: Modifier) {
    val image by produceState<android.graphics.Bitmap?>(null,record,edition,face,page) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            digitalPrint(record,edition,form,face,null,page)
        }
    }
    image?.let { Image(it.asImageBitmap(),"Ilustração · ${record.title}",modifier,contentScale=ContentScale.Fit) }
}

@Composable
internal fun ScanArt(scan: PrintScan, modifier: Modifier, limit: Int = 640) {
    val context = LocalContext.current
    var retry by remember(scan) { mutableIntStateOf(0) }
    key(scan,limit,retry) {
        var failed by remember { mutableStateOf(false) }
        val image by produceState<android.graphics.Bitmap?>(null) {
            val links = when {
                limit >= 2048 -> listOf(scan.original,scan.large,scan.url)
                limit > 640 -> listOf(scan.large,scan.url,scan.original)
                else -> listOf(scan.url,scan.large,scan.original)
            }
            val slot = kotlinx.coroutines.sync.Semaphore(1)
            for (url in links.distinct().filter { it.isNotBlank() }) {
                val bitmap = loadPrint(context,url,limit,Panel.FRONT,null,false,slot,persist=limit>640) {}
                if (bitmap != null) { value = bitmap; return@produceState }
            }
            failed = true
        }
        val ready = image
        when {
            ready != null -> Image(ready.asImageBitmap(),scan.label(),modifier,contentScale=ContentScale.Fit)
            failed -> Box(modifier.clickable { retry++ }, Alignment.Center) {
                PaperStock(Modifier.matchParentSize())
                Icon(Icons.Rounded.BrokenImage,"Imagem indisponível · tentar novamente",tint=Color.White)
            }
            else -> PaperStock(modifier)
        }
    }
}

// Keep the lightweight view subject to the same surface validation as EGL.
// The original remains available, untrimmed, in ScanViewer.
@Composable
internal fun FlatPrint(scan: PrintScan?, role: String, panel: Panel, modifier: Modifier,
    fallback: @Composable () -> Unit) {
    val context=LocalContext.current
    val bitmap by key(scan,role) {
        produceState<android.graphics.Bitmap?>(null) {
            if (scan!=null && role in scan.roles()) {
                value=preparedScan(context,scan,role,panel,640,null,false,kotlinx.coroutines.sync.Semaphore(1))?.first
            }
        }
    }
    val image=bitmap
    if (image==null) fallback()
    else Image(image.asImageBitmap(),scan?.label(),modifier,contentScale=ContentScale.Fit)
}

// Focus and battery policy are transient. Only explicit motion preferences disable spin.
@Composable
internal fun discSpinAllowed(): Boolean {
    val resolver = LocalContext.current.contentResolver
    val key = android.provider.Settings.Global.ANIMATOR_DURATION_SCALE
    fun allowed() = android.provider.Settings.Global.getFloat(resolver,key,1f) > 0f
    var enabled by remember(resolver) { mutableStateOf(allowed()) }
    DisposableEffect(resolver) {
        val watcher = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { enabled = allowed() }
        }
        resolver.registerContentObserver(android.provider.Settings.Global.getUriFor(key),false,watcher)
        enabled = allowed()
        onDispose { resolver.unregisterContentObserver(watcher) }
    }
    return LocalMotion.current == Motion.NORMAL && enabled
}

// Keep the label and hub in object space. The reflected light stays in room space.
@Composable
internal fun Optical(record: DiscRecord?, edition: DiscEdition?, modifier: Modifier, moving: Boolean = false,
    dataSide: Boolean = false) {
    val style = LocalDesign.current.disc
    var angle by remember(record?.key) { mutableFloatStateOf(0f) }
    var speed by remember(record?.key) { mutableFloatStateOf(0f) }
    val lifecycle by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val allowed = discSpinAllowed() && LocalTabVisible.current &&
        lifecycle.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
        androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    val enabled = moving && allowed
    val scan = labelPhoto(record,edition,localPrints(record,edition) + edition?.archive?.scans.orEmpty())
    val disc = record?.print
    val ink = listOf(Color(0xffAFC6DC), Color(0xffFFD584), Color(0xffAE99E4))[disc?.finish ?: LocalDesign.current.detail]
    LaunchedEffect(record?.key,enabled,allowed,style.rpm) {
        if (!allowed) { speed = 0f; return@LaunchedEffect }
        val target = if (enabled) style.rpm * 6f else 0f
        if (target == 0f && speed == 0f) return@LaunchedEffect
        var before = withFrameNanos { it }
        val brake = speed / .75f
        while (isActive && (speed > 0f || enabled)) {
            val now = withFrameNanos { it }
            val dt = (now-before).coerceIn(0L,100_000_000L) / 1e9f
            before = now
            speed = if (enabled) speed + (target-speed)*(1f-kotlin.math.exp(-dt/.16f))
                else (speed-brake*dt).coerceAtLeast(0f)
            angle = (angle + speed*dt) % 360f
        }
    }
    Box(modifier.aspectRatio(1f).clip(CircleShape).background(ink).drawWithCache {
        val r = size.minDimension / 2f
        val glint = Brush.sweepGradient(0f to Color.Transparent, .18f to Color.White,
            .24f to Color.Transparent, .62f to Color.Transparent, .68f to Color(0xffFAEACA), .76f to Color.Transparent,
            1f to Color.Transparent)
        onDrawWithContent {
            drawContent()
            drawCircle(glint, alpha = .08f + style.glare * .17f)
            drawCircle(ink, r * .99f, style = Stroke(r * .014f))
            drawCircle(Color.White.copy(.55f), r * .915f, style = Stroke(r * .005f))
            if (style.wear > 0) for (i in 1..style.wear * 3)
                drawArc(Color.White.copy(.25f), i * 53f, 21f, false, center - Offset(r,r) * (.6f + i * .05f),
                    Size(r,r) * (1.2f + i * .1f), style = Stroke(.9f))
            drawCircle(Color(0xff888A8B).copy(.34f), r * .22f)
            drawCircle(Color.White.copy(.23f), r * .182f, style = Stroke(r * .007f))
            drawCircle(Color(0xff0F1218), r * .124f)
        }
    }, Alignment.Center) {
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = angle }, Alignment.Center) {
            Foil(Modifier.fillMaxSize())
            if (!dataSide) {
                when {
                    scan != null -> FlatPrint(scan,"Medium",Panel.LABEL,Modifier.fillMaxSize(.99f).clip(CircleShape)) {
                        if (record!=null) DigitalImage(record,edition,JewelBox,"Medium",0,Modifier.fillMaxSize(.97f))
                    }
                    disc?.image != null -> AsyncImage(disc.image, record.title, Modifier.fillMaxSize(.91f)
                        .clip(CircleShape), contentScale = ContentScale.Crop)
                    record!=null -> DigitalImage(record,edition,JewelBox,"Medium",0,Modifier.fillMaxSize(.97f))
                    else -> Box(Modifier.fillMaxSize(.82f).border(1.dp, ink.copy(.72f), CircleShape))
                }
            }
        }
    }
}

@Composable
internal fun SimpleTray(record: DiscRecord?, edition: DiscEdition?, ejected: Boolean, playing: Boolean,
    modifier: Modifier, eject: () -> Unit) {
    val style = LocalDesign.current.disc
    val a = animateFloatAsState(if (ejected) 1f else 0f, tween(discTime(760)), label = "Bandeja")
    val housing = listOf(Color(0xff373736), Color(0xff9B9A92), Color(0xffE0DECF))[style.transport]
    val tint = MaterialTheme.colorScheme.primary
    val inserted = remember(record?.key) { Animatable(0f) }
    val speed = discTime(510)
    LaunchedEffect(inserted) { inserted.animateTo(1f, tween(speed)) }
    Box(modifier.aspectRatio(1.23f).clickable(onClickLabel = if (ejected) "Inserir CD" else "Ejetar CD", onClick = eject),
        Alignment.TopCenter) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(.86f).background(Brush.verticalGradient(
            listOf(lerp(housing, Color.White, .27f), housing, Color.Black)), RoundedCornerShape(20.dp))
            .padding(8.dp).background(housing, RoundedCornerShape(16.dp)))
        Box(Modifier.fillMaxWidth(.90f).fillMaxHeight(.79f).graphicsLayer {
            translationY = size.height * (.04f + .20f * a.value)
            rotationX = 26f * a.value
            cameraDistance = density * 12f
        }.background(housing, CircleShape).padding(4.dp), Alignment.Center) {
            Box(Modifier.fillMaxHeight().aspectRatio(1f).background(Color.Black, CircleShape))
            Optical(record, edition, Modifier.fillMaxHeight(.97f).graphicsLayer {
                translationX = size.width * (.18f * a.value + .28f * (1f - inserted.value))
                translationY = -size.height * .18f * a.value
                rotationZ = -24f * a.value + 48f * (1f - inserted.value)
                scaleX = 1f
                scaleY = scaleX
                alpha = inserted.value
            }, moving = !ejected && playing)
            Icon(Icons.Rounded.Eject, if (ejected) "Inserir" else "Ejetar",
                Modifier.align(Alignment.BottomStart).size(23.dp), tint)
        }
        Spacer(Modifier.fillMaxWidth(.51f).height(2.dp).background(tint.copy(if (playing) .9f else .27f)))
    }
}

@Composable
internal fun CDPlayer(desk: DiscDesk, record: DiscRecord, edition: DiscEdition?, state: PlaybackState) {
    val audio = desk.model.playback
    val vault by desk.model.vault.collectAsStateWithLifecycle()
    locatePressing(desk, record, vault)
    val index = record.songs.indexOfFirst { it.id == state.current?.id }
    val active = index >= 0
    val tick = mechanicalClick()
    val ejected = desk.returnedKey == record.key
    LaunchedEffect(active,state.playing) { if (active && state.playing) desk.returnedKey = null }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp),
        Alignment.CenterHorizontally) {
        TrayScene(record, edition, ejected, active && state.advancing, Modifier.widthIn(max = 420.dp).fillMaxWidth(),onKey = { k ->
            tick()
            if (!active) desk.play(record,journey=state.external) else when(k) { -1 -> audio.previous(); 1 -> audio.next(); else -> audio.toggle() }
        }) {
            tick()
            if (!ejected && active && state.playing) audio.pause()
            desk.returnedKey = if (ejected) null else record.key
        }
        Text(when {
            ejected -> "Disco no estojo"
            !active -> "Escolha uma faixa de ${record.title}"
            state.external -> "${state.remote?.via} · ${state.current?.title}"
            else -> "${index + 1} / ${record.songs.size}   ·   ${state.current?.title}"
        }, style = MaterialTheme.typography.titleMedium)
        if (active && !ejected) {
            SeekBar(desk.model, state, playerMotionEnabled())
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                IconToggleButton(state.shuffle, { audio.shuffle() }, enabled = state.canShuffle) { Icon(Icons.Rounded.Shuffle, "Aleatório") }
                IconButton({ audio.previous() }, enabled = state.canPrevious) { Icon(Icons.Rounded.SkipPrevious, "Anterior") }
                PlayButton(audio, state, 56.dp)
                IconButton({ audio.next() }, enabled = state.hasNext) { Icon(Icons.Rounded.SkipNext, "Próxima") }
                IconButton({ audio.repeat() }, enabled = state.canRepeat) {
                    Icon(if (state.repeat == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repetir",
                        tint = if (state.repeat == 0) LocalContentColor.current else MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (state.external && (record.ordered || record.fromSession && record.songs.firstOrNull()?.album != null)) {
            FilledTonalButton({ desk.play(record, journey=true) }) { Text("Ouvir álbum · ${state.remote?.via}") }
        } else if (!state.external) FilledTonalButton({ desk.play(record, journey = true) }, enabled = record.songs.isNotEmpty()) {
            Text(if (record.ordered) "Tocar álbum em ordem" else "Tocar seleção em ordem")
        }
        var contents by rememberSaveable { mutableStateOf(false) }
        if (edition != null && (edition.archive.media.size > 1 || state.external && edition.archive.media.isNotEmpty())) {
            val title = if (state.external) "Faixas da edição física" else "Selecionar mídia · ${edition.archive.media.size} discos"
            AlbumLine(title, contents) { contents = !contents }
            if (contents) MediumSelector(desk,record,edition.archive)
        }
        if (!contents || edition == null) DiscTracks(desk, record)
    }
}
