package com.andrewdebug.astraly.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.andrewdebug.astraly.Astraly
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Request

private const val GROUP = "offline"
private const val KEY = "track"
private const val PROGRESS = "progress"
private const val PREFIX = "audio:"
private const val TITLE = "title:"

data class Transfer(val title: String, val percent: Int = -1, val failed: Boolean = false)

class OfflineLibrary(private val app: Astraly) {
    private val manager by lazy { WorkManager.getInstance(app) }
    internal val directory = File(app.filesDir, "audio")
    private val extensions = listOf("webm", "opus", "m4a", "audio")

    internal fun file(id: String, extension: String): File {
        require(MusicCatalog.videoId.matches(id))
        require(extension in extensions || extension == "jpg")
        return File(directory, "$id.$extension")
    }

    // Keep reading downloads made before the container extension was recorded.
    fun audio(id: String): File? = extensions.asSequence().map { file(id, it) }
        .firstOrNull { it.isFile && it.length() > 0L }

    val covers = app.store.library.map { library -> library.downloads.map { it.id } }
        .distinctUntilChanged()
        .map { ids ->
            ids.mapNotNull { id ->
                val cover = file(id, "jpg")
                if (cover.isFile) id to Uri.fromFile(cover).toString() else null
            }.toMap()
        }.flowOn(Dispatchers.IO).stateIn(app.scope, SharingStarted.Eagerly, emptyMap())

    fun storageBytes(): Long = directory.listFiles().orEmpty()
        .filter { it.extension in extensions || it.extension == "jpg" }.sumOf { it.length() }

    val transfers = manager.getWorkInfosByTagFlow(GROUP).map { jobs ->
        buildMap {
            for (job in jobs) {
                val tag = job.tags.firstOrNull { it.startsWith(PREFIX) } ?: continue
                val id = tag.removePrefix(PREFIX)
                val title = job.tags.firstOrNull { it.startsWith(TITLE) }?.removePrefix(TITLE) ?: id
                if (!job.state.isFinished) {
                    put(id, Transfer(title, job.progress.getInt(PROGRESS, -1)))
                } else if (job.state == WorkInfo.State.FAILED && id !in this) {
                    put(id, Transfer(title, failed = true))
                }
            }
        }
    }

    fun enqueue(track: Track) {
        val key = PREFIX + track.id
        val work = OneTimeWorkRequestBuilder<DownloadWorker>()
            .addTag(GROUP).addTag(key).addTag(TITLE + track.title)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf(KEY to Json.encodeToString(track)))
            .build()
        manager.enqueueUniqueWork(key, ExistingWorkPolicy.KEEP, work)
    }

    fun cancel(id: String) { manager.cancelUniqueWork(PREFIX + id) }

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        for (extension in extensions + "jpg") {
            val file = file(id, extension)
            if (file.exists() && !file.delete()) throw IOException("Falha ao excluir o arquivo")
        }
        app.store.removeDownload(id)
    }
}

class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app = applicationContext as Astraly

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val track = Json.decodeFromString<Track>(inputData.getString(KEY) ?: return@withContext Result.failure())
        app.offline.directory.mkdirs()
        val temp = File(app.offline.directory, "${track.id}.$id.part")
        val artwork = File(app.offline.directory, "${track.id}.$id.cover.part")
        val cover = app.offline.file(track.id, "jpg")
        try {
            // A retry after a process death can reuse an already validated audio file.
            val existing = app.offline.audio(track.id)
            val source = if (existing == null) {
                app.catalog.sources(track.id, app.store.settings.first().quality).first()
            } else null
            if (source != null) download(source, temp)
            val urls = Artwork.candidates(track.cover, track.id, source?.cover)
            val savedCover = if (cover.isFile) null else downloadCover(urls, artwork)
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) {
                if (source != null && !temp.renameTo(app.offline.file(track.id, source.extension))) {
                    throw IOException("Falha ao salvar o áudio")
                }
                if (savedCover != null && !artwork.renameTo(cover)) throw IOException("Falha ao salvar a capa")
                app.store.downloaded(track.copy(cover = savedCover ?: track.cover))
                if (!cover.isFile) app.messages.tryEmit("${track.title} baixada sem capa disponível.")
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is IOException && runAttemptCount < 2) Result.retry()
            else {
                app.messages.tryEmit("Falha ao baixar ${track.title}. Toque para tentar novamente.")
                Result.failure()
            }
        } finally {
            temp.delete()
            artwork.delete()
        }
    }

    private suspend fun downloadCover(urls: List<String>, temp: File): String? {
        for (url in urls) {
            currentCoroutineContext().ensureActive()
            if (!url.startsWith("https://")) continue
            try {
                val request = Request.Builder().url(url).build()
                app.http.newCall(request).execute().use { response ->
                    val body = response.body ?: return@use
                    if (!response.isSuccessful) return@use
                    temp.outputStream().use { body.byteStream().copyTo(it) }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(temp.path, bounds)
                    if (bounds.outWidth > 0 && bounds.outHeight > 0) return url
                }
            } catch (_: IOException) {
                // Try the next resolution; a missing thumbnail must not discard valid audio.
            }
        }
        return null
    }

    private suspend fun download(source: AudioSource, temp: File) {
        val request = Request.Builder().url(source.url).header("User-Agent", PipeDownloader.USER_AGENT).build()
        app.http.newCall(request).execute().use { response ->
            val body = response.body ?: throw IOException("Resposta vazia")
            if (!response.isSuccessful || body.contentType()?.type == "text") {
                throw IOException("Áudio indisponível (${response.code})")
            }
            val expected = source.size.takeIf { it > 0 } ?: body.contentLength()
            var bytes = 0L
            var lastProgress = -1
            val buffer = ByteArray(64 * 1024)
            val input = body.byteStream()
            temp.outputStream().buffered().use { out ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count == -1) break
                    out.write(buffer, 0, count)
                    bytes += count
                    if (expected > 0) {
                        val progress = (100L * bytes / expected).toInt().coerceAtMost(100)
                        if (progress != lastProgress) {
                            setProgress(workDataOf(PROGRESS to progress))
                            lastProgress = progress
                        }
                    }
                }
            }
            if (bytes == 0L || (expected > 0 && expected != bytes)) throw IOException("Áudio incompleto")
        }
    }
}
