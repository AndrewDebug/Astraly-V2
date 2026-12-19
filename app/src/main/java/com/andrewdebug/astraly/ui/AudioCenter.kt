package com.andrewdebug.astraly.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.Output
import kotlin.math.roundToInt

@Composable
internal fun AudioCenter(model: MusicViewModel, close: () -> Unit) {
    val status by model.playback.echoStatus.collectAsStateWithLifecycle()
    val options by model.audio.collectAsStateWithLifecycle()
    val state by model.playback.state.collectAsStateWithLifecycle()
    val sounds by model.sounds.collectAsStateWithLifecycle(SoundLibrary())
    val route by model.outputRoute.collectAsStateWithLifecycle()
    val original by model.playback.compareOriginal.collectAsStateWithLifecycle()
    val compatible by model.compatibility.collectAsStateWithLifecycle()
    var diagnostics by rememberSaveable { mutableStateOf(false) }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(page, options.equalizer, options.leveling, compatible) {
        if (compatible || page != 0 || !options.equalizer && !options.leveling) model.playback.compareOriginal.value = false
    }
    DisposableEffect(model) { onDispose { model.playback.compareOriginal.value = false } }
    if (diagnostics) {
        AudioReport(model, diagnostics = true) { diagnostics = false }
        return
    }
    GlassSheet(close) {
        if (page == 1) {
            PresetGallery(model, options, sounds) { page = 0 }
            return@GlassSheet
        }
        if (page == 2) {
            SoundProfiles(model, options, sounds) { page = 0 }
            return@GlassSheet
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Heading("Áudio e efeitos") { IconButton(close) { IdentityIcon(Icons.Rounded.Close, "Fechar") } }
            val engine = when {
                compatible -> "Compatibilidade ativa · ajustes de som suspensos"
                original -> "A · Original, sem equalização ou normalização"
                !options.equalizer && !options.leveling -> "Efeitos de som desligados"
                status.output == Output.UNSUPPORTED -> "Efeitos indisponíveis nesta saída"
                status.output == Output.DYNAMICS -> "10 bandas · limitador de picos"
                status.output == Output.EQUALIZER -> "Equalizador do aparelho · ${status.centers.size} bandas"
                state.advancing -> "Sem sessão de efeitos ativa"
                else -> "Aguardando reprodução"
            }
            AudioNote("Audio Engine · $engine")
            val routes: @Composable () -> Unit = {
                Setting(Icons.Rounded.Headphones, "Perfis de áudio",
                    sounds.active(route)?.let { "${it.name} · alterações salvas neste perfil" } ?: "Configurações e saídas associadas",
                    Modifier.clickable { page = 2 }) { IdentityIcon(Icons.Rounded.ChevronRight, null) }
                Toggle(Icons.Rounded.Hearing, "Modo de compatibilidade",
                    "Suspende os efeitos internos e anuncia a sessão a equalizadores externos. Mantém perfis e transições.",
                    compatible) { model.save { compatibility(it) } }
                Setting(Icons.Rounded.Info, "Diagnóstico de áudio", "Sessão, saída, formato e erros recentes",
                    Modifier.clickable { diagnostics = true }) { IdentityIcon(Icons.Rounded.ChevronRight, null) }
            }
            val reference: @Composable () -> Unit = {
                if (!compatible && (options.equalizer || options.leveling)) {
                    Choices(listOf(true, false), original, { if (it) "A · Original" else "B · Com efeitos" }) {
                        model.playback.compareOriginal.value = it
                    }
                }
            }
            val notes: @Composable () -> Unit = {
                SettingsSection("Compatibilidade")
                AudioNote("Os efeitos usam a sessão de áudio do Android. A saída e o aparelho determinam o suporte. " +
                    "Se o efeito falhar, a reprodução segue sem processamento.")
                if (status.output == Output.EQUALIZER) {
                    AudioNote("A curva é adaptada às bandas da saída. Sem limitador, " +
                        "o ganho é limitado à atenuação e o reforço é relativo. Não há compressão nesta saída.")
                }
                TextButton({ confirm = true }, Modifier.padding(horizontal = LocalSpacing.current.gutter)) {
                    IdentityIcon(Icons.Rounded.Restore, null)
                    Text("Restaurar configurações de áudio", Modifier.padding(start = 8.dp))
                }
            }
            if (LocalIdentity.current == Identity.NEBULA) {
                routes()
                reference()
                QuickPresets(model, sounds, options) { page = 1 }
                EchoControls(model, options, expanded = true)
                notes()
            } else {
                reference()
                StudioBook(listOf("Timbre", "Transições", "Volume", "Saída")) { area ->
                    when (area) {
                        0 -> {
                            QuickPresets(model, sounds, options) { page = 1 }
                            ToneControls(model, options, expanded = true)
                        }
                        1 -> TransitionControls(model, options, expanded = true)
                        2 -> LevelControls(model, options, expanded = true)
                        3 -> { routes(); notes() }
                    }
                }
            }
        }
    }
    if (confirm) GlassDialog({ confirm = false }, { Text("Restaurar áudio?") },
        { Text("Os efeitos e a troca automática serão desligados. Presets, perfis e qualidade serão mantidos.") },
        { TextButton({ model.save { manualAudio(EchoSettings()) }; model.playback.compareOriginal.value = false; confirm = false }) { Text("Restaurar") } },
        { TextButton({ confirm = false }) { Text("Cancelar") } })
}

