package com.andrewdebug.astraly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import com.andrewdebug.astraly.data.StudioDesign
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.ui.Identity.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.Track
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal enum class Sample(val title: String, val destination: Page? = null) {
    HOME("Início", Page.HOME), SEARCH("Busca", Page.SEARCH), LIBRARY("Biblioteca", Page.LIBRARY),
    SLEEVE("Coleção"), PLAYER("Player")
}

internal data class Device(val id:String,val title:String,val family:String,
    val identity:Identity?=null,val wheel:WheelKind?=null,val retro:RetroKind?=null)

internal val officialDevices = buildList {
    Identity.entries.forEach { ui ->
        val family=when {
            ui==DISC -> "Disc"
            ui.group==InterfaceGroup.MODERN -> "Modern"
            else -> "Retrô · originais"
        }
        add(Device(ui.id,ui.title,family,identity=ui))
    }
    add(Device(CLASSIC_ID,"Classic Player","Classic"))
    WheelKind.entries.forEach { k ->
        val family=when {
            k.heritage -> "SonicPod Heritage"
            k.ordinal<WheelKind.TERMINAL.ordinal -> "Click Wheel"
            else -> "Custom Firmware"
        }
        add(Device(k.id,k.title,family,wheel=k))
    }
    RetroKind.entries.forEach { add(Device(it.id,it.title,"Retro Collection",retro=it)) }
}

@Composable
internal fun DeviceStudio(model: MusicViewModel, id: String, track: Track?, close: () -> Unit) {
    val device=officialDevices.find { it.id==id }
    when {
        id.startsWith("pack:") -> UiGallery(model,packId(id),close)
        id==CLASSIC_ID -> ClassicStudio(model,track,close)
        device?.retro!=null -> RetroStudio(model,device.retro,track,close)
        device?.wheel!=null -> WheelStudio(model,device.wheel,track,close)
        else -> CustomStudio(model,initial=id,close=close)
    }
}

