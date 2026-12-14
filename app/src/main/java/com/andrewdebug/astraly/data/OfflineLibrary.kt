package com.andrewdebug.astraly.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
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
    val bytes: Long = 0, val total: Long = -1,
    val admitted: Boolean = false, val reason: String? = null,
    val attempts: Int = 0, val diagnostic: String? = null,
    val lastPayload: String? = null, val interruption: String? = null
)

enum class DownloadAction { PAUSE, RESUME, CANCEL }

data class Transfer(
    val track: Track, val stage: String = "Na fila", val bytes: Long = 0, val total: Long = -1,
    val rate: Long = 0, val paused: Boolean = false, val failed: Boolean = false,
    val active: Boolean = true, val reason: String? = null, val diagnostic: String? = null
) {
    val percent get() = if (total > 0) (bytes * 100L / total).toInt().coerceIn(0, 100) else -1
}

class OfflineLibrary(private val app: Astraly) {
    private val manager by lazy { WorkManager.getInstance(app) }
    internal val directory = File(app.filesDir, "audio")
    private val extensions = listOf("webm", "opus", "m4a", "audio")
    private val operations = Mutex()
    internal val http = app.http.newBuilder().readTimeout(60, TimeUnit.SECONDS).build()
    internal val coverSlot = Semaphore(1)

    // Also serialize workers admitted by a previous version, or still unwinding after pause.
    private val audioSlot = Mutex()
    private var nextStart = 0L
    internal suspend fun <T> withDownload(block: suspend () -> T): T = audioSlot.withLock {
        delay((nextStart - nowMs()).coerceAtLeast(0))
        try { block() } finally { nextStart = nowMs() + 350L }
    }

