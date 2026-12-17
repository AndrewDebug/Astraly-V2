package com.andrewdebug.astraly.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import com.andrewdebug.astraly.Astraly
import com.andrewdebug.astraly.data.Artwork
import com.andrewdebug.astraly.data.ListenEnd
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.data.isTidal
import com.andrewdebug.astraly.data.ManifestAccess
import com.andrewdebug.astraly.data.TidalFailure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import com.andrewdebug.astraly.data.RadioSeed
import com.andrewdebug.astraly.data.catalogOrNull
import java.io.IOException
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class QueueItem(val index: Int, val track: Track)

data class PlaybackState(
    val current: Track? = null,
    val upcoming: List<QueueItem> = emptyList(),
    val playing: Boolean = false,
    val advancing: Boolean = false,
    val buffering: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val duration: Long = 0,
    val audioLabel: String? = null,
    val audioInfo: String? = null,
    val failed: Boolean = false,
    val hasNext: Boolean = false,
    val radio: String? = null,
)

internal data class AudioDetails(
    val bytes: Long, val container: String, val nominalKbps: Int = 0, val itag: Int? = null,
    val fallback: Boolean = false, val reportedBps: Int = 0, val sampleRate: Int = 0,
    val tidalRequest: String? = null, val manifestFormat: String? = null
)

// Each queue entry has its own loader, including repeats of the same video and preloaded tracks.
internal class QueueEntry(val track: Track) {
    private var prepared: ManifestAccess? = null
    @Synchronized fun stage(access: ManifestAccess?) { prepared = access }
    @Synchronized fun consume(): ManifestAccess? = prepared.also { prepared = null }
    @Volatile var details: AudioDetails? = null
    @Volatile var active: StreamAttempts? = null
    @Volatile var retry: StreamAttempts? = null
}

internal val MediaItem.entry get() = localConfiguration?.tag as? QueueEntry

