package com.andrewdebug.astraly.data

import android.content.Context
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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
    val directory = File(app.filesDir, "audio")

    fun file(id: String): File {
        require(MusicCatalog.videoId.matches(id))
        return File(directory, "$id.audio")
    }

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
        val audio = file(id)
        if (audio.exists() && !audio.delete()) throw IOException("Falha ao excluir o arquivo")
        app.store.removeDownload(id)
    }
}

class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app = applicationContext as Astraly

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val track = Json.decodeFromString<Track>(inputData.getString(KEY) ?: return@withContext Result.failure())
        val destination = app.offline.file(track.id)
        app.offline.directory.mkdirs()
        val temp = File(app.offline.directory, "${track.id}.$id.part")
        try {
            if (destination.length() > 0) {
                // A previous process may have stopped between the rename and the metadata write.
                app.store.downloaded(track)
                return@withContext Result.success()
            }
            val source = app.catalog.resolve(track.id, app.store.settings.first().bitrate)
            download(source, temp)
            currentCoroutineContext().ensureActive()
            // Only a complete, validated file may be opened by the player.
            withContext(NonCancellable) {
                if (!temp.renameTo(destination)) throw IOException("Falha ao salvar o áudio")
                app.store.downloaded(track)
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
        }
    }

    private suspend fun download(source: AudioSource, temp: File) {
        val request = Request.Builder().url(source.url).header("User-Agent", source.userAgent).build()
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
