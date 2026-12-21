package com.andrewdebug.astraly.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.background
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import kotlin.math.abs
import kotlin.math.sin

@Composable
internal fun EchoTour(model: MusicViewModel, update: Boolean, finish: () -> Unit) {
    var page by rememberSaveable(update) { mutableIntStateOf(if (update) 3 else 0) }
    var inspecting by rememberSaveable { mutableStateOf<String?>(null) }
    var desk by rememberSaveable { mutableStateOf(false) }
    val art = Identity.from(inspecting ?: if (update) Identity.DISC.id else model.interfaceId)
    val look = LocalAppearance.current
    if (desk) CompositionLocalProvider(LocalIdentity provides Identity.from(model.interfaceId)) {
        CustomStudio(model, art.id, { selected ->
            inspecting = selected.id
            model.selectInterface(selected.id)
        }) { desk = false }
    }
    val animated = look.motion == Motion.NORMAL && playerMotionEnabled()
    val colors = MaterialTheme.colorScheme
    val gutter = LocalSpacing.current.gutter
    val source = rememberGlassSource()
    val view = LocalView.current
    val light = colors.background.luminance() > .5f
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            val bars = WindowCompat.getInsetsController(window, view)
            bars.isAppearanceLightNavigationBars = light
            bars.isAppearanceLightStatusBars = light
        }
    }
    fun back() {
        if (!update && page > 0) page-- else finish()
    }
    BackHandler { back() }
    CompositionLocalProvider(LocalGlassSource provides source,
        LocalCatalog provides {}, LocalVersions provides {},
        LocalGlassPreview provides remember { mutableStateOf<Glass?>(null) }) {
        Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
            Box(Modifier.fillMaxSize().glassSource(source, colors.background)
                .background(Brush.verticalGradient(listOf(
                    colors.primary.copy(if (light) .08f else .13f), Color.Transparent,
                    colors.secondary.copy(.045f)
                ))))
            // Apply the union once to the entire layout. The measured footer is outside
            // the scroll viewport, including when its label wraps at large font sizes.
            Scaffold(
                modifier = Modifier.fillMaxSize().discSafeBounds(),
                containerColor = Color.Transparent, contentColor = colors.onBackground,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    Box(Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = 10.dp), Alignment.Center) {
                        GlassPanel(Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                            MaterialTheme.shapes.extraLarge, raised = true) {
                            Button(
                                {
                                    if (page == 2) model.selectInterface(art.id)
                                    if (update || page == 5) finish() else page++
                                },
                                Modifier.fillMaxWidth().padding(6.dp).heightIn(min = 52.dp)
                            ) {
                                Text(when {
                                    update || page == 5 -> "Explorar Astraly"
                                    page == 0 -> "Começar"
                                    page == 2 -> "Usar ${art.title} e continuar"
                                    else -> "Continuar"
                                }, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (!update && page > 0) {
                            IconButton(::back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Anterior") }
                        } else Box(Modifier.size(48.dp), Alignment.Center) { AstralyStar(Modifier.size(24.dp)) }
                        Text(if (update) "0.0.6" else "${page + 1} / 6",
                            Modifier.weight(1f), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                        if (update || page < 5) TextButton(finish) { Text("Pular") }
                    }
                    if (!update) {
                        Row(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = gutter)
                            .progressSemantics((page + 1) / 6f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            repeat(6) { i ->
                                val fill by animateFloatAsState(if (i <= page) 1f else .18f,
                                    tween(if (animated) 200 else 0), label = "Etapa")
                                Spacer(Modifier.weight(1f).height(3.dp).background(colors.primary.copy(fill), CircleShape))
                            }
                        }
                    }
                    Crossfade(page, Modifier.widthIn(max = 600.dp).fillMaxWidth().weight(1f),
                        animationSpec = tween(if (animated) 210 else 0), label = "Apresentação") { step ->
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                            .padding(vertical = 20.dp), verticalArrangement = Arrangement.Center) {
                            if (step == 0) {
                                WelcomeHero(animated)
                                OutlinedButton({ page = 2 }, Modifier.align(Alignment.CenterHorizontally).padding(top = 18.dp)) {
                                    Text("Ir direto às interfaces")
                                }
                            } else {
                                if ((step == 3 && !update) || step == 5) EchoArt(animated, compact = true)
                                val title = when (step) {
                                    1 -> "Seu universo musical"
                                    2 -> "Sua identidade"
                                    3 -> if (update) "Boas-vindas à Nostalgia" else "Conheça o Echo"
                                    4 -> "Sua experiência"
                                    else -> "Tudo pronto"
                                }
                                Text(title, Modifier.padding(horizontal = gutter).semantics { heading() },
                                    color = colors.onBackground, style = MaterialTheme.typography.headlineMedium)
                                Spacer(Modifier.height(12.dp))
                                when (step) {
                                    1 -> Highlights(look)
                                    2 -> {
                                        WelcomeCollection(model, art, { inspecting = it.id }, { desk = true }) {
                                            model.selectInterface(art.id)
                                            finish()
                                        }
                                        if (art == Identity.NEBULA) NebulaChoices(model, look)
                                    }
                                    3 -> {
                                        val options by model.audio.collectAsStateWithLifecycle()
                                        if (update) AudioNote("Deslize o dedo para folhear os encartes. Vire o estojo para ver a contracapa e retire o disco para ouvir no novo leitor. A busca por artes retoma sozinha após uma espera. Suas criações do Disc Creator também podem ser abertas aqui. Sua interface só muda se você escolher outra.")
                                        if (update) WelcomeCollection(model, art, { inspecting = it.id }, { desk = true }) {
                                            model.selectInterface(art.id)
                                            finish()
                                        }
                                        Text("Feel every frequency.", Modifier.padding(horizontal = gutter),
                                            color = colors.primary, style = MaterialTheme.typography.titleMedium)
                                        AudioNote("Escolha os efeitos que quiser. O suporte depende da saída de áudio. " +
                                            "O crossfade usa dois decodificadores durante a transição e pode consumir mais bateria e dados.")
                                        EchoControls(model, options, expanded = false)
                                        Feature(Icons.Rounded.GraphicEq, "Audio Lab",
                                            "No player, abra um dos seis visualizadores. A captura da sessão só é ativada com sua permissão.")
                                    }
                                    4 -> Experience(model, look)
                                    5 -> Summary(model, look)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeHero(animated: Boolean) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter),
        horizontalAlignment = Alignment.CenterHorizontally) {
        EchoArt(animated, compact = false)
        Text("ASTRALY", Modifier.semantics { heading() }, color = colors.onBackground,
            style = if (LocalDensity.current.fontScale > 1.25f) MaterialTheme.typography.headlineMedium
                else MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold, letterSpacing = 2.sp, textAlign = TextAlign.Center)
        Text("Your music, your universe.", Modifier.padding(top = 6.dp), color = colors.primary,
            style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text("The past meets the future. Conheça a Disc, com leitor de CD, encartes para folhear e Disc Creator. Escolha entre dez interfaces.",
            Modifier.widthIn(max = 360.dp).padding(top = 22.dp), color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Text("0.0.6   ·   NOSTALGIA", Modifier.padding(top = 28.dp), color = colors.primary,
            letterSpacing = 2.sp, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun EchoArt(animated: Boolean, compact: Boolean) {
    val color = MaterialTheme.colorScheme.primary
    val pulse = if (animated) rememberInfiniteTransition(label = "Echo").animateFloat(
        .91f, 1f, infiniteRepeatable(tween(2100), RepeatMode.Reverse), label = "Estrela") else null
    Box(Modifier.fillMaxWidth().height(if (compact) 88.dp else 196.dp), Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val r = size.minDimension * .5f
            drawCircle(Brush.radialGradient(listOf(color.copy(.22f), Color.Transparent), center, r), r)
            val gap = r * .64f
            val count = ((center.x - gap) / 7.dp.toPx()).toInt().coerceIn(0, 28)
            for (i in 0 until count) {
                val x = gap + i * 7.dp.toPx()
                val h = (.045f + .28f * abs(sin(i * .68f + .3f))) * r
                val ink = color.copy(.58f * (1f - i.toFloat() / count))
                for (side in -1..1 step 2) {
                    val origin = center.x + side * x
                    drawLine(ink, Offset(origin, center.y - h), Offset(origin, center.y + h),
                        3.dp.toPx(), StrokeCap.Round)
                }
            }
        }
        AstralyStar(Modifier.size(if (compact) 46.dp else 100.dp).graphicsLayer {
            scaleX = pulse?.value ?: 1f
            scaleY = scaleX
        })
    }
}

@Composable
private fun Highlights(look: Appearance) {
    PlayerSample(look)
    Spacer(Modifier.height(12.dp))
    Feature(Icons.Rounded.Headphones, "Streaming e downloads", "Ouça online ou salve faixas autorizadas para ouvir sem conexão.")
    Feature(Icons.Rounded.LibraryMusic, "Playlists e mixes", "Crie suas listas e descubra seleções baseadas no que você ouve.")
    Feature(Icons.Rounded.Lyrics, "Letras sincronizadas", "Acompanhe cada verso e ajuste o tempo de cada gravação.")
    Feature(Icons.Rounded.AutoAwesome, "Astraly Recap", "Relembre suas músicas mais ouvidas com estatísticas locais.")
}

@Composable
private fun Feature(icon: ImageVector, title: String, detail: String) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(42.dp).background(colors.primary.copy(.12f), CircleShape), Alignment.Center) {
            Icon(icon, null, tint = colors.primary)
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.onBackground, style = MaterialTheme.typography.titleMedium)
            Text(detail, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Experience(model: MusicViewModel, look: Appearance) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val recording by model.statisticsEnabled.collectAsStateWithLifecycle(true)
    val sources by model.sources.collectAsStateWithLifecycle(LyricSources())
    SettingsSection("Qualidade de reprodução")
    Choices(AudioQuality.entries, settings.quality, { it.label }) { model.save { quality(it) } }
    Toggle(Icons.Rounded.AllInclusive, "Recomendações contínuas", "Sugerir músicas ao fim da fila.",
        settings.autoplay) { model.save { autoplay(it) } }
    Toggle(Icons.Rounded.Equalizer, "Estatísticas locais", "Usadas no Astraly Recap.",
        recording) { model.save { recordStatistics(it) } }
    Toggle(Icons.Rounded.Lyrics, "Letras sincronizadas", "Usar as fontes de letras selecionadas.",
        sources.enabled.isNotEmpty()) { active -> model.setWelcomeLyrics(sources, active) }
    Toggle(Icons.Rounded.Timer, "Sincronização estimada",
        "Estimar palavras quando o LRCLIB só oferece tempos por linha.", look.lyrics.estimateWords) {
        model.customize { copy(lyrics = lyrics.copy(estimateWords = it)) }
    }
}

@Composable
private fun Summary(model: MusicViewModel, look: Appearance) {
    val options by model.audio.collectAsStateWithLifecycle()
    val settings by model.settings.collectAsStateWithLifecycle()
    val recording by model.statisticsEnabled.collectAsStateWithLifecycle(true)
    val sources by model.sources.collectAsStateWithLifecycle(LyricSources())
    val features = listOfNotNull(
        "Equalizador".takeIf { options.equalizer },
        "Crossfade · ${options.seconds} s".takeIf { options.crossfade },
        "Gapless".takeIf { options.gapless && !options.crossfade },
        "Normalização ${options.mode.label}".takeIf { options.normalize })
    AudioNote("Seu universo musical começa agora. Você pode mudar estas escolhas nos Ajustes.")
    Feature(Icons.Rounded.Palette, Identity.from(model.interfaceId).title,
        "Sua interface inicial. Redescubra as dez interfaces em Ajustes → Interfaces.")
    if (model.interfaceId == Identity.NEBULA.id) Feature(Icons.Rounded.Palette, "Aparência",
        "${look.theme.label} · ${look.palette.label} · Vidro ${look.glass.mode.label} · Animações ${look.motion.label}")
    Feature(Icons.Rounded.Tune, settings.quality.label, features.joinToString(" · ").ifEmpty { "Sem efeitos" })
    fun flag(on: Boolean) = if (on) "sim" else "não"
    Feature(Icons.Rounded.Headphones, "Sua experiência",
        "Recomendações contínuas · ${flag(settings.autoplay)}\nEstatísticas · ${flag(recording)}\n" +
        "Letras · ${flag(sources.enabled.isNotEmpty())}\nEstimativa por palavra · ${flag(look.lyrics.estimateWords)}")
}

@Composable
private fun NebulaChoices(model: MusicViewModel, look: Appearance) {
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

@Composable
private fun WelcomeCollection(model: MusicViewModel, art: Identity, pick: (Identity) -> Unit,
    studio: () -> Unit, quick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val shelf = LocalShelves.current[art.id] ?: StudioShelf()
    val all = remember { InterfaceGroup.entries.flatMap { group -> Identity.entries.filter { it.group == group } } }
    val choices = rememberLazyListState(initialFirstVisibleItemIndex = all.indexOf(art))
    val animated = LocalMotion.current == Motion.NORMAL
    val playback by model.playback.state.collectAsStateWithLifecycle()
    val player = playback.current != null
    var sample by rememberSaveable { mutableStateOf(Sample.HOME) }
    val show = if (sample == Sample.PLAYER && !player) Sample.HOME else sample
    val samples = listOf(Sample.HOME, Sample.SEARCH, Sample.LIBRARY) + if (player) listOf(Sample.PLAYER) else emptyList()
    LaunchedEffect(art) {
        val index = all.indexOf(art)
        if (choices.layoutInfo.visibleItemsInfo.none { it.index == index }) {
            if (animated) choices.animateScrollToItem(index) else choices.scrollToItem(index)
        }
    }
    LazyRow(state = choices, horizontalArrangement = Arrangement.spacedBy(9.dp),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
        items(all, key = { it.id }) { candidate ->
            val on = candidate == art
            Column(Modifier.background(if (on) c.primaryContainer else c.surfaceContainer, RoundedCornerShape(17.dp))
                .selectable(on, role = Role.Tab) { pick(candidate) }.padding(13.dp), Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val ink = if (on) c.onPrimaryContainer else c.onSurface
                    StudioMark(Modifier.size(32.dp), tonalScheme(candidate.accent, c.background.luminance() > .5f, false).primary, candidate.ordinal)
                    Text(candidate.title, color = ink, style = type.titleMedium)
                    if (on) Icon(Icons.Rounded.Check, "Em prévia", Modifier.size(19.dp), tint = ink)
                }
                Text(candidate.group.label, style = type.labelMedium, color = c.onSurfaceVariant)
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(art.description, style = type.bodyMedium, color = c.onSurfaceVariant)
        if (art == Identity.DISC) InterfaceTheme(art,shelf.design) { NostalgiaProof(playback.current) }
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(7.dp)) {
            samples.forEach { tab ->
                FilterChip(show == tab, { sample = tab }, { Text(tab.title) })
            }
        }
        // A single live composition keeps the tour light even with ten choices.
        Box(Modifier.height(343.dp).width(166.dp), Alignment.TopCenter) {
            key(art, show) { ScreenSample(art, show, model, shelf.design) }
        }
        Button(studio, Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
            Icon(Icons.Rounded.Palette, null)
            Text(if (art == Identity.DISC) "Personalizar no Disc Studio" else "Personalizar no Custom Studio", Modifier.padding(start = 9.dp))
        }
        Text("Experimente os presets, edite os detalhes e compare antes de aplicar. Ao salvar no Studio, a interface será selecionada.",
            color = c.onSurfaceVariant, style = type.bodySmall)
        TextButton(quick) { Text("Usar ${art.title} e explorar agora") }
    }
}