// The in-process UI and MediaSession both control the service's single main-thread player.
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Playback(private val app: Astraly) : Player.Listener {
    private var player: ExoPlayer? = null
    private var verifying: Job? = null
    private var pendingPlay: (() -> Unit)? = null
    private var timer: Job? = null
    private var continuation: Job? = null
    private class Station(val seed: RadioSeed, val used: MutableSet<String>, var round: Int = 1)
    private var station: Station? = null
    private var lastPlayed: QueueEntry? = null
    private val mutableState = MutableStateFlow(PlaybackState())
    val state = mutableState.asStateFlow()
    // Read on the main thread only, at the cadence required by the visible lyrics.
    internal val positionMs: Long get() = player?.currentPosition?.coerceAtLeast(0) ?: 0L
    private val positionEvents = MutableStateFlow(0L)
    internal val positionChanges = positionEvents.asStateFlow()
    internal val advancing get() = player?.isPlaying == true

    // Seek and transport events wake both progress indicators, including while paused.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val position = positionChanges.transformLatest {
        emit(positionMs)
        while (advancing) {
            delay(350)
            emit(positionMs)
        }
    }

    internal val compareOriginal = MutableStateFlow(false)
    internal val telemetry = AudioTelemetry()
    internal val echoStatus = MutableStateFlow(EchoStatus())
    private val meter = ListeningMeter(app)
    internal fun clearStatistics() = meter.clear()

    private val snapshots = Channel<SessionSnapshot?>(Channel.CONFLATED)
    private var restoring = false
    private var restoreJob: Job? = null
    private var checkpoint: Job? = null

    init {
        app.scope.launch {
            for (snapshot in snapshots) {
                try { app.writeSession(snapshot) } catch (_: IOException) {
                    app.messages.tryEmit("Não foi possível salvar a fila")
                }
            }
        }
    }

    private fun ExoPlayer.shuffledIndices(): List<Int> = buildList {
        val timeline = currentTimeline
        var index = timeline.getFirstWindowIndex(true)
        while (index != C.INDEX_UNSET) {
            add(index)
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
        }
    }

    private fun saveSession() {
        val exo = player ?: return
        if (restoring) return
        if (exo.mediaItemCount == 0) {
            snapshots.trySend(null)
            return
        }
        val tracks = (0 until exo.mediaItemCount).map { exo.getMediaItemAt(it).entry?.track ?: return }
        snapshots.trySend(SessionSnapshot(tracks, exo.currentMediaItemIndex,
            if (exo.playbackState == Player.STATE_ENDED) 0 else exo.currentPosition.coerceAtLeast(0),
            exo.repeatMode, exo.shuffleModeEnabled, if (exo.shuffleModeEnabled) exo.shuffledIndices() else emptyList(), meter.currentId))
    }

    private fun restore(exo: ExoPlayer) {
        if (exo.mediaItemCount != 0 || pendingPlay != null) return
        restoring = true
        restoreJob = app.scope.launch {
            val saved = try { app.readSession() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
            if (!restoring || player !== exo) return@launch
            if (exo.mediaItemCount > 0 || exo.playWhenReady || saved == null) {
                restoring = false
                return@launch
            }
            exo.setMediaItems(saved.queue.map { it.mediaItem() }, saved.index, saved.position)
            meter.restore(saved.listenId)
            exo.repeatMode = saved.repeat
            if (saved.shuffle) {
                exo.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(saved.order.toIntArray(), Random.nextLong()))
                exo.shuffleModeEnabled = true
            }
            restoring = false
            // The existing toggle() prepares the player on explicit play only.
        }
    }

    private fun Track.mediaItem(access: ManifestAccess? = null): MediaItem {
        val artwork = app.offline.covers.value[id] ?: Artwork.candidates(cover, id).firstOrNull()
        return MediaItem.Builder()
            .setMediaId(id)
            .setUri("astraly://track/$id")
            .setTag(QueueEntry(this).also { it.stage(access) })
            .setMediaMetadata(
                MediaMetadata.Builder().setTitle(title).setArtist(artist)
                    .setArtworkUri(artwork?.let(Uri::parse)).build()
            ).build()
    }

    fun attach(exo: ExoPlayer) {
        player = exo
        telemetry.publish(exo)
        meter.attach(exo)
        exo.addListener(this)
        restore(exo)
        pendingPlay?.invoke()
        pendingPlay = null
        timer = app.scope.launch {
            app.settings.map { it.sleepUntil }.distinctUntilChanged().collectLatest { deadline ->
                if (deadline == 0L) return@collectLatest
                delay((deadline - System.currentTimeMillis()).coerceAtLeast(0))
                continuation?.cancel()
                player?.pause()
                persist { app.store.sleepUntil(0) }
            }
        }
    }

    // Transfer the same logical session. Keep the radio, timer and existing controller.
    internal fun handoff(next: ExoPlayer, manual: Boolean) {
        player?.removeListener(this)
        continuation?.cancel()
        meter.detach(if (manual) ListenEnd.SKIP else ListenEnd.COMPLETE)
        player = next
        lastPlayed = null
        meter.attach(next)
        next.addListener(this)
        onEvents(next, Player.Events(androidx.media3.common.FlagSet.Builder()
            .add(Player.EVENT_MEDIA_ITEM_TRANSITION).add(Player.EVENT_IS_PLAYING_CHANGED).build()))
    }

    fun detach() {
        verifying?.cancel()
        saveSession()
        meter.detach()
        restoreJob?.cancel()
        restoring = false
        checkpoint?.cancel()
        checkpoint = null
        timer?.cancel()
        continuation?.cancel()
        station = null
        player?.removeListener(this)
        player = null
        telemetry.publish(null)
        lastPlayed = null
        mutableState.value = PlaybackState()
        positionEvents.value++
    }

    private fun persist(action: suspend () -> Unit) {
        app.scope.launch {
            try { action() } catch (_: IOException) { app.messages.tryEmit("Falha ao salvar os dados") }
        }
    }

    private fun ExoPlayer.upcomingIndices(): List<Int> = buildList {
        val timeline = currentTimeline
        if (timeline.isEmpty) return@buildList
        var index = currentMediaItemIndex
        while (true) {
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffleModeEnabled)
            if (index == C.INDEX_UNSET) break
            add(index)
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        continuation?.cancel()
        if (mediaItem == null) station = null
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) lastPlayed = null
    }

    override fun onEvents(player: Player, events: Player.Events) {
        val exo = this.player ?: return
        if (exo !== player || events.size() == 1 && events.contains(Player.EVENT_VOLUME_CHANGED)) return
        telemetry.publish(exo)
        if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
                Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_PLAYBACK_STATE_CHANGED)) positionEvents.value++
        val entry = exo.currentMediaItem?.entry
        val current = entry?.track
        val attempts = entry?.active
        if (entry != null && exo.playerError != null && attempts?.hasNext == true &&
            events.contains(Player.EVENT_PLAYER_ERROR)
        ) {
            // After bytes have reached an extractor, a codec switch needs a fresh media period.
            // prepare() keeps the queue, play/pause intent and position in milliseconds.
            entry.retry = attempts
            entry.active = null
            entry.details = null
            mutableState.value = mutableState.value.copy(buffering = true, advancing = false, failed = false, audioLabel = null, audioInfo = null)
            exo.prepare()
            return
        }
        if (exo.isPlaying && checkpoint == null) {
            checkpoint = app.scope.launch {
                while (isActive) { delay(15_000); meter.checkpoint(); saveSession() }
            }
        } else if (!exo.isPlaying) {
            checkpoint?.cancel()
            checkpoint = null
        }
        if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_PLAY_WHEN_READY_CHANGED,
                Player.EVENT_IS_PLAYING_CHANGED)) saveSession()
        val audio = if (exo.playerError == null) exo.describeSource(entry?.details) else null
        val ended = exo.playbackState == Player.STATE_ENDED
        mutableState.value = PlaybackState(
            current = current,
            upcoming = exo.upcomingIndices().mapNotNull { i -> exo.getMediaItemAt(i).entry?.let { QueueItem(i, it.track) } },
            playing = exo.playWhenReady && !ended && exo.playbackState != Player.STATE_IDLE && exo.playerError == null,
            advancing = exo.isPlaying,
            buffering = exo.playbackState == Player.STATE_BUFFERING,
            shuffle = exo.shuffleModeEnabled,
            repeat = exo.repeatMode,
            duration = exo.duration.takeIf { it > 0 } ?: current?.durationMs ?: 0,
            audioLabel = audio?.first, audioInfo = audio?.second,
            failed = exo.playerError != null,
            hasNext = exo.hasNextMediaItem(),
            radio = station?.seed?.name,
        )
        if (current != null && exo.isPlaying && lastPlayed !== entry) {
            lastPlayed?.active = null
            lastPlayed = entry
            persist { app.store.played(current) }
        }
        val radio = station
        if (entry == null || entry.track.isTidal || !exo.playWhenReady || exo.repeatMode != Player.REPEAT_MODE_OFF || exo.playerError != null) {
            continuation?.cancel()
            return
        }
        val atEnd = ended && !exo.hasNextMediaItem() && events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)
        val replenish = radio != null && exo.isPlaying && mutableState.value.upcoming.size <= 1 &&
            events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)
        if ((replenish || atEnd && (radio != null || app.settings.value.autoplay)) &&
            continuation?.isActive != true) continueAfter(entry, exo, radio)
    }

    private fun continueAfter(entry: QueueEntry, exo: ExoPlayer, radio: Station?) {
        val ids = (0 until exo.mediaItemCount).map { exo.getMediaItemAt(it).mediaId }
        val seed = radio?.seed ?: RadioSeed(entry.track)
        val deadline = app.settings.value.sleepUntil
        continuation = app.scope.launch {
            val suggestions = catalogOrNull {
                val library = app.store.library.first()
                val blocked = ids.toSet() + radio?.used.orEmpty()
                app.discovery.next(seed, library, blocked, radio?.round ?: 0)
            }.orEmpty()
            val settings = app.settings.value
            if (player !== exo || station !== radio || exo.currentMediaItem?.entry !== entry ||
                !exo.playWhenReady || exo.repeatMode != Player.REPEAT_MODE_OFF || exo.playerError != null ||
                (radio == null && !settings.autoplay) ||
                (deadline > 0 && deadline <= System.currentTimeMillis()) ||
                (settings.sleepUntil > 0 && settings.sleepUntil <= System.currentTimeMillis()) ||
                ids.size != exo.mediaItemCount || ids.indices.any { exo.getMediaItemAt(it).mediaId != ids[it] }
            ) return@launch
            val ended = exo.playbackState == Player.STATE_ENDED && !exo.hasNextMediaItem()
            if (!ended && (radio == null || !exo.isPlaying)) return@launch
            if (suggestions.isEmpty()) {
                if (ended) app.messages.tryEmit("Não há mais recomendações disponíveis")
                return@launch
            }
            val start = ids.size
            val order = if (exo.shuffleModeEnabled) exo.shuffledIndices() else null
            radio?.let { station ->
                station.round++
                station.used.addAll(suggestions.map { it.id })
            }
            exo.addMediaItems(suggestions.map { it.mediaItem() })
            if (order != null) {
                val extra = (start until exo.mediaItemCount).shuffled()
                exo.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder((order + extra).toIntArray(), Random.nextLong()))
                if (ended) playIndex(extra.first())
            } else if (ended) playIndex(start)
        }
    }

    // Only the confirmed radio action replaces the queue. Create tagged entries in
    // the service process just like playAll; the connected controller starts playback.
    internal fun startRadio(seed: RadioSeed, tracks: List<Track>, controller: Player) {
        if (tracks.isEmpty()) return
        continuation?.cancel()
        withPlayer {
            station = Station(seed, tracks.mapTo(hashSetOf()) { it.id })
            setMediaItems(tracks.map { it.mediaItem() }, 0, 0L)
            if (shuffleModeEnabled) shuffleFrom(0)
            controller.prepare()
            controller.play()
        }
    }

    internal fun stopRadio() {
        if (station == null) return
        station = null
        continuation?.cancel()
        mutableState.value = mutableState.value.copy(radio = null)
    }

    private fun permitted(track: Track): Boolean {
        if (!track.isTidal) return true
        if (app.tidal.native && app.tidal.connection.value == com.andrewdebug.astraly.data.Connection.CONNECTED) return true
        app.messages.tryEmit("O TIDAL requer uma sessão autorizada para a reprodução integral.")
        return false
    }

    // Reject previews and access errors before touching an existing queue. The signed
    // manifest belongs to this one load and never enters a Track or MediaMetadata.
    private fun verify(track: Track, action: (ManifestAccess?) -> Unit) {
        verifying?.cancel()
        if (!track.isTidal) return action(null)
        val owner = player ?: return
        val original = owner.currentMediaItem?.entry
        val playing = owner.playWhenReady
        verifying = app.scope.launch {
            val grant = try {
                runInterruptible(Dispatchers.IO) { app.tidal.manifest(track.id) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                app.messages.tryEmit((e as? TidalFailure)?.reason ?: "Não foi possível confirmar a faixa no TIDAL.")
                return@launch
            }
            if (owner === player && original === owner.currentMediaItem?.entry &&
                playing == owner.playWhenReady && permitted(track)) {
                verifying = null
                action(grant)
            }
        }
    }

    fun playAll(tracks: List<Track>, start: Int = 0) {
        if (start !in tracks.indices || !permitted(tracks[start])) return
        // Cached Home cards can be tapped before the service finishes binding.
        if (player == null) {
            pendingPlay = { playAll(tracks, start) }
            return
        }
        verify(tracks[start]) { grant ->
            continuation?.cancel()
            station = null
            withPlayer {
                setMediaItems(tracks.mapIndexed { i, track -> track.mediaItem(if (i == start) grant else null) }, start, 0L)
                if (shuffleModeEnabled) shuffleFrom(start)
                prepare()
                play()
            }
        }
    }

    fun playNow(track: Track) {
        if (!permitted(track)) return
        if (state.value.current == null) return playAll(listOf(track))
        verify(track) { grant ->
            val index = (player?.currentMediaItemIndex ?: return@verify) + 1
            insert(track, true, grant)
            playIndex(index)
        }
    }

    fun enqueue(track: Track, next: Boolean = false) {
        if (permitted(track)) insert(track, next, null)
    }

    private fun insert(track: Track, next: Boolean, grant: ManifestAccess?) {
        continuation?.cancel()
        withPlayer {
            if (mediaItemCount == 0) {
                setMediaItem(track.mediaItem())
                return@withPlayer
            }
            val index = if (next) currentMediaItemIndex + 1 else mediaItemCount
            val upcoming = upcomingIndices()
            val current = currentMediaItemIndex
            addMediaItem(index, track.mediaItem(grant))
            if (shuffleModeEnabled) {
                // ExoPlayer otherwise inserts new items at a random point in the shuffle order.
                val rest = upcoming.map { if (it >= index) it + 1 else it }
                val order = listOf(current) + if (next) listOf(index) + rest else rest + index
                val previous = (0 until mediaItemCount).filterNot { it in order }
                setShuffleOrder(ShuffleOrder.DefaultShuffleOrder((previous + order).toIntArray(), Random.nextLong()))
            }
        }
    }

    private fun withPlayer(action: ExoPlayer.() -> Unit) {
        verifying?.cancel()
        verifying = null
        val exo = player
        if (exo == null) app.messages.tryEmit("Conectando ao serviço de áudio. Tente novamente.")
        else {
            if (restoring) { restoring = false; restoreJob?.cancel() }
            exo.action()
        }
    }

    fun playIndex(index: Int) = withPlayer {
        if (index !in 0 until mediaItemCount) return@withPlayer
        seekToDefaultPosition(index)
        prepare()
        play()
    }

    fun toggle() = withPlayer {
        if (state.value.playing) pause() else {
            if (playbackState == Player.STATE_ENDED) seekTo(0)
            if (playbackState == Player.STATE_IDLE) prepare()
            play()
        }
    }

    fun previous() = withPlayer { seekToPrevious() }
    internal var mixNext: (() -> Boolean)? = null
    fun next() = withPlayer {
        if (mixNext?.invoke() != true) seekToNextMediaItem()
    }
    fun seek(ms: Long) = withPlayer { seekTo(ms) }
    fun repeat() = withPlayer { repeatMode = (repeatMode + 1) % 3 }
    private fun ExoPlayer.shuffleFrom(index: Int) {
        val others = (0 until mediaItemCount).filterNot { it == index }.shuffled()
        val order = (listOf(index) + others).toIntArray()
        setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, Random.nextLong()))
    }

    fun shuffle() = withPlayer {
        if (!shuffleModeEnabled && mediaItemCount > 0) shuffleFrom(currentMediaItemIndex)
        shuffleModeEnabled = !shuffleModeEnabled
    }

    // Move windows in the shuffle permutation without touching the current media period.
    internal fun moveShuffled(from: Int, to: Int) = withPlayer {
        if (!shuffleModeEnabled || from == to) return@withPlayer
        val order = shuffledIndices().toMutableList()
        val start = order.indexOf(from)
        val end = order.indexOf(to)
        val current = order.indexOf(currentMediaItemIndex)
        if (start <= current || end <= current) return@withPlayer
        order.add(end, order.removeAt(start))
        setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order.toIntArray(), Random.nextLong()))
    }

    fun remove(index: Int) = withPlayer {
        if (index in 0 until mediaItemCount) removeMediaItem(index)
    }

    fun clear() = withPlayer {
        continuation?.cancel()
        station = null
        pause()
        stop()
        clearMediaItems()
        lastPlayed = null
    }
}
