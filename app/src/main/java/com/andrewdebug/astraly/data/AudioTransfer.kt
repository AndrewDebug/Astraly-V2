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
import okhttp3.Response
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException

internal data class DownloadStats(
    var resolutionMs: Long = 0, var firstByteMs: Long = 0, var transferMs: Long = 0,
    var written: Long = 0, var writeNs: Long = 0, var metadataMs: Long = 0,
    var httpCode: Int = 0, var offset: Long = 0, var expected: Long = -1,
    var phase: String = "Preparação do armazenamento",
    var format: String? = null, var requestedOffset: Long? = null,
    var expiryPassed: Boolean? = null, var rangeEnd: Long = -1,
    var chunks: Int = 0, var fallback: String = "", var previousPayload: String? = null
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
        if (fallback.isNotEmpty()) appendLine("Alternativas • $fallback")
        if (requestedOffset != null) {
            appendLine("Blocos concluídos • $chunks")
            appendLine("Intervalo solicitado • $requestedOffset–$rangeEnd")
        }
        val mode = when {
            requestedOffset == null -> "não iniciada"
            offset > 0 -> "retomada a partir do byte $offset"
            else -> "inicial a partir do byte 0"
        }
        appendLine("Requisição • $mode")
        appendLine("Parcial salvo • $saved" + (if (total > 0) " de $total" else "") + " bytes")
        append(metrics())
        previousPayload?.let { append("\n\nÚltima alternativa com dados\n$it") }
    }

    fun summary() = "resolve=${resolutionMs}ms firstByte=${firstByteMs}ms transfer=${transferMs}ms " +
        "http=$httpCode offset=$offset blocks=$chunks bytes=$written expected=$expected " +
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
private const val BLOCK_BYTES = 512L * 1024

internal class AudioTransfer(private val client: OkHttpClient, private val part: File) {
    private val stamp = File(part.path + ".stream")
    private val legacy = File(part.path + ".etag")
    fun discard() { part.delete(); stamp.delete(); legacy.delete() }

    // The partial filename already binds the recording and ticket. Bind the bytes to
    // a representation as well, independently of its short-lived download URL.
    private fun identity(source: AudioSource) =
        "${source.itag}:${source.extension}:${source.revision}:${source.audioTrackId.orEmpty()}:"

    private fun savedTotal(source: AudioSource): Long? = disk {
        val saved = part.length()
        if (saved == 0L) return@disk null
        val total = when {
            stamp.isFile && stamp.length() in 1..512 -> {
                val prefix = identity(source)
                val value = stamp.readText()
                if (!value.startsWith(prefix)) return@disk null
                value.removePrefix(prefix).toLongOrNull() ?: return@disk null
            }
            legacy.isFile && legacy.length() in 1..512 && source.size > 0 &&
                legacy.readText().startsWith("${source.itag}:${source.size}:") -> source.size
            else -> return@disk null
        }
        if (source.size > 0 && total > 0 && source.size != total) return@disk null
        val expected = source.size.takeIf { it > 0 } ?: total
        expected.takeIf { it <= 0 || saved <= it }
    }

    fun canResume(source: AudioSource) = savedTotal(source) != null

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
        val savedTotal = savedTotal(source)
        var position = if (savedTotal != null) part.length() else 0L
        stats.offset = position
        stats.expected = savedTotal ?: source.size
        progress(position, stats.expected, 0)
        if (position > 0 && position == stats.expected) return

