package com.andrewdebug.astraly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.PlaybackState

private const val IMPORTS = "pack:"
private val families = listOf(
    Identity.NEBULA.id to "Modern",
    Identity.DISC.id to "Disc Experience",
    CLASSIC_ID to "Classic Experience",
    WheelKind.SILVER.id to "Click Wheel Collection",
    WheelKind.NANO.id to "SonicPod Heritage",
    WheelKind.TERMINAL.id to "Custom Firmware",
    RetroKind.TAPE.id to "Retro Collection",
    IMPORTS to "Interfaces importadas"
)

@Composable
internal fun FirstDevices(model: MusicViewModel) {
    val active = model.interfaceId
    val current = officialDevices.find { it.id == active }
    var preview by rememberSaveable { mutableStateOf(if (current == null) IMPORTS else active) }
    var gallery by rememberSaveable { mutableStateOf(false) }
    var imports by rememberSaveable { mutableStateOf(false) }
    var studio by rememberSaveable { mutableStateOf(false) }
    val live by model.playback.state.collectAsStateWithLifecycle()
    val library by model.library.collectAsStateWithLifecycle()
    val track = live.current ?: library.history.firstOrNull() ?: library.downloads.firstOrNull()
        ?: library.favorites.firstOrNull()
    val state = if (live.current != null) live else PlaybackState(current = track, duration = track?.durationMs ?: 0)
    val gutter = LocalSpacing.current.gutter
    val options = remember(current) {
        if (current == null || families.any { it.first == active }) families
        else listOf(active to current.title) + families
    }
    val chips = rememberLazyListState()
    val device = officialDevices.find { it.id == preview }
    var previous by rememberSaveable { mutableStateOf(active) }
    LaunchedEffect(active) {
        if (previous != active) {
            gallery = false
            imports = false
            studio = false
            previous = active
            preview = current?.id ?: IMPORTS
        }
    }
    LaunchedEffect(preview, options) {
        val i = options.indexOfFirst { it.first == preview }
        if (i >= 0 && chips.layoutInfo.visibleItemsInfo.none { it.index == i }) chips.scrollToItem(i)
    }
    if (gallery) Dialog({ gallery = false }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) { InterfaceGallery(model) { gallery = false } }
    }
    if (imports) UiGallery(model, "") { imports = false }
    if (studio && device != null) {
        if (device.identity != null) CustomStudio(model, device.id, { model.selectInterface(it.id) }) { studio = false }
        else DeviceStudio(model, device.id, track) { studio = false }
    }
    AudioNote("Deslize pelas famílias para experimentar. Para trocar de interface, toque em Aplicar.")
    LazyRow(state = chips, contentPadding = PaddingValues(horizontal = gutter),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options, key = { it.first }) { (id, label) ->
            FilterChip(preview == id, { preview = id }, { Text(label) })
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (device == null) {
            Text("Interfaces .astralyui", style = MaterialTheme.typography.titleLarge)
            Text("Veja o layout real de um pacote instalado ou experimente Aurora e Órbita antes de aplicar.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            FilledTonalButton({ imports = true }) { Text("Ver ou importar pacotes") }
        } else {
            Text(device.title, style = MaterialTheme.typography.titleLarge)
            key(device.id) { DeviceTrial(model, device, state) }
            if (device.id == active) Text("Em uso", color = MaterialTheme.colorScheme.primary)
            else FilledTonalButton({ model.selectInterface(device.id) }, Modifier.heightIn(min = 48.dp)) {
                Text("Aplicar ${device.title}")
            }
            TextButton({ studio = true }) { Text("Experimentar no Studio") }
        }
        OutlinedButton({ gallery = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Abrir galeria completa")
        }
    }
}

@Composable
private fun DeviceTrial(model: MusicViewModel, device: Device, state: PlaybackState) {
    val shelf = LocalShelves.current[device.id] ?: StudioShelf()
    val size = (LocalConfiguration.current.screenHeightDp.dp * .42f).coerceIn(275.dp, 432.dp)
    val frame = Modifier.height(size).clip(RoundedCornerShape(16.dp))
        .semantics { contentDescription = "Prévia de " + device.title }
    val motion = nostalgiaMotion()
    val wheel = device.wheel
    val retro = device.retro
    val ui = device.identity
    when {
        wheel != null -> {
            val face = remember(wheel, shelf, motion) { Face(wheel, shelf.wheel ?: wheel.defaults, motion) }
            Box(frame.fillMaxWidth().background(Color.Black)) {
                WheelPreview(face, state, interactive = true, player = false)
            }
            Text("Gire a roda e confirme no centro. MENU volta ao início.",
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
        retro != null -> {
            val kit = remember(retro, shelf, motion) { RetroKit(retro, shelf.retro ?: RetroStyle(), motion, true) }
            RetroPreview(model, kit, state, frame.fillMaxWidth().background(Color.Black))
        }
        device.id == CLASSIC_ID -> ClassicPreview(shelf.classic ?: classicDefault, state.current,
            frame.aspectRatio(.49f, matchHeightConstraintsFirst = true), state)
        ui == Identity.DISC -> InterfaceTheme(ui, shelf.design) { NostalgiaProof(state.current) }
        ui != null -> {
            var tab by rememberSaveable { mutableStateOf(Sample.HOME) }
            val pages = listOf(Sample.HOME, Sample.SEARCH, Sample.LIBRARY)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                pages.forEach { page -> FilterChip(tab == page, { tab = page }, { Text(page.title) }) }
            }
            Box(frame.aspectRatio(358f / 756f, matchHeightConstraintsFirst = true)) {
                key(tab) { ScreenSample(ui, tab, model, shelf.design) }
            }
        }
    }
}
