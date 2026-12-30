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

import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import kotlin.math.*
import kotlinx.coroutines.delay

@Composable
internal fun TrayScene(record: DiscRecord?, edition: DiscEdition?, ejected: Boolean, playing: Boolean,
    modifier: Modifier, onKey: ((Int) -> Unit)? = null, eject: () -> Unit) {
    val duration = discTime(950)
    var handling by remember(record?.key,ejected) { mutableStateOf(Handling.REST) }
    var flipped by remember(record?.key,ejected) { mutableStateOf(false) }
    val examining = ejected && handling == Handling.DISC
    var twist by remember(examining) { mutableFloatStateOf(0f) }
    var tilt by remember(examining) { mutableFloatStateOf(0f) }
    val flip = animateFloatAsState(if (examining && flipped) 180f else 0f,tween(duration/2),label="Leitura")
    val lift = animateFloatAsState(if (examining) 1f else 0f,tween(duration*3/4),label="Examinar")
    val loose = animateFloatAsState(if (handling==Handling.REST || examining) 1f else 0f,tween(duration/3),label="Apoio")
    val lid = animateFloatAsState(if (handling==Handling.CLOSED) 0f else 1f,tween(duration*3/4),label="Tampa")
    var turning by remember(record?.key) { mutableStateOf(false) }
    val drawer = animateFloatAsState(if (ejected && !turning) 1f else 0f, tween(duration), label="Encaixe")
    val insert = remember(record?.key) { Animatable(if (duration > 0 && !ejected) .91f else 0f) }
    val animate = playing && !ejected
    var inSight by remember { mutableStateOf(false) }
    var native by remember { mutableStateOf(false) }
    var renderer by remember { mutableStateOf("") }
    var surfaces by remember { mutableStateOf(emptySet<Panel>()) }
    var pitch by rememberSaveable { mutableFloatStateOf(-38f) }
    var yaw by rememberSaveable { mutableFloatStateOf(-18f) }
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
    LaunchedEffect(insert) {
        insert.animateTo(0f, tween(duration))
    }
    val title = if (ejected) "Examinar disco" else "Ejetar disco"
    val transport by rememberUpdatedState(LocalDiscDesk.current?.model?.playback?.state?.collectAsStateWithLifecycle()?.value)
    val trackId = transport?.current?.id
    val medium = remember(record,trackId) {
        val active = record?.songs?.firstOrNull { it.id == trackId }
        if (record != null && active != null) record.copy(songs = listOf(active)) else record
    }
    val returning by remember(drawer) { derivedStateOf { drawer.value > 0f } }
    val free = animateFloatAsState(twist,tween(if (examining) min(50,duration) else duration/3),label="Giro")
    val lean = animateFloatAsState(tilt,tween(if (examining) min(50,duration) else duration/3),label="Ângulo")
    fun pose(): ObjectPose {
        val t = drawer.value
        return ObjectPose(deck=t==0f, pitch=up.value*(1f-t)-9f*t, yaw=angle.value*(1f-t),
            braking=ejected,dock=1f-t,open=lid.value,loose=loose.value,lift=lift.value,flip=flip.value,
            twist=free.value,incline=lean.value,eject=insert.value,empty=record==null,lit=playing && !ejected,press=pressed)
    }
    fun examine() {
        flipped = false
        handling = when (handling) {
            Handling.CLOSED -> Handling.OPEN
            Handling.DISC -> Handling.REST
            else -> Handling.DISC
        }
    }
    val scans = localPrints(medium,edition) + edition?.archive?.scans.orEmpty()
    val form = scans.firstOrNull()?.box?.let(::caseForm) ?: edition.geometry(LocalDesign.current.disc.box)
    Column(modifier,horizontalAlignment=Alignment.CenterHorizontally) {
        Plinth(Modifier.fillMaxWidth().aspectRatio(1.19f)) {
            PhysicalObject(medium,edition,{ pose() },Modifier.fillMaxSize()
                .onGloballyPositioned { inSight = !it.boundsInWindow().isEmpty }
                .pointerInput(native,examining,ejected) {
                    if (examining) detectTransformGestures { _,delta,_,_ ->
                        twist += 220f*delta.x/size.width
                        tilt = (tilt-160f*delta.y/size.height).coerceIn(-82f,82f)
                    } else if (native && !ejected) detectTransformGestures { _, delta,_,_ ->
                        yaw = (yaw + 135f*delta.x / size.width).coerceIn(-66f,66f)
                        pitch = (pitch - 120f*delta.y / size.height).coerceIn(-68f,14f)
                    }
                }.pointerInput(native, framing,insert,ejected,handling,record?.key,trackId) {
                    if (ejected) detectTapGestures { if (!turning) examine() }
                    else if (native) detectTapGestures(onTap = { point ->
                        val k = deckButton(pose(),framing,size.width,size.height,point.x,point.y)
                        if (k == null || currentKey == null) {
                            if (ejected || point.x < size.width*.73f) currentEject()
                        }
                        else if (when (k) {
                            -1 -> transport?.canPrevious
                            1 -> transport?.hasNext
                            else -> transport?.let { state ->
                                state.canToggle || state.external && record != null &&
                                    record.songs.none { it.id == state.current?.id }
                            }
                        } != false) { pressed = k; currentKey?.invoke(k) }
                    })
                }.semantics { contentDescription = title; onClick(title) { if(ejected) examine() else currentEject(); true } }
                .instrumentKeys(activate = { if(ejected) examine() else currentEject() }),
                deck=!returning,deckRecord=record,onMotor={ turning=it },onMode={ native=it },onStatus={ renderer=it },onTextures={surfaces=it}) {
                if (ejected && medium!=null) FlatAlbum(medium,edition,form,scans,pose())
                else SimpleTray(medium,edition,false,running,Modifier.fillMaxWidth(),eject)
            }
        }
        val source = when {
            native && Panel.LABEL !in surfaces -> "Disco ilustrativo"
            scans.any { it.designed } -> "Minha edição"
            edition?.conventional==true -> "Embalagem da edição convencional"
            labelPhoto(medium,edition,scans)?.sourceEdition?.isNotBlank()==true -> "Disco · arte complementar"
            labelPhoto(medium,edition,scans) != null -> "Arte da mídia"
            medium?.print?.image != null -> "CD pessoal"
            else -> "Disco ilustrativo"
        }
        if (ejected && turning) {
            Text("Parando…",style=MaterialTheme.typography.labelMedium)
        } else if (ejected) Strip {
            TextButton({ examine() }) { Text(when (handling) {
                Handling.DISC -> "Apoiar"; Handling.CLOSED -> "Abrir"; else -> "Examinar"
            }) }
            when (handling) {
                Handling.REST -> TextButton({ handling=Handling.OPEN }) { Text("Encaixar") }
                Handling.OPEN -> TextButton({ handling=Handling.CLOSED }) { Text("Fechar") }
                Handling.DISC -> TextButton({ flipped=!flipped }) { Text("Virar") }
                else -> Unit
            }
            if (handling!=Handling.CLOSED) TextButton(eject) { Text("Inserir") }
        } else Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
            Text(if (native || !renderer.startsWith("Vista leve")) source else "$source · Vista leve",Modifier.weight(1f),style=MaterialTheme.typography.labelSmall,
                color=MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(eject) {
                Icon(Icons.Rounded.Eject,null,Modifier.size(17.dp))
                Text(" Ejetar")
            }
        }
    }
}

