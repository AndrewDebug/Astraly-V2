package com.andrewdebug.astraly.data

import android.os.SystemClock
import android.util.LruCache
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

// Never store request headers, local URIs, authentication or redirect query strings.
internal class ArtTrace private constructor() {
    val lines = MutableStateFlow<Map<String,String>>(emptyMap())
    fun note(key: String, text: String) {
        lines.update { old ->
            val next = old + (key to text)
            if (next.size <= 100) next else next - next.keys.first()
        }
    }
    fun reset() { lines.value = emptyMap() }
    companion object {
        private val recent = object : LruCache<String,ArtTrace>(8) {
            override fun create(key: String) = ArtTrace()
        }
        fun album(key: String) = requireNotNull(recent.get(key))
    }
}

internal class ArtProbe(private val trace: ArtTrace?, private val key: String) {
    private val start = SystemClock.elapsedRealtime()
    private var route = ""
    private var destination = ""
    private var retry = ""
    private var bytes = -1L
    var missing = false
        private set
    fun response(r: Response) {
        missing = r.code == 404
        val url = r.request.url
        route += if (route.isEmpty()) "HTTP ${r.code}" else " → ${r.code}"
        destination = "${url.scheme}://${url.host}${url.encodedPath}"
        retry = r.header("Retry-After").orEmpty()
        bytes = -1L
    }
    private var networkStart = 0L
    var transferMs = 0L
        private set
    fun started() { networkStart = SystemClock.elapsedRealtime() }
    fun received(count: Long) {
        bytes = count
        if (networkStart != 0L) transferMs = SystemClock.elapsedRealtime() - networkStart
    }
    fun finish(result: String) {
        trace?.note(key, listOf(route, destination, if (bytes >= 0) "$bytes B" else "",
            "${SystemClock.elapsedRealtime()-start} ms", if (retry.isBlank()) "" else "Retry-After $retry",
            result).filter(String::isNotBlank).joinToString(" · "))
    }
}

internal class ArtBusy(val provider: String, val waitMs: Long) : IOException()

// Retry the interrupted operation, never the album search or the candidate loop.
// Delays are outside the provider lock. Cancellation propagates through delay and OkHttp.
internal suspend fun <T> resumeArt(trace: ArtTrace?, key: String,
    waiting: (String) -> Unit = {}, action: suspend () -> T): T {
    var retries = 0
    while (true) {
        try {
            return action()
        } catch (error: IOException) {
            val busy = error as? ArtBusy
            val transient = error is java.io.InterruptedIOException || error is java.net.SocketException ||
                error is java.net.UnknownHostException || error is java.io.EOFException || error.message in listOf("HTTP 408","HTTP 500","HTTP 502","HTTP 504")
            if (busy == null && !transient || retries >= (if (busy != null) 4 else 2)) throw error
            val wait = maxOf(busy?.waitMs ?: 0L, 1500L shl retries) + 100L
            retries++
            val provider = busy?.provider ?: "Conexão"
            trace?.note("Retomada · $key","$provider · $wait ms · tentativa $retries")
            waiting("Buscando artes do álbum…")
            delay(wait)
            waiting("Buscando artes do álbum…")
        }
    }
}

// The Archive and its redirects share a cooldown, never the MusicBrainz request slot.
internal class ArtRequests(private val archive: Boolean) {
    private val name = if (archive) "Cover Art Archive" else "MusicBrainz"
    private val lock = Mutex()
    private val lanes = Array(32) { Mutex() }
    suspend fun <T> forUrl(url: HttpUrl, action: suspend () -> T): T =
        lanes[url.hashCode() and 31].withLock { action() }
    private val blockedUntil = AtomicLong()
    private var nextStart = 0L

    fun checkReady() {
        val remaining = blockedUntil.get() - SystemClock.elapsedRealtime()
        if (remaining > 0) throw ArtBusy(name,remaining)
    }

    suspend fun <T> serial(block: suspend () -> T): T = lock.withLock {
        checkReady()
        if (!archive) {
            delay((nextStart - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            nextStart = SystemClock.elapsedRealtime() + 1100
        }
        block()
    }

    private fun cooldown(value: String?): Long {
        val seconds = value?.trim()?.toLongOrNull()
        if (seconds != null && seconds >= 0) return seconds.coerceAtMost(Long.MAX_VALUE/2000) * 1000L
        if (value != null) try {
            return (ZonedDateTime.parse(value,DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant().toEpochMilli()-System.currentTimeMillis()).coerceAtLeast(0)
        } catch (_: DateTimeParseException) { /* use short backoff */ }
        return 5000L
    }

    val client by lazy {
        OkHttpClient.Builder().retryOnConnectionFailure(false).followSslRedirects(false)
            .apply {
                if (archive) connectTimeout(15,TimeUnit.SECONDS).readTimeout(30,TimeUnit.SECONDS)
                    .callTimeout(45,TimeUnit.SECONDS)
                else callTimeout(15,TimeUnit.SECONDS)
            }
            .eventListener(object : EventListener() {
                override fun callStart(call: Call) {
                    call.request().tag(ArtProbe::class.java)?.started()
                }
                override fun responseBodyEnd(call: Call, byteCount: Long) {
                    call.request().tag(ArtProbe::class.java)?.received(byteCount)
                }
            })
            .addNetworkInterceptor { chain ->
                checkReady()
                val response = chain.proceed(chain.request())
                chain.call().request().tag(ArtProbe::class.java)?.response(response)
                if (response.code == 429 || response.code == 503) {
                    val wait = cooldown(response.header("Retry-After")).coerceAtLeast(1000)
                    val until = SystemClock.elapsedRealtime()+wait
                    blockedUntil.updateAndGet { maxOf(it,until) }
                    response.close()
                    throw ArtBusy(name,wait)
                }
                response
            }.build()
    }
}
