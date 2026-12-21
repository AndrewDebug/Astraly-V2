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
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import kotlin.math.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
internal fun TrayScene(record: DiscRecord?, edition: DiscEdition?, ejected: Boolean, playing: Boolean,
    modifier: Modifier, onKey: ((Int) -> Unit)? = null, eject: () -> Unit) {
    val duration = discTime(950)
    val drawer = animateFloatAsState(if (ejected) 1f else 0f, tween(duration), label="Tampa")
    val insert = remember(record?.key) { Animatable(if (duration > 0 && !ejected) .91f else 0f) }
    val spin = remember(record?.key) { mutableFloatStateOf(0f) }
    val animate = playing && !ejected && duration > 0
    val saving = discEconomy()
    var inSight by remember { mutableStateOf(false) }
    var native by remember { mutableStateOf(false) }
    var renderer by remember { mutableStateOf("") }
    var surfaces by remember { mutableStateOf(emptySet<Panel>()) }
    var pitch by rememberSaveable { mutableFloatStateOf(-31f) }
    var yaw by rememberSaveable { mutableFloatStateOf(-14f) }
    var pressed by remember { mutableIntStateOf(2) }
    val up = animateFloatAsState(pitch, tween(min(64,duration)),label="Inclinação")
    val angle = animateFloatAsState(yaw, tween(min(64,duration)),label="Aparelho")
    val framing = LocalDesign.current.disc.framing
    val currentKey by rememberUpdatedState(onKey)
    val currentEject by rememberUpdatedState(eject)
    val resumed by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val running = inSight && animate && LocalTabVisible.current &&
        resumed.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) && androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(pressed) { if (pressed != 2) { delay(120); pressed = 2 } }
    LaunchedEffect(insert, native) {
        if (!native) delay(370)
        insert.animateTo(0f, tween(duration))
    }
    LaunchedEffect(running,native,saving) {
        if (native && running) {
            var last = withFrameNanos { it }
            while (isActive) {
                delay(if (saving) 75L else 25L)
                val now = withFrameNanos { it }
                spin.floatValue = (spin.floatValue + (now - last).coerceAtMost(110000000L)*.000000071f) % 360f
                last = now
            }
        }
    }
    val title = if (ejected) "Inserir disco" else "Ejetar disco"
    val trackId = LocalDiscDesk.current?.model?.playback?.state?.collectAsStateWithLifecycle()?.value?.current?.id
    val medium = remember(record,trackId) {
        val active = record?.songs?.firstOrNull { it.id == trackId }
        if (record != null && active != null) record.copy(songs = listOf(active)) else record
    }
    fun pose() = ObjectPose(deck=true, pitch=up.value, yaw=angle.value, spin=spin.floatValue,
        eject=max(drawer.value,insert.value), lit=playing && !ejected,press=pressed)
    Column(modifier,horizontalAlignment=Alignment.CenterHorizontally) {
        Plinth(Modifier.fillMaxWidth().aspectRatio(1.06f)) {
            PhysicalObject(medium,edition,::pose,Modifier.fillMaxSize()
                .onGloballyPositioned { inSight = !it.boundsInWindow().isEmpty }
                .pointerInput(native) {
                    if (native) detectTransformGestures { _, delta,_,_ ->
                        yaw = (yaw + 135f*delta.x / size.width).coerceIn(-66f,66f)
                        pitch = (pitch - 120f*delta.y / size.height).coerceIn(-68f,14f)
                    }
                }.pointerInput(native, framing,insert) {
                    if (native) detectTapGestures(onTap = { point ->
                        val k = deckButton(pose(),framing,size.width,size.height,point.x,point.y)
                        if (k == null || currentKey == null) currentEject()
                        else { pressed = k; currentKey?.invoke(k) }
                    })
                }.semantics { contentDescription = title; onClick(title) { currentEject(); true } },
                deck=true,onMode={ native=it },onStatus={ renderer=it },onTextures={surfaces=it}) {
                SimpleTray(medium,edition,ejected,running && !saving,Modifier.fillMaxWidth(),eject)
            }
        }
        val scans = localPrints(medium,edition) + edition?.archive?.scans.orEmpty()
        val source = when {
            native && Panel.LABEL !in surfaces -> "Disco ilustrativo"
            scans.any { it.designed } -> "Minha edição"
            labelPhoto(medium,edition,scans) != null -> "Arte da mídia"
            medium?.print?.image != null -> "CD pessoal"
            else -> "Disco ilustrativo"
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
            Text("$source  ·  $renderer",Modifier.weight(1f),style=MaterialTheme.typography.labelSmall,
                color=MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(eject) {
                Icon(Icons.Rounded.Eject,null,Modifier.size(17.dp))
                Text(if (ejected) " Inserir" else " Ejetar")
            }
        }
    }
}

