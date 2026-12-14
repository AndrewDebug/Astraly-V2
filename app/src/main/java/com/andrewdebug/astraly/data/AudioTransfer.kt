package com.andrewdebug.astraly.data

import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.ProtocolException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException

internal data class DownloadStats(
    var resolutionMs: Long = 0, var firstByteMs: Long = 0, var transferMs: Long = 0,
    var written: Long = 0, var writeNs: Long = 0, var metadataMs: Long = 0,
    var httpCode: Int = 0, var offset: Long = 0, var expected: Long = -1
) {
    fun summary() = "resolve=${resolutionMs}ms firstByte=${firstByteMs}ms transfer=${transferMs}ms " +
        "http=$httpCode offset=$offset bytes=$written expected=$expected " +
        "fileWriteUs=${writeNs / 1000} metadata=${metadataMs}ms"
}

internal fun nowMs() = System.nanoTime() / 1_000_000L

// Messages are persisted and shown in the library. Never include signed URLs or server bodies.
internal class DownloadFailure(
    val reason: String, val retry: Boolean = false, cause: Throwable? = null
) : IOException(reason, cause)

internal fun failureOf(error: Exception, stage: String): DownloadFailure {
    val causes = generateSequence<Throwable>(error) { it.cause }.take(8).toList()
    return when {
        error is DownloadFailure -> error
        causes.any { it is ReCaptchaException } -> DownloadFailure("Autorização • a fonte exige verificação")
        causes.any { it is ContentNotAvailableException } -> DownloadFailure("Fonte • conteúdo indisponível")
        stage == "Salvando" -> DownloadFailure("Armazenamento • falha ao publicar o áudio")
        causes.any { it is SocketTimeoutException } -> DownloadFailure("Rede • tempo esgotado", true)
        causes.any { it is UnknownHostException } -> DownloadFailure("Rede • endereço não encontrado", true)
        causes.any { it is EOFException || it is ProtocolException } ->
            DownloadFailure("Integridade • transferência interrompida", true)
        stage == "Preparando" && error.message?.startsWith("Áudio indisponível até ") == true ->
            DownloadFailure("Fonte • formato compatível indisponível")
        causes.any { it is IOException } -> DownloadFailure("Rede • conexão interrompida (${error.javaClass.simpleName})", true)
        else -> DownloadFailure("Fonte • falha em $stage (${error.javaClass.simpleName})")
    }
}

private inline fun <T> disk(block: () -> T): T = try {
    block()
} catch (e: IOException) {
    if (e is DownloadFailure) throw e
    val why = if (e.message?.contains("ENOSPC") == true) "espaço insuficiente" else "falha de leitura ou gravação"
    throw DownloadFailure("Armazenamento • $why", cause = e)
} catch (e: SecurityException) {
    throw DownloadFailure("Armazenamento • acesso negado", cause = e)
}

private fun httpFailure(code: Int): DownloadFailure = when (code) {
    401, 403, 407, 451 -> DownloadFailure("Autorização • HTTP $code")
    429 -> DownloadFailure("Servidor • limite de requisições (HTTP 429)")
    else -> DownloadFailure("Servidor • HTTP $code", code == 408 || code in 500..599)
}

private val rangePattern = Regex("""bytes (\d+)-(\d+)/(\d+)""", RegexOption.IGNORE_CASE)
private fun String.strongTag() = length in 2..400 && startsWith('"') && endsWith('"') &&
    substring(1, lastIndex).all { it.code in 33..126 && it != '"' }

// Reuse only bytes of the same representation. If-Range requires a strong validator.
internal class AudioTransfer(private val client: OkHttpClient, private val part: File) {
    private val validator = File(part.path + ".etag")
    fun discard() { part.delete(); validator.delete() }

