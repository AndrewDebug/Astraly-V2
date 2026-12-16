package com.andrewdebug.astraly.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*

@Composable
internal fun EchoTour(model: MusicViewModel, update: Boolean, finish: () -> Unit) {
    var page by rememberSaveable(update) { mutableIntStateOf(if (update) 3 else 0) }
    val colors = MaterialTheme.colorScheme
    val gutter = LocalSpacing.current.gutter
    val options by model.audio.collectAsStateWithLifecycle()
    val settings by model.settings.collectAsStateWithLifecycle()
    val recording by model.statisticsEnabled.collectAsStateWithLifecycle(true)
    val sources by model.sources.collectAsStateWithLifecycle(LyricSources())
    val look = LocalAppearance.current
    var enabledSources by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    fun back() {
        if (!update && page > 0) page-- else finish()
    }
    Dialog(::back, DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val source = rememberGlassSource()
        val animated = look.motion == Motion.NORMAL && playerMotionEnabled()
        CompositionLocalProvider(LocalGlassSource provides source,
            LocalGlassPreview provides remember { mutableStateOf<Glass?>(null) }) {
            Box(Modifier.fillMaxSize().background(colors.background)) {
                Box(Modifier.fillMaxSize().glassSource(source, colors.background)
                    .background(Brush.radialGradient(listOf(
                        colors.primary.copy(alpha = if (colors.background == Color.Black) .1f else .2f),
                        Color.Transparent)))) {
                    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (!update && page > 0) IconButton(::back) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Anterior")
                            }
                            Text(if (update) "ASTRALY   /   0.0.4" else "ECHO   /   0${page + 1}  de  06",
                                Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.labelLarge,
                                color = colors.primary)
                            if (page < 5) TextButton(finish) { Text(if (update) "Fechar" else "Pular configuração") }
                        }
                        if (!update) LinearProgressIndicator(progress = { (page + 1) / 6f },
                            modifier = Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = gutter))
                        Crossfade(page, Modifier.widthIn(max = 620.dp).weight(1f).fillMaxWidth(),
                            animationSpec = tween(if (animated) 220 else 0), label = "Boas-vindas") { step ->
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                                .padding(top = 22.dp, bottom = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center) {
                                EchoMark(animated, step == 0 || step == 5)
                                val headline = when (step) {
                                    0 -> "ASTRALY"
                                    1 -> "Seu universo musical"
                                    2 -> "Sua identidade"
                                    3 -> if (update) "Bem-vindo ao Echo" else "Conheça o Echo"
                                    4 -> "Sua experiência musical"
                                    else -> "Seu universo musical começa agora."
                                }
                                Text(headline, Modifier.padding(horizontal = gutter, vertical = 12.dp),
                                    style = if (step == 0) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                                when (step) {
                                    0 -> {
                                        Text("Your music, your universe.", color = colors.primary,
                                            style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                                        Text("Bem-vindo ao Astraly. Encontre sua música, acompanhe cada verso e escolha como ouvir.",
                                            Modifier.padding(28.dp), textAlign = TextAlign.Center)
                                    }
                                    1 -> {
                                        PlayerSample(look)
                                        Setting(Icons.Rounded.Headphones, "Streaming e reprodução offline",
                                            "Ouça pelo catálogo ou abra as músicas já baixadas.")
                                        Setting(Icons.Rounded.LibraryMusic, "Playlists e descobertas",
                                            "Organize suas faixas e explore mixes e recomendações personalizadas.")
                                        Setting(Icons.Rounded.Lyrics, "Letras sincronizadas",
                                            "Acompanhe a voz e ajuste o tempo de cada gravação.")
                                        Setting(Icons.Rounded.AutoAwesome, "Astraly Recap",
                                            "Relembre seus destaques com estatísticas locais.")
                                    }
                                    2 -> Identity(model, look)
                                    3 -> {
                                        Text("Feel every frequency.", color = colors.primary, style = MaterialTheme.typography.titleMedium)
                                        AudioNote("Os efeitos são opcionais. O processamento altera o som, sem aumentar a qualidade da fonte. " +
                                            "O crossfade usa dois decodificadores por alguns segundos e pode consumir mais bateria e dados.")
                                        EchoControls(model, options, expanded = false)
                                    }
                                    4 -> {
                                        SettingsSection("Qualidade de reprodução")
                                        Choices(AudioQuality.entries, settings.quality, { it.label }) { model.save { quality(it) } }
                                        Toggle(Icons.Rounded.AllInclusive, "Reprodução contínua", "Sugestões ao fim da fila.",
                                            settings.autoplay) { model.save { autoplay(it) } }
                                        Toggle(Icons.Rounded.Equalizer, "Estatísticas locais", "Usadas no Astraly Recap.",
                                            recording) { model.save { recordStatistics(it) } }
                                        Toggle(Icons.Rounded.Lyrics, "Letras sincronizadas", "Usar os fornecedores de letras disponíveis.",
                                            sources.enabled.isNotEmpty()) { active ->
                                            if (!active) enabledSources = ArrayList(sources.enabled.map { it.name })
                                            val chosen = if (!active) emptySet() else sources.order
                                                .filter { it.name in enabledSources }.toSet().ifEmpty { sources.order.toSet() }
                                            model.save { setSources(sources.copy(enabled = chosen)) }
                                        }
                                        Toggle(Icons.Rounded.Timer, "Sincronização estimada",
                                            "Estimar palavras quando o LRCLIB só oferece tempos por linha.", look.lyrics.estimateWords) {
                                            model.customize { copy(lyrics = lyrics.copy(estimateWords = it)) }
                                        }
                                    }
                                    else -> {
                                        PlayerSample(look)
                                        val features = listOfNotNull(
                                            "Equalizador".takeIf { options.equalizer },
                                            "Crossfade · ${options.seconds} s".takeIf { options.crossfade },
                                            "Gapless".takeIf { options.gapless && !options.crossfade },
                                            options.mode.label.takeIf { options.normalize }?.let { "Normalização $it" })
                                        Setting(Icons.Rounded.Palette, "Aparência",
                                            "${look.theme.label} · ${look.palette.label} · Vidro ${look.glass.mode.label} · Animações ${look.motion.label}")
                                        Setting(Icons.Rounded.Tune, settings.quality.label,
                                            features.joinToString(" · ").ifEmpty { "Sem efeitos" })
                                        fun flag(on: Boolean) = if (on) "sim" else "não"
                                        AudioNote("Reprodução contínua · ${flag(settings.autoplay)}\nEstatísticas · ${flag(recording)}\n" +
                                            "Letras · ${flag(sources.enabled.isNotEmpty())}\nEstimativa por palavra · ${flag(look.lyrics.estimateWords)}")
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(84.dp))
                    }
                }
                GlassPanel(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = gutter, vertical = 12.dp).widthIn(max = 440.dp).fillMaxWidth(),
                    MaterialTheme.shapes.extraLarge, raised = true) {
                    Button({ if (update || page == 5) finish() else page++ },
                        Modifier.fillMaxWidth().padding(6.dp).heightIn(min = 48.dp)) {
                        Text(when {
                            update || page == 5 -> "Explorar Astraly"
                            page == 0 -> "Começar"
                            else -> "Continuar"
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun EchoMark(animated: Boolean, large: Boolean) {
    val pulse = if (animated && large) rememberInfiniteTransition(label = "Astraly").animateFloat(
        .92f, 1f, infiniteRepeatable(tween(2050), RepeatMode.Reverse), label = "Estrela") else null
    AstralyStar(Modifier.size(if (large) 92.dp else 42.dp).graphicsLayer {
        scaleX = pulse?.value ?: 1f
        scaleY = scaleX
    })
}

@Composable
private fun Identity(model: MusicViewModel, look: Appearance) {
    var picker by rememberSaveable { mutableStateOf(false) }
    PlayerSample(look)
    SettingsSection("Tema")
    Choices(ThemeMode.entries, look.theme, { it.label }) { model.customize { copy(theme = it) } }
    SettingsSection("Cor principal")
    PaletteGrid(look) { selected ->
        if (selected == Palette.CUSTOM) picker = true else model.customize { copy(palette = selected) }
    }
    if (picker) ColorPicker(look.custom, { picker = false }) { value ->
        model.customize { copy(palette = Palette.CUSTOM, custom = value) }
        picker = false
    }
    SettingsSection("Liquid Glass")
    Choices(GlassMode.entries, look.glass.mode, { it.label }) { selected ->
        model.customize { copy(glass = Glass(selected)) }
    }
    SettingsSection("Animações")
    Choices(Motion.entries, look.motion, { it.label }) { model.customize { copy(motion = it) } }
}
