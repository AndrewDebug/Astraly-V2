package com.andrewdebug.astraly.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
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
    var confirm by remember { mutableStateOf(false) }
    GlassSheet(close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Heading("Áudio e efeitos") { IconButton(close) { Icon(Icons.Rounded.Close, "Fechar") } }
            val engine = when {
                !options.equalizer && !options.normalize -> "Efeitos de som desligados"
                status.output == Output.UNSUPPORTED -> "Efeitos indisponíveis nesta saída"
                status.output == Output.DYNAMICS -> "10 bandas · limitador de picos"
                status.output == Output.EQUALIZER -> "Equalizador do aparelho · ${status.bands} bandas"
                state.advancing -> "Sem sessão de efeitos ativa"
                else -> "Aguardando reprodução"
            }
            AudioNote("Audio Engine · $engine")
            EchoControls(model, options, expanded = true)
            SettingsSection("Compatibilidade")
            AudioNote("Os efeitos usam a sessão de áudio do Android. A saída e o aparelho determinam o suporte. " +
                "Se o efeito falhar, a reprodução segue sem processamento.")
            if (status.output == Output.EQUALIZER) {
                AudioNote("Os dez pontos da curva são adaptados às bandas disponíveis. Sem limitador, " +
                    "o ganho é limitado à atenuação e o reforço é relativo. Não há compressão nesta saída.")
            }
            TextButton({ confirm = true }, Modifier.padding(horizontal = LocalSpacing.current.gutter)) {
                Icon(Icons.Rounded.Restore, null)
                Text("Restaurar configurações de áudio", Modifier.padding(start = 8.dp))
            }
        }
    }
    if (confirm) GlassDialog({ confirm = false }, { Text("Restaurar áudio?") },
        { Text("Os efeitos serão desligados e a preparação sem intervalos voltará ao padrão. A qualidade escolhida será mantida.") },
        { TextButton({ model.effect { EchoSettings() }; confirm = false }) { Text("Restaurar") } },
        { TextButton({ confirm = false }) { Text("Cancelar") } })
}

@Composable
internal fun AudioNote(value: String) {
    Text(value, Modifier.padding(horizontal = LocalSpacing.current.gutter, vertical = 6.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun EchoControls(model: MusicViewModel, options: EchoSettings, expanded: Boolean) {
    val status by model.playback.echoStatus.collectAsStateWithLifecycle()
    Toggle(Icons.Rounded.Equalizer, "Equalizador", "Ajuste dez frequências, o ganho de entrada e os graves.",
        options.equalizer) { model.effect { copy(equalizer = it) } }
    if (expanded && options.equalizer) Bands(model, options)
    Toggle(Icons.Rounded.GraphicEq, "Crossfade",
        if (status.overlapping) "Transição em andamento" else "Sobrepõe o final de uma música ao início da próxima.",
        options.crossfade) { model.effect { copy(crossfade = it) } }
    if (expanded && options.crossfade) {
        AudioSlider("Sobreposição", options.seconds, 1..12, "s") { model.effect { copy(seconds = it) } }
        AudioNote("Tem prioridade sobre o gapless. Faixas curtas, repetição de uma música ou áudio ainda carregando seguem a transição normal.")
    }
    Toggle(Icons.Rounded.AllInclusive, "Reprodução sem intervalos",
        if (status.preloadFailed) "Preparação antecipada indisponível nesta saída."
        else if (options.crossfade) "O crossfade tem prioridade sobre o gapless."
        else "Prepara a próxima faixa sem cortar silêncios. O resultado depende da fonte, do formato e da conexão.",
        options.gapless) { model.effect { copy(gapless = it) } }
    Toggle(Icons.AutoMirrored.Rounded.VolumeUp, "Normalização de volume",
        "Usa ReplayGain. Sem essa informação, pode suavizar picos com compressão dinâmica.",
        options.normalize) { model.effect { copy(normalize = it) } }
    if (options.normalize && expanded) {
        Choices(LevelMode.entries, options.mode, { it.label }) { model.effect { copy(mode = it) } }
        AudioNote(when {
            status.output == Output.UNSUPPORTED -> "Indisponível nesta saída."
            status.output == Output.IDLE -> "Aguardando sessão de áudio."
            status.replayGain -> "ReplayGain da faixa" + if (options.mode == LevelMode.NIGHT &&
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

private fun frequency(hz: Int) = if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz"

@Composable
private fun Bands(model: MusicViewModel, options: EchoSettings) {
    val colors = MaterialTheme.colorScheme
    val gutter = LocalSpacing.current.gutter
    var selected by rememberSaveable { mutableIntStateOf(5) }
    val bands = bandHz.indices.toList()
    val index = selected.coerceAtMost(bands.lastIndex)
    Row(Modifier.padding(horizontal = gutter), verticalAlignment = Alignment.CenterVertically) {
        Text("Curva de ganho", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        TextButton({ model.effect { copy(gains = List(10) { 0 }, preamp = 0, bass = 0) } }) { Text("Flat") }
    }
    Canvas(Modifier.padding(horizontal = gutter).fillMaxWidth().height(136.dp)
        .background(colors.surfaceContainer, MaterialTheme.shapes.large)
        .pointerInput(bands.size) {
            detectTapGestures { selected = (it.x / size.width * bands.size).toInt().coerceIn(0, bands.lastIndex) }
        }.semantics { contentDescription = "Ganho das bandas em decibéis. Toque para selecionar uma frequência." }) {
        val dx = size.width / bands.size
        val path = Path()
        for (i in 1..3) {
            val y = size.height * i / 4
            drawLine(colors.outlineVariant, Offset(0f, y), Offset(size.width, y))
        }
        for (i in bands) {
            val x = dx * (i + .5f)
            val y = center.y - size.height * options.gains[i] / 30f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            drawCircle(colors.primary, if (index == i) 6.dp.toPx() else 3.dp.toPx(), Offset(x, y))
        }
        drawPath(path, colors.primary, style = Stroke(2.dp.toPx()))
    }
    Choices(bands, index, { frequency(bandHz[it]) }) { selected = it }
    key(index) {
        AudioSlider(frequency(bandHz[index]), options.gains[index], -12..12) { amount ->
            model.effect { copy(gains = gains.toMutableList().apply { set(index, amount) }) }
        }
    }
    AudioSlider("Pré-amplificação", options.preamp, -12..6) { model.effect { copy(preamp = it) } }
    AudioNote("Reduza o ganho de entrada para deixar margem ao realçar bandas.")
    AudioSlider("Reforço de graves", options.bass, 0..9) { model.effect { copy(bass = it) } }
    AudioNote("Reforça gradualmente as três bandas mais baixas.")
}

@Composable
private fun AudioSlider(label: String, value: Int, range: IntRange, unit: String = "dB", change: (Int) -> Unit) {
    var draft by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.padding(horizontal = LocalSpacing.current.gutter)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text("${draft ?: value} $unit", color = MaterialTheme.colorScheme.primary)
        }
        Slider((draft ?: value).toFloat(), {
            val step = it.roundToInt()
            if (step != (draft ?: value)) {
                draft = step
                change(step)
            }
        }, Modifier.semantics { contentDescription = label }, onValueChangeFinished = { draft = null },
            steps = range.last - range.first - 1, valueRange = range.first.toFloat()..range.last.toFloat())
    }
}
