package com.andrewdebug.astraly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.ui.Identity.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
internal fun InterfaceGallery(model: MusicViewModel, back: () -> Unit) {
    val active = LocalIdentity.current
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val detail = selected?.let { Identity.from(it) }
    var playerSample by rememberSaveable(selected) { mutableStateOf(false) }
    val current = remember(model) { model.playback.state.map { it.current }.distinctUntilChanged() }
    val track by current.collectAsStateWithLifecycle(model.playback.state.value.current)
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    fun close() { if (detail != null) selected = null else back() }
    BackHandler(detail != null && LocalTabVisible.current) { close() }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(::close) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar") }
            Text(detail?.title ?: "Interfaces", style = MaterialTheme.typography.titleLarge)
        }
        val padding = PaddingValues(start = 16.dp, end = 16.dp, bottom = LocalBottomSpace.current + 16.dp)
        if (detail == null) LazyColumn(state = list, contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Text("Em uso  ·  ${active.title}", color = MaterialTheme.colorScheme.primary)
                if (active != NEBULA) TextButton({ model.selectInterface(NEBULA.id) }) { Text("Restaurar Nebula") }
            }
            InterfaceGroup.entries.forEach { group ->
                item { Text(group.label, style = MaterialTheme.typography.headlineSmall) }
                items(Identity.entries.filter { it.group == group }, key = { it.id }) { ui ->
                    Surface(onClick = { selected = ui.id }, shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(ui.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                                if (active == ui) Icon(Icons.Rounded.CheckCircle, "Em uso", tint = MaterialTheme.colorScheme.primary)
                                else Icon(Icons.Rounded.ChevronRight, "Ver detalhes")
                            }
                            InterfaceSample(ui, track, false)
                            Text(ui.description, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        } else LazyColumn(contentPadding = padding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { Text(detail.description) }
            if (track != null) item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!playerSample, { playerSample = false }, { Text("Coleção") })
                    FilterChip(playerSample, { playerSample = true }, { Text("Player") })
                }
            }
            item {
                if (track != null && playerSample) PlayerSample(detail, model)
                else InterfaceSample(detail, track, true)
            }
            item {
                Button({
                    model.selectInterface(detail.id)
                    selected = null
                }, Modifier.fillMaxWidth(), enabled = active != detail) {
                    Text(if (active == detail) "Interface em uso" else "Aplicar interface")
                }
                Text("Sua música, fila e ajustes de áudio continuam como estão.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

// These are the actual record header and navigation composables, without playback or live capture.
@Composable
private fun InterfaceSample(ui: Identity, track: Track?, detail: Boolean) {
    // Don't sample the gallery's own glass layer inside the Nebula thumbnail.
    CompositionLocalProvider(LocalGlassSource provides null) {
        NebulaTheme(LocalAppearance.current) {
            InterfaceTheme(ui) { SampleContent(ui, track, detail) }
        }
    }
}

@Composable
private fun SampleContent(ui: Identity, track: Track?, detail: Boolean) {
    Surface(color = MaterialTheme.colorScheme.background, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (detail && ui.topMenu) InterfaceMenu(Page.HOME, null)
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
            else if (detail && !ui.topMenu) InterfaceMenu(Page.HOME, null)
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

// An opt-in, read-only view of the actual player. No second controller or visualizer capture.
@Composable
private fun PlayerSample(ui: Identity, model: MusicViewModel) {
    val state by model.playback.state.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalTabVisible provides false, LocalGlassSource provides null) {
        NebulaTheme(LocalAppearance.current) {
            InterfaceTheme(ui) {
                Surface(Modifier.widthIn(max = 460.dp).fillMaxWidth().height(720.dp)
                    .consumeWindowInsets(WindowInsets.safeDrawing)
                    .clearAndSetSemantics { contentDescription = "Prévia do player ${ui.title}" },
                    shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.focusProperties { canFocus = false }) {
                        PlayerScreen(model, state, {}, {})
                        // Hit-test above the buttons, leaving vertical drags to the gallery.
                        Box(Modifier.matchParentSize().pointerInput(Unit) {
                            awaitPointerEventScope { while (true) awaitPointerEvent() }
                        })
                    }
                }
            }
        }
    }
}