@Composable
internal fun InterfaceGallery(model: MusicViewModel, back: () -> Unit) {
    var flow by rememberSaveable { mutableStateOf(false) }
    val bench=remember(model) { DiscDesk(model) }
    CompositionLocalProvider(LocalDiscDesk provides bench) {
        if(bench.current!=null) InterfaceTheme(DISC) { DiscHost(bench) }
    }
    if(flow) {
        CompositionLocalProvider(LocalDiscDesk provides (LocalDiscDesk.current ?: bench)) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(discInsets())) { CoverFlowBrowser(model) { flow=false } }
        }
        return
    }
    val activeId = model.interfaceId
    val currentId=if(activeId.startsWith("pack:")) "pack:"+packId(activeId) else activeId
    val saved by model.nostalgia.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("Todas") }
    var studioId by rememberSaveable { mutableStateOf<String?>(null) }
    var manager by rememberSaveable { mutableStateOf<String?>(null) }
    val context=LocalContext.current.applicationContext
    var imported by remember { mutableStateOf(emptyList<Device>()) }
    LaunchedEffect(context,manager) {
        if(manager==null) imported=withContext(Dispatchers.IO) {
            val files=UiPackages(context).library
            files.ids().map { id ->
                val name=try { files.load(id).manifest.name }
                catch(e:kotlinx.coroutines.CancellationException) { throw e }
                catch(_:Exception) { "$id · indisponível" }
                Device("pack:"+id,name,"Importadas")
            }
        }
    }
    manager?.let { id -> UiGallery(model,id) { manager=null } }
    val options=remember(imported) { officialDevices+imported }
    val currentDevice=options.find { it.id==currentId }
    val sections=remember(query,category,options,saved) {
        val available=options.filter { it.title.contains(query.trim(),true) || it.family.contains(query.trim(),true) }
        when(category) {
            "Recentes" -> mapOf(category to saved.recent.mapNotNull { id -> available.find { it.id==id } })
            "Favoritas" -> mapOf(category to available.filter { it.id in saved.favorites })
            else -> available.filter { category=="Todas" || category==it.family }.groupBy { it.family }
        }.filterValues { it.isNotEmpty() }
    }
    val focus=LocalFocusManager.current
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var changingTo by remember { mutableStateOf<String?>(null) }
    // Keep the current preview until the persisted choice reaches the host.
    LaunchedEffect(activeId) {
        if (changingTo == activeId) { selected = null; changingTo = null }
    }
    val detail = selected?.let { Identity.from(it) }
    val current = remember(model) { model.playback.state.map { it.current }.distinctUntilChanged() }
    val playing by current.collectAsStateWithLifecycle(model.playback.state.value.current)
    val library by model.library.collectAsStateWithLifecycle()
    val portrait = playing ?: library.history.firstOrNull() ?: library.favorites.firstOrNull()
        ?: library.downloads.firstOrNull()
    studioId?.let { DeviceStudio(model,it,portrait) { studioId=null } }
    fun edit(device:Device) {
        focus.clearFocus()
        if(device.id.startsWith("pack:")) manager=packId(device.id) else studioId=device.id
    }
    val gallery = rememberLazyGridState()

    // The host's measured lower bar already includes navigation insets.
    // Limit the viewport, so even a moving tile cannot pass behind the bar.
    val reserved = PaddingValues(bottom = LocalBottomSpace.current)
    val bottom = 22.dp
    fun close() { if (detail != null) selected = null else back() }
    BackHandler(detail != null && LocalTabVisible.current) { close() }
    OnReselect { if (detail != null) selected = null else gallery.scrollToItem(0) }
    val type = MaterialTheme.typography
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(reserved).consumeWindowInsets(reserved)
        .windowInsetsPadding(discInsets()).clipToBounds()) {
        ReturnStrip(detail?.title ?: "Interfaces", ::close)
        if (detail == null) {
            val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.7f)
            LazyVerticalGrid(GridCells.Adaptive(151.dp * scale), state = gallery,
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = bottom),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item(span={ GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        Text("Em uso · "+(currentDevice?.title ?: packId(activeId)),style=type.titleLarge)
                        Strip {
                            currentDevice?.let { d ->
                                FilledTonalButton({ edit(d) }) { Text(if(d.identity!=null || d.id==CLASSIC_ID || d.retro!=null || d.wheel!=null) "Studio atual" else "Gerenciar") }
                            }
                            OutlinedButton({ focus.clearFocus(); bench.go(DiscPage.ROOM) },enabled=playing!=null) { Text("Sala") }
                            OutlinedButton({ focus.clearFocus(); bench.go(DiscPage.SHELF) }) { Text("Estante") }
                            OutlinedButton({ focus.clearFocus(); flow=true }) { Text("Cover Flow") }
                            if(activeId!=NEBULA.id) TextButton({ model.selectInterface(NEBULA.id) }) { Text("Restaurar Nebula") }
                        }
                        OutlinedTextField(query,{ query=it },Modifier.fillMaxWidth(),singleLine=true,
                            label={ Text("Buscar interface ou coleção") },
                            keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
                            keyboardActions=KeyboardActions(onSearch={ focus.clearFocus() }),
                            trailingIcon={ if(query.isNotEmpty()) IconButton({ query="" }) { Icon(Icons.Rounded.Close,"Limpar busca") } })
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                            val labels=listOf("Todas","Favoritas","Recentes","Disc","Classic","Click Wheel",
                                "SonicPod Heritage","Custom Firmware","Retro Collection","Modern","Retrô · originais","Importadas")
                            labels.forEach { label ->
                                FilterChip(category==label,{ focus.clearFocus(); category=label },{ Text(label) })
                            }
                        }
                        TextButton({ focus.clearFocus(); manager="" }) { Text("Importar e gerenciar .astralyui") }
                        if(sections.isEmpty()) Text(when(category) {
                            "Favoritas" -> "Use a estrela para guardar uma interface."
                            "Recentes" -> "As interfaces usadas aparecem aqui."
                            else -> "Nenhuma interface encontrada."
                        },style=type.bodyMedium)
                    }
                }
                sections.forEach { (label,devices) ->
                    item(span={GridItemSpan(maxLineSpan)}) {
                        Text("$label · ${devices.size}",Modifier.semantics { heading() },style=type.headlineSmall)
                    }
                    items(devices,key={ it.id }) { device ->
                        val ui=device.identity
                        val on=currentId==device.id
                        val star=device.id in saved.favorites
                        Column {
                            when {
                                device.id==CLASSIC_ID -> ClassicTile(portrait,on) { edit(device) }
                                device.wheel!=null -> WheelTile(device.wheel,portrait,on) { edit(device) }
                                device.retro!=null -> RetroTile(model,device.retro,portrait,on) { edit(device) }
                                ui==null -> TextButton({ edit(device) }) { Text(device.title) }
                                else -> {
                                    Column(Modifier.clip(MaterialTheme.shapes.medium)
                                        .clickable(role = Role.Button, onClickLabel = "Ver detalhes de ${ui.title}") { selected = ui.id }) {
                                        val frame = if (ui.id == activeId) Modifier.border(2.dp, c.primary, MaterialTheme.shapes.medium)
                                            .padding(4.dp) else Modifier
                                        BoxWithConstraints(Modifier.fillMaxWidth().then(frame).clearAndSetSemantics {}) {
                                            // Render the actual record at phone width. The label and selected
                                            // state outside this small facsimile always retain system text size.
                                            val density = LocalDensity.current
                                            val ratio = (maxWidth / 334.dp).coerceIn(.36f, 1f)
                                            CompositionLocalProvider(LocalDensity provides Density(density.density * ratio, 1f)) {
                                                InterfaceSample(ui, portrait, false)
                                            }
                                        }
                                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(ui.title, Modifier.weight(1f), style = type.titleLarge)
                                            if (ui.id == activeId) IdentityIcon(Icons.Rounded.CheckCircle, "Em uso", tint = c.primary)
                                            else IdentityIcon(Icons.Rounded.ChevronRight, "Ver detalhes")
                                        }
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                IconToggleButton(star,{ enabled ->
                                    model.save { editNostalgia {
                                        copy(favorites=if(enabled) favorites+device.id else favorites-device.id)
                                    } }
                                }) { Icon(if(star) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                    "Favoritar "+device.title,tint=if(star) c.primary else c.onSurfaceVariant) }
                                TextButton({ edit(device) },Modifier.weight(1f)) {
                                    Text(if(device.id.startsWith("pack:")) "Prévia" else "Studio")
                                }
                            }
                            if(!on && !device.id.startsWith("pack:")) OutlinedButton({
                                focus.clearFocus()
                                model.selectInterface(device.id)
                            },Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text("Aplicar") }
                        }
                    }
                }
            }
        } else {
            var sample by rememberSaveable {
                mutableStateOf(if (detail == DISC) Sample.SLEEVE else if (playing != null) Sample.PLAYER else Sample.HOME)
            }
            val visible = if (playing == null && sample == Sample.PLAYER) Sample.LIBRARY else sample
            val tabs = Sample.entries.filter { it != Sample.PLAYER || playing != null }
            val sequence = remember { Identity.entries.sortedBy { it.group.ordinal } }
            val position = sequence.indexOf(detail)
            val previous = sequence[(position - 1).mod(sequence.size)]
            val next = sequence[(position + 1).mod(sequence.size)]
            LazyColumn(Modifier.fillMaxWidth().weight(1f).clipToBounds(), contentPadding = PaddingValues(start = 15.dp, end = 15.dp, bottom = bottom),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ selected = previous.id }) {
                            IdentityIcon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Comparar com ${previous.title}")
                        }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${detail.group.label}  ·  ${position + 1} / ${sequence.size}",
                                style = type.labelLarge, color = c.primary)
                            Text(detail.description, style = type.bodyMedium, textAlign = TextAlign.Center)
                        }
                        IconButton({ selected = next.id }) {
                            IdentityIcon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Comparar com ${next.title}")
                        }
                    }
                    Text("A música, a fila e os efeitos continuam como estão.", style = type.bodySmall,
                        color = c.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
                item { Filters(tabs.map { it.title }, tabs.indexOf(visible)) { sample = tabs[it] } }
                item {
                    Text("Prévia de ${visible.title.lowercase()}", style = type.labelLarge, color = c.onSurfaceVariant)
                    key(detail.id, visible) {
                        if (detail == DISC && visible == Sample.SLEEVE) InterfaceTheme(DISC) { NostalgiaProof(portrait) }
                        else if (visible == Sample.SLEEVE) InterfaceSample(detail, portrait, true)
                        else ScreenSample(detail, visible, model)
                    }
                    if (playing == null) Text("Ao tocar uma música, você também pode ver o player com a capa atual.",
                        style = type.bodySmall, modifier = Modifier.padding(top = 7.dp))
                }
            }
            Button({ changingTo = detail.id; model.selectInterface(detail.id) },
                Modifier.fillMaxWidth().padding(horizontal=15.dp,vertical=6.dp).heightIn(min=52.dp),
                enabled = activeId != detail.id) {
                Text(if (activeId == detail.id) "Interface em uso" else "Aplicar interface")
            }
        }
    }
}

