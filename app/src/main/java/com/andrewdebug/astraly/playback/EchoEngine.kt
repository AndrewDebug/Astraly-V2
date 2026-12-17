package com.andrewdebug.astraly.playback

import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
import androidx.annotation.RequiresApi
import com.andrewdebug.astraly.data.EchoSettings
import com.andrewdebug.astraly.data.LevelMode
import com.andrewdebug.astraly.data.bandHz
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

internal enum class Output { IDLE, DYNAMICS, EQUALIZER, UNSUPPORTED }

internal data class EchoStatus(
    val output: Output = Output.IDLE,
    val bands: Int = 0,
    val replayGain: Boolean = false,
    val overlapping: Boolean = false,
    val preloadFailed: Boolean = false
)

private data class Request(val session: Int, val settings: EchoSettings, val replayGain: Float?)

// Only positive, player-owned sessions. No global effects or custom AudioSink.
// Native calls are serialized off the player thread, including release on cancellation.
internal class EchoEngine(private val report: (EchoStatus) -> Unit) {
    private val requests = MutableStateFlow<Request?>(null)
    private var worker: Job? = null
    var status = EchoStatus()
        private set

    fun update(session: Int, settings: EchoSettings, tag: Float?) {
        requests.value = if (session > 0 && (settings.equalizer || settings.normalize))
            Request(session, settings, tag.takeIf { settings.normalize }) else null
        if (worker != null || requests.value == null) return
        worker = CoroutineScope(Dispatchers.IO).launch {
            var backend: Backend? = null
            var bound = 0
            fun clear() {
                backend?.close()
                backend = null
            }
            try {
                requests.collectLatest { request ->
                    if (bound != request?.session) clear()
                    val result = if (request == null) EchoStatus() else {
                        bound = request.session
                        try {
                            val native = backend ?: open(bound).also { backend = it }
                            native.apply(request.settings, request.replayGain)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: RuntimeException) {
                            clear()
                            EchoStatus(Output.UNSUPPORTED)
                        } catch (_: LinkageError) {
                            clear()
                            EchoStatus(Output.UNSUPPORTED)
                        }
                    }
                    withContext(Dispatchers.Main.immediate) {
                        status = result
                        report(result)
                    }
                }
            } finally {
                clear()
            }
        }
    }

    fun release() {
        worker?.cancel()
        worker = null
    }

    private fun open(session: Int): Backend {
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                return Dynamics(session)
            } catch (_: RuntimeException) {
                // Some vendors expose the API without a compatible dynamics engine.
            } catch (_: LinkageError) {
                // Keep the legacy session equalizer available.
            }
        }
        return Legacy(session)
    }
}

private fun EchoSettings.curve(): List<Float> = gains.mapIndexed { i, gain ->
    if (!equalizer) 0f else (gain + bass * when (i) {
        0 -> .8f
        1 -> .7f
        2 -> .32f
        else -> 0f
    }).coerceIn(-12f, 12f)
}

private fun EchoSettings.inputDb(tag: Float?): Float {
    val input = if (equalizer) preamp.toFloat() else 0f
    if (!normalize) return input
    val db = (tag ?: 0f).coerceIn(-12f, 3f)
    return input + when (mode) {
        LevelMode.LIGHT -> db * .5f
        LevelMode.STANDARD -> db
        LevelMode.NIGHT -> db - 2f
    }
}

private abstract class Backend(private val effect: AudioEffect) {
    abstract suspend fun apply(options: EchoSettings, gain: Float?): EchoStatus

    protected fun enable(value: Boolean) {
        check(effect.hasControl())
        if (effect.enabled != value) check(effect.setEnabled(value) == AudioEffect.SUCCESS)
    }

    fun close() {
        try { if (effect.hasControl()) effect.setEnabled(false) } catch (_: RuntimeException) {}
        try { effect.release() } catch (_: RuntimeException) {}
    }
}

@RequiresApi(28)
private class Dynamics(session: Int, private val fx: DynamicsProcessing = DynamicsProcessing(
    0, session, DynamicsProcessing.Config.Builder(
        DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
        true, bandHz.size, true, 1, false, 0, true
    ).build()
)) : Backend(fx) {
    private var input = 0f

    override suspend fun apply(options: EchoSettings, gain: Float?): EchoStatus {
        // Android takes upper cutoffs rather than the center labels shown in the UI.
        val cutoffs = floatArrayOf(44f, 88f, 177f, 354f, 707f, 1414f, 2828f, 5657f, 11314f, 22000f)
        val curve = options.curve()
        fx.setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 1f, 100f, 40f, -1.5f, 0f))
        val night = options.mode == LevelMode.NIGHT
        val compress = options.normalize && (night || gain == null)
        val ratio = when (options.mode) {
            LevelMode.LIGHT -> 1.2f
            LevelMode.STANDARD -> 1.5f
            LevelMode.NIGHT -> 2f
        }
        // Without a tag only tame loud passages. No inferred LUFS or automatic makeup gain.
        fx.setMbcBandAllChannelsTo(0, DynamicsProcessing.MbcBand(
            compress, 22000f, 18f, 320f, ratio, if (night) -20f else -14f, 6f, -96f, 1f, 0f, 0f
        ))
        val target = options.inputDb(gain)
        // Reserve headroom for large boosts before the linked peak limiter.
        val safe = minOf(target, 6f - (curve.maxOrNull() ?: 0f))
        for (i in curve.indices) {
            fx.setPreEqBandAllChannelsTo(i, DynamicsProcessing.EqBand(true, cutoffs[i], curve[i]))
        }
        enable(true)
        while (abs(input - safe) > .001f) {
            input += (safe - input).coerceIn(-1f, .5f)
            fx.setInputGainAllChannelsTo(input)
            if (input != safe) delay(14)
        }
        return EchoStatus(Output.DYNAMICS, curve.size, gain != null)
    }
}

// Android 8 and vendor fallback. Map ten curve points to the physical bands.
// Without a limiter only cut levels, leaving room for the requested relative boosts.
private class Legacy(session: Int, private val fx: Equalizer = Equalizer(0, session)) : Backend(fx) {
    override suspend fun apply(options: EchoSettings, gain: Float?): EchoStatus {
        val count = fx.numberOfBands.toInt()
        check(count > 0)
        val status = EchoStatus(Output.EQUALIZER, count, gain != null)
        if (!options.equalizer && gain == null) {
            enable(false)
            return status
        }
        val curve = options.curve()
        val (low, high) = fx.bandLevelRange
        val shift = minOf(options.inputDb(gain), -(curve.maxOrNull() ?: 0f))
        val target = IntArray(count) { i ->
            val hz = (fx.getCenterFreq(i.toShort()) / 1000f).coerceIn(31f, 16000f)
            val b = bandHz.indexOfFirst { it >= hz }.coerceAtLeast(1)
            val t = ln(hz / bandHz[b - 1]) / ln(bandHz[b].toFloat() / bandHz[b - 1])
            ((curve[b - 1] + (curve[b] - curve[b - 1]) * t + shift) * 100)
                .roundToInt().coerceIn(low.toInt(), high.toInt())
        }
        val current = IntArray(count) { fx.getBandLevel(it.toShort()).toInt() }
        enable(true)
        while (!current.contentEquals(target)) {
            for (i in target.indices) {
                if (target[i] == current[i]) continue
                current[i] += (target[i] - current[i]).coerceIn(-100, 100)
                fx.setBandLevel(i.toShort(), current[i].toShort())
            }
            if (!current.contentEquals(target)) delay(14)
        }
        return status
    }
}
