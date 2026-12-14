package com.andrewdebug.astraly.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.*
import com.andrewdebug.astraly.Astraly
import com.andrewdebug.astraly.MainActivity
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Request

private const val PREFIX = "audio:"
private const val CHANNEL = "offline"
private val Context.plans by preferencesDataStore("offline_plans")
private val json = Json { ignoreUnknownKeys = true }

@Serializable
data class OfflineAlbum(val id: String, val title: String, val tracks: List<Track>)

@Serializable
internal data class Ticket(
    val track: Track, val quality: Int, val token: String,
    val paused: Boolean = false, val failed: Boolean = false,
    val bytes: Long = 0, val total: Long = -1
)

enum class DownloadAction { PAUSE, RESUME, CANCEL }

data class Transfer(
    val track: Track, val stage: String = "Na fila", val bytes: Long = 0, val total: Long = -1,
    val rate: Long = 0, val paused: Boolean = false, val failed: Boolean = false
) {
    val percent get() = if (total > 0) (bytes * 100L / total).toInt().coerceIn(0, 100) else -1
}

class OfflineLibrary(private val app: Astraly) {
    private val manager by lazy { WorkManager.getInstance(app) }
    internal val directory = File(app.filesDir, "audio")
    private val extensions = listOf("webm", "opus", "m4a", "audio")
    private val operations = Mutex()
    internal val slots = Semaphore(2)
    private val locks = Array(16) { Mutex() }
    internal fun lock(id: String) = locks[id.hashCode() and 15]
    private val running = MutableStateFlow<Map<String, Transfer>>(emptyMap())
    private val plans = app.plans
    private val data = plans.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }
    private fun key(id: String) = stringPreferencesKey(PREFIX + id)
    private fun Preferences.ticket(id: String) = this[key(id)]?.let { json.decodeFromString<Ticket>(it) }
    internal suspend fun ticket(id: String) = data.first().ticket(id)

    val albums = data.map { prefs ->
        prefs.asMap().mapNotNull { (key, value) ->
            if (key.name.startsWith("album:")) json.decodeFromString<OfflineAlbum>(value as String) else null
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    private val tickets = data.map { prefs ->
        prefs.asMap().mapNotNull { (key, value) ->
            if (key.name.startsWith(PREFIX)) json.decodeFromString<Ticket>(value as String) else null
        }
    }.flowOn(Dispatchers.Default)

    val transfers = combine(tickets, running) { all, live ->
        all.associate { job ->
            val id = job.track.id
            val waiting = when {
                job.failed -> "Falhou"
                job.paused -> "Pausado"
                else -> "Na fila"
            }
            id to (live[id]?.takeUnless { job.paused || job.failed } ?:
                Transfer(job.track, waiting, job.bytes, job.total, paused = job.paused, failed = job.failed))
        }
    }.flowOn(Dispatchers.Default)

    internal fun progress(id: String, value: Transfer?) {
        running.update { if (value == null) it - id else it + (id to value) }
    }

    internal fun file(id: String, extension: String): File {
        require(MusicCatalog.videoId.matches(id))
        require(extension in extensions || extension == "jpg")
        return File(directory, "$id.$extension")
    }

    internal fun part(ticket: Ticket) = File(directory, "${ticket.track.id}.${ticket.token}.part")

    // Keep reading downloads made before the container extension was recorded.
    fun audio(id: String): File? = extensions.asSequence().map { file(id, it) }
        .firstOrNull { it.isFile && it.length() > 0L }

    private val repairs = MutableStateFlow(0L)
    private val ids = app.store.library.map { library -> library.downloads.map { it.id } }.distinctUntilChanged()
    internal val available = combine(ids, repairs) { keys, _ ->
        keys.filter { MusicCatalog.videoId.matches(it) && audio(it) != null }.toSet()
    }.flowOn(Dispatchers.IO).stateIn(app.scope, SharingStarted.Eagerly, emptySet())

    val covers = available.map { keys ->
        keys.mapNotNull { id ->
            val cover = file(id, "jpg")
            if (cover.isFile) id to Uri.fromFile(cover).toString() else null
        }.toMap()
    }.flowOn(Dispatchers.IO).stateIn(app.scope, SharingStarted.Eagerly, emptyMap())

    fun storageBytes(): Long = directory.listFiles().orEmpty().sumOf { it.length() }

    private fun schedule(job: Ticket, replace: Boolean = false) {
        val id = job.track.id
        val work = OneTimeWorkRequestBuilder<DownloadWorker>()
            .addTag(CHANNEL).addTag(PREFIX + id)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf("id" to id, "token" to job.token))
            .build()
        manager.enqueueUniqueWork(PREFIX + id, if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, work)
    }

    // Repair an interruption between persisting a plan and scheduling its unique jobs.
    suspend fun recover() = withContext(Dispatchers.IO) {
        operations.withLock {
            tickets.first().filterNot { it.paused || it.failed }.forEach { schedule(it) }
        }
    }

    suspend fun enqueue(tracks: List<Track>, album: OfflineAlbum? = null) = withContext(Dispatchers.IO) {
        operations.withLock {
            val quality = app.store.settings.first().quality.kbps
            val saved = app.store.library.first().downloads.mapTo(hashSetOf()) { it.id }
            val jobs = mutableListOf<Ticket>()
            plans.edit { p ->
                if (album != null) p[stringPreferencesKey("album:" + album.id)] = json.encodeToString(album)
                for (song in tracks.distinctBy { it.id }) {
                    if (song.id in saved && audio(song.id) != null) continue
                    if (p.ticket(song.id) != null) continue
                    val job = Ticket(song, quality, UUID.randomUUID().toString())
                    p[key(song.id)] = json.encodeToString(job)
                    jobs += job
                }
            }
            jobs.forEach { schedule(it) }
        }
    }

    suspend fun control(id: String, action: DownloadAction) = withContext(Dispatchers.IO) {
        operations.withLock {
            val job = ticket(id) ?: return@withLock
            val live = running.value[id]
            val paused = action == DownloadAction.PAUSE
            if (action == DownloadAction.RESUME && !job.paused && !job.failed) return@withLock
            val next = job.copy(paused = paused, failed = false, bytes = live?.bytes ?: job.bytes,
                total = live?.total ?: job.total)
            plans.edit { p ->
                if (action == DownloadAction.CANCEL) p.remove(key(id))
                else p[key(id)] = json.encodeToString(next)
            }
            if (paused || action == DownloadAction.CANCEL) {
                try {
                    manager.cancelUniqueWork(PREFIX + id).result.await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw IOException("Falha ao interromper o download", e)
                }
            } else schedule(next, replace = true)
            if (action == DownloadAction.CANCEL) AudioTransfer(app.http, part(job)).discard()
        }
    }

    // Pause/cancel and the final publication must be mutually exclusive.
    internal suspend fun publish(job: Ticket, save: suspend () -> Unit) = operations.withLock {
        if (ticket(job.track.id) == job) {
            val alreadyListed = job.track.id in ids.first()
            save()
            if (alreadyListed) repairs.value++
            plans.edit { it.remove(key(job.track.id)) }
        }
    }

    internal suspend fun fail(job: Ticket) = operations.withLock {
        val id = job.track.id
        plans.edit { p ->
            val current = p.ticket(id) ?: return@edit
            if (current.token != job.token) return@edit
            if (!current.paused) {
                val live = running.value[id]
                p[key(id)] = json.encodeToString(current.copy(failed = true,
                    bytes = live?.bytes ?: current.bytes, total = live?.total ?: current.total))
            }
        }
    }

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        lock(id).withLock {
            for (extension in extensions + "jpg") {
                val file = file(id, extension)
                if (file.exists() && !file.delete()) throw IOException("Falha ao excluir o arquivo")
            }
            app.store.removeDownload(id)
        }
    }
}