// Compose only the selected page. Keep previews out of the shared transition
// registry, keyboard focus, audio capture, tab re-selection and hit testing.
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun ScreenSample(ui: Identity, sample: Sample, model: MusicViewModel, draft: StudioDesign? = null) {
    val scroll = remember(ui, sample) { mutableStateOf<LazyListState?>(null) }
    val state by model.playback.state.collectAsStateWithLifecycle()
    BoxWithConstraints(Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(top = 8.dp)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
        .clip(MaterialTheme.shapes.medium).clearAndSetSemantics { contentDescription = "Prévia de ${sample.title}, ${ui.title}" }) {
        val density = LocalDensity.current
        val scale = if (draft == null) (maxWidth / 358.dp).coerceIn(.44f, 1f)
            else minOf(maxWidth / 358.dp, maxHeight / 756.dp).coerceIn(.08f, 1.25f)
        val config = LocalConfiguration.current
        val width = (maxWidth.value / scale).toInt()
        val phone = remember(config, width) {
            Configuration(config).apply {
                screenWidthDp = width
                screenHeightDp = 756
                orientation = Configuration.ORIENTATION_PORTRAIT
            }
        }
        CompositionLocalProvider(LocalDensity provides Density(density.density * scale, density.fontScale),
            LocalConfiguration provides phone, LocalTabVisible provides false, LocalGlassSource provides null, LocalBottomSpace provides 0.dp,
            LocalSharedCovers provides null, LocalReselect provides null,
            LocalCatalog provides {}, LocalVersions provides {}, LocalDiscDesk provides null,
            LocalStudioMotion provides (draft != null), LocalStudioScroll provides (if (draft == null) null else scroll)) {
            NebulaTheme(LocalFoundation.current) {
                InterfaceTheme(ui, draft) {
                    Surface(Modifier.fillMaxWidth().height(phone.screenHeightDp.dp)
                        .consumeWindowInsets(WindowInsets.safeDrawing).focusProperties { canFocus = false }
                        .onPreviewKeyEvent { true }, color = MaterialTheme.colorScheme.background) {
                        if (sample == Sample.PLAYER && state.current != null) {
                            MaterialTheme(colorScheme = playerColors()) { PlayerScreen(model, state, {}, {}) }
                        } else SamplePage(ui, sample.destination ?: Page.LIBRARY, model)
                    }
                }
            }
        }
        // Intercept hit testing above all controls but do not consume the gallery scroll.
        val gesture = scroll.value?.let { Modifier.scrollable(it, Orientation.Vertical, reverseDirection = true) } ?: Modifier
        Box(Modifier.matchParentSize().then(gesture).pointerInput(Unit) {
            awaitPointerEventScope { while (true) awaitPointerEvent() }
        })
    }
}

