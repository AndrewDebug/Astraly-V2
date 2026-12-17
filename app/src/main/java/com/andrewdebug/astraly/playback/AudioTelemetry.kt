package com.andrewdebug.astraly.playback

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import java.util.WeakHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow

internal const val UNKNOWN_AUDIO = "Indisponível"

private fun pcm(bits: Int): String? = when (bits) {
    C.ENCODING_PCM_8BIT -> "8 bits"
    C.ENCODING_PCM_16BIT -> "16 bits"
    C.ENCODING_PCM_24BIT -> "24 bits"
    C.ENCODING_PCM_32BIT -> "32 bits"
    C.ENCODING_PCM_FLOAT -> "32 bits (float)"
    else -> null
}

private fun hz(value: Int) = if (value > 0) "$value Hz" else UNKNOWN_AUDIO
private fun kbps(value: Int) = if (value > 0) "${(value / 1000.0).roundToInt()} kbps" else null

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun ExoPlayer.describeSource(details: AudioDetails?): Pair<String, String>? {
    val group = currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected } ?: return null
    val index = (0 until group.length).firstOrNull { group.isTrackSelected(it) } ?: return null
    val format = group.getTrackFormat(index)
    val codec = when (format.sampleMimeType) {
        MimeTypes.AUDIO_OPUS -> "Opus"
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_VORBIS -> "Vorbis"
        MimeTypes.AUDIO_FLAC -> "FLAC"
        MimeTypes.AUDIO_MPEG -> "MP3"
        MimeTypes.AUDIO_RAW -> "PCM"
        else -> UNKNOWN_AUDIO
    }
    val container = when (details?.container?.lowercase()) {
        "webm" -> "WebM"
        "m4a" -> "M4A"
        "ogg" -> "Ogg"
        else -> when (format.containerMimeType) {
            "audio/mp4", "video/mp4" -> "MP4"
            "audio/webm", "video/webm" -> "WebM"
            "audio/ogg" -> "Ogg"
            else -> UNKNOWN_AUDIO
        }
    }
    val rate = format.sampleRate.takeIf { it > 0 } ?: details?.sampleRate ?: 0
    val average = kbps(format.averageBitrate)
    val estimate = if (details != null && details.bytes > 0 && duration > 0)
        "≈${(details.bytes * 8.0 / duration).roundToInt()} kbps" else null
    val nominal = details?.nominalKbps?.takeIf { it > 0 }?.let { "$it kbps" }
    val reported = kbps(details?.reportedBps ?: 0)
    val effective = average ?: estimate ?: reported?.let { "$it informado" } ?: nominal?.let { "$it nominal" }
    val label = listOfNotNull(codec, effective).joinToString(" · ")
    val tidal = currentMediaItem?.mediaId?.startsWith("tidal:") == true
    // STREAMINFO packs the original sample depth in bits 4..8 of bytes 12 and 13.
    val streamInfo = format.initializationData.firstOrNull()?.takeIf {
        codec == "FLAC" && it.size >= 42 && it[0] == 102.toByte() && it[1] == 76.toByte() &&
            it[2] == 97.toByte() && it[3] == 67.toByte() && it[4].toInt() and 127 == 0
    }
    val depth = streamInfo?.let { (((it[20].toInt() and 1) shl 4) or ((it[21].toInt() and 255) shr 4)) + 1 }
    val classification = when (codec) {
        "FLAC" -> if (depth != null && depth >= 24 && rate > 48000) "Hi-Res · Lossless" else "Lossless"
        "Opus", "AAC", "Vorbis", "MP3" -> "Lossy"
        else -> UNKNOWN_AUDIO
    }
    val origin = when {
        tidal -> "Online · TIDAL"
        details == null -> UNKNOWN_AUDIO
        details.itag == null -> "Arquivo offline"
        details.fallback -> "Online · formato alternativo"
        else -> "Online"
    }
    // Only controlled labels and typed numeric fields may enter the copied report.
    return label to listOfNotNull(
        if (tidal) "TIDAL" else "YouTube Music",
        "Origem · $origin", "Classificação · $classification",
        details?.tidalRequest?.let { "Qualidade solicitada · $it" }, "Codec · $codec", "Contêiner · $container",
        "Formato do stream · ${details?.manifestFormat ?: details?.itag?.let { "itag $it" } ?: UNKNOWN_AUDIO}",
        "Média do formato · ${average ?: UNKNOWN_AUDIO}",
        "Média com contêiner · ${estimate ?: UNKNOWN_AUDIO}",
        "Bitrate informado pelo provedor · ${reported ?: UNKNOWN_AUDIO}",
        "Referência nominal · ${nominal ?: UNKNOWN_AUDIO}",
        "Amostragem · ${hz(rate)}",
        "Canais · ${format.channelCount.takeIf { it > 0 } ?: UNKNOWN_AUDIO}",
        "Profundidade original · ${depth?.let { "$it bits" } ?: pcm(format.pcmEncoding) ?: UNKNOWN_AUDIO}"
    ).joinToString("\n")
}

