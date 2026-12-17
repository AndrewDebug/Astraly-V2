package com.andrewdebug.astraly.playback

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.ResolvingDataSource
import com.andrewdebug.astraly.data.isTidal
import com.andrewdebug.astraly.data.TidalFailure
import java.io.IOException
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val app get() = application as Astraly
    private lateinit var session: MediaSession
    private lateinit var player: ExoPlayer

    private var routeJob: Job? = null
    private var settingsJob: Job? = null
    private var transitions: EchoTransitions? = null
    private val attributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()

    // Keep Orbit's default renderers, sink and source factory on both players.
    private fun buildPlayer(primary: Boolean) = ExoPlayer.Builder(this)
        .setMediaSourceFactory(audioSources())
        .setAudioAttributes(attributes, primary)
        .setHandleAudioBecomingNoisy(primary)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build().also(app.playback.telemetry::observe)

    override fun onCreate() {
        super.onCreate()
        player = buildPlayer(true)
        val activity = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, player).setSessionActivity(activity).build()
        app.playback.attach(player)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            routeJob = app.scope.launch {
                combine(
                    app.store.soundLibrary.map { it.automatic && it.assignments.isNotEmpty() },
                    app.playback.telemetry.session.subscriptionCount
                ) { automatic, readers -> automatic || readers > 0 }
                    .distinctUntilChanged().collectLatest { enabled ->
                        if (enabled) try {
                            observeRoutes(this@PlaybackService, app.store.route)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: RuntimeException) { app.store.route.value = null }
                    }
            }
        }
        settingsJob = app.scope.launch {
            var externalJob: Job? = null
            val bypass = combine(app.store.tidalAudio, app.playback.state.map { state ->
                (state.current?.isTidal == true) to (state.upcoming.firstOrNull()?.track?.isTidal == true)
            }.distinctUntilChanged()) { prefs, tracks ->
                (prefs.hifi && tracks.first) to (prefs.hifi && (tracks.first || tracks.second))
            }.distinctUntilChanged()
            combine(app.store.audio, app.playback.compareOriginal, app.store.compatibility, bypass) { audio, original, external, hifi ->
                val processing = if (original || external || hifi.first) audio.copy(equalizer = false, normalize = false) else audio
                val effective = if (hifi.second) processing.copy(crossfade = false) else processing
                effective to external
            }.distinctUntilChanged().collect { (options, external) ->
                if (!external) {
                    externalJob?.cancel()
                    externalJob = null
                }
                if (options.equalizer || options.leveling || options.crossfade || options.gapless) {
                    val active = transitions ?: EchoTransitions(
                        app.playback, { buildPlayer(false) }, ::promote
                    ).also { transitions = it; it.bind(player) }
                    active.configure(options)
                } else {
                    transitions?.release()
                    transitions = null
                }
                if (external && externalJob == null) externalJob = launch { externalEffects() }
            }
        }
    }

    // Only on explicit opt-in. Announce the primary session, never the muted standby.
    private suspend fun externalEffects() {
        fun announce(action: String, id: Int) {
            if (id <= 0) return
            try {
                sendBroadcast(Intent(action)
                    .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                    .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, id)
                    .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC),
                    android.Manifest.permission.MODIFY_AUDIO_SETTINGS)
            } catch (_: RuntimeException) { /* Optional receiver unavailable. */ }
        }
        var announced = 0
        try {
            app.playback.telemetry.session.map { if (it.output != null) it.id else 0 }
                .distinctUntilChanged().collect { id ->
                    announce(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, announced)
                    announced = id
                    announce(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, id)
                }
        } finally {
            announce(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, announced)
        }
    }

    private fun promote(incoming: ExoPlayer, manual: Boolean): Boolean {
        val outgoing = player
        try {
            session.setPlayer(incoming)
        } catch (_: RuntimeException) {
            if (session.player !== incoming) return false
        }
        player = incoming
        app.playback.handoff(incoming, manual)
        outgoing.setHandleAudioBecomingNoisy(false)
        outgoing.setAudioAttributes(attributes, false)
        incoming.setHandleAudioBecomingNoisy(true)
        incoming.setAudioAttributes(attributes, true)
        outgoing.release()
        return true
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
                val entry = mediaItem.entry
                if (entry != null && entry.track.isTidal && app.tidal.native) {
                    // DASH resolves lazily, including standby/preload. Only the manifest request
                    // goes through the authorized API. Media requests never inherit OAuth headers.
                    val media = OkHttpDataSource.Factory(app.http.newBuilder().followSslRedirects(false).build())
                    val resolver = ResolvingDataSource.Factory(media) { spec ->
                        if (app.tidal.connection.value != com.andrewdebug.astraly.data.Connection.CONNECTED)
                            throw IOException("Sessão TIDAL encerrada")
                        if (spec.uri.scheme == "https") spec
                        else {
                            if (spec.uri.scheme != "astraly") throw IOException("Esquema inválido")
                            try {
                                val access = entry.consume() ?: app.tidal.manifest(entry.track.id)
                                entry.details = AudioDetails(-1, "", tidalRequest = access.requested.label,
                                    manifestFormat = access.supplied)
                                spec.withUri(android.net.Uri.parse(access.uri.toString()))
                            } catch (e: Exception) {
                                val reason = (e as? TidalFailure)?.reason ?: "Falha ao obter o manifesto do TIDAL."
                                app.messages.tryEmit(reason)
                                throw IOException(reason)
                            }
                        }
                    }
                    return DefaultMediaSourceFactory(resolver).setLoadErrorHandlingPolicy(policy)
                        .createMediaSource(mediaItem.buildUpon().setMimeType(androidx.media3.common.MimeTypes.APPLICATION_MPD).build())
                }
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
        routeJob?.cancel()
        transitions?.release()
        app.playback.detach()
        session.release()
        player.release()
        super.onDestroy()
    }
}