    // Locks protect only jobs for the exact same recording, including a rapid pause/resume.
    private class Guard(val mutex: Mutex = Mutex(), var users: Int = 0)
    private val locks = mutableMapOf<String, Guard>()
    internal suspend fun <T> withTrack(id: String, block: suspend () -> T): T {
        val guard = synchronized(locks) { locks.getOrPut(id) { Guard() }.also { it.users++ } }
        return try { guard.mutex.withLock { block() } } finally {
            synchronized(locks) { if (--guard.users == 0) locks.remove(id) }
        }
    }
    private val running = MutableStateFlow<Map<String, Transfer>>(emptyMap())
    private val plans = app.plans
    private val data = plans.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }
    private fun key(id: String) = stringPreferencesKey(PREFIX + id)
    private fun Preferences.ticket(id: String) = this[key(id)]?.let { json.decodeFromString<Ticket>(it) }
    internal suspend fun ticket(id: String) = plans.data.first().ticket(id)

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
                job.reason != null -> "Nova tentativa agendada"
                else -> "Na fila"
            }
            id to (live[id]?.takeUnless { job.paused || job.failed } ?:
                Transfer(job.track, waiting, job.bytes, job.total, paused = job.paused, failed = job.failed,
                    active = false, reason = job.reason, diagnostic = job.diagnostic))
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

    internal val coverRevision = MutableStateFlow(0L)
    val covers = combine(available, coverRevision) { keys, _ ->
        keys.mapNotNull { id ->
            val cover = file(id, "jpg")
            if (cover.isFile) id to Uri.fromFile(cover).toString() else null
        }.toMap()
    }.flowOn(Dispatchers.IO).stateIn(app.scope, SharingStarted.Eagerly, emptyMap())

    fun storageBytes(): Long = directory.listFiles().orEmpty().sumOf { it.length() }

    private fun schedule(job: Ticket, replace: Boolean) {
        val id = job.track.id
        val work = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.SECONDS)
            .addTag(CHANNEL).addTag(PREFIX + id)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf("id" to id, "token" to job.token))
            .build()
        val policy = if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        val operation = runCatching { manager.enqueueUniqueWork(PREFIX + id, policy, work) }
        // Observe scheduling failures outside the admission mutex. A rejected job must
        // release its slot even when WorkManager never calls doWork().
        app.scope.launch(Dispatchers.IO) {
            try {
                operation.getOrThrow().result.await()
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                Log.w("AstralyDownload", "track=$id scheduling=${e.javaClass.simpleName}")
                try {
                    recordAttempt(job.copy(admitted = true), DownloadStats(phase = "Agendamento"),
                        job.attempts, e, DownloadFailure("Agendamento • WorkManager recusou a tarefa"))
                    refill()
                } catch (io: IOException) {
                    Log.w("AstralyDownload", "track=$id storage=${io.javaClass.simpleName}")
                }
            }
        }
    }

    // Each ticket is independent WorkManager work. A failed track cannot cancel its
    // siblings. Scheduling observers run in the application's SupervisorJob scope.
    private suspend fun refillLocked(recover: Boolean = false) {
        val eligible = tickets.first().filterNot { it.paused || it.failed }
        val active = eligible.filter { it.admitted }
        if (recover) active.forEach { schedule(it, replace = false) }
        if (active.isNotEmpty()) return
        val next = eligible.firstOrNull() ?: return
        plans.edit { p -> p[key(next.track.id)] = json.encodeToString(next.copy(admitted = true)) }
        schedule(next, replace = true)
    }

    internal suspend fun refill() = operations.withLock { refillLocked() }

    suspend fun recover() = withContext(Dispatchers.IO) {
        operations.withLock { refillLocked(recover = true) }
    }

    suspend fun enqueue(tracks: List<Track>, album: OfflineAlbum? = null) = withContext(Dispatchers.IO) {
        operations.withLock {
            val quality = app.store.settings.first().quality.kbps
            val saved = app.store.library.first().downloads.mapTo(hashSetOf()) { it.id }
            plans.edit { p ->
                if (album != null) p[stringPreferencesKey("album:" + album.id)] = json.encodeToString(album)
                for (song in tracks.distinctBy { it.id }) {
                    if (song.id in saved && audio(song.id) != null) continue
                    if (p.ticket(song.id) != null) continue
                    val job = Ticket(song, quality, UUID.randomUUID().toString())
                    p[key(song.id)] = json.encodeToString(job)
                }
            }
            refillLocked()
        }
    }

    suspend fun control(id: String, action: DownloadAction) = withContext(Dispatchers.IO) {
        operations.withLock {
            val job = ticket(id) ?: return@withLock
            val live = running.value[id]
            val paused = action == DownloadAction.PAUSE
            if (action == DownloadAction.RESUME && !job.paused && !job.failed) return@withLock
            val next = job.copy(paused = paused, failed = false, admitted = false, reason = null,
                interruption = if (paused) "Pausa solicitada no aplicativo" else job.interruption,
                bytes = part(job).length().takeIf { it > 0 } ?: live?.bytes ?: job.bytes,
                total = live?.total ?: job.total)
            plans.edit { p ->
                if (action == DownloadAction.CANCEL) p.remove(key(id))
                else p[key(id)] = json.encodeToString(next)
            }
            // Never wait for a worker to stop while holding its publication mutex.
            if (paused || action == DownloadAction.CANCEL) manager.cancelUniqueWork(PREFIX + id)
            if (action == DownloadAction.CANCEL) AudioTransfer(http, part(job)).discard()
            refillLocked()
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

    // Keep one bounded snapshot of the last attempt that wrote audio. A later HTTP
    // rejection may leave the same partial on disk while transferring zero bytes.
    internal suspend fun recordAttempt(
        job: Ticket, stats: DownloadStats, attempts: Int, exception: Exception,
        error: DownloadFailure, retry: Boolean = false, stopped: Boolean = false
    ) = operations.withLock {
        val id = job.track.id
        plans.edit { p ->
            if (p.ticket(id) != job) return@edit
            val saved = part(job).length()
            val total = stats.expected.takeIf { it > 0 } ?: job.total
            val payload = when {
                saved == 0L -> null
                stats.written > 0 -> "Tentativa $attempts • ${error.reason}\n${stats.phase}\n${stats.metrics()}"
                saved == job.bytes -> job.lastPayload
                else -> null
            }
            val updated = job.copy(bytes = saved, total = total, attempts = attempts, lastPayload = payload)
            val next = if (stopped) {
                // WorkManager owns rescheduling. Never turn a suspension into a failure.
                updated.copy(interruption = error.reason)
            } else {
                val report = buildString {
                    append(stats.diagnostic(error, exception, attempts, saved, total))
                    job.interruption?.let { append("\nInterrupção anterior • $it") }
                    if (stats.written == 0L && payload != null)
                        append("\n\nÚltima transferência com dados\n$payload")
                }
                updated.copy(failed = !retry, admitted = retry, reason = error.reason, diagnostic = report)
            }
            p[key(id)] = json.encodeToString(next)
        }
    }

    internal fun scheduleCover(track: Track, url: String?) {
        if (file(track.id, "jpg").isFile) return
        val work = OneTimeWorkRequestBuilder<OfflineCoverWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf("id" to track.id, "cover" to url?.takeIf { it.length <= 1800 }))
            .build()
        manager.enqueueUniqueWork("art:" + track.id, ExistingWorkPolicy.KEEP, work)
    }

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        withTrack(id) {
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
        try {
            offline.withDownload {
                offline.withTrack(key) {
                    val job = offline.ticket(key)
                    if (job == null || job.paused || job.failed || !job.admitted ||
                        job.token != inputData.getString("token")) Result.success()
                    else transfer(job)
                }
            }
        } catch (e: IOException) {
            Log.w("AstralyDownload", "track=$key storage=${e.javaClass.simpleName}")
            Result.retry()
        } finally {
            withContext(NonCancellable) {
                try { offline.refill() } catch (e: IOException) {
                    Log.w("AstralyDownload", "queue storage=${e.javaClass.simpleName}")
                }
            }
        }
    }

    private val notificationId = (id.hashCode() and 0x3fffffff) or 0x40000000
    private var foreground = false

    private fun notification(value: Transfer): Notification {
        val launch = PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val label = if (value.percent < 0) value.stage else "${value.stage} • ${value.percent}%"
        return NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download).setOnlyAlertOnce(true).setOngoing(true)
            .setContentIntent(launch).setContentTitle(value.track.title).setContentText(label)
            .setProgress(100, value.percent.coerceAtLeast(0), value.percent < 0).build()
    }

    private suspend fun startForeground(value: Transfer) {
        try {
            notices?.createNotificationChannel(
                NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW)
            )
            val notice = notification(value)
            val info = if (Build.VERSION.SDK_INT >= 29)
                ForegroundInfo(notificationId, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else ForegroundInfo(notificationId, notice)
            setForeground(info)
            foreground = true
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            // Background-start restrictions may still require ordinary WorkManager execution.
            Log.w("AstralyDownload", "foreground=${e.javaClass.simpleName}")
        }
    }

    private fun report(value: Transfer) {
        offline.progress(value.track.id, value)
        try {
            val manager = notices ?: return
            if (manager.areNotificationsEnabled()) manager.notify(notificationId, notification(value))
        } catch (e: RuntimeException) {
            Log.w("AstralyDownload", "notification=${e.javaClass.simpleName}")
        }
    }

    private fun interruptionReason(): String {
        if (Build.VERSION.SDK_INT < 31) return "Cancelamento sem motivo informado"
        return when (val code = stopReason) {
            WorkInfo.STOP_REASON_CONSTRAINT_CONNECTIVITY -> "Conexão indisponível"
            WorkInfo.STOP_REASON_TIMEOUT -> "Tempo limite do WorkManager"
            WorkInfo.STOP_REASON_QUOTA -> "Cota de execução esgotada"
            WorkInfo.STOP_REASON_CANCELLED_BY_APP -> "Cancelamento pelo aplicativo"
            WorkInfo.STOP_REASON_USER -> "Cancelamento pelo usuário"
            WorkInfo.STOP_REASON_BACKGROUND_RESTRICTION -> "Restrição de segundo plano"
            WorkInfo.STOP_REASON_UNKNOWN, WorkInfo.STOP_REASON_NOT_STOPPED -> "Cancelamento sem motivo informado"
            else -> "Interrupção pelo sistema (WorkManager $code)"
        }
    }

    private suspend fun transfer(job: Ticket): Result {
        val track = job.track
        val temp = offline.part(job)
        val audio = AudioTransfer(offline.http, temp)
        var stats = DownloadStats()
        val attempts = maxOf(job.attempts + 1, runAttemptCount + 1)
        var stage = "Preparando"
        var status = "interrompido"
        try {
            val initial = Transfer(track, stage, temp.length(), job.total)
            offline.progress(track.id, initial)
            startForeground(initial)
            if (!offline.directory.isDirectory && !offline.directory.mkdirs() && !offline.directory.isDirectory)
                throw DownloadFailure("Armazenamento • diretório indisponível")

            suspend fun resolve(): List<AudioSource> {
                stage = "Preparando"
                stats.phase = "Resolução da fonte de áudio"
                val start = nowMs()
                return try {
                    runInterruptible {
                        app.catalog.downloadSources(track.id, AudioQuality.fromPreference(job.quality))
                    }
                } finally { stats.resolutionMs += nowMs() - start }
            }

            suspend fun download(): AudioSource {
                var candidates = resolve()
                val denied = mutableSetOf<String>()
                var refreshed = false
                while (true) {
                    currentCoroutineContext().ensureActive()
                    // Prefer an existing compatible partial, even if it belongs to a fallback.
                    val candidate = candidates.firstOrNull(audio::canResume) ?: candidates.first()
                    stage = "Conectando"
                    stats.expected = candidate.size
                    try {
                        audio.copy(candidate, stats) { bytes, total, rate ->
                            stage = when {
                                total > 0 && bytes == total -> "Finalizando"
                                denied.isNotEmpty() -> "Alternativa após 403"
                                stats.offset > 0 -> "Retomando"
                                else -> "Baixando"
                            }
                            val block = if (stage == "Finalizando") "" else " • bloco ${stats.chunks + 1}"
                            report(Transfer(track, "$stage • ${candidate.extension.uppercase()}$block", bytes, total, rate))
                        }
                        return candidate
                    } catch (e: DownloadFailure) {
                        if (stats.httpCode != 403) throw e
                        currentCoroutineContext().ensureActive()
                        denied += candidate.url
                        candidates = candidates.filterNot { it.url in denied }
                        val rejected = "itag ${candidate.itag} (403, bloco ${stats.chunks + 1})"
                        val history = listOf(stats.fallback, rejected).filter { it.isNotEmpty() }.joinToString(" → ")
                        val last = stats
                        val payload = if (last.written > 0) "${last.format}\n${last.metrics()}" else last.previousPayload
                        stats = DownloadStats(resolutionMs = last.resolutionMs, fallback = history,
                            previousPayload = payload)
                        // Renew once when the list is exhausted or a compatible partial can
                        // be saved. Never retry a URL already refused during this execution.
                        if (!refreshed && (candidates.isEmpty() || audio.canResume(candidate))) {
                            refreshed = true
                            report(Transfer(track, "Atualizando fonte • HTTP 403", temp.length(), last.expected))
                            val fresh = try {
                                resolve()
                            } catch (io: IOException) {
                                currentCoroutineContext().ensureActive()
                                if (candidates.isEmpty()) throw io
                                emptyList()
                            }
                            candidates = (fresh + candidates).distinctBy { it.url }.filterNot { it.url in denied }
                        }
                        if (candidates.isEmpty()) {
                            stats = last
                            throw e
                        }
                    }
                }
            }

            val source = if (offline.audio(track.id) == null) download() else null
            currentCoroutineContext().ensureActive()
            stage = "Salvando"
            stats.phase = "Publicação do arquivo"
            val persistStart = nowMs()
            withContext(NonCancellable) {
                offline.publish(job) {
                    if (source != null && !temp.renameTo(offline.file(track.id, source.extension)))
                        throw DownloadFailure("Armazenamento • falha ao salvar o arquivo")
                    stats.phase = "Persistência dos metadados"
                    app.store.downloaded(track.copy(cover = track.cover ?: source?.cover))
                    audio.discard()
                    status = "concluído"
                }
            }
            stats.metadataMs = nowMs() - persistStart
            if (status == "concluído") {
                try { offline.scheduleCover(track, source?.cover) }
                catch (e: RuntimeException) { Log.w("AstralyDownload", "track=${track.id} cover=${e.javaClass.simpleName}") }
            }
            return Result.success()
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                try {
                    offline.recordAttempt(job, stats, attempts, e, DownloadFailure(interruptionReason()), stopped = true)
                } catch (io: IOException) {
                    Log.w("AstralyDownload", "interruption storage=${io.javaClass.simpleName}")
                }
            }
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            val error = failureOf(e, stage)
            val retry = error.retry && runAttemptCount < 2
            status = "${error.reason} cause=${e.javaClass.simpleName} retry=$retry"
            offline.recordAttempt(job, stats, attempts, e, error, retry)
            if (retry) return Result.retry()
            app.messages.tryEmit("${track.title} • ${error.reason}")
            return Result.failure()
        } finally {
            Log.i("AstralyDownload", "track=${track.id} attempt=${runAttemptCount + 1} stage=$stage status=$status ${stats.summary()}")
            offline.progress(track.id, null)
            try { if (!foreground) notices?.cancel(notificationId) }
            catch (e: RuntimeException) { Log.w("AstralyDownload", "notification=${e.javaClass.simpleName}") }
            withContext(NonCancellable) {
                if (offline.ticket(track.id)?.token != job.token) audio.discard()
            }
        }
    }
}

// Artwork has its own lifecycle and never holds an audio slot or changes download success.
class OfflineCoverWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app = applicationContext as Astraly

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val offline = app.offline
        val key = inputData.getString("id") ?: return@withContext Result.failure()
        val cover = offline.file(key, "jpg")
        val temp = File(offline.directory, "$key.$id.cover.part")
        offline.coverSlot.withPermit {
            val start = nowMs()
            try {
                val track = app.store.library.first().downloads.find { it.id == key }
                    ?: return@withPermit Result.success()
                if (!cover.isFile) {
                    val urls = Artwork.candidates(track.cover, key, inputData.getString("cover"))
                    if (downloadCover(urls, temp) != null) {
                        offline.withTrack(key) {
                            if (offline.audio(key) != null && temp.renameTo(cover)) offline.coverRevision.value++
                        }
                    }
                }
                Result.success()
            } catch (e: IOException) {
                Result.failure()
            } finally {
                temp.delete()
                Log.i("AstralyDownload", "track=$key coverMs=${nowMs()-start} saved=${cover.isFile}")
            }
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
