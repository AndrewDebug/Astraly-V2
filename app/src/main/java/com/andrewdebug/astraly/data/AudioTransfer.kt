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
    var httpCode: Int = 0, var offset: Long = 0, var expected: Long = -1,
    var phase: String = "Preparação do armazenamento",
    var format: String? = null, var requestedOffset: Long? = null,
    var expiryPassed: Boolean? = null
) {
    // Persist only app-defined descriptions and measurements, never exception messages,
    // headers, URLs, response bodies or track identifiers.
    fun metrics(): String {
        val average = if (written > 0 && transferMs > 0)
            "%.1f KB/s".format(written * 1000.0 / transferMs / 1024) else "indisponível"
        return "Dados nesta tentativa • $written bytes\nVelocidade média • $average\n" +
            "Tempo de transferência • $transferMs ms"
    }

    fun diagnostic(error: DownloadFailure, exception: Exception, attempts: Int, saved: Long, total: Long) = buildString {
        appendLine(error.reason)
        if (httpCode > 0 && !error.reason.contains("HTTP $httpCode")) appendLine("Resposta HTTP $httpCode")
        if (httpCode == 403) {
            appendLine("O servidor recusou o acesso. O código 403 por si só não identifica a causa.")
            appendLine(when (expiryPassed) {
                true -> "O prazo indicado no link já havia passado pelo relógio do dispositivo."
                false -> "O prazo indicado no link ainda não havia passado pelo relógio do dispositivo."
                null -> "Validade do link desconhecida."
            })
        }
        appendLine("Etapa • $phase")
        appendLine("Exceção • ${(exception.cause ?: exception).javaClass.simpleName}")
        appendLine("Tentativas • $attempts")
        appendLine("Áudio • ${format ?: "formato não selecionado"}")
        val mode = when (val start = requestedOffset) {
            null -> "não iniciada"
            0L -> "inicial, sem intervalo"
            else -> "retomada solicitada a partir do byte $start" +
                if (httpCode == 200) " (servidor respondeu com o arquivo inteiro)" else ""
        }
        appendLine("Requisição • $mode")
        appendLine("Parcial salvo • $saved" + (if (total > 0) " de $total" else "") + " bytes")
        append(metrics())
    }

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
    401 -> DownloadFailure("Autorização • autenticação necessária (HTTP 401)")
    403 -> DownloadFailure("Autorização • acesso recusado (HTTP 403)")
    407 -> DownloadFailure("Autorização • autenticação de proxy necessária (HTTP 407)")
    451 -> DownloadFailure("Acesso • restrição legal (HTTP 451)")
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
        val codec = when (source.itag) {
            249, 250, 251, 600 -> "Opus"
            139, 140, 141, 599 -> "AAC"
            171, 172 -> "Vorbis"
            else -> if (source.extension == "opus") "Opus" else "codec desconhecido"
        }
        val container = when (source.extension) {
            "webm" -> "WebM"
            "m4a" -> "M4A"
            "opus" -> "OPUS"
            else -> "formato desconhecido"
        }
        stats.format = "$codec / $container (itag ${source.itag})"
        stats.phase = "Verificação do arquivo parcial"
        val prefix = "${source.itag}:${source.size}:"
        val tag = disk { validator.takeIf { it.isFile && it.length() in 1..512 }?.readText() }
            ?.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.takeIf { it.strongTag() }
        val saved = part.length()
        val resume = saved > 0 && tag != null && (source.size <= 0 || saved < source.size)
        stats.phase = "Preparação da requisição"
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
                stats.requestedOffset = if (resume) saved else 0L
                stats.phase = "Conexão e espera da resposta HTTP"
                call.execute().use { response ->
                    stats.phase = "Resposta HTTP do áudio"
                    stats.httpCode = response.code
                    if (response.code == 403) {
                        // A hint only. Never retain the URL, parameters or timestamp.
                        stats.expiryPassed = response.request.url.queryParameter("expire")?.toLongOrNull()
                            ?.takeIf { it in 1_000_000_000L..9_999_999_999L }
                            ?.let { it <= response.sentRequestAtMillis / 1000 }
                    }
                    if (response.code == 416 && resume) {
                        // Keep the file until a replacement response has passed validation.
                        validator.delete()
                        throw DownloadFailure("Integridade • intervalo recusado (HTTP 416)", true)
                    }
                    val partial = response.code == 206
                    if (!partial && response.code != 200) throw httpFailure(response.code)
                    stats.phase = "Validação da resposta de áudio"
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
                    stats.phase = "Espera do primeiro byte"
                    var n = input.read(buffer)
                    if (n < 0) throw DownloadFailure("Integridade • áudio vazio", true)
                    stats.firstByteMs = nowMs() - start
                    ensureActive()
                    stats.phase = "Abertura do arquivo parcial"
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
                            stats.phase = "Validação do tamanho"
                            if (expected > 0 && bytes + n > expected)
                                throw DownloadFailure("Integridade • áudio maior que o esperado")
                            val tick = System.nanoTime()
                            stats.phase = "Gravação do áudio"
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
                            stats.phase = "Leitura do áudio"
                            n = input.read(buffer)
                        }
                    } finally {
                        val tick = System.nanoTime()
                        val previousPhase = stats.phase
                        stats.phase = "Fechamento do arquivo"
                        disk { output.close() }
                        stats.phase = previousPhase
                        stats.writeNs += System.nanoTime() - tick
                    }
                    stats.phase = "Validação do tamanho final"
                    if (expected > 0 && expected != bytes)
                        throw DownloadFailure("Integridade • áudio incompleto ($bytes de $expected bytes)", true)
                    progress(bytes, expected, 0)
                }
            } catch (e: IOException) {
                // OkHttp unblocks a cancelled read by closing its socket.
                ensureActive()
                throw e
            } finally {
                stats.transferMs = if (stats.written == 0L) 0L else (nowMs() - start - stats.firstByteMs).coerceAtLeast(0)
                cancel.cancel()
            }
        }
    }
}