// Keep the preview's bottom bar outside its own recording. This also avoids
// sampling the parent's display list when previewing Nebula inside Nebula.
@Composable
private fun SamplePage(ui: Identity, page: Page, model: MusicViewModel) {
    val state by model.playback.state.collectAsStateWithLifecycle()
    val source = if (ui == NEBULA) rememberGlassSource() else null
    var origin by remember { mutableStateOf(Offset.Zero) }
    var footer by remember { mutableIntStateOf(0) }
    val bottom = with(LocalDensity.current) { footer.toDp() }
    CompositionLocalProvider(LocalGlassSource provides source, LocalGlassOrigin provides { origin },
        LocalBottomSpace provides bottom) {
        Column {
            val top = ui.menuAtTop(LocalDesign.current)
            if (top) InterfaceMenu(page, null)
            Box(Modifier.weight(1f)) {
                Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }
                    .glassSource(source, MaterialTheme.colorScheme.background)) {
                    when (page) {
                        Page.HOME -> HomeScreen(model, {}, {}) {}
                        Page.SEARCH -> SearchScreen(model)
                        else -> LibraryScreen(model)
                    }
                }
                Column(Modifier.align(Alignment.BottomCenter).onSizeChanged { footer = it.height }
                    .padding(bottom = 6.dp)) {
                    if (state.current != null) MiniPlayer(model.playback, state) {}
                    if (!top) InterfaceMenu(page, null)
                }
            }
        }
    }
}

