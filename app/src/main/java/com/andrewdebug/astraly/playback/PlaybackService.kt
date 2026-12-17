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

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val app get() = application as Astraly
    private lateinit var session: MediaSession
    private lateinit var player: ExoPlayer

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(audioSources())
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        val activity = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, player).setSessionActivity(activity).build()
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
        app.playback.detach()
        session.release()
        player.release()
        super.onDestroy()
    }
}