private enum class Handling { CLOSED, OPEN, DISC, PAPER }

@Composable
internal fun Unbox(desk: DiscDesk, record: DiscRecord, edition: DiscEdition?, vault: DiscVault) {
    val own = localPrints(record,edition)
    val scans = remember(own,edition) { own + edition?.archive?.scans.orEmpty() }
    var tracks by rememberSaveable { mutableStateOf(false) }
    var saving by rememberSaveable { mutableStateOf(false) }
    val preview = desk.inspect != null
    val tick = mechanicalClick()
    var run by remember { mutableIntStateOf(0) }
    var failedBacks by remember(record.key,run) { mutableStateOf(emptySet<String>()) }
    var reload by remember(record.key) { mutableStateOf<Pair<String,Int>?>(null) }
    val lookup = locatePressing(desk,record,vault,!preview,run,failedBacks) { reload = it to run }
    val my = record.key in vault.personal && !preview
    val project = vault.jackets[record.key]
    val albumTitle = if (my) project?.title else edition?.pressing?.name
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 28.dp),
        horizontalAlignment=Alignment.CenterHorizontally) {
        if (preview) TextButton(desk::back) { Text("Sair da consulta desta tiragem") }
        HandleAlbum(record,edition,scans,
            refresh=reload?.takeIf { it.first==edition?.pressing?.id }?.second ?: 0,
            missingBack={
                if (!preview && edition != null && record.key in vault.automatic && own.isEmpty())
                    failedBacks = failedBacks + edition.pressing.id
            }) { desk.go(DiscPage.BOOK,record) }
        Column(Modifier.fillMaxWidth().padding(horizontal=19.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(albumTitle ?: record.title,style=MaterialTheme.typography.headlineSmall,fontFamily=FontFamily.Serif)
                    Text(if(my) project?.artist ?: record.artist else record.artist,color=colors.primary)
                }
                if (record.songs.isNotEmpty()) FilledTonalButton({
                    tick(); desk.play(record,journey=true); desk.go(DiscPage.DECK,record)
                }) { Icon(Icons.Rounded.PlayArrow,null); Text("Ouvir") }
            }
            if (lookup != null) {
                if (lookup.endsWith("…")) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(lookup,style=MaterialTheme.typography.bodySmall)
                if (!lookup.endsWith("…")) TextButton({ run++ }) { Text("Tentar de novo") }
            }
            if (my) Text("Disc Creator · minha edição",color=colors.primary,style=MaterialTheme.typography.labelMedium)
            if (edition != null) {
                val origin = when {
                    preview -> "Em consulta"
                    record.key in vault.automatic -> "Tiragem sugerida"
                    else -> "Tiragem escolhida"
                }
                Text("$origin · ${edition.pressing.description}",style=MaterialTheme.typography.bodySmall,
                    color=colors.onSurfaceVariant)
                if (!edition.archive.matches) Text("Esta tiragem não altera o áudio do catálogo.",style=MaterialTheme.typography.bodySmall)
            }
            Strip {
                if (!preview && record.reference()!=null)
                    TextButton({ desk.go(DiscPage.EDITIONS,record) }) { Text(if (edition == null) "Edições físicas" else "Trocar edição") }
                if (!preview) TextButton({ desk.go(DiscPage.CREATOR,record) }) { Text("Disc Creator") }
                if (!preview && project!=null) TextButton({ desk.model.collectDisc {
                    copy(personal=if (my) personal-record.key else personal+record.key)
                } }) { Text(if(my) "Ver original" else "Usar minha edição") }
            }
            if (!preview && record.reference() != null)
                ArtReport(record,edition,my || own.isNotEmpty()) { run++ }
            if (!my && !preview) PhotoDrawer(desk,record,edition)
            if (desk.inspect == null) {
                AlbumLine("${record.songs.size} faixas   ·   ${record.subtitle}", tracks) { tracks = !tracks }
                AnimatedVisibility(tracks) { DiscTracks(desk,record) }
                AlbumLine("Na minha coleção",saving) { saving = !saving }
                AnimatedVisibility(saving) { Column { CollectionActions(desk,record,vault) } }
            } else if (edition != null) {
                EditionFacts(edition)
                MediumSelector(desk,record,edition.archive)
                Credits(edition.archive)
            }
            Row(Modifier.fillMaxWidth(),Arrangement.SpaceEvenly) {
                TextButton({ desk.go(DiscPage.BOOK,record) }) { Text("Encarte") }
                TextButton({ desk.go(DiscPage.DVD,record) }) { Text("Menu DVD") }
            }
        }
    }
}