private enum class Handling { CLOSED, OPEN, REST, DISC, PAPER, LISTEN }

// Never interleave a personal booklet with archive leaves from another printing.
internal fun bookletPages(scans: List<PrintScan>): List<PrintScan> {
    val pages = scans.distinctBy { it.original }.filter { "Booklet" in it.roles() }
        .ifEmpty { scans.filter { "Liner" in it.roles() } }
    return pages.filter { it.designed }.ifEmpty { pages.filter { it.personal } }.ifEmpty { pages.filter { it.sourceEdition.isNotBlank() } }.ifEmpty { pages }
}

@Composable
internal fun Unbox(desk: DiscDesk, record: DiscRecord, edition: DiscEdition?, vault: DiscVault) {
    val own = localPrints(record,edition)
    val scans = remember(own,edition) { own + edition?.archive?.scans.orEmpty() }
    var tracks by rememberSaveable { mutableStateOf(false) }
    var saving by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(false) }
    val preview = desk.inspect != null
    val playback by desk.model.playback.state.collectAsStateWithLifecycle()
    val tick = mechanicalClick()
    var run by remember { mutableIntStateOf(0) }
    var failedBacks by remember(record.key,run) { mutableStateOf(emptySet<String>()) }
    var reload by remember(record.key) { mutableStateOf<Pair<String,Int>?>(null) }
    val lookup = locatePressing(desk,record,vault,!preview,run,failedBacks) { reload = it to run }
    val my = record.key in vault.personal && !preview
    val project = vault.jackets[record.key]
    val albumTitle = if (my) project?.title else if (edition?.conventional==true) record.title else edition?.pressing?.name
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
                val canListen = playback.external || !record.fromSession
                if (record.songs.isNotEmpty() && canListen) FilledTonalButton({
                    tick(); desk.play(record,journey=true); desk.go(DiscPage.DECK,record)
                }) { Icon(Icons.Rounded.PlayArrow,null); Text("Ouvir") }
            }
            if (!my && edition?.conventional==true)
                Text("Embalagem da edição convencional",style=MaterialTheme.typography.labelSmall,color=colors.onSurfaceVariant)
            if (lookup != null) {
                if (lookup.endsWith("…")) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(lookup,style=MaterialTheme.typography.bodySmall)
                if (!lookup.endsWith("…")) TextButton({ run++ }) { Text("Tentar de novo") }
            }
            if (!preview) AlbumLine("Edição, fotos e personalização",details) { details=!details }
            if (details || preview) {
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
                if (!my && !preview) {
                    OtherPrints(desk,record,vault)
                    PhotoDrawer(desk,record,edition)
                }
            }
            if (desk.inspect == null) {
                if (record.fromSession) {
                    Text("Faixa atual · ${playback.remote?.label.orEmpty()}", style = MaterialTheme.typography.labelMedium)
                    DiscTracks(desk,record)
                    if (edition != null && edition.archive.media.isNotEmpty()) {
                        AlbumLine("Faixas da edição física", tracks) { tracks = !tracks }
                        AnimatedVisibility(tracks) { Column { MediumSelector(desk,record,edition.archive) } }
                    }
                } else {
                    AlbumLine("${record.songs.size} faixas   ·   ${record.subtitle}", tracks) { tracks = !tracks }
                    AnimatedVisibility(tracks) { DiscTracks(desk,record) }
                    AlbumLine("Na minha coleção",saving) { saving = !saving }
                    AnimatedVisibility(saving) { Column { CollectionActions(desk,record,vault) } }
                }
            } else if (edition != null) {
                EditionFacts(edition)
                MediumSelector(desk,record,edition.archive)
                Credits(edition.archive)
            }
            if (edition.hasDvd()) TextButton({ desk.go(DiscPage.DVD,record) }) { Text("Menu DVD") }
            Spacer(Modifier.height(24.dp))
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
    compact: Boolean = false, bookOnly: Boolean = false, refresh: Int = 0, missingBack: () -> Unit = {}, booklet: () -> Unit) {
    val d = LocalDesign.current.disc
    val motion = discTime(820)
    val tick = mechanicalClick()
    val shape = scans.firstOrNull()?.box?.let(::caseForm) ?: edition.geometry(d.box)
    val id = record.key
    val desk = LocalDiscDesk.current
    val pages = remember(scans,record,edition) {
        bookletPages(scans).ifEmpty {
            digitalLeaves(record,edition).mapIndexed { i,_ -> PrintScan(listOf("Booklet"),"",caption="Digital $i") }
        }
    }
    val proof = id == "studio:proof"
    var cursor by rememberSaveable(id) { mutableIntStateOf(0) }
    val page = cursor.coerceIn(0,pages.lastIndex.coerceAtLeast(0))
    var pull by remember(id,pages) { mutableFloatStateOf(0f) }
    var twist by rememberSaveable(id) { mutableFloatStateOf(0f) }
    var incline by rememberSaveable(id) { mutableFloatStateOf(0f) }
    var mode by rememberSaveable(id) { mutableStateOf(if (bookOnly) Handling.PAPER else Handling.CLOSED) }
    var turning by remember(id) { mutableStateOf(false) }
    val braking = mode==Handling.REST && turning
    val docked = mode == Handling.LISTEN || braking
    val reading = mode == Handling.PAPER && pages.isNotEmpty()
    val audio = desk?.model?.playback
    val current = audio?.state?.collectAsStateWithLifecycle()?.value
    val inPlayer = current != null && record.songs.any { it.id == current.current?.id }
    val playing = docked && !braking && current?.drives(record) == true
    val dock = animateFloatAsState(if (docked) 1f else 0f,tween(motion),label="Inserção")
    var yaw by rememberSaveable(id) { mutableFloatStateOf(if (bookOnly) 0f else -18f) }
    var pitch by rememberSaveable(id) { mutableFloatStateOf(if (bookOnly) 0f else -11f) }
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
    val loose = animateFloatAsState(if (mode==Handling.REST || docked || mode==Handling.DISC) 1f else 0f,tween(motion/3),label="Apoio")
    val lift = animateFloatAsState(if (mode == Handling.DISC) 1f else 0f,tween(motion*4/5),label="Disco")
    val leaf = animateFloatAsState(if (mode == Handling.PAPER) 1f else 0f,tween(motion*4/5),label="Encarte")
    val spin = animateFloatAsState(if (reflective) 180f else 0f,tween(motion*3/4),label="Reflexo")
    val ease = if (drag) min(54,motion) else motion*2/3
    val x = animateFloatAsState(yaw,tween(ease),label="Horizontal")
    val y = animateFloatAsState(pitch,tween(ease),label="Vertical")
    val z = animateFloatAsState(zoom,tween(ease),label="Lupa")
    val turns = animateFloatAsState((page+pull).coerceIn(0f,pages.lastIndex.coerceAtLeast(0).toFloat()),
        tween(if (drag) 0 else motion*2/3, easing=FastOutSlowInEasing),label="Folha")
    val showing by remember(turns) { derivedStateOf { floor(turns.value).toInt() } }
    val rx = animateFloatAsState(twist,tween(ease),label="Giro livre")
    val ry = animateFloatAsState(incline,tween(ease),label="Inclinação livre")
    fun rotate(target: Float) {
        yaw += ((target - yaw) % 360f + 540f) % 360f - 180f
        pitch = -4f; tick()
    }
    LaunchedEffect(braking,mode) {
        if (mode==Handling.REST && !braking) { yaw=0f; pitch=-4f }
    }
    fun action(target: Handling) {
        if (docked && inPlayer && current?.playing == true) audio?.pause()
        mode = target
        reflective = false
        twist = 0f; incline = 0f; pull = 0f; cursor = 0
        if (target==Handling.REST && turning) { tick(); return }
        rotate(when(target) { Handling.CLOSED -> -16f; Handling.LISTEN -> -18f; else -> 0f })
        pitch = if (target == Handling.LISTEN) -38f else -4f
    }
    val nearest = ((yaw.roundToInt()+45).mod(360))/90
    val side = listOf("Front","Left","Back","Right")[nearest]
    val focus = when(mode) {
        Handling.CLOSED -> side
        Handling.OPEN, Handling.REST -> "Tray"
        Handling.DISC -> "Medium"
        Handling.PAPER -> "Booklet"
        Handling.LISTEN -> "Medium"
    }
    val match = if (reading) pages.getOrNull(page) else if (focus == "Medium") labelPhoto(record,edition,scans)
        else scans.firstOrNull { focus in it.faces && !(focus=="Tray" && ("Front" in it.faces || "Back" in it.faces)) }
            ?: if (focus in listOf("Left","Right")) scans.firstOrNull { "Spine" in it.faces } else null
    val height = if (compact) 214.dp else (LocalConfiguration.current.screenHeightDp.dp*.414f).coerceIn(235.dp,435.dp)
    val title = if (!open) "Abrir estojo" else if (mode==Handling.REST) "Examinar" else if (mode==Handling.OPEN) "Retirar disco" else if (docked) "Ejetar" else "Recolocar"
    fun turn(step: Int) {
        if (page+step in pages.indices) { cursor = page+step; tick() }
    }
    fun transport(k: Int) {
        if (!inPlayer) desk?.play(record,journey=true)
        else when (k) { -1 -> audio?.previous(); 1 -> audio?.next(); else -> audio?.toggle() }
    }
    val tap: () -> Unit = {
        if (braking) Unit else if (reading && bookOnly) turn(1) else action(when(mode) {
            Handling.CLOSED -> Handling.OPEN
            Handling.OPEN, Handling.REST -> Handling.DISC
            Handling.LISTEN, Handling.DISC -> Handling.REST
            else -> Handling.OPEN
        })
    }
    Plinth(Modifier.fillMaxWidth().height(height)) {
        val pose = { ObjectPose(x.value,y.value,z.value,a.value,lift.value,spin.value,leaf.value,
            lit=playing,braking=braking,position=turns.value,reading=pages.isNotEmpty(),
            twist=rx.value,incline=ry.value,dock=dock.value,loose=loose.value) }
        val latestTap by rememberUpdatedState(tap)
        val keyHit by rememberUpdatedState<(Int)->Unit>({ transport(it) })
        val matched = remember(current?.current?.id,record,edition?.archive?.media) {
            val song = record.songs.firstOrNull { it.id==current?.current?.id }
            if (song==null || (edition?.archive?.media?.size ?: 0)<2) record else record.copy(songs=listOf(song))
        }
        PhysicalObject(record,edition,pose,Modifier.fillMaxSize().clipToBounds()
            .pointerInput(id,mode,pages.size,motion) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed=false)
                    var distance = Offset.Zero
                    var multi = false
                    var released = false
                    val width = size.width.coerceAtLeast(1)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.any { it.isConsumed }) break
                        multi = multi || event.changes.count { it.pressed } > 1
                        val delta = event.calculatePan()
                        distance += delta
                        if (multi || distance.getDistance()>viewConfiguration.touchSlop) drag=true
                        if (drag) {
                            val factor = event.calculateZoom()
                            zoom = (zoom*factor).coerceIn(.72f,if(reading) 2.4f else 1.75f)
                            when {
                                reading && !multi && abs(distance.x)>abs(distance.y) -> {
                                    pull = (-distance.x*1.8f/width).coerceIn(if(page>0) -1f else 0f,if(page<pages.lastIndex) 1f else 0f)
                                }
                                reading || mode==Handling.DISC -> {
                                    twist += delta.x * 235f / width
                                    incline = (incline - delta.y * 185f / width).coerceIn(-86f,86f)
                                }
                                else -> {
                                    yaw += delta.x * 260f / width
                                    pitch = (pitch - delta.y * 190f / width).coerceIn(-82f,82f)
                                }
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                        released = event.changes.none { it.pressed }
                    } while (!released)
                    if (released && !drag) {
                        val point = down.position
                        val key = if (docked) deckButton(pose(),d.framing,size.width,size.height,point.x,point.y) else null
                        if (key != null) keyHit(key)
                        else if (reading) turn(if (point.x < width/2f) -1 else 1)
                        else if (mode == Handling.OPEN && point.x<width/2f && pages.isNotEmpty()) action(Handling.PAPER)
                        else latestTap()
                    } else if (released && abs(pull) > .39f) turn(if(pull>0) 1 else -1)
                    pull=0f; drag=false
                }
            }
            .semantics {
                contentDescription = "${record.title}, ${faceLabels[focus]}"
                onClick(if(reading) "Próxima página" else title) { if(reading) turn(1) else tap(); true }
                if (reading) customActions = listOf(
                    CustomAccessibilityAction("Página anterior") { turn(-1); true },
                    CustomAccessibilityAction("Próxima página") { turn(1); true })
            }.instrumentKeys(step = if (reading) ({ n: Int -> turn(n) }) else null,
                activate = { if(reading) turn(1) else tap() }),
            onMotor={ turning=it },medium=matched,deckRecord=record.takeIf { docked },pages=if(reading) pages else emptyList(),pageIndex=showing,
            refresh = refresh, missingBack = missingBack, onMode = { gpu = it }, onStatus = { renderer = it }, onTextures = { surfaces=it }) {
            if (docked) SimpleTray(record,edition,false,playing,Modifier.fillMaxWidth(),tap)
            else FlatAlbum(record,edition,shape,scans,pose())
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
            else -> if(reading) pagePanel(page) else Panel.LEAF
        }
        val label = when {
            mode==Handling.DISC && reflective -> "Face refletiva ilustrativa"
            reading && match?.url=="" -> "Encarte digital · ${page+1} / ${pages.size}"
            reading && !proof && gpu && expected !in surfaces -> "Encarte digital · ${page+1} / ${pages.size}"
            match!=null && match.sourceEdition.isNotBlank() && expected in surfaces -> "Arte complementar · ${match.sourceLabel}"
            reading && proof -> "Prévia ilustrativa · ${page+1} / ${pages.size}"
            reading -> "${page+1} / ${pages.size}   ·   " + when { match?.designed==true -> "Disc Creator"; match?.personal==true -> "Foto pessoal"; else -> "Encarte da edição" }
            real && focus in listOf("Left","Right") && match?.faces?.contains("Back") == true -> "Lombadas na contracapa · veja a foto integral"
            real && gpu && expected !in surfaces -> "${faceLabels[focus]} · representação ilustrativa"
            real && match?.designed == true -> "${match.label()} · Disc Creator"
            real && match?.personal == true -> "${match.label()} · foto pessoal"
            real -> "${match?.label()} · arquivo da edição"
            focus == "Back" -> "Verso ilustrativo"
            else -> "${faceLabels.getValue(focus)} · representação ilustrativa"
        }
        Text(label,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign=TextAlign.Center)
        if (braking) Text("Parando…",style=MaterialTheme.typography.labelMedium)
        else if (reading) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                IconButton({ turn(-1) },enabled=page>0) { Icon(Icons.Rounded.ChevronLeft,"Página anterior") }
                TextButton({ if (proof || match?.url=="") { zoom = if (zoom>1f) 1f else 1.46f } else sheet=scans.indexOf(match) }) {
                    Text(if ((proof || match?.url=="") && zoom>1f) "Afastar" else "Ampliar página")
                }
                IconButton({ turn(1) },enabled=page<pages.lastIndex) { Icon(Icons.Rounded.ChevronRight,"Próxima página") }
            }
            if (!bookOnly) TextButton(tap) { Text("Guardar encarte") }
        } else {
            Strip {
                if (!open) TextButton({ rotate(if (nearest==2) 0f else 180f) }) { Text(if(nearest==2) "Frente" else "Ver verso") }
                FilledTonalButton(tap) { Text(title) }
                if (mode==Handling.REST) TextButton({ action(Handling.OPEN) }) { Text("Encaixar") }
                if ((mode==Handling.DISC || mode==Handling.REST) && !compact && desk!=null && record.songs.isNotEmpty()) {
                    TextButton({
                        action(Handling.LISTEN)
                        val state = desk.model.playback.state.value
                        if (!state.external && record.songs.any { it.id == state.current?.id }) {
                            desk.returnedKey=null
                            if (!state.playing && state.canToggle) desk.model.playback.toggle()
                        } else desk.play(record,journey=true)
                    }) { Text("Inserir e ouvir") }
                }
                if (docked) {
                    IconButton({ transport(0) }, enabled = !inPlayer || current?.canToggle != false) { Icon(if(playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,"Reproduzir ou pausar") }
                    TextButton({ desk?.go(DiscPage.DECK,record) }) { Text("Faixas") }
                }
                if (mode==Handling.OPEN && !compact)
                    TextButton({ if(pages.isEmpty()) booklet() else action(Handling.PAPER) }) { Text("Encarte") }
                if (mode==Handling.DISC) TextButton({ reflective = !reflective; tick() }) { Text("Virar disco") }
                if (mode==Handling.OPEN) TextButton({ action(Handling.CLOSED) }) { Text("Fechar") }
                if (!compact && scans.isNotEmpty()) TextButton({ sheet = scans.indexOf(match).coerceAtLeast(0) }) {
                    Text(if (focus=="Back" && match!=null) "Ampliar verso" else "Fotos")
                }
                IconButton({ if (mode==Handling.DISC) twist-=90f else rotate((nearest-1)*90f) }) { Icon(Icons.Rounded.RotateLeft,"Girar à esquerda") }
                IconButton({ if (mode==Handling.DISC) twist+=90f else rotate((nearest+1)*90f) }) { Icon(Icons.Rounded.RotateRight,"Girar à direita") }
                IconButton({ zoom = if(zoom>1.1f) 1f else 1.55f }) { Icon(Icons.Rounded.ZoomIn,"Alternar aproximação") }
            }
        }
        if (!gpu && renderer.startsWith("Vista leve"))
            Text(renderer,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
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
                scans.firstOrNull { "Tray" in it.roles() }?.let { FlatPrint(it,"Tray",Panel.TRAY,Modifier.fillMaxSize()) {} }
                if (p.lift < .01f) Optical(record,edition, Modifier.fillMaxWidth(.82f))
                Box(Modifier.fillMaxSize().graphicsLayer {
                    transformOrigin=TransformOrigin(shape.pivot,.5f); rotationY=-168f*p.open
                    cameraDistance=15f*density
                }) {
                    if (p.open < .54f) Sleeve(record,edition,Modifier.fillMaxSize())
                    else Box(Modifier.fillMaxSize().background(Color(0xffE7DEC7)).graphicsLayer { scaleX=-1f }) {
                        val inside=scans.firstOrNull { "Liner" in it.roles() || "Booklet" in it.roles() }
                        FlatPrint(inside,if (inside?.roles()?.contains("Liner")==true) "Liner" else "Booklet",
                            Panel.LEAF,Modifier.fillMaxSize()) {
                            DigitalImage(record,edition,shape,"Liner",0,Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
        if (spine) Box(Modifier.fillMaxWidth(.66f).height(37.dp).rotate(-90f).background(Color(0xff222B31)),Alignment.Center) {
            Text(record.title,color=Color.White,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
        if (p.lift > .01f) Optical(record,edition, Modifier.fillMaxWidth(.40f).graphicsLayer {
            translationX = size.width*.48f*(1f-p.lift)
            scaleX = p.zoom; scaleY=scaleX
            rotationY=p.flip+p.yaw-p.twist; rotationX=p.incline; cameraDistance=18f*density
        },dataSide=p.flip>90f)
        if (p.paper > .01f) Box(Modifier.fillMaxWidth(.40f).aspectRatio(1f).graphicsLayer {
            translationX = -size.width*.48f*(1f-p.paper)
            scaleX = 1f + .58f*p.paper; scaleY=scaleX; rotationZ=-4f*p.paper
        }.background(Color(0xffE5D4BD))) {
            if (record.key=="studio:proof") {
                val n = p.position.roundToInt()+1
                Image(remember(n) { studioProof(n) }.asImageBitmap(),"Página de exemplo",Modifier.fillMaxSize())
            } else {
                val index = p.position.roundToInt()
                val scan = bookletPages(scans).getOrNull(index)
                FlatPrint(scan,if (scan?.roles()?.contains("Liner")==true) "Liner" else "Booklet",
                    pagePanel(index),Modifier.fillMaxSize()) {
                    DigitalImage(record,edition,shape,"Booklet",index,Modifier.fillMaxSize())
                }
            }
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
            var view by rememberSaveable { mutableIntStateOf(0) }
            val proof = remember { DiscRecord("studio:proof","Astraly","Nostalgia",null,emptyList()) }
            val leaves = remember { List(3) { PrintScan(listOf("Booklet"),"studio:proof/$it",designed=true) } }
            Strip {
                listOf("Leitor","Estojo","Encarte").forEachIndexed { i,name ->
                    FilterChip(view==i,{ view=i },{ Text(name) })
                }
            }
            key(view) {
                when(view) {
                    0 -> {
                        // Ejection belongs to this visit to the reader, not
                        // to the case or booklet selected after it.
                        var lifted by rememberSaveable { mutableStateOf(false) }
                        TrayScene(record,null,lifted,false,Modifier.widthIn(max=252.dp).fillMaxWidth()) { lifted=!lifted }
                    }
                    1 -> HandleAlbum(record,null,emptyList(),compact=true) {}
                    else -> HandleAlbum(proof,null,leaves,compact=true,bookOnly=true) {}
                }
            }
            Text(if(view==2) "Deslize para folhear · páginas de exemplo" else "Arraste para girar · modelo ilustrativo",Modifier.padding(10.dp),
                textAlign=TextAlign.Center,style=MaterialTheme.typography.bodySmall)
        }
    }
}
