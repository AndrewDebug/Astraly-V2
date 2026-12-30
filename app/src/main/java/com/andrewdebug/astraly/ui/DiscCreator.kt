package com.andrewdebug.astraly.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.andrewdebug.astraly.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.conflate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.*

private fun String.panel() = when (this) {
    "Back" -> Panel.BACK
    "Left" -> Panel.LEFT
    "Right" -> Panel.RIGHT
    "Medium" -> Panel.LABEL
    "Liner" -> Panel.LINER
    "Tray" -> Panel.TRAY
    "Booklet" -> Panel.LEAF
    else -> Panel.FRONT
}

private val jacketSaver = Saver<Jacket,String>(
    save = { Json.encodeToString(it) }, restore = { Json.decodeFromString<Jacket>(it) }
)

@Composable
internal fun DiscCreator(desk: DiscDesk, record: DiscRecord, vault: DiscVault, cancel: Boolean, dismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val style = LocalDesign.current
    val pressing = vault.selections[record.key]?.takeIf { it.archive.matches }
    val initial = remember(record.key) {
        vault.jackets[record.key]?.copy(scans=emptyList()) ?: newJacket(
            record.copy(title = pressing?.pressing?.name ?: record.title), style.disc.box, style.finish,pressing)
    }
    var draft by rememberSaveable(record.key,stateSaver=jacketSaver) { mutableStateOf(initial) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var orbit by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val part = draft.pieces[index]
    val trim = draft.trim(part.face)
    val current = part.face.panel()
    val update: (PrintLayout) -> Unit = { value ->
        if (!saving) draft = draft.copy(pieces=draft.pieces.toMutableList().apply { set(index,value) })
    }
    val change by rememberUpdatedState(update)
    val latest by rememberUpdatedState(part)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            context.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
            update(part.copy(image=uri.toString(),crop=null,x=0f,y=0f,zoom=1f,turn=0f,motif=3))
            message=""
        } catch (_: SecurityException) { message="A imagem precisa permitir acesso permanente." }
    }
    val archive = vault.selections[record.key]?.archive?.scans.orEmpty()
    val sourceScan = archive.firstOrNull { part.image!=null && part.image in listOf(it.large,it.original,it.url) }
    var photo by remember(part.image) { mutableStateOf<Bitmap?>(null) }
    var bounds by remember(part.image) { mutableStateOf("") }
    var iw by remember(part.image) { mutableIntStateOf(0) }
    var ih by remember(part.image) { mutableIntStateOf(0) }
    LaunchedEffect(part.image) {
        val uri = part.image ?: return@LaunchedEffect
        val size = if (uri.startsWith("https://")) null else withContext(Dispatchers.IO) {
            runCatching {
                val opts=BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use {
                    BitmapFactory.decodeStream(it,null,opts)
                }
                opts.outWidth to opts.outHeight
            }.getOrNull()
        }
        val result = printPhoto(context,uri,1280)
        photo=result
        if (size != null && size.first>0 && size.second>0 && result != null) {
            val swapped = (result.width > result.height) != (size.first > size.second)
            iw = if (swapped) size.second else size.first
            ih = if (swapped) size.first else size.second
            bounds = "Foto  $iw × $ih px"
        } else if (result!=null) {
            iw=result.width; ih=result.height
            bounds="Prévia  $iw × $ih px"
        } else bounds="Foto inacessível. Escolha outra."
    }
    var proof by remember(index,draft.box) { mutableStateOf<Bitmap?>(null) }
    val prints = remember(draft.box) { mutableStateMapOf<Panel,Bitmap>() }
    // Always finish the current small proof, then paint only the newest gesture.
    // A cancelling debounce would leave the picture stationary throughout a pinch.
    val latestPhoto by rememberUpdatedState(photo)
    LaunchedEffect(index,draft.box,record) {
        val slot = index
        snapshotFlow { draft to latestPhoto }.conflate().collect { (page,source) ->
            val sheet = page.pieces.getOrNull(slot) ?: return@collect
            val bitmap = withContext(Dispatchers.Default) { page.composePrint(sheet,record,source,720) }
            proof = bitmap
            prints[current] = bitmap
        }
    }
    LaunchedEffect(orbit,draft.box,draft.title,draft.artist,current) {
        if (!orbit) return@LaunchedEffect
        delay(85)
        val page = draft
        for (sheet in page.pieces.distinctBy { it.face }) {
            val panel = sheet.face.panel()
            if (panel == current || (panel in prints && !sheet.title && panel != Panel.LEAF)) continue
            val bitmap = sheet.image?.let { printPhoto(context,it,640) }
            val art = withContext(Dispatchers.Default) { page.composePrint(sheet,record,bitmap,480) }
            prints[panel]=art
        }
    }
    fun requestExit() {
        if (!saving) { if (initial != draft) confirm=true else desk.back() }
    }
    BackHandler { requestExit() }
    LaunchedEffect(cancel) { if (cancel) { dismiss(); requestExit() } }
    if (confirm) AlertDialog({ confirm=false },title={ Text("Descartar alterações?") },
        confirmButton={ TextButton({ confirm=false; desk.back() }) { Text("Descartar") } },
        dismissButton={ TextButton({ confirm=false }) { Text("Continuar criando") } })
    val reading = rememberScrollState()
    val plate: @Composable (Dp) -> Unit = { height ->
        if (orbit) {
            CreatorObject(draft,current,prints.toMap(),proof,height)
        } else {
            Box(Modifier.fillMaxWidth().height(height).background(MaterialTheme.colorScheme.surfaceContainer),
                Alignment.Center) {
                val sheet=proof
                if(sheet!=null) {
                    val shape = if (current == Panel.LABEL) CircleShape else RectangleShape
                    val aspect = if(trim.spine) 1f/trim.ratio else trim.ratio
                    Box(Modifier.padding(9.dp).aspectRatio(aspect).clip(shape)
                        .adjustArtwork("Ajustar arte", { change(latest.copy(x=(latest.x+it*.05f).coerceIn(-1f,1f))) },
                            { change(latest.copy(y=(latest.y-it*.05f).coerceIn(-1f,1f))) },
                            { change(latest.copy(zoom=(latest.zoom+it*.1f).coerceIn(.3f,5f))) },
                            { change(latest.copy(x=0f,y=0f,zoom=1f,turn=0f)) })
                        .pointerInput(index,draft.box) {
                            detectTransformGestures { _,pan,scale,angle ->
                                val old = latest
                                if (old.image!=null) change(old.copy(
                                    x=(old.x+pan.x/size.width).coerceIn(-1f,1f),
                                    y=(old.y+pan.y/size.height).coerceIn(-1f,1f),
                                    zoom=(old.zoom*scale).coerceIn(.3f,5f),turn=(old.turn+angle)%360f))
                            }
                        }) {
                        if (trim.spine) {
                            Canvas(Modifier.fillMaxSize()) {
                                drawContext.canvas.nativeCanvas.apply {
                                    save(); translate(size.width*.5f,size.height*.5f)
                                    rotate(if (part.face=="Left") 90f else -90f)
                                    val rect = android.graphics.RectF(-size.height/2,-size.width/2,size.height/2,size.width/2)
                                    drawBitmap(sheet,null,rect,null); restore()
                                }
                            }
                        } else Image(sheet.asImageBitmap(),"Molde final",Modifier.fillMaxSize())
                        if (current == Panel.LABEL) Box(Modifier.align(Alignment.Center).fillMaxWidth(.126f)
                            .aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceContainer,CircleShape))
                    }
                }
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal=12.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            IconButton(::requestExit,enabled=!saving) { Icon(Icons.Rounded.Close, "Fechar editor") }
            Box(Modifier.weight(1f)) {
                Strip {
                    TextButton({ orbit=!orbit }) { Text(if(orbit) "Editar molde" else "Estojo 3D") }
                    Button({
                        val copy=draft
                        saving=true
                        scope.launch {
                            try {
                                savePrints(context,desk.model,record,copy)
                                desk.go(DiscPage.BOX,record)
                            } catch (cancelled:CancellationException) { throw cancelled }
                            catch (_:Exception) { message="Falha ao salvar. Confira as imagens e o espaço disponível." }
                            finally { saving=false }
                        }
                    },enabled=!saving && draft.title.isNotBlank()) { Text(if(saving) "Imprimindo…" else "Salvar") }
                }
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val wide = maxWidth >= 570.dp && maxHeight > 210.dp
            val pinned = !wide && maxHeight > 415.dp
            val side = if (wide) maxWidth*.47f else 0.dp
            val top = if (pinned) (maxHeight*.39f).coerceAtMost(315.dp) else 0.dp
            val available = if (wide) maxHeight.coerceAtMost(side) else top
            if (wide || pinned) {
                Column(if (wide) Modifier.width(side).height(available).align(Alignment.CenterStart) else Modifier.fillMaxWidth().height(top)) {
                    plate((available - if (orbit) 34.dp else 0.dp).coerceAtLeast(96.dp))
                }
            }
            Column(Modifier.fillMaxSize().padding(start=side,top=top).verticalScroll(reading)
                .padding(horizontal=5.dp,vertical=6.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                if (!pinned && !wide) plate(205.dp)
                if (message.isNotBlank()) Text(message,color=MaterialTheme.colorScheme.error)
                Strip {
                    draft.pieces.forEachIndexed { i,sheet ->
                        val label = if (sheet.face=="Booklet") "Página ${i-6}" else faceLabels.getValue(sheet.face)
                        FilterChip(index==i,{ index=i },{ Text(label) })
                    }
                }
                Text("Molde  ${trim.w} × ${trim.h} px   ·   ${trim.w}∶${trim.h}   ·   300 dpi",style=MaterialTheme.typography.labelMedium)
                if (part.image != null) {
                    val projection = part.project(trim,trim.w,trim.h,iw,ih)
                    Text(bounds + if(projection>1.04f) " · resolução baixa para este recorte" else "",
                        style=MaterialTheme.typography.bodySmall)
                    Text("A moldura delimita o corte. Arraste, gire e use a pinça sobre a foto.",style=MaterialTheme.typography.bodySmall)
                }
                if (part.face=="Booklet") Strip {
                    fun shift(n:Int) {
                        draft=draft.copy(pieces=draft.pieces.toMutableList().apply { add(index+n,removeAt(index)) })
                        index+=n
                    }
                    TextButton({
                        draft=draft.copy(pieces=draft.pieces + PrintLayout("Booklet",motif=2,palette=6))
                        index=draft.pieces.lastIndex
                    },enabled=draft.pieces.size<39) { Text("+ Página") }
                    TextButton({ shift(-1) },enabled=index>7) { Text("Antes") }
                    TextButton({ shift(1) },enabled=index<draft.pieces.lastIndex) { Text("Depois") }
                    TextButton({
                        draft=draft.copy(pieces=draft.pieces.filterIndexed { i,_ -> i!=index })
                        index=index.coerceAtMost(draft.pieces.lastIndex)
                    },enabled=draft.pieces.size>8) { Text("Remover") }
                }
                Strip {
                    listOf("Imagem","Texto","Papel","Estojo").forEachIndexed { i,name ->
                        FilterChip(tab==i,{ tab=i },{ Text(name) })
                    }
                }
                when(tab) {
                    0 -> {
                        Strip {
                            FilledTonalButton({ pick.launch(arrayOf("image/*")) }) { Text("Escolher foto") }
                            if (archive.isNotEmpty()) {
                                var menu by remember(index) { mutableStateOf(false) }
                                Box {
                                    TextButton({ menu=true }) { Text("Fotos da edição") }
                                    if (menu) AlertDialog(onDismissRequest={ menu=false },
                                        title={ Text("Fotos da edição") },
                                        text={
                                            val sorted=remember(archive,part.face) {
                                                archive.sortedByDescending { part.face in it.roles() }
                                            }
                                            LazyColumn(Modifier.fillMaxWidth().heightIn(max=330.dp)) {
                                                items(sorted.size) { i ->
                                                    val scan=sorted[i]
                                                    DropdownMenuItem(text={ Text(scan.label(),maxLines=3) },
                                                        leadingIcon={ ScanArt(scan,Modifier.size(48.dp)) },
                                                        onClick={
                                                            menu=false
                                                            update(part.copy(image=scan.large,crop=PrintCrop(),turn=0f,x=0f,y=0f,
                                                                zoom=1f,motif=3,shade=0f,title=false,text="",tracks=false))
                                                        })
                                                }
                                            }
                                        },confirmButton={ TextButton({ menu=false }) { Text("Cancelar") } })
                                }
                            }
                            if (part.image!=null) TextButton({ update(part.copy(image=null,crop=null)) }) { Text("Retirar") }
                        }
                        if (part.image!=null) {
                            Strip {
                                TextButton({ update(part.copy(turn=(part.turn+90f)%360f)) }) { Text("Girar 90°") }
                                TextButton({ update(part.copy(zoom=1f,x=0f,y=0f,turn=0f)) }) { Text("Centralizar") }
                            }
                            ScanAdjustments(part,sourceScan,photo,draft.pieces.size<39,update) { left,right ->
                                draft=draft.copy(pieces=draft.pieces.toMutableList().apply {
                                    set(index,left)
                                    add(index+1,right)
                                })
                            }
                            Text("Ampliação"); Slider(part.zoom,{ update(part.copy(zoom=it)) },valueRange=.3f..5f)
                            Text("Rotação"); Slider(part.turn,{ update(part.copy(turn=it)) },valueRange=-360f..360f)
                            Text("Sombra"); Slider(part.shade,{ update(part.copy(shade=it)) },valueRange=0f..1f)
                        }
                    }
                    1 -> {
                        OutlinedTextField(draft.title,{ draft=draft.copy(title=it.take(110)) },Modifier.fillMaxWidth(),label={ Text("Título da edição") })
                        OutlinedTextField(draft.artist,{ draft=draft.copy(artist=it.take(110)) },Modifier.fillMaxWidth(),label={ Text("Artista") })
                        Strip {
                            FilterChip(part.title,{ update(part.copy(title=!part.title)) },{ Text("Título e artista") })
                            if (!trim.spine && record.songs.isNotEmpty())
                                FilterChip(part.tracks,{ update(part.copy(tracks=!part.tracks)) },{ Text("Lista de faixas") })
                        }
                        if (!trim.spine && pressing != null && !record.ordered) {
                            val names = pressing.archive.media.flatMap { medium ->
                                medium.tracks.map { "${it.number}   ${it.title}" }
                            }.joinToString("\n")
                            if (names.isNotBlank() && part.text.length+names.length+2 <= 1800) TextButton({
                                update(part.copy(tracks=false,text=listOf(part.text,names).filter(String::isNotBlank).joinToString("\n\n")))
                            }) { Text("Inserir faixas da tiragem · ${pressing.pressing.name}") }
                        }
                        OutlinedTextField(part.text,{ update(part.copy(text=it.take(if(trim.spine) 140 else 1800))) },Modifier.fillMaxWidth(),
                            label={ Text("Créditos, texto ou dedicatória") },maxLines=6)
                        Strip { listOf("Serifa","Negrito","Mono").forEachIndexed { i,s ->
                            FilterChip(part.type==i,{ update(part.copy(type=i)) },{ Text(s) })
                        } }
                        Text("Corpo"); Slider(part.size,{ update(part.copy(size=it)) },valueRange=.45f..1.65f)
                        if (!trim.spine) {
                            Text("Posição"); Slider(part.top,{ update(part.copy(top=it)) },valueRange=.04f.. .78f)
                        }
                        TextButton({ update(part.copy(lightInk=!part.lightInk)) }) { Text(if(part.lightInk) "Usar tinta escura" else "Usar tinta clara") }
                    }
                    2 -> {
                        Strip {
                            stocks.forEachIndexed { n,inks ->
                                Box(Modifier.size(48.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(inks.first),Color(inks.second))))
                                    .border(if (n==part.palette) 3.dp else 0.dp,MaterialTheme.colorScheme.onSurface,CircleShape)
                                    .semantics {
                                        contentDescription = listOf("Terracota","Jade","Amora","Carvão","Marfim","Íris","Papel de noite")[n]
                                        selected = n==part.palette
                                    }
                                    .clickable { update(part.copy(palette=n,lightInk=n!=4)) })
                            }
                        }
                        Strip { listOf("Órbitas","Sulcos","Filete","Liso").forEachIndexed { i,s ->
                            FilterChip(part.motif==i,{ update(part.copy(motif=i)) },{ Text(s) })
                        } }
                    }
                    else -> {
                        Strip { listOf("Jewel","DVD","Slim","Digipak","Box").forEachIndexed { i,s ->
                            FilterChip(draft.box==i,{ draft=draft.copy(box=i) },{ Text(s) })
                        } }
                        Strip { listOf("Cristal","Fumê","Jade").forEachIndexed { i,s ->
                            FilterChip(draft.finish==i,{ draft=draft.copy(finish=i) },{ Text(s) })
                        } }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("Disc Creator · edição pessoal. As fotos da tiragem original ficam preservadas.",
                    style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CreatorObject(design: Jacket, panel: Panel, prints: Map<Panel,Bitmap>, proof: Bitmap?, height: Dp) {
    val art = LocalDesign.current
    val direction = when(panel) { Panel.BACK -> 180f; Panel.LEFT -> 86f; Panel.RIGHT -> -86f; else -> -11f }
    var yaw by remember(panel) { mutableFloatStateOf(direction) }
    var pitch by remember(panel) { mutableFloatStateOf(-8f) }
    val motion = discTime(450)
    val x = animateFloatAsState(yaw,tween(min(48,motion)),label="Vista")
    val open = panel in listOf(Panel.LABEL,Panel.LINER,Panel.TRAY,Panel.LEAF)
    var renderer by remember { mutableStateOf("") }
    CompositionLocalProvider(LocalDesign provides art.copy(finish=design.finish,disc=art.disc.copy(box=design.box)),
        LocalAlbumPhotos provides emptyMap()) {
        Plinth(Modifier.fillMaxWidth().height(height)) {
            PhysicalObject(null,null,{
                ObjectPose(yaw=x.value,pitch=pitch,open=if(open) 1f else 0f,
                    lift=if(panel==Panel.LABEL) 1f else if(panel==Panel.TRAY) .62f else 0f,
                    paper=if(panel==Panel.LEAF) 1f else 0f)
            },Modifier.fillMaxSize().adjustArtwork("Girar prévia", { yaw+=it*15f },
                { pitch=(pitch+it*10f).coerceIn(-80f,80f) }, reset={ yaw=direction; pitch=-8f })
                .pointerInput(panel) {
                detectTransformGestures { _,pan,_,_ ->
                    yaw+=pan.x/size.width*260f; pitch=(pitch-pan.y/size.height*160f).coerceIn(-80f,80f)
                }
            },preview=if(panel==Panel.LINER) prints-Panel.LEAF else prints,onStatus={renderer=it}) {
                if (proof!=null) Image(proof.asImageBitmap(),"Molde pessoal",Modifier.fillMaxSize())
            }
        }
        Text(if(renderer.startsWith("Vista leve")) renderer else "Arraste para girar",style=MaterialTheme.typography.labelSmall,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScanAdjustments(part: PrintLayout, source: PrintScan?, photo: Bitmap?, canSplit: Boolean,
    update: (PrintLayout)->Unit, split: (PrintLayout,PrintLayout)->Unit) {
    val context=LocalContext.current
    var expanded by remember(part.face,part.image) { mutableStateOf(false) }
    var divider by remember(part.image) { mutableFloatStateOf(.5f) }
    var fit by remember(part.face,photo,source) { mutableStateOf<ScanFit?>(null) }
    TextButton({ expanded=!expanded }) { Text(if (expanded) "Fechar ajustes" else "Recorte e alinhamento") }
    if (!expanded || photo==null) return
    LaunchedEffect(photo,source,part.face) {
        val scan=source ?: PrintScan(listOf(part.face),part.image.orEmpty(),personal=true)
        fit=try { ScanNormalizer.analyze(context,scan,part.face,photo,null) }
        catch (cancel: CancellationException) { throw cancel }
        catch (_:Exception) { null }
        divider=fit?.fold?.takeIf { it>0f } ?: .5f
    }
    fun restored(region: PrintCrop, angle: Float = 0f) =
        part.copy(crop=region,turn=angle,zoom=1f,x=0f,y=0f)
    val auto=fit
    Strip {
        TextButton({ update(restored(PrintCrop())) }) { Text("Imagem original") }
        TextButton({
            if (auto!=null && auto.accepted) {
                val region=PrintCrop(auto.x.toFloat()/auto.width,auto.y.toFloat()/auto.height,
                    (auto.x+auto.w).toFloat()/auto.width,(auto.y+auto.h).toFloat()/auto.height)
                val turn=auto.rotation.toFloat()+when(part.face) { "Left" -> 90f; "Right" -> -90f; else -> 0f }
                update(restored(region,turn))
            }
        },enabled=auto?.accepted==true) { Text("Recorte automático") }
    }
    if (auto!=null && !auto.accepted) Text(auto.rejection,style=MaterialTheme.typography.bodySmall)
    val box=part.crop ?: PrintCrop()
    Text("Margens horizontais")
    RangeSlider(box.left..box.right,{ if (it.endInclusive-it.start>.04f)
        update(part.copy(crop=box.copy(left=it.start,right=it.endInclusive))) })
    Text("Margens verticais")
    RangeSlider(box.top..box.bottom,{ if (it.endInclusive-it.start>.04f)
        update(part.copy(crop=box.copy(top=it.start,bottom=it.endInclusive))) })
    if (part.face=="Medium") {
        Text("Alinhar o furo · horizontal")
        Slider(part.x,{ update(part.copy(x=it)) },valueRange=-1f..1f)
        Text("Alinhar o furo · vertical")
        Slider(part.y,{ update(part.copy(y=it)) },valueRange=-1f..1f)
    }
    if (part.face=="Booklet") {
        val vertical=abs(sin(part.turn*PI/180))>0.7
        val inverted=if (vertical) sin(part.turn*PI/180)>0 else cos(part.turn*PI/180)<0
        val cut=if (vertical) box.top+box.height*divider else box.left+box.width*divider
        val first=if (vertical) box.copy(bottom=cut) else box.copy(right=cut)
        val second=if (vertical) box.copy(top=cut) else box.copy(left=cut)
        Text("Dobra da página dupla · ${(divider*100).roundToInt()}%")
        Slider(divider,{ divider=it },valueRange=.25f.. .75f)
        Box(Modifier.widthIn(max=340.dp).heightIn(max=165.dp).aspectRatio(photo.width.toFloat()/photo.height)) {
            Image(photo.asImageBitmap(),"Posição da dobra",Modifier.fillMaxSize(),
                contentScale=androidx.compose.ui.layout.ContentScale.FillBounds)
            Canvas(Modifier.matchParentSize()) {
                val start=if (vertical) androidx.compose.ui.geometry.Offset(0f,size.height*cut)
                    else androidx.compose.ui.geometry.Offset(size.width*cut,0f)
                val end=if (vertical) start.copy(x=size.width) else start.copy(y=size.height)
                drawLine(Color.Black,start,end,4.dp.toPx())
                drawLine(Color.White,start,end,2.dp.toPx())
            }
        }
        TextButton({
            val a=restored(first,part.turn)
            val b=restored(second,part.turn)
            if (inverted) split(b,a) else split(a,b)
        },enabled=canSplit) { Text("Separar em duas páginas") }
    }
}
