package com.andrewdebug.astraly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

// The eight engraved arcs share one centre. Their cut-outs form a small
// registration mark on the entrance and the preset envelopes.
@Composable
internal fun StudioMark(modifier: Modifier, ink: Color, variation: Int = 0) {
    Canvas(modifier) {
        val side = size.minDimension
        if (side < 2f) return@Canvas
        val line = Stroke(side * .021f, cap = StrokeCap.Round)
        repeat(8) { n ->
            val r = side * (.49f - n * .044f)
            val at = center - Offset(r, r)
            val box = Size(2*r, 2*r)
            val start = variation * 33f + n * 12f
            val color = ink.copy(.98f - n * .075f)
            drawArc(color, start, 149f, false, at, box, style = line)
            drawArc(color, start + 180f, 149f, false, at, box, style = line)
        }
        val ray = side * .13f
        drawPath(Path().apply {
            moveTo(center.x, center.y - ray)
            lineTo(center.x + ray * .23f, center.y - ray * .23f)
            lineTo(center.x + ray, center.y)
            lineTo(center.x + ray * .23f, center.y + ray * .23f)
            lineTo(center.x, center.y + ray)
            lineTo(center.x - ray * .23f, center.y + ray * .23f)
            lineTo(center.x - ray, center.y)
            lineTo(center.x - ray * .23f, center.y - ray * .23f)
            close()
        }, ink)
    }
}