// These are the actual record header and navigation composables, without playback or live capture.
@Composable
private fun InterfaceSample(ui: Identity, track: Track?, detail: Boolean) {
    // Don't sample the gallery's own glass layer inside the Nebula thumbnail.
    CompositionLocalProvider(LocalGlassSource provides null, LocalTabVisible provides false) {
        NebulaTheme(LocalFoundation.current) {
            InterfaceTheme(ui) { SampleContent(ui, track, detail) }
        }
    }
}

@Composable
private fun SampleContent(ui: Identity, track: Track?, detail: Boolean) {
    Surface(color = MaterialTheme.colorScheme.background, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (detail && ui.menuAtTop(LocalDesign.current)) InterfaceMenu(Page.HOME, null)
            Box(Modifier.widthIn(max = if (detail) 480.dp else 260.dp)) {
                RecordLayout(art = { size ->
                    if (track != null) Cover(track, size) else Box(size.background(
                        MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.medium), Alignment.Center) {
                        AstralyStar(Modifier.fillMaxSize(.55f))
                    }
                }) {
                    Text(track?.title ?: "Astraly", style = MaterialTheme.typography.titleMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(track?.artist ?: ui.title, style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (detail && ui == NEBULA) GlassSample(track)
            else if (detail && !ui.menuAtTop(LocalDesign.current)) InterfaceMenu(Page.HOME, null)
        }
    }
}

// Record a sibling here, never the gallery itself. The origin follows the scrolling list.
@Composable
private fun GlassSample(track: Track?) {
    val source = rememberGlassSource()
    var origin by remember { mutableStateOf(Offset.Zero) }
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        Box(Modifier.matchParentSize().onGloballyPositioned { origin = it.positionInRoot() }
            .glassSource(source, colors.background).background(colors.primaryContainer), Alignment.Center) {
            if (track != null) Cover(track, Modifier.fillMaxSize())
            else AstralyStar(Modifier.fillMaxHeight().aspectRatio(1f))
        }
        CompositionLocalProvider(LocalGlassSource provides source, LocalGlassOrigin provides { origin }) {
            Box(Modifier.padding(vertical = 12.dp)) { InterfaceMenu(Page.HOME, null) }
        }
    }
}

// Forward scrolling only. The preview must never dispatch play, seek, history,
// download or queue actions to the live MediaController.
private val LocalStudioScroll = compositionLocalOf<MutableState<LazyListState?>?> { null }

@Composable
internal fun RegisterStudioScroll(list: LazyListState) {
    val receiver = LocalStudioScroll.current ?: return
    DisposableEffect(list, receiver) {
        receiver.value = list
        onDispose { if (receiver.value === list) receiver.value = null }
    }
}
