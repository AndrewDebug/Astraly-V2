package com.andrewdebug.astraly.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.andrewdebug.astraly.Astraly
import com.andrewdebug.astraly.MainActivity
import com.andrewdebug.astraly.data.PipeDownloader
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val app get() = application as Astraly
    private lateinit var session: MediaSession
    private lateinit var player: ExoPlayer
    private var processor = EchoProcessor()
    private var settingsJob: Job? = null
    private val attributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()

    private fun buildPlayer(effects: EchoProcessor, primary: Boolean) =
        ExoPlayer.Builder(this, EchoRenderers(this, effects))
            .setMediaSourceFactory(audioSources())
            .setAudioAttributes(attributes, primary)
            .setHandleAudioBecomingNoisy(primary)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

    private lateinit var transitions: EchoTransitions

    private fun promote(incoming: ExoPlayer, dsp: EchoProcessor): Boolean {
        val outgoing = player
        try {
            session.setPlayer(incoming)
        } catch (_: RuntimeException) {
            // If a platform rejects the switch, leave the original playlist in control.
            if (session.player !== incoming) return false
        }
        player = incoming
        processor = dsp
        app.playback.handoff(incoming)
        outgoing.setHandleAudioBecomingNoisy(false)
        outgoing.setAudioAttributes(attributes, false)
        incoming.setHandleAudioBecomingNoisy(true)
        incoming.setAudioAttributes(attributes, true)
        outgoing.release()
        return true
    }

    override fun onCreate() {
        super.onCreate()
        player = buildPlayer(processor, true)
        val activity = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, player).setSessionActivity(activity).build()
        transitions = EchoTransitions(app.playback, { buildPlayer(it, false) }, ::promote)
        transitions.bind(player, processor)
        settingsJob = app.scope.launch { app.store.audio.collect(transitions::configure) }
        app.playback.attach(player)
    }

    private fun audioSources(): MediaSource.Factory {
        val http = OkHttpDataSource.Factory(app.http)
            .setUserAgent(PipeDownloader.USER_AGENT)
            .setContentTypePredicate { type ->
                !type.startsWith("text/", ignoreCase = true) && !type.startsWith("application/json")
            }
        val upstream = DefaultDataSource.Factory(this, http)
        // StreamDataSource owns the retry budget. Retrying the same expired URL here adds delay.
        val policy = object : DefaultLoadErrorHandlingPolicy() {
            override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo) = C.TIME_UNSET
        }
        return object : MediaSource.Factory by DefaultMediaSourceFactory(this) {
            override fun createMediaSource(mediaItem: MediaItem): MediaSource {
                val dataSources = DataSource.Factory {
                    StreamDataSource(app, upstream.createDataSource(), mediaItem.entry)
                }
                return ProgressiveMediaSource.Factory(dataSources)
                    .setLoadErrorHandlingPolicy(policy)
                    .createMediaSource(mediaItem)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        session.takeIf { controllerInfo.packageName == packageName || controllerInfo.isTrusted }

    override fun onDestroy() {
        settingsJob?.cancel()
        transitions.release()
        app.playback.detach()
        session.release()
        player.release()
        super.onDestroy()
    }
}
