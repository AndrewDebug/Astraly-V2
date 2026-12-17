package com.andrewdebug.astraly.playback

import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import com.andrewdebug.astraly.data.EchoSettings
import com.andrewdebug.astraly.data.FadeCurve
import com.andrewdebug.astraly.data.LevelSource
import kotlin.random.Random

@Suppress("DEPRECATION")
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun Player.replayGain(source: LevelSource): ReplayGain? {
    val audio = currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected } ?: return null
    val index = (0 until audio.length).firstOrNull { audio.isTrackSelected(it) } ?: return null
    val tags = audio.getTrackFormat(index).metadata ?: return null
    var track: ReplayGain? = null
    for (i in 0 until tags.length()) {
        val (key, raw) = when (val tag = tags[i]) {
            is androidx.media3.extractor.metadata.flac.VorbisComment -> tag.key to tag.value
            is TextInformationFrame -> if (tag.id == "TXXX")
                tag.description to tag.values.firstOrNull() else continue
            else -> continue
        }
        val album = key.equals("REPLAYGAIN_ALBUM_GAIN", true)
        if (album && source != LevelSource.ALBUM || !album && !key.equals("REPLAYGAIN_TRACK_GAIN", true)) continue
        val db = raw?.trim()?.lowercase()?.removeSuffix("db")?.trim()?.toFloatOrNull()
            ?.takeIf { it in -40f..40f } ?: continue
        if (album) return ReplayGain(db, true)
        track = ReplayGain(db, false)
    }
    return track
}

// Use explicit album designations only. A song title containing "live" is ambiguous.
private val liveAlbum = Regex("""(?i)(?:\b(?:ao vivo|en vivo|live (?:at|in|from|on))\b|[\[(]live[\])]|^live$|[-–—:]\s*live$)""")

// Only the service player owns the queue and audio focus. The muted standby receives
// one independent item. It inherits the queue at handoff without restarting its decoder.
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class EchoTransitions(
    private val playback: Playback,
    private val create: () -> ExoPlayer,
    private val promote: (ExoPlayer, Boolean) -> Boolean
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
    private var manualFade = false
    private var fadeStart = 0L
    private var curve = FadeCurve.SMOOTH
    private var preload = false

    private var preloadFailed = false

    private fun engine() = EchoEngine { status() }

    fun bind(player: ExoPlayer, engine: EchoEngine = engine()) {
        main = player
        effects = engine
        main.addListener(this)
        playback.mixNext = ::manualNext
        preload = false
        update(main, effects)
        status()
    }

    fun configure(value: EchoSettings) {
        val changed = value.crossfade != options.crossfade || !fading && value.seconds != options.seconds
        options = value
        if (changed) cancel()
        update(main, effects)
        incoming?.let { player -> nextEffects?.let { update(player, it) } }
        status()
        schedule()
    }

    private fun update(player: ExoPlayer, engine: EchoEngine) {
        val ready = player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING
        val session = if (ready && (options.leveling || options.equalizer)) player.audioSessionId else 0
        val db = if (session > 0 && options.leveling) {
            try { player.replayGain(options.source) } catch (_: RuntimeException) { null }
        } else null
        engine.update(session, options, db)
    }

    private fun continuousAlbum(): Boolean {
        val id = main.currentMediaItem?.entry?.track?.albumId?.takeIf { it.isNotBlank() } ?: return false
        return main.nextMediaItemIndex == main.currentMediaItemIndex + 1 && nextEntry()?.track?.albumId == id
    }

    private fun skipMix(): Boolean {
        if ((options.skipAlbum || options.albumGapless) && continuousAlbum()) return true
        if (!options.skipLive) return false
        return liveAlbum.containsMatchIn(main.currentMediaItem?.entry?.track?.album.orEmpty().trim()) ||
            liveAlbum.containsMatchIn(nextEntry()?.track?.album.orEmpty().trim())
    }

    private fun setPreload(enabled: Boolean) {
        if (preload == enabled) return
        preload = enabled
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
        other?.removeListener(this)
        // Silence the standby before restoring the outgoing track, including on focus loss.
        if (fading) other?.volume = 0f
        nextEffects?.release()
        nextEffects = null
        candidate = null
        attempted = !retry
        if (fading) {
            fading = false
            main.volume = master
            status()
        }
        other?.release()
    }

    fun release() {
        main.removeListener(this)
        playback.mixNext = null
        cancel()
        effects.release()
        setPreload(false)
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
        val skip = options.crossfade && !fading && skipMix()
        if (skip && incoming != null) cancel()
        setPreload(options.gapless && (!options.crossfade || skip) ||
            skip && options.albumGapless && continuousAlbum())
        status()
        if (!options.crossfade || skip) return
        if (main.isPlaying) handler.post(this)
        else if (incoming != null) handler.postDelayed(this, 30_000L)
    }

    // An explicit Next never waits for the network or starts a third player.
    // Without a prepared decoder the existing immediate seek remains in charge.
    private fun manualNext(): Boolean {
        val other = incoming ?: return false
        if (options.automaticOnly || fading || !main.isPlaying || candidate !== nextEntry() ||
            main.playbackParameters.speed != 1f || skipMix() || other.playbackState != Player.STATE_READY ||
            other.duration <= options.seconds * 2000L) return false
        val remaining = main.duration - main.currentPosition
        if (remaining < options.seconds * 1000L) return false
        start(other, options.seconds * 1000L, manual = true)
        run()
        return fading
    }

    private fun start(other: ExoPlayer, duration: Long, manual: Boolean = false) {
        manualFade = manual
        window = duration
        fadeStart = main.currentPosition
        curve = options.fade
        master = main.volume
        written = master
        fading = true
        other.play()
        status()
    }

    override fun run() {
        handler.removeCallbacks(this)
        if (!main.isPlaying || !options.crossfade || main.repeatMode == Player.REPEAT_MODE_ONE ||
            main.duration <= 0 || main.playbackParameters.speed != 1f) return cancel()
        val next = nextEntry() ?: return cancel()
        if (next === main.currentMediaItem?.entry) return cancel()
        val remaining = if (fading) window - (main.currentPosition - fadeStart)
            else main.duration - main.currentPosition
        val requested = if (fading) window else options.seconds * 1000L
        val lead = if (options.automaticOnly) 5000L else 12000L
        if (!fading && remaining > requested + lead) {
            if (incoming != null) cancel()
            handler.postDelayed(this, remaining - requested - lead)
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
        if (!fading && remaining > requested) {
            handler.postDelayed(this, remaining - requested)
            return
        }
        if (!fading) {
            if (other.playbackState != Player.STATE_READY || other.duration <= requested * 2 ||
                remaining < requested - 350 || candidate !== next) return cancel(false)
            start(other, remaining)
        }
        if (!other.isPlaying || candidate !== next || window <= 0) return cancel(false)
        // Position, not scheduled milliseconds, drives both gains across pause/resume.
        val fraction = (1.0 - remaining.toDouble() / window).coerceIn(0.0, 1.0)
        written = master * curve.gain(1.0 - fraction)
        main.volume = written
        other.volume = master * curve.gain(fraction)
        if (remaining <= 40L) handoff(other)
        else handler.postDelayed(this, (remaining - 40L).coerceIn(1L, 20L))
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
            written = 0f
            main.volume = written
            other.volume = master
        } catch (_: RuntimeException) { return cancel(false) }
        main.removeListener(this)
        if (!promote(other, manualFade)) {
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
