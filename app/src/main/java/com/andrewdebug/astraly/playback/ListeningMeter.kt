package com.andrewdebug.astraly.playback

import android.os.SystemClock
import androidx.media3.common.Player
import com.andrewdebug.astraly.Astraly
import com.andrewdebug.astraly.data.*
import java.io.File
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// One listener on the service player. Only immutable batches cross to the SQLite writer.
internal class ListeningMeter(private val app: Astraly) : Player.Listener {
    private var player: Player? = null
    private var enabled: Boolean? = null
    private var entry: QueueEntry? = null
    private var running = false
    private var position = 0L
    private var elapsed = 0L
    private var speed = 1f
    private var heard = false
    private var seekPending = false
    var currentId: String? = null
        private set
    private val pending = mutableListOf<ListeningSlice>()
    private val writes = Channel<ListeningBatch?>(Channel.UNLIMITED)

    init {
        app.scope.launch {
            app.store.statisticsEnabled.collect { on ->
                if (enabled == true) {
                    checkpoint()
                    reset()
                }
                enabled = on
                if (!on) reset()
                player?.let { anchor(it) }
            }
        }
        app.scope.launch {
            val stats = app.store.events.stats
            for (batch in writes) {
                try {
                    if (batch != null) stats.write(batch)
                    else {
                        stats.clear(app.store.events.pendingHistory(app.store))
                        withContext(Dispatchers.IO) { File(app.cacheDir, "recap/resumo.png").delete() }
                        app.messages.tryEmit("Estatísticas apagadas")
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { app.messages.tryEmit("Falha ao atualizar as estatísticas") }
            }
        }
    }

    fun attach(value: Player) {
        player = value
        value.addListener(this)
        anchor(value)
    }

    fun restore(id: String?) {
        if (enabled != false && id != null) {
            currentId = id
            heard = true
        }
    }

    fun detach(completed: Boolean = false) {
        if (completed) {
            player?.let { sample(it.currentPosition) }
            flush(ListenEnd.COMPLETE)
        } else checkpoint()
        player?.removeListener(this)
        player = null
        entry = null
        reset()
    }

    fun clear() {
        reset()
        player?.let { anchor(it) }
        // A barrier in the same queue prevents late writes from resurrecting cleared rows.
        writes.trySend(null)
    }

    private fun reset() {
        pending.clear()
        seekPending = false
        running = false
        currentId = null
        heard = false
    }

    private fun anchor(p: Player) {
        entry = p.currentMediaItem?.entry
        running = enabled == true && p.isPlaying && entry != null
        position = p.currentPosition
        elapsed = SystemClock.elapsedRealtime()
        speed = p.playbackParameters.speed
        if (running && currentId == null) currentId = UUID.randomUUID().toString()
    }

    private fun sample(end: Long) {
        if (!running) return
        val wall = SystemClock.elapsedRealtime() - elapsed
        val ms = minOf(wall, ((end - position) / speed.toDouble()).toLong())
        if (ms <= 0) return
        val info = entry?.details
        val origin = when {
            info == null -> AudioOrigin.UNKNOWN
            info.itag == null -> AudioOrigin.FILE
            else -> AudioOrigin.STREAM
        }
        heard = true
        seekPending = false
        pending += ListeningSlice(System.currentTimeMillis() - ms, ms, origin)
    }

    private fun flush(end: ListenEnd = ListenEnd.OPEN) {
        val id = currentId ?: return
        val song = entry?.track ?: return
        if (heard && (pending.isNotEmpty() || end != ListenEnd.OPEN)) {
            writes.trySend(ListeningBatch(id, song, pending.toList(), end, ZoneId.systemDefault()))
            pending.clear()
        }
    }

    fun checkpoint() {
        val p = player ?: return
        sample(p.currentPosition)
        flush()
        anchor(p)
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        // Never integrate across a seek, even when it lands on the same item.
        sample(oldPosition.positionMs)
        val next = newPosition.mediaItem?.entry
        val auto = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION
        if (auto || entry !== next) {
            flush(when {
                auto -> if (seekPending) ListenEnd.SKIP else ListenEnd.COMPLETE
                next != null && (reason == Player.DISCONTINUITY_REASON_SEEK ||
                    running && reason == Player.DISCONTINUITY_REASON_REMOVE) -> ListenEnd.SKIP
                else -> ListenEnd.OPEN
            })
            reset()
        }
        // Seeking directly to the end must not count as a natural completion.
        if (reason == Player.DISCONTINUITY_REASON_SEEK) seekPending = true
        entry = next
        position = newPosition.positionMs
        elapsed = SystemClock.elapsedRealtime()
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (this.player !== player || events.size() == 1 && events.contains(Player.EVENT_VOLUME_CHANGED)) return
        if (entry !== player.currentMediaItem?.entry) {
            flush()
            reset()
        } else {
            sample(player.currentPosition)
            if (player.playbackState == Player.STATE_ENDED) {
                flush(if (seekPending) ListenEnd.SKIP else ListenEnd.COMPLETE)
                reset()
            } else if (!player.isPlaying) flush()
        }
        anchor(player)
    }
}
