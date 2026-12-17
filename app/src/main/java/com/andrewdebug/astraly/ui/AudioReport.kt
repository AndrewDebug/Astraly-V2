package com.andrewdebug.astraly.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.LevelMode
import com.andrewdebug.astraly.data.TidalSettings
import com.andrewdebug.astraly.data.isTidal
import com.andrewdebug.astraly.playback.Output
import com.andrewdebug.astraly.playback.UNKNOWN_AUDIO

@Composable
internal fun AudioReport(model: MusicViewModel, diagnostics: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val session by model.playback.telemetry.session.collectAsStateWithLifecycle()
    val errors by model.playback.telemetry.errors.collectAsStateWithLifecycle()
    val state by model.playback.state.collectAsStateWithLifecycle()
    val status by model.playback.echoStatus.collectAsStateWithLifecycle()
    val original by model.playback.compareOriginal.collectAsStateWithLifecycle()
    val compatible by model.compatibility.collectAsStateWithLifecycle()
    val route by model.outputRoute.collectAsStateWithLifecycle()
    val preferences by model.settings.collectAsStateWithLifecycle()
    val audio by model.audio.collectAsStateWithLifecycle()
    val options by model.tidalAudio.collectAsStateWithLifecycle(TidalSettings())
    val tidal = state.current?.isTidal == true
    val hifi = options.hifi && tidal
    val effects = when {
        hifi -> "Hi-Fi ativo · processamento interno suspenso"
        compatible -> "Modo de compatibilidade · processamento interno suspenso"
        original -> "Comparação A · som original"
        status.output == Output.UNSUPPORTED -> "Efeitos indisponíveis nesta sessão"
        status.output == Output.IDLE -> "Sem efeitos ativos"
        else -> buildList {
            val dynamics = status.output == Output.DYNAMICS
            if (dynamics) add("Limitador de picos")
            if (audio.equalizer) {
                add("Equalizador · ${status.centers.size} bandas")
                if (audio.preamp != 0 || audio.bass != 0) {
                    add("Ajustes solicitados · pré-amplificação ${audio.preamp} dB · graves ${audio.bass} dB")
                }
            }
            if (audio.leveling) {
                if (status.replayGain) add("ReplayGain · " + if (status.albumGain) "álbum" else "faixa")
                if (dynamics && (!status.replayGain || audio.mode == LevelMode.NIGHT)) add("Compressão dinâmica")
                if (!dynamics && !status.replayGain) add("Normalização indisponível sem ReplayGain")
            }
        }.joinToString("\n")
    }
    val fade = when {
        hifi || options.hifi && state.upcoming.firstOrNull()?.track?.isTidal == true -> "Suspenso pelo modo Hi-Fi"
        status.overlapping -> "Sobreposição em andamento"
        audio.crossfade -> "Habilitado · ${audio.seconds} s · ${audio.fade.label}"
        else -> "Desligado"
    }
    // Whitelist only controlled labels and numbers. No track names, raw errors, URIs or device names.
    val sections = buildList {
        add("Reprodução" to "Media3 · ${session.state}\nSessão · ${session.id.takeIf { it > 0 } ?: UNKNOWN_AUDIO}\n" +
            (if (tidal) "" else "Preferência · ${preferences.quality.label}\n") + "Em uso · ${state.audioLabel ?: UNKNOWN_AUDIO}")
        add("Fonte" to (state.audioInfo ?: UNKNOWN_AUDIO))
        add("Saída do Android" to "Rota de mídia · ${route?.label ?: UNKNOWN_AUDIO}\nAudioTrack · ${session.output ?: UNKNOWN_AUDIO}")
        add("Processamento" to "Hi-Fi · ${if (hifi) "Ativo" else "Inativo"}\n$effects\nCrossfade · $fade")
        if (diagnostics) add("Erros recentes do player" to errors.joinToString("\n").ifEmpty { "Nenhum nesta execução." })
    }
    GlassSheet(close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Heading(if (diagnostics) "Diagnóstico de áudio" else "Qualidade do áudio") {
                IconButton(close) { Icon(Icons.Rounded.Close, "Fechar") }
            }
            sections.forEach { (title, text) ->
                SettingsSection(title)
                AudioNote(text)
                if (title == "Fonte") AudioNote("≈ usa o tamanho total dividido pela duração, incluindo o contêiner. " +
                    "Em áudio variável, a média pode diferir do bitrate informado ou nominal.")
                if (title == "Saída do Android") AudioNote("O formato enviado ao Android pode mudar na saída física ou no Bluetooth.")
            }
            if (diagnostics) {
                OutlinedButton({
                    val copied = runCatching {
                        val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
                        val report = sections.joinToString("\n\n") { (title, body) -> "$title\n$body" }
                        clipboard.setPrimaryClip(ClipData.newPlainText("Astraly · áudio", report))
                    }.isSuccess
                    Toast.makeText(context, if (copied) "Relatório copiado" else "Não foi possível copiar", Toast.LENGTH_SHORT).show()
                }, Modifier.padding(horizontal = LocalSpacing.current.gutter)) {
                    Icon(Icons.Rounded.ContentCopy, null)
                    Text("Copiar relatório", Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}