@Composable
internal fun AudioNote(value: String) {
    Text(value, Modifier.padding(horizontal = LocalSpacing.current.gutter, vertical = 6.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun EchoControls(model: MusicViewModel, options: EchoSettings, expanded: Boolean) {
    ToneControls(model, options, expanded)
    TransitionControls(model, options, expanded)
    LevelControls(model, options, expanded)
}

@Composable
private fun ToneControls(model: MusicViewModel, options: EchoSettings, expanded: Boolean) {
    val status by model.playback.echoStatus.collectAsStateWithLifecycle()
    Toggle(Icons.Rounded.Equalizer, "Equalizador", "Ajuste a curva, a pré-amplificação e os graves.",
        options.equalizer) { model.effect { copy(equalizer = it) } }
    if (expanded && options.equalizer) {
        if (status.centers.isEmpty()) {
            AudioNote(if (status.output == Output.UNSUPPORTED) "Nenhuma banda disponível nesta saída."
                else "Reproduza uma música com B selecionado para ajustar as bandas da saída.")
        } else {
            CurveEditor(options.curve, status.centers) { edit ->
                model.effect {
                    val next = curve.edit()
                    copy(presetId = null, frequencies = next.frequencies, gains = next.gains,
                        preamp = next.preamp, bass = next.bass)
                }
            }
        }
    }
}

@Composable
private fun TransitionControls(model: MusicViewModel, options: EchoSettings, expanded: Boolean) {
    val status by model.playback.echoStatus.collectAsStateWithLifecycle()
    Toggle(Icons.Rounded.GraphicEq, "Crossfade",
        if (status.overlapping) "Transição em andamento" else "Sobrepõe o final de uma música ao início da próxima.",
        options.crossfade) { model.effect { copy(crossfade = it) } }
    if (expanded && options.crossfade) {
        AudioSlider("Sobreposição", options.seconds, 1..12, "s") { model.effect { copy(seconds = it) } }
        Choices(FadeCurve.entries, options.fade, { it.label }) { model.effect { copy(fade = it) } }
        TransitionPreview(options.fade)
        AudioNote(when (options.fade) {
            FadeCurve.SMOOTH -> "A curva original do Echo reduz o ganho no centro da mistura."
            FadeCurve.LINEAR -> "A soma dos ganhos permanece constante. O centro pode soar mais baixo."
            FadeCurve.POWER -> "Mantém a soma das potências dos ganhos. Sons parecidos podem somar picos."
        })
        if (status.overlapping) AudioNote("Mudanças de curva e duração valem para a próxima transição.")
        Toggle(Icons.Rounded.Album, "Preservar o mesmo álbum", "Sem sobreposição entre faixas vizinhas com o mesmo ID de álbum.",
            options.skipAlbum) { model.effect { copy(skipAlbum = it) } }
        Toggle(Icons.Rounded.Mic, "Preservar álbuns ao vivo", "Evita a mistura quando o nome do álbum indica uma apresentação ao vivo.",
            options.skipLive) { model.effect { copy(skipLive = it) } }
        Toggle(Icons.Rounded.SkipNext, "Somente transições automáticas",
            "Ao desligar, o botão Próxima do app também pode misturar se a faixa já estiver preparada.",
            options.automaticOnly) { model.effect { copy(automaticOnly = it) } }
        Toggle(Icons.Rounded.AllInclusive, "Priorizar gapless em álbuns",
            "Prepara a faixa vizinha do mesmo álbum e evita a sobreposição, mesmo com o gapless geral desligado.",
            options.albumGapless) { model.effect { copy(albumGapless = it) } }
        AudioNote("Faixas curtas, repetição de uma música ou áudio ainda carregando seguem a transição normal.")
    }
    Toggle(Icons.Rounded.AllInclusive, "Reprodução sem intervalos",
        if (status.preloadFailed) "Preparação antecipada indisponível nesta saída."
        else if (options.crossfade) "O crossfade tem prioridade onde for permitido. A preparação não garante ausência de pausas."
        else "Prepara a próxima faixa sem cortar silêncios. O resultado depende da fonte, do formato e da conexão.",
        options.gapless) { model.effect { copy(gapless = it) } }
}

@Composable
private fun LevelControls(model: MusicViewModel, options: EchoSettings, expanded: Boolean) {
    val status by model.playback.echoStatus.collectAsStateWithLifecycle()
    Toggle(Icons.AutoMirrored.Rounded.VolumeUp, "Normalização de volume",
        "Usa ReplayGain. Sem essa informação, pode suavizar picos com compressão dinâmica.",
        options.normalize) { model.effect { copy(normalize = it) } }
    if (options.normalize && expanded) {
        Choices(LevelSource.entries, options.source, { it.label }) { model.effect { copy(source = it) } }
        if (options.source == LevelSource.ALBUM) {
            AudioNote("Prioriza o ReplayGain do álbum para manter diferenças entre faixas. Se faltar, tenta o ganho da faixa.")
        }
        Choices(LevelMode.entries, options.mode, { it.label }) { model.effect { copy(mode = it) } }
        AudioSlider("Intensidade", options.intensity, 0..100, "%") { model.effect { copy(intensity = it) } }
        AudioNote(when {
            !options.leveling -> "Normalização inativa em 0%."
            status.output == Output.UNSUPPORTED -> "Indisponível nesta saída."
            status.output == Output.IDLE -> "Aguardando sessão de áudio."
            status.replayGain -> (if (status.albumGain) "ReplayGain do álbum" else "ReplayGain da faixa") + if (options.mode == LevelMode.NIGHT &&
                status.output == Output.DYNAMICS) " e compressão noturna" else ""
            status.output == Output.DYNAMICS -> "Sem ReplayGain · compressão dinâmica dos trechos fortes, sem medição de loudness."
            else -> "Sem ReplayGain ou compressor disponível. Normalização inativa."
        })
        AudioNote(when (options.mode) {
            LevelMode.LIGHT -> "Aplica metade da correção de ReplayGain ou compressão leve."
            LevelMode.STANDARD -> "Ajusta o ganho gradualmente, com reforço limitado a 3 dB."
            LevelMode.NIGHT -> "Reduz o nível geral e comprime os trechos fortes em saídas compatíveis."
        })
    }
}

@Composable
private fun TransitionPreview(curve: FadeCurve) {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().padding(horizontal = LocalSpacing.current.gutter).height(84.dp)
        .background(colors.surfaceContainer, MaterialTheme.shapes.large)
        .semantics { contentDescription = "Ilustração de ganho das duas faixas, curva ${curve.label}." }
        .padding(12.dp)) {
        val start = Path()
        val end = Path()
        for (i in 0..80) {
            val t = i / 80.0
            val x = size.width * t.toFloat()
            val y1 = size.height * (1f - curve.gain(1.0 - t))
            val y2 = size.height * (1f - curve.gain(t))
            if (i == 0) {
                start.moveTo(x, y1)
                end.moveTo(x, y2)
            } else {
                start.lineTo(x, y1)
                end.lineTo(x, y2)
            }
        }
        drawPath(start, colors.onSurfaceVariant, style = Stroke(2.dp.toPx()))
        drawPath(end, colors.primary, style = Stroke(3.dp.toPx()))
    }
    AudioNote("Prévia ilustrativa · a linha em destaque é a próxima faixa.")
}

private fun frequency(hz: Int) = when {
    hz < 1000 -> "$hz Hz"
    hz % 1000 == 0 -> "${hz / 1000} kHz"
    else -> "${hz / 1000f} kHz"
}

@Composable
internal fun CurveEditor(curve: EqCurve, centers: List<Int>, edit: (EqCurve.() -> EqCurve) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val gutter = LocalSpacing.current.gutter
    var selected by rememberSaveable(centers) { mutableIntStateOf(centers.size / 2) }
    val index = selected.coerceIn(centers.indices)
    val levels = centers.map(curve::level)
    val levelsDb = curve.values(centers)
    fun adjust(amount: Int) {
        edit { copy(frequencies = centers, gains = values(centers).toMutableList().apply { set(index, amount) }) }
    }
    Row(Modifier.padding(horizontal = gutter), verticalAlignment = Alignment.CenterVertically) {
        Text("Curva de ganho", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        TextButton({ edit { copy(gains = List(frequencies.size) { 0 }, preamp = 0, bass = 0) } }) { Text("Flat") }
    }
    AudioNote("Resposta estimada do EQ com graves, antes do pré-amplificador. Toque para selecionar.")
    ResponsePlot(levels, index, "Curva estimada. ${frequency(centers[index])}, ${levels[index]} dB.") {
        selected = it.coerceIn(centers.indices)
    }
    Choices(centers.indices.toList(), index, { frequency(centers[it]) }) { selected = it }
    key(index) {
        AudioSlider(frequency(centers[index]), levelsDb[index], -12..12) { adjust(it) }
    }
    TextButton({ adjust(0) }, Modifier.padding(horizontal = gutter)) { Text("Zerar esta banda") }
    if (LocalIdentity.current == Identity.HIFI) {
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                RackDial("Pré-amplificação", (curve.preamp + 12) / 18f,
                    label = { "${(it * 18).roundToInt() - 12} dB" }) { level ->
                    edit { copy(preamp = (level * 18).roundToInt() - 12) }
                }
                Text("Pré-amp", style = MaterialTheme.typography.labelLarge)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                RackDial("Reforço de graves", curve.bass / 9f,
                    label = { "${(it * 9).roundToInt()} dB" }) { level ->
                    edit { copy(bass = (level * 9).roundToInt()) }
                }
                Text("Graves", style = MaterialTheme.typography.labelLarge)
            }
        }
    } else AudioSlider("Pré-amplificação", curve.preamp, -12..6) { edit { copy(preamp = it) } }
    AudioNote(if ((levels.maxOrNull() ?: 0f) + curve.preamp > 0f)
        "Pode haver picos. Reduza o ganho para preservar a dinâmica." else "Ganho ajustado com margem para os reforços.")
    if (LocalIdentity.current != Identity.HIFI) {
        AudioSlider("Reforço de graves", curve.bass, 0..9) { edit { copy(bass = it) } }
    }
}

@Composable
private fun AudioSlider(label: String, value: Int, range: IntRange, unit: String = "dB", change: (Int) -> Unit) {
    var draft by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.padding(horizontal = LocalSpacing.current.gutter)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text("${draft ?: value} $unit", color = MaterialTheme.colorScheme.primary)
        }
        if (LocalIdentity.current == Identity.HIFI) {
            Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), Alignment.Center) {
                val width = (range.last - range.first).coerceAtLeast(1)
                RackDial(label, (value - range.first).toFloat() / width,
                    { "${range.first + (it * width).roundToInt()} $unit" }) {
                    change(range.first + (it * width).roundToInt())
                }
            }
        } else {
            InstrumentSlider((draft ?: value).toFloat(), {
                val step = it.roundToInt()
                if (step != (draft ?: value)) {
                    draft = step
                    change(step)
                }
            }, Modifier.semantics { contentDescription = label }, onValueChangeFinished = { draft = null },
                steps = range.last - range.first - 1, valueRange = range.first.toFloat()..range.last.toFloat())
        }
    }
}
