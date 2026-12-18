package com.andrewdebug.astraly.ui

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.LabFrame
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.playback.captureMusic
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt

@Composable
internal fun AudioLab(model: MusicViewModel, state: PlaybackState, track: Track, artwork: PlayerArtworkState, close: () -> Unit) {
    var full by rememberSaveable { mutableStateOf(false) }
    var customize by rememberSaveable { mutableStateOf(false) }
    val options by model.visualizer.collectAsStateWithLifecycle(AudioLabSettings())
    val session by model.playback.telemetry.session.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val motion = playerMotionEnabled()
    val source = rememberGlassSource()
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val visible = lifecycle == Lifecycle.State.RESUMED && LocalTabVisible.current &&
        LocalWindowInfo.current.isWindowFocused && !customize
    val permission = Manifest.permission.RECORD_AUDIO
    fun granted() = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(granted()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    LaunchedEffect(visible) { if (visible) allowed = granted() }
    BackHandler { if (full) full = false else close() }
    ImmersiveSystemBars(full, colors.background.luminance() > .5f)
    val black = colors.background == Color.Black
    val style = options.style
    val tint = when (options.palette) {
        LabPalette.COVER -> artwork.tint ?: colors.primary
        LabPalette.NEBULA -> Color(0xFFC5A3FF)
        LabPalette.CUSTOM -> Palette.CUSTOM.swatch(options.first)
    }
    val other = when (options.palette) {
        LabPalette.COVER -> lerp(tint, colors.onSurface, .65f)
        LabPalette.NEBULA -> Color(0xFF9160E7)
        LabPalette.CUSTOM -> Palette.CUSTOM.swatch(options.second)
    }
    val timing = if (motion && LocalMotion.current == Motion.NORMAL) 420 else 0
    val primary by animateColorAsState(tint, tween(timing), label = "Cor do espectro")
    val secondary by animateColorAsState(other, tween(timing), label = "Luz do espectro")
    CompositionLocalProvider(LocalGlassSource provides source) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().glassSource(source, colors.background)
                .playerBackground(artwork, black, motion))
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.widthIn(max = 820.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (!full) IconButton(close) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar ao player") }
                    PlayerArtwork(track, artwork, false, motion, Modifier.size(if (full) 32.dp else 44.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        PlayerTitle(track.title, MaterialTheme.typography.titleMedium, motion)
                        if (!full) PlayerTitle(track.artist,
                            MaterialTheme.typography.bodyMedium.copy(color = colors.onSurfaceVariant), motion)
                    }
                    if (!full) IconButton({ customize = true }) { Icon(Icons.Rounded.Tune, "Personalizar visualizador") }
                    IconButton({ full = !full }) {
                        if (full) Icon(Icons.Rounded.FullscreenExit, "Sair da tela cheia")
                        else Icon(Icons.Rounded.Fullscreen, "Tela cheia")
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                    when {
                        !allowed -> LabNotice("O Android pede acesso ao microfone para ler a forma de onda e as frequências da música. " +
                            "O Astraly usa só a sua sessão de reprodução. Não liga o microfone, grava ou envia áudio.") {
                            Button({ asked = true; permissionRequest.launch(permission) }) { Text("Permitir visualização") }
                            if (asked) TextButton({
                                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                            }) { Text("Abrir permissões do app") }
                        }
                        !state.advancing -> LabNotice(when {
                            state.failed -> "Falha na reprodução"
                            state.buffering -> "Carregando áudio"
                            else -> "Reprodução pausada"
                        }) { if (full) PlayButton(model.playback, state) }
                        session.id <= 0 -> LabNotice("Saída sem sessão de áudio disponível.")
                        visible -> LiveCanvas(session.id, options, primary, secondary)
                    }
                }
                if (!full) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LabStyle.entries.forEach { choice ->
                            FilterChip(style == choice, { model.save { editVisualizer { copy(style = choice) } } },
                                label = { Text(choice.label) }, shape = CircleShape)
                        }
                    }
                    if (allowed) GlassPanel(Modifier.widthIn(max = 440.dp).fillMaxWidth().padding(bottom = 4.dp),
                        MaterialTheme.shapes.extraLarge, raised = true) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ model.playback.previous() }) { Icon(Icons.Rounded.SkipPrevious, "Anterior") }
                            PlayButton(model.playback, state)
                            IconButton({ model.playback.next() }, enabled = state.hasNext) { Icon(Icons.Rounded.SkipNext, "Próxima") }
                        }
                    }
                }
            }
        }
        if (customize) LabPreferences(model, options) { customize = false }
    }
}

