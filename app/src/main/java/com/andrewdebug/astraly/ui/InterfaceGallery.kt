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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal enum class Sample(val title: String, val destination: Page? = null) {
    HOME("Início", Page.HOME), SEARCH("Busca", Page.SEARCH), LIBRARY("Biblioteca", Page.LIBRARY),
    SLEEVE("Coleção"), PLAYER("Player")
}

@Composable
internal fun InterfaceGallery(model: MusicViewModel, back: () -> Unit) {
    var flow by rememberSaveable { mutableStateOf(false) }
    if(flow) return CoverFlowBrowser(model) { flow=false }
    val active = LocalIdentity.current
    val activeId = model.interfaceId
    val imported = activeId.startsWith("pack:")
    val classic = activeId == CLASSIC_ID
    val retro = RetroKind.entries.find { it.id == activeId }
    var deck by rememberSaveable { mutableStateOf<RetroKind?>(null) }
    val wheel = WheelKind.entries.find { it.id == activeId }
    var customizing by rememberSaveable { mutableStateOf<WheelKind?>(null) }
    var studio by rememberSaveable { mutableStateOf(false) }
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
    deck?.let { RetroStudio(model,it,portrait) { deck=null } }
    customizing?.let { WheelStudio(model, it, portrait) { customizing = null } }
    if (studio) ClassicStudio(model, portrait) { studio = false }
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
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.fillMaxWidth().housing().padding(10.dp)) {
                        Text("Em uso", style = type.labelLarge, color = c.primary)
                        Text(if (imported) packId(activeId) else if (classic) "Classic OS" else retro?.title ?: wheel?.title ?: active.title, style = type.headlineMedium)
                        Text(if (imported) "Astraly UI Engine" else if (classic) "Classic OS com navegação integrada, controles táteis e carcaça personalizável." else if (retro != null) "Retro Collection" else if (wheel != null) "Click Wheel Collection" else active.description, style = type.bodyMedium, color = c.onSurfaceVariant)
                        if (imported || classic || retro != null || wheel != null || active != NEBULA) TextButton({ model.selectInterface(NEBULA.id) }) {
                            IdentityIcon(Icons.Rounded.Restore, null)
                            Text("Restaurar Nebula", Modifier.padding(start = 8.dp))
                        }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    OutlinedButton({ flow=true },Modifier.fillMaxWidth()) { Text("Cover Flow · Explorar e personalizar") }
                }
                item(span = { GridItemSpan(maxLineSpan) }) { UiGallery(model) }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("Retro Collection · 8", Modifier.semantics { heading() }, style = type.headlineSmall)
                }
                items(RetroKind.entries, key = { it.id }) { device ->
                    RetroTile(model,device,portrait,device == retro) { deck=device }
                }
                WheelKind.entries.groupBy { it.group }.forEach { (name, models) ->
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(name + " · " + models.size, Modifier.semantics { heading() }, style = type.headlineSmall)
                    }
                    items(models, key = { it.id }) { kind ->
                        WheelTile(kind, portrait, activeId == kind.id) { customizing = kind }
                    }
                }
                InterfaceGroup.entries.forEach { group ->
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(group.label, Modifier.semantics { heading() }, style = type.headlineSmall)
                    }
                    if (group == InterfaceGroup.RETRO) item(key = CLASSIC_ID) {
                        ClassicTile(portrait, classic) { studio = true }
                    }
                    items(Identity.entries.filter { it.group == group }, key = { it.id }) { ui ->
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
