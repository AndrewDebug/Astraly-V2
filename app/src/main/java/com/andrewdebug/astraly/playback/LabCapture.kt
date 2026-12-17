package com.andrewdebug.astraly.playback

import android.media.audiofx.Visualizer
import android.os.SystemClock
import com.andrewdebug.astraly.data.AudioLabSettings
import com.andrewdebug.astraly.data.LabStyle
import kotlin.math.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Two fixed buffers: capture writes privately and publishes a short copy for drawing.
// No recording, global mix (session 0), audio files or microphone input.
internal class LabFrame {
    var spectrum = FloatArray(48)
    val wave = FloatArray(256)
    var energy = 0f

    fun publish(from: LabFrame) = synchronized(this) {
        if (spectrum.size != from.spectrum.size) spectrum = FloatArray(from.spectrum.size)
        from.spectrum.copyInto(spectrum)
        from.wave.copyInto(wave)
        energy = from.energy
    }
}

internal class LabAnalyzer(private val size: Int) {
    val frame = LabFrame()
    val fft = ByteArray(size)
    val pcm = ByteArray(size)
    private var boundaries = IntArray(0)

    fun analyze(options: AudioLabSettings, readFft: Boolean, readWave: Boolean, fps: Int) {
        val factor = options.sensitivity / 100f
        val blend = 1f - (options.smoothing / 100f).pow(30f / fps)
        if (readWave) {
            var sum = 0f
            for (i in pcm.indices) {
                val sample = ((pcm[i].toInt() and 255) - 128) / 128f
                sum += sample * sample
            }
            val rms = (sqrt(sum / size) * factor * 2.8f).coerceIn(0f, 1f)
            frame.energy += (rms - frame.energy) * blend
            if (options.style != LabStyle.PULSE) {
                for (i in frame.wave.indices) {
                    val sample = ((pcm[i * size / frame.wave.size].toInt() and 255) - 128) / 128f
                    frame.wave[i] += ((sample * factor * 2f).coerceIn(-1f, 1f) - frame.wave[i]) * blend
                }
            }
        }
        if (readFft) {
            // FFT bytes 0 and 1 hold DC and Nyquist. Each other bin is a signed complex pair.
            val limit = size / 2
            val count = minOf(options.bars, limit - 1)
            if (boundaries.size != count + 1) {
                frame.spectrum = FloatArray(count)
                boundaries = IntArray(count + 1) { i ->
                    val t = i.toDouble() / count
                    1 + i + ((limit - 1 - count) * t * t).roundToInt()
                }
            }
            for (i in 0 until count) {
                var power = 0
                for (bin in boundaries[i] until boundaries[i + 1]) {
                    val re = fft[bin * 2].toInt()
                    val im = fft[bin * 2 + 1].toInt()
                    power = maxOf(power, re * re + im * im)
                }
                val value = (ln1p(sqrt(power.toFloat()) * factor) / 4f).coerceAtMost(1f)
                frame.spectrum[i] += (value - frame.spectrum[i]) * blend
            }
        }
    }
}

private val captureLock = Mutex()

internal suspend fun captureMusic(
    session: Int, latest: () -> AudioLabSettings, maxFps: Int,
    frame: LabFrame, invalidate: () -> Unit
) = withContext(Dispatchers.Default) {
    require(session > 0)
    captureLock.withLock {
        ensureActive()
        val effect = Visualizer(session)
        try {
            // An enabled instance can belong to an external visualizer. Leave it alone.
            check(!effect.enabled)
            val range = Visualizer.getCaptureSizeRange()
            val size = Integer.highestOneBit(minOf(range.last(), 1024))
            check(size >= maxOf(128, range.first()))
            check(effect.setCaptureSize(size) == Visualizer.SUCCESS)
            effect.setScalingMode(Visualizer.SCALING_MODE_AS_PLAYED)
            val analyzer = LabAnalyzer(size)
            check(effect.setEnabled(true) == Visualizer.SUCCESS)
            try {
                var due = SystemClock.elapsedRealtimeNanos()
                var failures = 0
                while (isActive) {
                    val settings = latest()
                    val fps = minOf(settings.fps, maxFps).coerceAtLeast(1)
                    val wave = settings.style == LabStyle.WAVEFORM || settings.style == LabStyle.PULSE ||
                        settings.style == LabStyle.AURORA
                    val fft = settings.style != LabStyle.WAVEFORM && settings.style != LabStyle.PULSE
                    if ((!wave || effect.getWaveForm(analyzer.pcm) == Visualizer.SUCCESS) &&
                        (!fft || effect.getFft(analyzer.fft) == Visualizer.SUCCESS)) {
                        failures = 0
                        analyzer.analyze(settings, fft, wave, fps)
                        frame.publish(analyzer.frame)
                        invalidate()
                    } else check(++failures < 4)
                    val now = SystemClock.elapsedRealtimeNanos()
                    due = maxOf(now, due + 1_000_000_000L / fps)
                    delay(maxOf(1L, (due - now) / 1_000_000L))
                }
            } finally {
                runCatching { effect.setEnabled(false) }
            }
        } finally {
            effect.release()
        }
    }
}
