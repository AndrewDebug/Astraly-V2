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
import com.andrewdebug.astraly.data.validBands
import kotlin.math.roundToInt
import java.util.concurrent.ConcurrentHashMap

internal enum class Output { IDLE, DYNAMICS, EQUALIZER, UNSUPPORTED }

internal data class EchoStatus(
    val output: Output = Output.IDLE,
    val centers: List<Int> = emptyList(),
    val replayGain: Boolean = false,
    val albumGain: Boolean = false,
    val overlapping: Boolean = false,
    val preloadFailed: Boolean = false
)

internal data class ReplayGain(val db: Float, val album: Boolean)
private data class Request(val session: Int, val settings: EchoSettings, val replayGain: ReplayGain?)

// A rapid bypass/re-enable may start a new worker before native release has finished.
// Wait only on the affected session, never on the player thread.
private val owners = ConcurrentHashMap<Int, CompletableDeferred<Unit>>()

// Only positive, player-owned sessions. No global effects or custom AudioSink.
// Native calls are serialized off the player thread, including release on cancellation.
internal class EchoEngine(private val report: (EchoStatus) -> Unit) {
    private val requests = MutableStateFlow<Request?>(null)
    private var worker: Job? = null
    var status = EchoStatus()
        private set

    fun update(session: Int, settings: EchoSettings, tag: ReplayGain?) {
        requests.value = if (session > 0 && (settings.equalizer || settings.leveling))
            Request(session, settings, tag.takeIf { settings.leveling }) else null
        if (worker != null || requests.value == null) return
        worker = CoroutineScope(Dispatchers.IO).launch {
            var backend: Backend? = null
            var bound = 0
            var lease: CompletableDeferred<Unit>? = null
            fun clear() {
                try {
                    backend?.close()
                } finally {
                    backend = null
                    lease?.let {
                        owners.remove(bound, it)
                        it.complete(Unit)
                    }
                    lease = null
                }
            }
            suspend fun acquire() {
                val release = CompletableDeferred<Unit>()
                while (true) {
                    val previous = owners.putIfAbsent(bound, release) ?: break
                    previous.await()
                }
                lease = release
            }
            try {
                requests.collectLatest { request ->
                    if (bound != request?.session) clear()
                    val result = if (request == null) EchoStatus() else {
                        bound = request.session
                        try {
                            if (lease == null) acquire()
                            currentCoroutineContext().ensureActive()
                            val native = backend ?: open(bound).also { backend = it }
                            native.checkControl()
                            native.apply(request.settings, request.replayGain?.db)
                                .copy(albumGain = request.replayGain?.album == true)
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

private fun EchoSettings.levels(hz: List<Int>): List<Float> {
    if (!equalizer) return List(hz.size) { 0f }
    val shape = curve
    return hz.map(shape::level)
}

private fun EchoSettings.inputDb(tag: Float?): Float {
    val input = if (equalizer) preamp.toFloat() else 0f
    if (!leveling) return input
    val db = (tag ?: 0f).coerceIn(-12f, 3f)
    return input + (intensity / 100f) * when (mode) {
        LevelMode.LIGHT -> db * .5f
        LevelMode.STANDARD -> db
        LevelMode.NIGHT -> db - 2f
    }
}

private abstract class Backend(private val effect: AudioEffect) {
    abstract suspend fun apply(options: EchoSettings, gain: Float?): EchoStatus

    private var owned = false

    fun checkControl() {
        check(effect.hasControl() && (owned || !effect.enabled))
    }

    protected fun enable(value: Boolean) {
        checkControl()
        if (effect.enabled != value) check(effect.setEnabled(value) == AudioEffect.SUCCESS)
        owned = value
    }

    fun close() {
        runCatching { if (owned && effect.hasControl()) effect.setEnabled(false) }
        runCatching { effect.release() }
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
    private val applied = FloatArray(bandHz.size)
    private var initialized = false

    override suspend fun apply(options: EchoSettings, gain: Float?): EchoStatus {
        // Android takes upper cutoffs rather than the center labels shown in the UI.
        val cutoffs = floatArrayOf(44f, 88f, 177f, 354f, 707f, 1414f, 2828f, 5657f, 11314f, 22000f)
        val curve = options.levels(bandHz)
        fx.setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 1f, 100f, 40f, -1.5f, 0f))
        val night = options.mode == LevelMode.NIGHT
        val compress = options.leveling && (night || gain == null)
        val fullRatio = when (options.mode) {
            LevelMode.LIGHT -> 1.2f
            LevelMode.STANDARD -> 1.5f
            LevelMode.NIGHT -> 2f
        }
        val ratio = 1f + (fullRatio - 1f) * (options.intensity / 100f)
        // Without a tag only tame loud passages. No inferred LUFS or automatic makeup gain.
        fx.setMbcBandAllChannelsTo(0, DynamicsProcessing.MbcBand(
            compress, 22000f, 18f, 320f, ratio, if (night) -20f else -14f, 6f, -96f, 1f, 0f, 0f
        ))
        val target = options.inputDb(gain)
        // Reserve headroom for large boosts before the linked peak limiter.
        val safe = minOf(target, 6f - (curve.maxOrNull() ?: 0f))
        // Begin flat even if a route profile first enables EQ during playback.
        if (!initialized) {
            fx.setInputGainAllChannelsTo(0f)
            for (i in cutoffs.indices) {
                fx.setPreEqBandAllChannelsTo(i, DynamicsProcessing.EqBand(true, cutoffs[i], 0f))
            }
            initialized = true
        }
        enable(true)
        do {
            val next = input + (safe - input).coerceIn(-1f, .5f)
            if (next < input) fx.setInputGainAllChannelsTo(next)
            var moving = false
            for (i in curve.indices) {
                if (applied[i] == curve[i]) continue
                val db = applied[i] + (curve[i] - applied[i]).coerceIn(-1f, 1f)
                fx.setPreEqBandAllChannelsTo(i, DynamicsProcessing.EqBand(true, cutoffs[i], db))
                applied[i] = db
                if (abs(db - curve[i]) > .001f) moving = true
            }
            if (next > input) fx.setInputGainAllChannelsTo(next)
            input = next
            if (!moving && abs(input - safe) <= .001f) break
            delay(14)
        } while (true)
        return EchoStatus(Output.DYNAMICS, bandHz, gain != null)
    }
}

// Android 8 and vendor fallback. Map ten curve points to the physical bands.
// Without a limiter only cut levels, leaving room for the requested relative boosts.
private class Legacy(session: Int, private val fx: Equalizer = Equalizer(0, session)) : Backend(fx) {
    override suspend fun apply(options: EchoSettings, gain: Float?): EchoStatus {
        val count = fx.numberOfBands.toInt()
        check(count in 1..64)
        val centers = List(count) { (fx.getCenterFreq(it.toShort()) / 1000f).roundToInt() }
        check(validBands(centers))
        val status = EchoStatus(Output.EQUALIZER, centers, gain != null)
        if (!options.equalizer && gain == null) {
            enable(false)
            return status
        }
        val curve = options.levels(centers)
        val (low, high) = fx.bandLevelRange
        val shift = minOf(options.inputDb(gain), -(curve.maxOrNull() ?: 0f))
        val target = IntArray(count) { i ->
            ((curve[i] + shift) * 100)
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