class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app = applicationContext as Astraly
    private val offline = app.offline
    private val notices = app.getSystemService(NotificationManager::class.java)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        // Old queued work has no authorization record. Do not start it automatically.
        val key = inputData.getString("id") ?: return@withContext Result.failure()
        offline.lock(key).withLock {
            offline.slots.withPermit {
                val job = offline.ticket(key)
                if (job == null || job.paused || job.failed || job.token != inputData.getString("token"))
                    Result.success()
                else transfer(job)
            }
        }
    }

    private fun report(value: Transfer) {
        offline.progress(value.track.id, value)
        try {
            val manager = notices ?: return
            if (!manager.areNotificationsEnabled()) return
            if (manager.getNotificationChannel(CHANNEL) == null)
                manager.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
            val launch = PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val label = if (value.percent < 0) value.stage else "${value.stage} • ${value.percent}%"
            manager.notify(id.toString(), 1, NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download).setOnlyAlertOnce(true)
                .setContentIntent(launch).setContentTitle(value.track.title).setContentText(label)
                .setProgress(100, value.percent.coerceAtLeast(0), value.percent < 0).build())
        } catch (_: SecurityException) { /* Notifications can be disabled mid-transfer. */ }
    }

    private suspend fun transfer(job: Ticket): Result {
        val track = job.track
        offline.directory.mkdirs()
        val temp = offline.part(job)
        val audio = AudioTransfer(app.http, temp)
        val artwork = File(offline.directory, "${track.id}.$id.cover.part")
        val cover = offline.file(track.id, "jpg")
        val stats = DownloadStats()
        try {
            report(Transfer(track, "Preparando"))
            val start = nowMs()
            val source = if (offline.audio(track.id) == null) {
                runInterruptible { app.catalog.sources(track.id, AudioQuality.fromPreference(job.quality)).first() }
            } else null
            stats.resolutionMs = nowMs() - start
            if (source != null) {
                report(Transfer(track, "Conectando", total = source.size))
                audio.copy(source, stats) { bytes, total, rate ->
                    report(Transfer(track, "Baixando", bytes, total, rate))
                }
            }
            currentCoroutineContext().ensureActive()
            if (offline.ticket(track.id) != job) return Result.success()
            val size = if (source == null) offline.audio(track.id)?.length() ?: throw IOException("Áudio ausente")
                else temp.length()
            val coverStart = nowMs()
            report(Transfer(track, "Salvando capa", size, size))
            val urls = Artwork.candidates(track.cover, track.id, source?.cover)
            val savedCover = if (cover.isFile) null else downloadCover(urls, artwork)
            stats.artworkMs = nowMs() - coverStart
            currentCoroutineContext().ensureActive()
            val persistStart = nowMs()
            withContext(NonCancellable) {
                offline.publish(job) {
                    if (source != null && !temp.renameTo(offline.file(track.id, source.extension)))
                        throw IOException("Falha ao salvar o áudio")
                    val image = savedCover?.takeIf { artwork.renameTo(cover) }
                    app.store.downloaded(track.copy(cover = image ?: track.cover))
                    audio.discard()
                    if (!cover.isFile) app.messages.tryEmit("${track.title} baixada sem capa disponível.")
                }
            }
            stats.metadataMs = nowMs() - persistStart
            return Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            if (e is IOException && runAttemptCount < 2) return Result.retry()
            offline.fail(job)
            app.messages.tryEmit("Falha ao baixar ${track.title}. Tente novamente em Downloads.")
            return Result.failure()
        } finally {
            Log.i("AstralyDownload", stats.summary())
            offline.progress(track.id, null)
            notices?.cancel(id.toString(), 1)
            artwork.delete()
            if (withContext(NonCancellable) { offline.ticket(track.id)?.token != job.token }) audio.discard()
        }
    }

    private suspend fun downloadCover(urls: List<String>, temp: File): String? {
        for (url in urls) {
            currentCoroutineContext().ensureActive()
            if (!url.startsWith("https://")) continue
            try {
                val request = Request.Builder().url(url).build()
                val call = app.http.newCall(request)
                call.timeout().timeout(8, TimeUnit.SECONDS)
                call.execute().use { response ->
                    val body = response.body ?: return@use
                    if (!response.isSuccessful) return@use
                    temp.outputStream().use { body.byteStream().copyTo(it) }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(temp.path, bounds)
                    if (bounds.outWidth > 0 && bounds.outHeight > 0) return url
                }
            } catch (_: IOException) {
                // A missing thumbnail does not discard validated audio.
            }
        }
        return null
    }
}