    suspend fun copy(
        source: AudioSource, stats: DownloadStats,
        progress: (bytes: Long, total: Long, rate: Long) -> Unit
    ) {
        val prefix = "${source.itag}:${source.size}:"
        val tag = disk { validator.takeIf { it.isFile && it.length() in 1..512 }?.readText() }
            ?.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.takeIf { it.strongTag() }
        val saved = part.length()
        val resume = saved > 0 && tag != null && (source.size <= 0 || saved < source.size)
        val request = Request.Builder().url(source.url)
            .header("User-Agent", PipeDownloader.USER_AGENT).header("Accept-Encoding", "identity")
        if (resume) request.header("Range", "bytes=$saved-").header("If-Range", requireNotNull(tag))
        val call = client.newCall(request.build())
        val start = nowMs()
        coroutineScope {
            val cancel = launch(start = CoroutineStart.UNDISPATCHED) {
                try { awaitCancellation() } finally { call.cancel() }
            }
            try {
                call.execute().use { response ->
                    stats.httpCode = response.code
                    if (response.code == 416 && resume) {
                        // Keep the file until a replacement response has passed validation.
                        validator.delete()
                        throw DownloadFailure("Integridade • intervalo recusado (HTTP 416)", true)
                    }
                    val partial = response.code == 206
                    if (!partial && response.code != 200) throw httpFailure(response.code)
                    val body = response.body ?: throw DownloadFailure("Servidor • resposta vazia", true)
                    val mime = body.contentType()
                    if (mime?.type == "text" || mime?.subtype == "json" ||
                        response.header("Content-Encoding")?.equals("identity", true) == false)
                        throw DownloadFailure("Servidor • resposta incompatível com áudio")
                    val etag = response.header("ETag")?.takeIf { it.strongTag() }
                    val offset = if (partial && resume) saved else 0L
                    val length = body.contentLength()
                    var expected = source.size.takeIf { it > 0 } ?: length
                    if (partial) {
                        val range = response.header("Content-Range")?.let { rangePattern.matchEntire(it)?.groupValues }
                        val from = range?.get(1)?.toLongOrNull()
                        val end = range?.get(2)?.toLongOrNull()
                        val total = range?.get(3)?.toLongOrNull()
                        if (from != offset || end == null || total == null || end < offset || end >= total ||
                            (length >= 0 && length != end - offset + 1) || (resume && tag != etag)) {
                            validator.delete()
                            throw DownloadFailure("Integridade • intervalo ou identificador incompatível", resume)
                        }
                        expected = total
                    }
                    stats.expected = expected
                    stats.offset = offset
                    if (expected == 0L || (source.size > 0 && source.size != expected) ||
                        (!partial && length >= 0 && expected != length)) {
                        throw DownloadFailure("Integridade • tamanho divergente do catálogo", true)
                    }
                    val input = body.byteStream()
                    val buffer = ByteArray(64 * 1024)
                    // A timeout or error before the first byte must not truncate an existing partial.
                    var n = input.read(buffer)
                    if (n < 0) throw DownloadFailure("Integridade • áudio vazio", true)
                    stats.firstByteMs = nowMs() - start
                    ensureActive()
                    if (offset == 0L) disk {
                        if (validator.exists() && !validator.delete()) throw IOException()
                        FileOutputStream(part).close()
                        if (etag != null) validator.writeText(prefix + etag)
                    }
                    var bytes = offset
                    var last = nowMs()
                    var previous = bytes
                    progress(bytes, expected, 0)
                    val output = disk { FileOutputStream(part, true).buffered(buffer.size) }
                    try {
                        while (n >= 0) {
                            ensureActive()
                            if (expected > 0 && bytes + n > expected)
                                throw DownloadFailure("Integridade • áudio maior que o esperado")
                            val tick = System.nanoTime()
                            disk { output.write(buffer, 0, n) }
                            stats.writeNs += System.nanoTime() - tick
                            bytes += n
                            stats.written += n
                            val now = nowMs()
                            if (now - last >= 750) {
                                progress(bytes, expected, (bytes - previous) * 1000 / (now - last))
                                last = now
                                previous = bytes
                            }
                            n = input.read(buffer)
                        }
                    } finally {
                        val tick = System.nanoTime()
                        disk { output.close() }
                        stats.writeNs += System.nanoTime() - tick
                    }
                    if (expected > 0 && expected != bytes)
                        throw DownloadFailure("Integridade • áudio incompleto ($bytes de $expected bytes)", true)
                    progress(bytes, expected, 0)
                }
            } catch (e: IOException) {
                // OkHttp unblocks a cancelled read by closing its socket.
                ensureActive()
                throw e
            } finally {
                stats.transferMs = (nowMs() - start - stats.firstByteMs).coerceAtLeast(0)
                cancel.cancel()
            }
        }
    }
}
