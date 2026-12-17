package com.andrewdebug.astraly.playback

import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.andrewdebug.astraly.Astraly
import com.andrewdebug.astraly.data.AudioQuality
import com.andrewdebug.astraly.data.AudioSource
import com.andrewdebug.astraly.data.MusicCatalog
import java.io.IOException
import java.io.InterruptedIOException

// One initial extraction, one renewal, then each remaining itag once, in catalog order.
internal class StreamAttempts(private val quality: AudioQuality) {
    var initialItag: Int? = null
        private set
    private var extractions = 0
    private val remaining = ArrayDeque<AudioSource>()
    val hasNext get() = extractions < 2 || remaining.isNotEmpty()

    fun next(catalog: MusicCatalog, id: String): AudioSource {
        if (extractions < 2) {
            extractions++
            try {
                val fresh = catalog.sources(id, quality)
                if (initialItag == null) initialItag = fresh.firstOrNull()?.itag
                val candidates = (fresh + remaining).distinctBy { it.itag }
                remaining.clear()
                remaining.addAll(candidates)
            } catch (e: Exception) {
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                if (remaining.isEmpty()) throw IOException("Não foi possível obter o áudio", e)
            }
        }
        return remaining.removeFirstOrNull() ?: throw IOException("Sem streams disponíveis")
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class StreamDataSource(
    private val app: Astraly,
    private val upstream: DataSource,
    private val entry: QueueEntry?,
) : DataSource by upstream {
    private var resolved: Uri? = null

    override fun open(dataSpec: DataSpec): Long {
        // A seek reopens the same container: byte offsets never carry over to another encoding.
        resolved?.let { return upstream.open(dataSpec.withUri(it)) }
        val id = dataSpec.uri.lastPathSegment ?: throw IOException("Faixa inválida")
        if (!MusicCatalog.videoId.matches(id)) throw IOException("Faixa inválida")
        val local = app.offline.audio(id)
        if (local != null) {
            entry?.active = null
            entry?.retry = null
            entry?.details = AudioDetails(local.length(), local.extension)
            val uri = Uri.fromFile(local)
            resolved = uri
            return upstream.open(dataSpec.withUri(uri))
        }

        val attempts = entry?.retry ?: StreamAttempts(app.settings.value.quality)
        entry?.retry = null
        entry?.active = null
        entry?.details = null
        while (true) {
            if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
            try {
                val audio = attempts.next(app.catalog, id)
                val uri = Uri.parse(audio.url)
                val length = upstream.open(dataSpec.withUri(uri))
                if (length == 0L) throw IOException("Resposta vazia")
                resolved = uri
                entry?.active = attempts
                val fullSize = audio.size.takeIf { it > 0 }
                    ?: if (length > 0 && dataSpec.length < 0) length + dataSpec.position else -1L
                entry?.details = AudioDetails(fullSize, audio.extension, audio.nominalKbps,
                    audio.itag, attempts.initialItag != audio.itag, audio.reportedBps, audio.sampleRate)
                return length
            } catch (e: IOException) {
                runCatching { upstream.close() }
                if (Thread.currentThread().isInterrupted || !attempts.hasNext) throw e
            }
        }
    }
}