@Composable
private fun LabNotice(text: String, content: @Composable ColumnScope.() -> Unit = {}) {
    Column(Modifier.widthIn(max = 380.dp).verticalScroll(rememberScrollState()).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground)
        content()
    }
}

@Composable
internal fun LiveCanvas(session: Int, options: AudioLabSettings, primary: Color, secondary: Color, analog: Boolean = false) {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var saving by remember { mutableStateOf(power?.isPowerSaveMode == true) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { saving = power?.isPowerSaveMode == true }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    val refresh = LocalView.current.display?.refreshRate?.roundToInt() ?: 30
    val cap = if (saving || LocalMotion.current != Motion.NORMAL || refresh < 60) 30 else 60
    val latest by rememberUpdatedState(options)
    var retry by remember { mutableIntStateOf(0) }
    var failed by remember(session, retry) { mutableStateOf(false) }
    val frame = remember(session) { LabFrame() }
    var revision by remember(session) { mutableLongStateOf(0L) }
    LaunchedEffect(session, retry, cap) {
        try {
            captureMusic(session, { latest }, cap, frame) { revision++ }
        } catch (e: CancellationException) {
            throw e
        } catch (_: RuntimeException) {
            failed = true
        } catch (_: LinkageError) {
            failed = true
        }
    }
    if (failed) {
        LabNotice("O Android não disponibilizou o visualizador nesta sessão. O áudio continua no player.") {
            TextButton({ retry++ }) { Text("Tentar novamente") }
        }
        return
    }
    if (analog) {
        AnalogMeter { if (revision > 0L) synchronized(frame) { frame.energy } else null }
        return
    }
    val opacity = options.opacity / 100f
    Canvas(Modifier.fillMaxSize().padding(10.dp).semantics { contentDescription = "Visualização · ${options.style.label}" }) {
        // Read only in draw scope. New samples do not recompose the player or controls.
        if (revision > 0L) synchronized(frame) {
            drawLab(options.style, frame.spectrum, frame.wave, frame.energy,
                primary.copy(alpha = opacity), secondary.copy(alpha = opacity), options.glow / 100f)
        }
    }
}

@Composable
private fun LabPreferences(model: MusicViewModel, options: AudioLabSettings, close: () -> Unit) {
    var picker by remember { mutableIntStateOf(0) }
    fun update(change: AudioLabSettings.() -> AudioLabSettings) = model.save { editVisualizer(change) }
    GlassSheet(close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Heading("Audio Lab") { IconButton(close) { Icon(Icons.Rounded.Close, "Fechar") } }
            SettingsSection("Cores")
            Choices(LabPalette.entries, options.palette, { it.label }) { update { copy(palette = it) } }
            if (options.palette == LabPalette.CUSTOM) {
                Row(Modifier.padding(horizontal = LocalSpacing.current.gutter)) {
                    listOf(options.first, options.second).forEachIndexed { i, rgb ->
                        TextButton({ picker = i + 1 }) {
                            Box(Modifier.size(24.dp).background(Palette.CUSTOM.swatch(rgb), CircleShape))
                            Text("Cor ${i + 1}", Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
            SettingsSection("Resposta")
            Column(Modifier.padding(horizontal = LocalSpacing.current.gutter)) {
                LabSlider("Sensibilidade", options.sensitivity, 25..200) { update { copy(sensitivity = it) } }
                LabSlider("Suavização", options.smoothing, 0..95) { update { copy(smoothing = it) } }
                LabSlider("Brilho", options.glow, 0..100) { update { copy(glow = it) } }
                LabSlider("Transparência", 100 - options.opacity, 0..85) { update { copy(opacity = 100 - it) } }
                LabSlider("Barras", options.bars, 12..96, "") { update { copy(bars = it) } }
            }
            SettingsSection("Atualização")
            Choices(listOf(30, 60), options.fps, { "$it FPS" }) { update { copy(fps = it) } }
            AudioNote("A taxa é um limite. Economia de bateria, movimento reduzido e telas mais lentas limitam a 30 FPS.")
        }
    }
    if (picker != 0) ColorPicker(if (picker == 1) options.first else options.second, { picker = 0 }) { rgb ->
        val firstColor = picker == 1
        update { if (firstColor) copy(first = rgb) else copy(second = rgb) }
        picker = 0
    }
}

@Composable
private fun LabSlider(label: String, value: Int, range: IntRange, unit: String = "%", save: (Int) -> Unit) {
    var draft by remember(value) { mutableIntStateOf(value) }
    Adjust(label, draft, range, unit, { draft = it }, save)
}