@Composable
internal fun StudioEntry(open: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.padding(horizontal = LocalSpacing.current.gutter, vertical = 6.dp)
        .fillMaxWidth().clip(MaterialTheme.shapes.large).background(c.surfaceContainer)
        .clickable(onClick = open).padding(16.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        StudioMark(Modifier.size(50.dp), c.primary)
        Column(Modifier.weight(1f)) {
            Text("Custom Studio", style = MaterialTheme.typography.titleLarge)
            Text("Materiais, composições e presets", color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Icon(Icons.Rounded.ArrowOutward, null, tint = c.primary)
    }
}

internal enum class StudioTool(val label: String) {
    PRINTS("Presets"), ART("Direção de arte"), GLASS("Liquid Glass"), DISC("Disc Studio"), LAYOUT("Organização"),
    SOUND("Player e letras"), TYPE("Tipo e movimento")
}

private val shelfSaver = Saver<StudioShelf, String>(
    save = { Json.encodeToString(it) },
    restore = { runCatching { Json.decodeFromString<StudioShelf>(it).bounded() }.getOrNull() }
)

@Composable
internal fun CustomStudio(model: MusicViewModel, initial: String? = null,
    applied: (Identity) -> Unit = {}, close: () -> Unit) {
    val library by model.studio.collectAsStateWithLifecycle()
    val active = LocalIdentity.current
    var target by rememberSaveable { mutableStateOf(initial ?: active.id) }
    val ui = Identity.from(target)
    val original = library?.get(target) ?: StudioShelf()
    if (library == null) {
        Dialog(close) { CircularProgressIndicator() }
        return
    }
    key(ui) {
        var draft by rememberSaveable(stateSaver = shelfSaver) { mutableStateOf(original) }
        var compare by remember { mutableStateOf(false) }
        var large by rememberSaveable { mutableStateOf(false) }
        var discard by remember { mutableStateOf<String?>(null) }
        var reset by remember { mutableStateOf(false) }
        var saving by remember { mutableStateOf(false) }
        var failure by remember { mutableStateOf(false) }
        var tab by rememberSaveable { mutableStateOf(if (ui == Identity.DISC) StudioTool.DISC else StudioTool.PRINTS) }
        var sample by rememberSaveable { mutableStateOf(Sample.HOME) }
        var menu by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val playback by model.playback.state.collectAsStateWithLifecycle()
        val hasTrack = playback.current != null
        val shown = if (sample == Sample.PLAYER && !hasTrack) Sample.HOME else sample
        val design = if (compare) original.design else draft.design
        val changed = draft != original
        val ink by animateColorAsState(
            tonalScheme(design.accent?.let { Color(it or 0xff000000.toInt()) } ?: ui.accent, false, false).primary,
            tween(if (LocalMotion.current == Motion.NORMAL) 230 else 0), label = "Tinta")
        val colors = remember(ink) { tonalScheme(ink, false, false) }
        fun leave(next: String = "") {
            if (saving) return
            when {
                large -> large = false
                changed -> discard = next
                next.isEmpty() -> close()
                else -> target = next
            }
        }
        val update: (StudioShelf) -> Unit = { if (!saving) { draft = it; compare = false } }
        val apply: () -> Unit = {
            if (!saving) {
                saving = true
                scope.launch {
                    try {
                        model.applyStudio(ui.id, draft)
                        applied(ui)
                        close()
                    } catch (_: IOException) {
                        failure = true
                    } finally { saving = false }
                }
            }
        }
        Dialog({ leave() }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            MaterialTheme(colorScheme = colors, typography = Typography(), shapes = Shapes()) {
                CompositionLocalProvider(LocalIdentity provides Identity.NEBULA,
                    LocalGlassPreview provides remember { mutableStateOf<Glass?>(null) },
                    LocalGlassSource provides null, LocalContentColor provides colors.onSurface) {
                    BackHandler { leave() }
                    Column(Modifier.fillMaxSize().background(colors.background)
                        .windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
                        Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ leave() }) { Icon(if (large) Icons.Rounded.CloseFullscreen else Icons.Rounded.Close,
                                if (large) "Voltar à edição" else "Cancelar") }
                            Box(Modifier.weight(1f)) {
                                Column(Modifier.clickable(enabled = !large && !saving) { menu = true }.padding(vertical = 6.dp)) {
                                    Text("CUSTOM STUDIO", color = colors.primary, style = MaterialTheme.typography.labelSmall,
                                        letterSpacing = 1.2.sp, maxLines = 1)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(ui.title, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                                        if (!large) Icon(Icons.Rounded.ArrowDropDown, "Editar outra interface")
                                    }
                                }
                                DropdownMenu(menu, { menu = false }) {
                                    Identity.entries.forEach { identity ->
                                        DropdownMenuItem(
                                            text = { Text(identity.title + if (identity == active) " · em uso" else "") },
                                            leadingIcon = { StudioMark(Modifier.size(28.dp), identity.accent, identity.ordinal) },
                                            onClick = { menu = false; if (identity != ui) leave(identity.id) })
                                    }
                                }
                            }
                            if (saving) CircularProgressIndicator(Modifier.size(24.dp))
                            else if (large) TextButton({ compare = !compare }) { Text(if (compare) "Ver edição" else "Ver original") }
                            else Button(apply, enabled = changed, contentPadding = PaddingValues(horizontal = 14.dp)) {
                                Text("Aplicar")
                            }
                        }
                        if (failure) Text("Não foi possível salvar. Tente de novo.", color = colors.error, modifier = Modifier.padding(12.dp))
                        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                            val split = maxWidth >= 640.dp || maxWidth > maxHeight * 1.12f
                            val stageHeight = (maxHeight * .40f).coerceAtMost(342.dp)
                            val tools: @Composable () -> Unit = {
                                StudioWorkbench(ui, tab, { tab = it }, draft, update, { reset = true },
                                    active == ui, hasTrack, { sample = it })
                            }
                            val preview: @Composable (Modifier) -> Unit = { bounds ->
                                StudioCanvas(bounds, model, ui, design, tab, shown, hasTrack, large, compare,
                                    { compare = !compare }, { large = true }, { sample = it })
                            }
                            when {
                                large -> preview(Modifier.fillMaxSize())
                                split -> Row(Modifier.fillMaxSize()) {
                                    preview(Modifier.weight(.92f).fillMaxHeight())
                                    Box(Modifier.weight(1f).fillMaxHeight()) { tools() }
                                }
                                else -> Column(Modifier.fillMaxSize()) {
                                    preview(Modifier.fillMaxWidth().height(stageHeight))
                                    Box(Modifier.fillMaxWidth().weight(1f)) { tools() }
                                }
                            }
                        }
                    }
                    if (discard != null || reset) AlertDialog(
                        onDismissRequest = { discard = null; reset = false },
                        title = { Text(if (reset) "Restaurar ${ui.title}?" else "Descartar esta edição?") },
                        text = { Text(if (reset) "Volte ao desenho original com suas preferências de Aparência. Seus presets ficam guardados."
                            else "As mudanças que você ainda não aplicou serão perdidas.") },
                        confirmButton = {
                            TextButton({
                                if (reset) { update(draft.copy(design = StudioDesign())); reset = false }
                                else if (discard.isNullOrBlank()) close() else target = discard.orEmpty()
                            }) { Text(if (reset) "Restaurar" else "Descartar") }
                        }, dismissButton = { TextButton({ discard = null; reset = false }) { Text("Voltar") } })
                }
            }
        }
    }
}