@Composable
internal fun AlbumLine(text: String, open: Boolean, action: () -> Unit) {
    Column {
        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth().clickable(onClick=action).heightIn(min=52.dp),verticalAlignment=Alignment.CenterVertically) {
            Text(text,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if(open) "Recolher" else "Expandir")
        }
    }
}

@Composable
internal fun HandleAlbum(record: DiscRecord, edition: DiscEdition?, scans: List<PrintScan>,
    compact: Boolean = false, refresh: Int = 0, missingBack: () -> Unit = {}, booklet: () -> Unit) {
    val d = LocalDesign.current.disc
    val motion = discTime(820)
    val tick = mechanicalClick()
    val shape = scans.firstOrNull()?.box?.let(::caseForm) ?: edition.geometry(d.box)
    val id = record.key
    var mode by rememberSaveable(id) { mutableStateOf(Handling.CLOSED) }
    var yaw by rememberSaveable(id) { mutableFloatStateOf(-24f) }
    var pitch by rememberSaveable(id) { mutableFloatStateOf(-14f) }
    var zoom by rememberSaveable(id) { mutableFloatStateOf(1f) }
    var reflective by rememberSaveable(id) { mutableStateOf(false) }
    var drag by remember { mutableStateOf(false) }
    var gpu by remember { mutableStateOf(false) }
    var renderer by remember { mutableStateOf("") }
    var surfaces by remember { mutableStateOf(emptySet<Panel>()) }
    var sheet by remember(scans) { mutableIntStateOf(-1) }
    if (sheet in scans.indices) ScanViewer(scans,sheet) { sheet = -1 }
    val open = mode != Handling.CLOSED
    val a = animateFloatAsState(if (open) 1f else 0f,tween(motion),label="Dobradiça")
    val lift = animateFloatAsState(if (mode == Handling.DISC) 1f else 0f,tween(motion*4/5),label="Disco")
    val leaf = animateFloatAsState(if (mode == Handling.PAPER) 1f else 0f,tween(motion*4/5),label="Encarte")
    val spin = animateFloatAsState(if (reflective) 180f else 0f,tween(motion*3/4),label="Reflexo")
    val ease = if (drag) min(54,motion) else motion*2/3
    val x = animateFloatAsState(yaw,tween(ease),label="Horizontal")
    val y = animateFloatAsState(pitch,tween(ease),label="Vertical")
    val z = animateFloatAsState(zoom,tween(ease),label="Lupa")
    fun rotate(target: Float) {
        yaw += ((target - yaw) % 360f + 540f) % 360f - 180f
        pitch = -4f; zoom = 1f; tick()
    }
    fun action(target: Handling) {
        mode = target
        reflective = false
        rotate(if(target==Handling.CLOSED) -12f else 0f)
    }
    val nearest = ((yaw.roundToInt()+45).mod(360))/90
    val side = listOf("Front","Left","Back","Right")[nearest]
    val focus = when(mode) {
        Handling.CLOSED -> side
        Handling.OPEN -> "Tray"
        Handling.DISC -> "Medium"
        Handling.PAPER -> "Booklet"
    }
    val match = if (focus == "Medium") labelPhoto(record,edition,scans)
        else scans.firstOrNull { focus in it.faces && !(focus=="Tray" && ("Front" in it.faces || "Back" in it.faces)) }
            ?: if (focus in listOf("Left","Right")) scans.firstOrNull { "Spine" in it.faces } else null
    val height = if (compact) 214.dp else (LocalConfiguration.current.screenHeightDp.dp*.414f).coerceIn(235.dp,435.dp)
    val title = if (!open) "Abrir estojo" else if (mode==Handling.OPEN) "Retirar disco" else "Recolocar"
    val tap = {
        action(when(mode) {
            Handling.CLOSED -> Handling.OPEN
            Handling.OPEN -> Handling.DISC
            else -> Handling.OPEN
        })
    }
    Plinth(Modifier.fillMaxWidth().height(height)) {
        val pose = { ObjectPose(x.value,y.value,z.value,a.value,lift.value,spin.value,leaf.value) }
        PhysicalObject(record,edition,pose,Modifier.fillMaxSize()
            .pointerInput(id) {
                val width = size.width.coerceAtLeast(1)
                try {
                    detectTransformGestures { _, delta, factor, _ ->
                        drag = true
                        yaw += delta.x * 260f / width
                        pitch = (pitch - delta.y * 190f / width).coerceIn(-88f,88f)
                        zoom = (zoom*factor).coerceIn(.65f,2.1f)
                    }
                } finally { drag = false }
            }
            .pointerInput(id) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.none { it.pressed }) drag = false
                    }
                }
            }
            .clickable(onClickLabel=title, onClick=tap)
            .semantics { contentDescription = "${record.title}, ${faceLabels[focus]}. $title" },
            refresh = refresh, missingBack = missingBack, onMode = { gpu = it }, onStatus = { renderer = it }, onTextures = { surfaces=it }) {
            FlatAlbum(record,edition,shape,scans,pose())
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal=14.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        val real = match != null && !(mode==Handling.DISC && reflective)
        val expected = when (focus) {
            "Front" -> Panel.FRONT
            "Back" -> Panel.BACK
            "Left" -> Panel.LEFT
            "Right" -> Panel.RIGHT
            "Tray" -> Panel.TRAY
            "Medium" -> Panel.LABEL
            else -> Panel.LEAF
        }
        val label = when {
            mode==Handling.DISC && reflective -> "Face refletiva ilustrativa"
            real && focus in listOf("Left","Right") && match?.faces?.contains("Back") == true -> "Lombadas na contracapa · veja a foto integral"
            real && gpu && expected !in surfaces -> "${faceLabels[focus]} ilustrativa · consulte a foto"
            real && match?.designed == true -> "${match.label()} · Disc Creator"
            real && match?.personal == true -> "${match.label()} · foto pessoal"
            real -> "${match?.label()} · arquivo da edição"
            focus == "Back" -> "Verso ilustrativo · consulte as edições físicas"
            else -> "${faceLabels.getValue(focus)} · representação ilustrativa"
        }
        Text(label,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign=TextAlign.Center)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically) {
            IconButton({ rotate((nearest-1)*90f) }) { Icon(Icons.Rounded.RotateLeft,"Girar para a esquerda") }
            FilledTonalButton(tap) { Text(title) }
            IconButton({ rotate((nearest+1)*90f) }) { Icon(Icons.Rounded.RotateRight,"Girar para a direita") }
            if (!compact) IconButton({ zoom = if (zoom > 1.1f) 1f else 1.67f }) {
                Icon(Icons.Rounded.ZoomIn,"Alternar aproximação")
            }
        }
        if (!compact) {
            Strip {
                if (!open) TextButton({ rotate(if (nearest==2) 0f else 180f) }) { Text(if(nearest==2) "Frente" else "Ver verso") }
                if (mode == Handling.OPEN) TextButton({ action(Handling.PAPER) }) { Text("Retirar encarte") }
                if (mode == Handling.PAPER) TextButton(booklet) { Text("Folhear") }
                if (mode == Handling.DISC) TextButton({ reflective = !reflective; tick() }) { Text("Virar disco") }
                if (open) TextButton({ action(Handling.CLOSED) }) { Text("Fechar") }
                if (scans.isNotEmpty()) TextButton({ sheet = scans.indexOf(match).coerceAtLeast(0) }) {
                    Text(if (focus == "Back" && match != null) "Ampliar verso" else "Fotos · ${scans.size}")
                }
            }
            Text(if (gpu) "$renderer   ·   Arraste ou use a pinça" else renderer,
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// Compact projection for devices without a reliable EGL surface. Keep all scans accessible.
@Composable
private fun FlatAlbum(record: DiscRecord, edition: DiscEdition?, shape: CaseGeometry,
    scans: List<PrintScan>, p: ObjectPose) {
    val reverse = p.yaw.roundToInt().mod(360) in 90..270
    val spine = abs(abs(p.yaw%180f)-90f) < 11f
    Box(Modifier.fillMaxSize(),Alignment.Center) {
        Box(Modifier.fillMaxHeight(.76f).aspectRatio(shape.ratio).graphicsLayer {
            scaleX = (1f-.47f*p.open)*p.zoom; scaleY = scaleX
            rotationY=p.yaw; rotationX=p.pitch
            translationX=size.width*.23f*p.open
            cameraDistance=16f*density
        }.background(Color(0xff313C41)),Alignment.Center) {
            if (reverse) Sleeve(record,edition,Modifier.fillMaxSize().graphicsLayer { scaleX=-1f },reverse=true)
            else {
                scans.firstOrNull { "Tray" in it.faces && "Front" !in it.faces && "Back" !in it.faces }?.let { ScanArt(it,Modifier.fillMaxSize()) }
                if (p.lift < .01f) Optical(record,edition, Modifier.fillMaxWidth(.82f))
                Box(Modifier.fillMaxSize().graphicsLayer {
                    transformOrigin=TransformOrigin(shape.pivot,.5f); rotationY=-168f*p.open
                    cameraDistance=15f*density
                }) {
                    if (p.open < .54f) Sleeve(record,edition,Modifier.fillMaxSize())
                    else Box(Modifier.fillMaxSize().background(Color(0xffE7DEC7)).graphicsLayer { scaleX=-1f }) {
                        scans.firstOrNull { "Liner" in it.faces || "Booklet" in it.faces }?.let { ScanArt(it,Modifier.fillMaxSize()) } ?: PaperStock(Modifier.fillMaxSize())
                    }
                }
            }
        }
        if (spine) Box(Modifier.fillMaxWidth(.66f).height(37.dp).rotate(-90f).background(Color(0xff222B31)),Alignment.Center) {
            Text(record.title,color=Color.White,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
        if (p.lift > .01f) Optical(record,edition, Modifier.fillMaxWidth(.40f).graphicsLayer {
            translationX = size.width*.48f*(1f-p.lift)
            scaleX = (1f+.65f*p.lift)*p.zoom; scaleY=scaleX
            rotationY=p.flip+p.yaw; rotationZ=20f*p.lift; cameraDistance=18f*density
        },dataSide=p.flip>90f)
        if (p.paper > .01f) Box(Modifier.fillMaxWidth(.40f).aspectRatio(1f).graphicsLayer {
            translationX = -size.width*.48f*(1f-p.paper)
            scaleX = 1f + .58f*p.paper; scaleY=scaleX; rotationZ=-4f*p.paper
        }.background(Color(0xffE5D4BD))) {
            scans.firstOrNull { "Booklet" in it.faces }?.let { ScanArt(it,Modifier.fillMaxSize()) } ?: PaperStock(Modifier.fillMaxSize())
        }
    }
}

// A labelled studio proof is available before the listener has any saved music.
@Composable
internal fun NostalgiaProof(track: Track? = null) {
    val record = remember(track) {
        track?.let { discFrom(it) } ?: DiscRecord("studio:proof","Astraly","Nostalgia",null,emptyList())
    }
    Surface(Modifier.fillMaxWidth(),color = MaterialTheme.colorScheme.background) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            var machine by rememberSaveable { mutableStateOf(true) }
            var lifted by rememberSaveable { mutableStateOf(false) }
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                FilterChip(machine,{ machine=true },{ Text("Aparelho") })
                FilterChip(!machine,{ machine=false },{ Text("Estojo") })
            }
            if (machine) TrayScene(record,null,lifted,false,Modifier.widthIn(max=252.dp).fillMaxWidth()) { lifted=!lifted }
            else HandleAlbum(record,null,emptyList(),compact=true) {}
            Text("Arraste para girar · modelo ilustrativo",Modifier.padding(10.dp),
                textAlign=TextAlign.Center,style=MaterialTheme.typography.bodySmall)
        }
    }
}
