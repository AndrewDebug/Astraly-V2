package com.andrewdebug.astraly.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import com.andrewdebug.astraly.Astraly
import com.andrewdebug.astraly.data.Artwork
import com.andrewdebug.astraly.data.Track
import java.io.IOException
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class QueueItem(val index: Int, val track: Track)

data class PlaybackState(
    val current: Track? = null,
    val upcoming: List<QueueItem> = emptyList(),
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val duration: Long = 0,
    val audioLabel: String? = null,
    val failed: Boolean = false,
    val hasNext: Boolean = false,
)

internal data class AudioDetails(val bytes: Long, val nominalKbps: Int = 0)

// Each queue entry has its own loader, including repeats of the same video and preloaded tracks.
internal class QueueEntry(val track: Track) {
    @Volatile var details: AudioDetails? = null
    @Volatile var active: StreamAttempts? = null
    @Volatile var retry: StreamAttempts? = null
}

internal val MediaItem.entry get() = localConfiguration?.tag as? QueueEntry

// The in-process UI and MediaSession both control the service's single main-thread player.
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Playback(private val app: Astraly) : Player.Listener {
    private var player: ExoPlayer? = null
    private var pendingPlay: (() -> Unit)? = null
    private var timer: Job? = null
    private var continuation: Job? = null
    private var lastPlayed: QueueEntry? = null
    private val mutableState = MutableStateFlow(PlaybackState())
    val state = mutableState.asStateFlow()
    val position = flow {
        while (true) {
            emit(player?.currentPosition?.coerceAtLeast(0) ?: 0L)
            delay(350)
        }
    }

    private fun Track.mediaItem(): MediaItem {
        val artwork = app.offline.covers.value[id] ?: Artwork.candidates(cover, id).first()
        return MediaItem.Builder()
            .setMediaId(id)
            .setUri("astraly://track/$id")
            .setTag(QueueEntry(this))
            .setMediaMetadata(
                MediaMetadata.Builder().setTitle(title).setArtist(artist)
                    .setArtworkUri(Uri.parse(artwork)).build()
            ).build()
    }

    private fun ExoPlayer.audioLabel(details: AudioDetails?): String? {
        val group = currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
            ?: return null
        val index = (0 until group.length).firstOrNull { group.isTrackSelected(it) } ?: return null
        val format = group.getTrackFormat(index)
        val codec = when (format.sampleMimeType) {
            MimeTypes.AUDIO_OPUS -> "OPUS"
            MimeTypes.AUDIO_AAC -> "M4A"
            MimeTypes.AUDIO_VORBIS -> "VORBIS"
            else -> return null
        }
        // WebM often lacks bitrate metadata. Use the actual file size and duration for VBR.
        val kbps = when {
            format.averageBitrate > 0 -> (format.averageBitrate / 1000.0).roundToInt()
            details != null && details.bytes > 0 && duration > 0 -> (details.bytes * 8.0 / duration).roundToInt()
            else -> details?.nominalKbps ?: 0
        }
        return if (kbps > 0) "$codec · $kbps kbps" else codec
    }

    fun attach(exo: ExoPlayer) {
        player = exo
        exo.addListener(this)
        pendingPlay?.invoke()
        pendingPlay = null
        timer = app.scope.launch {
            app.settings.map { it.sleepUntil }.distinctUntilChanged().collectLatest { deadline ->
                if (deadline == 0L) return@collectLatest
                delay((deadline - System.currentTimeMillis()).coerceAtLeast(0))
                continuation?.cancel()
                exo.pause()
                persist { app.store.sleepUntil(0) }
            }
        }
    }

    fun detach() {
        timer?.cancel()
        continuation?.cancel()
        player?.removeListener(this)
        player = null
        lastPlayed = null
        mutableState.value = PlaybackState()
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
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) lastPlayed = null
    }

    override fun onEvents(player: Player, events: Player.Events) {
        val exo = this.player ?: return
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
            mutableState.value = mutableState.value.copy(buffering = true, failed = false, audioLabel = null)
            exo.prepare()
            return
        }
        val ended = exo.playbackState == Player.STATE_ENDED
        mutableState.value = PlaybackState(
            current = current,
            upcoming = exo.upcomingIndices().mapNotNull { i -> exo.getMediaItemAt(i).entry?.let { QueueItem(i, it.track) } },
            playing = exo.playWhenReady && !ended && exo.playbackState != Player.STATE_IDLE && exo.playerError == null,
            buffering = exo.playbackState == Player.STATE_BUFFERING,
            shuffle = exo.shuffleModeEnabled,
            repeat = exo.repeatMode,
            duration = exo.duration.takeIf { it > 0 } ?: current?.durationMs ?: 0,
            audioLabel = if (exo.playerError == null) exo.audioLabel(entry?.details) else null,
            failed = exo.playerError != null,
            hasNext = exo.hasNextMediaItem(),
        )
        if (current != null && exo.isPlaying && lastPlayed !== entry) {
            lastPlayed?.active = null
            lastPlayed = entry
            persist { app.store.played(current) }
        }
        if (ended && current != null && exo.playWhenReady && app.settings.value.autoplay &&
            events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) && !exo.hasNextMediaItem()
        ) continueAfter(current, exo)
    }

    private fun continueAfter(track: Track, exo: ExoPlayer) {
        continuation?.cancel()
        continuation = app.scope.launch {
            val seen = (0 until exo.mediaItemCount).map { exo.getMediaItemAt(it).mediaId }.toSet()
            val library = app.store.library.first()
            val local = library.downloads.filterNot { it.id in seen }
            val suggestions = if (library.downloads.any { it.id == track.id } && local.isNotEmpty()) {
                local.shuffled()
            } else {
                try {
                    app.catalog.search(track.artist.ifBlank { track.title }).tracks
                        .filterNot { it.id in seen }
                        .ifEmpty { app.catalog.trending().filterNot { it.id in seen } }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) { local }
            }
            if (exo.playbackState != Player.STATE_ENDED || !exo.playWhenReady ||
                !app.settings.value.autoplay || exo.currentMediaItem?.mediaId != track.id) return@launch
            if (suggestions.isEmpty()) {
                app.messages.tryEmit("Não há mais recomendações disponíveis")
                return@launch
            }
            val start = exo.mediaItemCount
            exo.addMediaItems(suggestions.take(5).map { it.mediaItem() })
            playIndex(start)
        }
    }

    fun playAll(tracks: List<Track>, start: Int = 0) {
        if (start !in tracks.indices) return
        // Cached Home cards can be tapped before the service finishes binding.
        if (player == null) {
            pendingPlay = { playAll(tracks, start) }
            return
        }
        continuation?.cancel()
        withPlayer {
            setMediaItems(tracks.map { it.mediaItem() }, start, 0L)
            if (shuffleModeEnabled) shuffleFrom(start)
            prepare()
            play()
        }
    }

    fun playNow(track: Track) {
        if (state.value.current == null) return playAll(listOf(track))
        val index = (player?.currentMediaItemIndex ?: return) + 1
        enqueue(track, next = true)
        playIndex(index)
    }

    fun enqueue(track: Track, next: Boolean = false) {
        continuation?.cancel()
        withPlayer {
            if (mediaItemCount == 0) {
                setMediaItem(track.mediaItem())
                return@withPlayer
            }
            val index = if (next) currentMediaItemIndex + 1 else mediaItemCount
            val upcoming = upcomingIndices()
            val current = currentMediaItemIndex
            addMediaItem(index, track.mediaItem())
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
        val exo = player
        if (exo == null) app.messages.tryEmit("Conectando ao serviço de áudio. Tente novamente.")
        else exo.action()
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
    fun next() = withPlayer { seekToNextMediaItem() }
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

    fun remove(index: Int) = withPlayer {
        if (index in 0 until mediaItemCount) removeMediaItem(index)
    }

    fun clear() = withPlayer {
        continuation?.cancel()
        pause()
        stop()
        clearMediaItems()
        lastPlayed = null
    }
}