@Composable
private fun StudioCanvas(modifier: Modifier, model: MusicViewModel, ui: Identity, design: StudioDesign,
    tab: StudioTool, sample: Sample, hasTrack: Boolean, large: Boolean, comparing: Boolean,
    compare: () -> Unit, expand: () -> Unit, view: (Sample) -> Unit) {
    val c = MaterialTheme.colorScheme
    val glass = tab == StudioTool.GLASS && !large
    val stage = Modifier.background(c.surfaceContainerLow).drawWithCache {
        val step = 18.dp.toPx().coerceAtLeast(1f)
        val dots = Path()
        var x = step / 2
        while (x < size.width) {
            var y = step / 2
            while (y < size.height) {
                dots.addRect(Rect(x, y, x + 1.dp.toPx(), y + 1.dp.toPx()))
                y += step
            }
            x += step
        }
        onDrawBehind { drawPath(dots, c.onSurface.copy(.12f)) }
    }
    BoxWithConstraints(modifier.then(stage).clipToBounds(), Alignment.Center) {
        val page: @Composable (Modifier) -> Unit = { frame ->
            BoxWithConstraints(frame, Alignment.Center) {
                val width = minOf(maxWidth, maxHeight * .475f)
                Box(Modifier.width(width)) {
                    key(ui, sample) { ScreenSample(ui, sample, model, design) }
                }
            }
        }
        val tools: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(compare, Modifier.semantics {
                    stateDescription = if (comparing) "Mostrando o visual salvo" else "Mostrando sua edição"
                    contentDescription = "Comparar antes e depois"
                }) {
                    Text(if (comparing) "A · Antes" else "B · Depois", fontWeight = FontWeight.Bold)
                }
                IconButton(expand) { Icon(Icons.Rounded.OpenInFull, "Ampliar a prévia") }
            }
        }
        when {
            large -> page(Modifier.fillMaxSize())
            glass -> Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    NebulaTheme(LocalFoundation.current) { InterfaceTheme(ui, design) { GlassBench(model) } }
                }
                Row(Modifier.fillMaxWidth().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Arraste as capas", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    tools()
                }
            }
            else -> Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                page(Modifier.weight(1f).fillMaxHeight().padding(bottom = 8.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 3.dp)) {
                    tools()
                    listOf(Sample.HOME, Sample.LIBRARY, Sample.SEARCH, Sample.PLAYER).forEach { item ->
                        val selected = item == sample
                        val enabled = item != Sample.PLAYER || hasTrack
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(if (selected) c.primaryContainer else Color.Transparent)
                            .clickable(enabled = enabled, role = Role.Tab) { view(item) }
                            .semantics { this.selected = selected }
                            .heightIn(min = 48.dp).padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(item.destination?.icon ?: Icons.Rounded.PlayArrow, null,
                                Modifier.size(19.dp), tint = if (enabled) c.primary else c.outline)
                            Text(item.title, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelLarge,
                                color = if (enabled) c.onSurface else c.outline)
                        }
                    }
                    if (!hasTrack) Text("Inicie uma faixa para ver o player.", Modifier.padding(8.dp),
                        style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
            }
        }
    }
}

// Scroll an independent strip under the real navigation and mini transport.
// Its overlay forwards movement to the strip only, never to a playback button.
@Composable
private fun GlassBench(model: MusicViewModel) {
    val state by model.playback.state.collectAsStateWithLifecycle()
    val library by model.library.collectAsStateWithLifecycle()
    val recent by model.home.recent.collectAsStateWithLifecycle()
    val songs = remember(state.current, library, recent) {
        sequenceOf(listOfNotNull(state.current), recent.orEmpty(), library.favorites, library.history, library.downloads)
            .flatMap { it.asSequence() }.distinctBy { it.id }.take(12).toList()
    }
    val source = rememberGlassSource()
    val viewport = remember { GlassViewport() }
    val list = rememberLazyListState()
    val colors = MaterialTheme.colorScheme
    CompositionLocalProvider(LocalGlassSource provides source, LocalGlassOrigin provides remember(viewport) { viewport::origin }) {
        BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().nestedScroll(viewport), Alignment.Center) {
            LazyRow(Modifier.fillMaxSize().onGloballyPositioned { viewport.topLeft = it.positionInRoot() }
                .glassSource(source, colors.background), state = list) {
                items(songs, key = { it.id }) { song ->
                    Cover(song.cover, Modifier.fillParentMaxHeight().aspectRatio(.96f), song.id, RectangleShape)
                }
                items(4) { index ->
                    // Registration plates keep optics inspectable in an empty library.
                    val color = Identity.entries[index * 2].accent
                    Box(Modifier.fillParentMaxHeight().aspectRatio(.86f).background(
                        Brush.linearGradient(listOf(color, colors.background))), Alignment.Center) {
                        StudioMark(Modifier.fillMaxWidth(.92f).aspectRatio(1f), Color.White, index)
                    }
                }
            }
            val showMini = state.current != null && maxHeight >= 158.dp && LocalDensity.current.fontScale < 1.45f
            Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Amostra do vidro" }) {
                val top = Identity.NEBULA.menuAtTop(LocalDesign.current)
                if (top) InterfaceMenu(Page.HOME, null)
                if (showMini) MiniPlayer(model.playback, state) {}
                if (!top) InterfaceMenu(Page.HOME, null)
            }
            Box(Modifier.matchParentSize().scrollable(list, Orientation.Horizontal, reverseDirection = true))
        }
    }
}
