package com.andrewdebug.astraly.playback

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.andrewdebug.astraly.data.EchoSettings
import java.nio.ByteBuffer

internal data class EchoStatus(
    val session: Int = 0, val rate: Int = 0, val replayGain: Boolean = false,
    val overlapping: Boolean = false
)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class EchoRenderers(context: Context, private val processor: EchoProcessor) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
        DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(arrayOf(processor)).build()
}

// Bound to the player's sink, not a global effect or a particular AudioTrack id.
// Media3 calls queueInput on its playback thread and reconfigures us on output changes.
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class EchoProcessor : BaseAudioProcessor() {
    @Volatile var settings = EchoSettings()
    @Volatile var track = TrackLevel(null)
    @Volatile var rate = 0
        private set
    private var dsp: EchoDsp? = null

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT && inputAudioFormat.channelCount in 1..2 &&
            inputAudioFormat.sampleRate in 8000..192000) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET

    override fun onFlush() {
        val format = outputAudioFormat
        rate = format.sampleRate.coerceAtLeast(0)
        dsp = if (rate > 0) EchoDsp(rate, format.channelCount) else null
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val output = replaceOutputBuffer(inputBuffer.remaining())
        val current = dsp
        if (current == null || inputBuffer.remaining() % inputAudioFormat.bytesPerFrame != 0) output.put(inputBuffer)
        else current.process(inputBuffer, output, settings, track)
        output.flip()
    }

    override fun onReset() {
        dsp = null
        rate = 0
    }
}