        val buffer = ByteArray(64 * 1024)
        val start = nowMs()
        var last = start
        var previous = position
        try {
            do {
                currentCoroutineContext().ensureActive()
                val limit = if (stats.expected > 0) minOf(BLOCK_BYTES, stats.expected - position) else BLOCK_BYTES
                val end = position + limit - 1
                stats.phase = "Preparação da requisição"
                stats.requestedOffset = position
                stats.rangeEnd = end
                stats.httpCode = 0
                val request = Request.Builder().url(source.url)
                    .header("User-Agent", PipeDownloader.USER_AGENT)
                    .header("Accept-Encoding", "identity")
                    .header("Range", "bytes=$position-$end").build()
                val call = client.newCall(request)
                coroutineScope {
                    val cancel = launch(start = CoroutineStart.UNDISPATCHED) {
                        try { awaitCancellation() } finally { call.cancel() }
                    }
                    try {
                        stats.phase = "Conexão e espera da resposta HTTP"
                        call.execute().use { response ->
                            position = writeBlock(response, source, stats, buffer, start, position, end) { bytes ->
                                val now = nowMs()
                                if (now - last >= 750) {
                                    progress(bytes, stats.expected, (bytes - previous) * 1000 / (now - last))
                                    last = now
                                    previous = bytes
                                }
                            }
                            stats.chunks++
                        }
                    } catch (e: IOException) {
                        ensureActive()
                        throw e
                    } finally {
                        cancel.cancel()
                    }
                }
            } while (position < stats.expected)
            progress(position, stats.expected, 0)
        } finally {
            if (stats.written > 0L) stats.transferMs = (nowMs() - start - stats.firstByteMs).coerceAtLeast(0)
        }
    }

    private suspend fun writeBlock(
        response: Response, source: AudioSource, stats: DownloadStats, buffer: ByteArray,
        start: Long, from: Long, end: Long, onBytes: (Long) -> Unit
    ): Long {
        val context = currentCoroutineContext()
        var position = from
        val blockEnd = validate(response, stats, position, end)
        val input = requireNotNull(response.body).byteStream()
        stats.phase = "Espera do primeiro byte"
        var n = input.read(buffer)
        if (n < 0) throw DownloadFailure("Integridade • bloco vazio", true)
        if (stats.written == 0L) stats.firstByteMs = nowMs() - start
        context.ensureActive()
        stats.phase = "Abertura do arquivo parcial"
        disk {
            if (position == 0L) {
                // Only replace a different format once its replacement has data.
                if (legacy.exists() && !legacy.delete()) throw IOException()
                FileOutputStream(part).close()
                stamp.writeText(identity(source) + stats.expected)
            } else if (part.length() != position) {
                throw DownloadFailure("Integridade • arquivo parcial alterado")
            }
        }
        val output = disk { FileOutputStream(part, true).buffered(buffer.size) }
        try {
            while (n >= 0) {
                context.ensureActive()
                stats.phase = "Validação do tamanho"
                if (blockEnd >= 0 && n > blockEnd - position)
                    throw DownloadFailure("Integridade • bloco maior que o esperado")
                stats.phase = "Gravação do áudio"
                val tick = System.nanoTime()
                disk { output.write(buffer, 0, n) }
                stats.writeNs += System.nanoTime() - tick
                position += n
                stats.written += n
                onBytes(position)
                stats.phase = "Leitura do áudio"
                n = input.read(buffer)
            }
        } finally {
            val previousPhase = stats.phase
            stats.phase = "Fechamento do arquivo"
            disk { output.close() }
            stats.phase = previousPhase
        }
        stats.phase = "Validação do bloco"
        if ((blockEnd >= 0 && position != blockEnd) || part.length() != position)
            throw DownloadFailure("Integridade • bloco incompleto", true)
        return position
    }

    // Return the exclusive end of this response. Never append a full 200 to a partial.
    private fun validate(response: Response, stats: DownloadStats, start: Long, end: Long): Long {
        stats.phase = "Resposta HTTP do áudio"
        stats.httpCode = response.code
        if (response.code == 403) {
            stats.expiryPassed = response.request.url.queryParameter("expire")?.toLongOrNull()
                ?.takeIf { it in 1_000_000_000L..9_999_999_999L }
                ?.let { it <= response.sentRequestAtMillis / 1000 }
        }
        if (response.code == 416) throw DownloadFailure("Integridade • intervalo recusado (HTTP 416)")
        if (response.code != 206 && response.code != 200) throw httpFailure(response.code)
        stats.phase = "Validação da resposta de áudio"
        val body = response.body ?: throw DownloadFailure("Servidor • resposta vazia", true)
        val mime = body.contentType()
        if (mime?.type == "text" || mime?.subtype == "json" ||
            response.header("Content-Encoding")?.equals("identity", true) == false)
            throw DownloadFailure("Servidor • resposta incompatível com áudio")
        val length = body.contentLength()
        if (response.code == 200) {
            if (start != 0L || response.header("Content-Range") != null)
                throw DownloadFailure("Servidor • intervalo ignorado (HTTP 200)")
            if (stats.expected <= 0) stats.expected = length
            if (length >= 0 && stats.expected != length)
                throw DownloadFailure("Integridade • tamanho divergente do catálogo", true)
            return stats.expected
        }
        val range = response.header("Content-Range")?.let { rangePattern.matchEntire(it)?.groupValues }
        val from = range?.get(1)?.toLongOrNull()
        val to = range?.get(2)?.toLongOrNull()
        val total = range?.get(3)?.toLongOrNull()
        if (from != start || to == null || total == null || to !in start..end || to >= total ||
            (length >= 0 && length != to - start + 1) || (stats.expected > 0 && stats.expected != total))
            throw DownloadFailure("Integridade • intervalo ou tamanho incompatível", true)
        stats.expected = total
        return to + 1
    }
}
