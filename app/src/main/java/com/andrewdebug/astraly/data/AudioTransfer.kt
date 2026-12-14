package com.andrewdebug.astraly.data

import java.io.File
import java.io.IOException
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class DownloadStats(
    var resolutionMs: Long = 0, var firstByteMs: Long = 0, var transferMs: Long = 0,
    var written: Long = 0, var writeNs: Long = 0, var artworkMs: Long = 0, var metadataMs: Long = 0
) {
    fun summary() = "resolve=${resolutionMs}ms firstByte=${firstByteMs}ms transfer=${transferMs}ms " +
        "bytes=$written bytesPerSec=${written * 1000 / transferMs.coerceAtLeast(1)} " +
        "fileWriteUs=${writeNs / 1000} cover=${artworkMs}ms metadata=${metadataMs}ms"
}

internal fun nowMs() = System.nanoTime() / 1_000_000L

// Resume only the same encoded representation with a strong HTTP validator.
// Neither the temporary stream URL nor authentication headers are persisted.
internal class AudioTransfer(private val client: OkHttpClient, private val part: File) {
    private val validator = File(part.path + ".etag")
    fun discard() { part.delete(); validator.delete() }

    suspend fun copy(
        source: AudioSource, stats: DownloadStats,
        progress: (bytes: Long, total: Long, rate: Long) -> Unit
    ) {
        val prefix = "${source.itag}:${source.size}:"
        val tag = validator.takeIf { it.isFile && it.length() in 1..512 }?.readText()
            ?.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)
            ?.takeIf { it.startsWith('"') && it.endsWith('"') && '\n' !in it && '\r' !in it }
        val offset = part.length()
        val resume = offset > 0 && tag != null && (source.size <= 0 || offset < source.size)
        val request = Request.Builder().url(source.url)
            .header("User-Agent", PipeDownloader.USER_AGENT).header("Accept-Encoding", "identity")
        if (resume) request.header("Range", "bytes=$offset-").header("If-Range", requireNotNull(tag))
        val call = client.newCall(request.build())
        val start = nowMs()
        coroutineScope {
            val cancel = launch(start = CoroutineStart.UNDISPATCHED) {
                try { awaitCancellation() } finally { call.cancel() }
            }
            try {
                call.execute().use { response ->
                    val body = response.body ?: throw IOException("Resposta vazia")
                    if (response.code == 416) discard()
                    if (response.code !in listOf(200, 206) || body.contentType()?.type == "text" ||
                        body.contentType()?.subtype == "json") throw IOException("Resposta inválida ${response.code}")
                    val etag = response.header("ETag")
                    val partial = response.code == 206
                    val range = response.header("Content-Range")?.let {
                        Regex("""bytes (\d+)-(\d+)/(\d+)""").matchEntire(it)?.groupValues
                    }
                    if (partial && (!resume || etag != tag || range == null || range[1].toLongOrNull() != offset ||
                            range[2].toLong() + 1 != range[3].toLong())) {
                        discard()
                        throw IOException("Intervalo incompatível")
                    }
                    var bytes = if (partial) offset else 0L
                    val expected = if (partial) requireNotNull(range)[3].toLong() else
                        source.size.takeIf { it > 0 } ?: body.contentLength()
                    if (expected > 0 && ((source.size > 0 && source.size != expected) ||
                            (body.contentLength() >= 0 && body.contentLength() != expected - bytes))) {
                        discard()
                        throw IOException("Tamanho incompatível")
                    }
                    if (!partial) {
                        discard()
                        if (etag != null && etag.startsWith('"') && etag.endsWith('"')) validator.writeText(prefix + etag)
                    }
                    val buffer = ByteArray(64 * 1024)
                    val input = body.byteStream()
                    var last = nowMs()
                    var previous = bytes
                    val output = java.io.FileOutputStream(part, partial).buffered(buffer.size)
                    output.use {
                        while (true) {
                            ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            if (stats.written == 0L) stats.firstByteMs = nowMs() - start
                            val tick = System.nanoTime()
                            it.write(buffer, 0, n)
                            stats.writeNs += System.nanoTime() - tick
                            bytes += n
                            stats.written += n
                            val now = nowMs()
                            if (now - last >= 750) {
                                progress(bytes, expected, (bytes - previous) * 1000 / (now - last))
                                last = now
                                previous = bytes
                            }
                        }
                        val tick = System.nanoTime()
                        it.flush()
                        stats.writeNs += System.nanoTime() - tick
                    }
                    if (bytes == 0L || (expected > 0 && expected != bytes)) throw IOException("Áudio incompleto")
                    progress(bytes, expected, 0)
                }
            } finally {
                stats.transferMs = (nowMs() - start - stats.firstByteMs).coerceAtLeast(0)
                cancel.cancel()
            }
        }
    }
}
