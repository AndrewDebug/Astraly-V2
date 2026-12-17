package com.andrewdebug.astraly.playback

import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import com.andrewdebug.astraly.data.EchoSettings
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@Suppress("DEPRECATION")
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun Player.trackGain(): Double? {
    val audio = currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected } ?: return null
    val index = (0 until audio.length).firstOrNull { audio.isTrackSelected(it) } ?: return null
    val tags = audio.getTrackFormat(index).metadata ?: return null
    for (i in 0 until tags.length()) {
        val raw = when (val tag = tags[i]) {
            is androidx.media3.extractor.metadata.flac.VorbisComment ->
                tag.value.takeIf { tag.key.equals("REPLAYGAIN_TRACK_GAIN", true) }
            is TextInformationFrame -> tag.values.firstOrNull()?.takeIf {
                tag.id == "TXXX" && tag.description.equals("REPLAYGAIN_TRACK_GAIN", true)
            }
            else -> null
        }
        raw?.trim()?.lowercase()?.removeSuffix("db")?.trim()?.toDoubleOrNull()
            ?.takeIf { it in -40.0..40.0 }?.let { return it }
    }
    return null
}

// Only the service player owns the queue and audio focus. The muted standby receives
// one independent item. It inherits the queue at handoff without restarting its decoder.
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class EchoTransitions(
    private val playback: Playback,
    private val create: () -> ExoPlayer,
    private val promote: (ExoPlayer) -> Boolean
) : Player.Listener, Runnable {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var main: ExoPlayer
    private lateinit var effects: EchoEngine
    private var options = EchoSettings()
    private var incoming: ExoPlayer? = null
    private var nextEffects: EchoEngine? = null
    private var candidate: QueueEntry? = null
    private var attempted = false
    private var fading = false
    private var master = 1f
    private var written = 1f
    private var window = 0L

    private var preloadFailed = false

    private fun engine() = EchoEngine { status() }

    fun bind(player: ExoPlayer, engine: EchoEngine = engine()) {
        main = player
        effects = engine
        main.addListener(this)
        update(main, effects)
        status()
    }

    fun configure(value: EchoSettings) {
        val changed = value.crossfade != options.crossfade || !fading && value.seconds != options.seconds
        val preload = value.gapless && !value.crossfade
        if (preload != (options.gapless && !options.crossfade)) setPreload(preload)
        options = value
        if (changed) cancel()
        update(main, effects)
        incoming?.let { player -> nextEffects?.let { update(player, it) } }
        status()
        schedule()
    }

    private fun update(player: ExoPlayer, engine: EchoEngine) {
        val ready = player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING
        val session = if (ready && (options.normalize || options.equalizer)) player.audioSessionId else 0
        val db = if (session > 0 && options.normalize) {
            try { player.trackGain()?.toFloat() } catch (_: RuntimeException) { null }
        } else null
        engine.update(session, options, db)
    }

    private fun setPreload(enabled: Boolean) {
        preloadFailed = try {
            main.preloadConfiguration = if (enabled) ExoPlayer.PreloadConfiguration(3_000_000L)
                else ExoPlayer.PreloadConfiguration.DEFAULT
            false
        } catch (_: RuntimeException) { true }
    }

    private fun status() {
        playback.echoStatus.value = effects.status.copy(overlapping = fading, preloadFailed = preloadFailed)
    }

    private fun cancel(retry: Boolean = true) {
        handler.removeCallbacks(this)
        val other = incoming
        incoming = null
        nextEffects?.release()
        nextEffects = null
        candidate = null
        attempted = !retry
        if (fading) {
            fading = false
            main.volume = master
            status()
        }
        other?.removeListener(this)
        other?.release()
    }

    fun release() {
        main.removeListener(this)
        cancel()
        effects.release()
        if (options.gapless && !options.crossfade) setPreload(false)
        playback.echoStatus.value = EchoStatus()
    }

    override fun onEvents(player: Player, events: Player.Events) {
        val primary = player === main
        if (!primary && player !== incoming) return
        if (events.containsAny(Player.EVENT_TRACKS_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_AUDIO_SESSION_ID, Player.EVENT_PLAYBACK_STATE_CHANGED)) {
            update(if (primary) main else incoming ?: return, if (primary) effects else nextEffects ?: return)
        }
        if (!primary) {
            if (player.playerError != null || player.playbackState == Player.STATE_ENDED ||
                fading && player.playbackState == Player.STATE_BUFFERING) cancel(false)
            return
        }
        if (!options.crossfade) return
        if (events.contains(Player.EVENT_VOLUME_CHANGED) && fading && main.volume != written) {
            master = main.volume
        }
        if (events.size() == 1 && events.contains(Player.EVENT_VOLUME_CHANGED)) return
        if (events.containsAny(Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED) ||
            main.playerError != null || candidate != null && candidate !== nextEntry()) cancel()
        if (!main.isPlaying) {
            if (main.playbackState != Player.STATE_READY || !fading || main.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) cancel()
            else incoming?.pause()
        } else if (fading) incoming?.play()
        status()
        schedule()
    }

    private fun nextEntry(): QueueEntry? {
        val index = main.nextMediaItemIndex
        return if (index == C.INDEX_UNSET) null else main.getMediaItemAt(index).entry
    }

    private fun schedule() {
        handler.removeCallbacks(this)
        if (!options.crossfade) return
        if (main.isPlaying) handler.post(this)
        else if (incoming != null) handler.postDelayed(this, 30_000L)
    }

    override fun run() {
        handler.removeCallbacks(this)
        if (!main.isPlaying || !options.crossfade || main.repeatMode == Player.REPEAT_MODE_ONE ||
            main.duration <= 0 || main.playbackParameters.speed != 1f) return cancel()
        val next = nextEntry() ?: return cancel()
        if (next === main.currentMediaItem?.entry) return cancel()
        val remaining = main.duration - main.currentPosition
        val requested = if (fading) window else options.seconds * 1000L
        if (remaining > requested + 5000L) {
            if (incoming != null) cancel()
            handler.postDelayed(this, remaining - requested - 5000L)
            return
        }
        if (!attempted) {
            attempted = true
            if (remaining <= requested || main.duration <= requested * 2) return
            try {
                val other = create()
                incoming = other
                nextEffects = engine()
                candidate = next
                other.volume = 0f
                other.addListener(this)
                other.setMediaItem(main.getMediaItemAt(main.nextMediaItemIndex).buildUpon()
                    .setTag(QueueEntry(next.track)).build())
                other.prepare()
            } catch (_: RuntimeException) { return cancel(false) }
        }
        val other = incoming ?: return
        if (remaining > requested) {
            handler.postDelayed(this, remaining - requested)
            return
        }
        if (!fading) {
            if (other.playbackState != Player.STATE_READY || other.duration <= requested * 2 ||
                remaining < requested - 350 || candidate !== next) return cancel(false)
            window = remaining
            master = main.volume
            written = master
            fading = true
            other.play()
            status()
        }
        if (!other.isPlaying || candidate !== next || window <= 0) return cancel(false)
        // Equal-power curves with a small center trim. Preserve the user's volume scalar.
        val fraction = (1.0 - remaining.toDouble() / window).coerceIn(0.0, 1.0)
        val scale = master * (1.0 - .15 * sin(PI * fraction))
        written = (scale * cos(PI * fraction / 2)).toFloat()
        main.volume = written
        other.volume = (scale * sin(PI * fraction / 2)).toFloat()
        if (remaining <= 70) handoff(other)
        else handler.postDelayed(this, 25L)
    }

    private fun handoff(other: ExoPlayer) {
        val index = main.nextMediaItemIndex
        val count = main.mediaItemCount
        if (index !in 0 until count || nextEntry() !== candidate || !other.isPlaying) return cancel(false)
        val dsp = nextEffects ?: return cancel(false)
        other.removeListener(this)
        try {
            // No new resolution of the remaining tracks. Only copy the tagged playlist.
            fun copyRange(start: Int, end: Int) = (start until end).map { i ->
                val item = main.getMediaItemAt(i)
                item.buildUpon().setTag(QueueEntry(requireNotNull(item.entry).track)).build()
            }
            if (index > 0) other.addMediaItems(0, copyRange(0, index))
            if (index + 1 < count) other.addMediaItems(copyRange(index + 1, count))
            other.repeatMode = main.repeatMode
            if (main.shuffleModeEnabled) {
                val timeline = main.currentTimeline
                var cursor = timeline.getFirstWindowIndex(true)
                val order = IntArray(count) {
                    val current = cursor
                    cursor = timeline.getNextWindowIndex(current, Player.REPEAT_MODE_OFF, true)
                    current
                }
                other.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, Random.nextLong()))
                other.shuffleModeEnabled = true
            }
            other.volume = master
        } catch (_: RuntimeException) { return cancel(false) }
        main.removeListener(this)
        if (!promote(other)) {
            main.addListener(this)
            return cancel(false)
        }
        incoming = null
        nextEffects = null
        candidate = null
        attempted = false
        fading = false
        effects.release()
        bind(other, dsp)
        schedule()
    }
}
