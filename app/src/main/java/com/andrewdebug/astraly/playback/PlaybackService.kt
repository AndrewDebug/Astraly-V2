package com.andrewdebug.astraly.playback

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.andrewdebug.astraly.Astraly
import com.andrewdebug.astraly.MainActivity
import com.andrewdebug.astraly.data.AudioSource
import java.io.IOException

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val app get() = application as Astraly
    private lateinit var session: MediaSession
    private lateinit var player: ExoPlayer

    override fun onCreate() {
        super.onCreate()
        val sources = DefaultMediaSourceFactory(this).setDataSourceFactory(audioDataSources())
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(sources)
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

    private fun audioDataSources(): DataSource.Factory {
        val upstream = DefaultDataSource.Factory(this, OkHttpDataSource.Factory(app.http))
        val offline = app.offline
        val settings = app.settings
        return DataSource.Factory {
            // A progressive source may reopen at a byte offset. Keep the same encoding on seek.
            var remote: AudioSource? = null
            var requestNumber = 0L
            ResolvingDataSource(upstream.createDataSource()) { spec ->
                try {
                    val id = spec.uri.lastPathSegment ?: throw IOException("Faixa inválida")
                    val file = offline.file(id)
                    if (remote == null && file.isFile && file.length() > 0) {
                        spec.withUri(Uri.fromFile(file))
                    } else {
                        val audio = remote ?: app.catalog.resolve(id, settings.value.bitrate).also { remote = it }
                        // YouTube progressive requests use a request number and a short POST body.
                        // OkHttpDataSource supplies the byte Range for seeks from the original spec.
                        val url = Uri.parse(audio.url).buildUpon()
                            .appendQueryParameter("rn", (requestNumber++).toString()).build()
                        spec.buildUpon()
                            .setUri(url)
                            .setHttpMethod(DataSpec.HTTP_METHOD_POST)
                            .setHttpBody(byteArrayOf(0x78, 0))
                            .build().withAdditionalHeaders(mapOf("User-Agent" to audio.userAgent))
                    }
                } catch (e: Exception) {
                    throw IOException("Não foi possível abrir o áudio", e)
                }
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