internal data class AudioSessionInfo(val id: Int = 0, val state: String = "Inativo", val output: String? = null)

// An auxiliary player can initialize AudioTrack before promotion. Keep each report
// with its owner and expose only the player currently attached to MediaSession.
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class AudioTelemetry {
    private val outputs = WeakHashMap<ExoPlayer, MutableList<AudioSink.AudioTrackConfig>>()
    private var active: ExoPlayer? = null
    val session = MutableStateFlow(AudioSessionInfo())
    val errors = MutableStateFlow<List<String>>(emptyList())

    fun observe(exo: ExoPlayer) {
        exo.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioTrackInitialized(
                eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig
            ) {
                outputs.getOrPut(exo) { mutableListOf() }.add(audioTrackConfig)
                if (active === exo) publish(exo)
            }

            override fun onAudioTrackReleased(
                eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig
            ) {
                // Media3 rebuilds the config for asynchronous release. A newer AudioTrack
                // with identical properties may already be active on this same player.
                outputs[exo]?.let { tracks ->
                    val index = tracks.indexOfFirst {
                        it.encoding == audioTrackConfig.encoding && it.sampleRate == audioTrackConfig.sampleRate &&
                            it.channelConfig == audioTrackConfig.channelConfig && it.offload == audioTrackConfig.offload
                    }
                    if (index >= 0) tracks.removeAt(index)
                    if (tracks.isEmpty()) outputs.remove(exo)
                }
                if (active === exo) publish(exo)
            }

            override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: PlaybackException) {
                val http = generateSequence<Throwable>(error) { it.cause }.take(8)
                    .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
                val player = if (active === exo) "Principal" else "Transição"
                val code = error.errorCode
                val message = "$player · Media3 $code" + (http?.let { " · HTTP $it" } ?: "")
                errors.value = (listOf(message) + errors.value).take(5)
            }
        })
    }

    fun publish(exo: ExoPlayer?) {
        active = exo
        if (exo == null) {
            session.value = AudioSessionInfo()
            outputs.clear()
            return
        }
        val state = when {
            exo.playerError != null -> "Falha"
            exo.isPlaying -> "Reproduzindo"
            exo.playbackState == Player.STATE_BUFFERING -> "Carregando"
            exo.playbackState == Player.STATE_ENDED -> "Finalizada"
            exo.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE -> "Interrompida"
            exo.playbackState == Player.STATE_READY -> "Pausada"
            else -> "Inativo"
        }
        val output = outputs[exo]?.lastOrNull()?.let { config ->
            val encoding = pcm(config.encoding)?.let { "PCM $it" } ?: "Codificação Android ${config.encoding}"
            val channels = config.channelConfig.takeIf { it > 1 }?.countOneBits()
            listOfNotNull(encoding, hz(config.sampleRate), channels?.let { "$it canais" },
                "Offload".takeIf { config.offload }).joinToString(" · ")
        }
        session.value = AudioSessionInfo(exo.audioSessionId.coerceAtLeast(0), state, output)
    }
}
