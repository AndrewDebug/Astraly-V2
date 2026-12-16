package com.andrewdebug.astraly.playback

import com.andrewdebug.astraly.data.EchoSettings
import com.andrewdebug.astraly.data.LevelMode
import com.andrewdebug.astraly.data.bandHz
import java.nio.ByteBuffer
import kotlin.math.*

private fun gain(db: Double) = 10.0.pow(db / 20.0)

// Constant-Q peaking sections, one state per channel. Coefficients change only on edits.
private class Filter(hz: Int, rate: Int, channels: Int) {
    private val phase = 2 * PI * hz / rate
    private val alpha = sin(phase) / (2 * 1.41)
    private val cosine = -2 * cos(phase)
    private val z1 = DoubleArray(channels)
    private val z2 = DoubleArray(channels)
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a2 = 0.0
    fun tune(db: Double) {
        val a = gain(db / 2)
        val scale = 1 / (1 + alpha / a)
        b0 = (1 + alpha * a) * scale
        b1 = cosine * scale
        b2 = (1 - alpha * a) * scale
        a2 = (1 - alpha / a) * scale
    }

    fun sample(x: Double, ch: Int): Double {
        val y = x * b0 + z1[ch]
        z1[ch] = (x - y) * b1 + z2[ch]
        z2[ch] = x * b2 - y * a2
        return y
    }
}

internal class EchoDsp(private val rate: Int, private val channels: Int) {
    private val bands = bandHz.takeWhile { it < rate * .49 }
    private var filters = emptyArray<Filter>()
    private var equalized = false
    private var last: EchoSettings? = null
    private var wet = 0.0
    private val ramp = 1.0 / (rate * .025)
    private var preamp = 1.0

    private fun tune(settings: EchoSettings) {
        val active = ArrayList<Filter>()
        if (settings.equalizer) {
            for (i in bands.indices) {
                val boost = when (i) {
                    0 -> settings.bass * .8
                    1 -> settings.bass * .7
                    2 -> settings.bass * .32
                    else -> 0.0
                }
                val db = (settings.gains[i] + boost).coerceIn(-12.0, 12.0)
                if (db != 0.0) active += Filter(bands[i], rate, channels).also { it.tune(db) }
            }
        }
        filters = active.toTypedArray()
        preamp = if (settings.equalizer) gain(settings.preamp.toDouble()) else 1.0
        equalized = filters.isNotEmpty() || preamp != 1.0
        last = settings
    }

    private var track: TrackLevel? = null
    private var mode: LevelMode? = null
    private var measured = 0.0
    private var blocks = 0
    private var energy = 0.0
    private var samples = 0
    private var target = 1.0
    private var level = 1.0
    private val attack = 1.0 / (.12 * rate)
    private val release = 1.0 / (1.4 * rate)
    private val frame = DoubleArray(channels)
    private val peakRelease = 1.0 / (.085 * rate)
    private var headroom = 1.0

    private fun updateLevel(levelMode: LevelMode, tag: Double?) {
        if (levelMode == LevelMode.NIGHT || tag == null) {
            val mean = energy / samples.coerceAtLeast(1)
            energy = 0.0
            samples = 0
            // Gate silence. A growing average reduces pumping as the track progresses.
            if (mean <= 1e-6) return
            blocks = min(100, blocks + 1)
            measured += (mean - measured) / blocks
            val estimate = tag ?: (-18.0 - 10 * log10(measured))
            val attenuation = if (levelMode == LevelMode.NIGHT)
                max(0.0, 10 * log10(mean) + estimate.coerceIn(-12.0, 3.0) + 19) * .45 else 0.0
            target = correction(estimate, levelMode, attenuation)
        }
    }

    private fun correction(db: Double, levelMode: LevelMode, attenuation: Double) = gain(when (levelMode) {
        LevelMode.LIGHT -> (db * .5).coerceIn(-6.0, 1.5)
        LevelMode.STANDARD -> db.coerceIn(-12.0, 3.0)
        LevelMode.NIGHT -> db.coerceIn(-12.0, 3.0) - 2.0 - attenuation
    })

    fun process(input: ByteBuffer, output: ByteBuffer, settings: EchoSettings, source: TrackLevel) {
        val selected = settings.mode.takeIf { settings.normalize }
        if (source !== track || selected != mode) {
            mode = selected
            track = source
            measured = 0.0
            energy = 0.0
            blocks = 0
            samples = 0
            target = if (selected != null && source.db != null) correction(source.db, selected, 0.0) else 1.0
        }
        val analyze = selected != null && (source.db == null || selected == LevelMode.NIGHT)
        val previous = last
        if (previous !== settings && (previous == null || previous.equalizer != settings.equalizer ||
                previous.gains != settings.gains || previous.preamp != settings.preamp || previous.bass != settings.bass)) {
            if (wet == 0.0) tune(settings)
        } else last = settings
        if (!equalized && last === settings && selected == null && level == 1.0 && headroom == 1.0) {
            output.put(input)
            return
        }
        while (input.hasRemaining()) {
            if (last !== settings) {
                wet = max(0.0, wet - ramp)
                if (wet == 0.0) tune(settings)
            } else if (equalized) wet = min(1.0, wet + ramp)
            if (level != target) {
                level += (target - level) * when {
                    selected == null -> ramp
                    target < level -> attack
                    else -> release
                }
                if (abs(level - target) < .0001) level = target
            }
            var peak = 0.0
            for (c in 0 until channels) {
                val dry = input.short / 32768.0
                if (analyze) energy += dry * dry
                var value = dry * preamp
                for (filter in filters) value = filter.sample(value, c)
                frame[c] = (dry + (value - dry) * wet) * level
                peak = max(peak, abs(frame[c]))
            }
            // Linked peak limiter: one gain for both channels, fast attack and smooth release.
            // Leave a little conversion headroom. Do not limit unprocessed PCM.
            if (headroom < 1.0) {
                headroom += (1.0 - headroom) * peakRelease
                if (headroom > .9999) headroom = 1.0
            }
            if ((equalized || selected != null || level > 1.0) && peak * headroom > .97) headroom = .97 / peak
            for (c in 0 until channels) {
                output.putShort((frame[c] * headroom * 32768).roundToInt().coerceIn(-32768, 32767).toShort())
            }
            if (analyze) {
                samples += channels
                if (samples >= rate / 5 * channels) updateLevel(settings.mode, source.db)
            }
        }
    }
}

internal class TrackLevel(val db: Double?)
