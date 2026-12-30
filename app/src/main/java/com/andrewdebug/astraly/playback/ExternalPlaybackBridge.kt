package com.andrewdebug.astraly.playback

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState as PlatformState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationManagerCompat
import com.andrewdebug.astraly.Astraly
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.data.identity
import com.andrewdebug.astraly.data.MediaIdentity
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

// No notification callbacks, enumeration or notification content. Android grants
// session discovery to the enabled listener component.
class ConnectListener : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        (application as Astraly).connect.listener(true)
    }
    override fun onListenerDisconnected() {
        (application as Astraly).connect.listener(false)
        super.onListenerDisconnected()
    }
}

data class RemoteActions(
    val play: Boolean = false, val pause: Boolean = false, val previous: Boolean = false,
    val next: Boolean = false, val seek: Boolean = false, val queue: Boolean = false,
    val shuffle: Boolean = false, val repeat: Boolean = false,
    val direct: Long = 0L, val hasId: Boolean = false, val hasUri: Boolean = false
)
data class RemoteItem(val id: Long, val title: String?, val artist: String?)
data class RemoteSession(
    val packageName: String, val label: String, val identity: Int? = null,
    val albumArtist: String? = null, val trackNumber: Long? = null,
    val mode: Int? = null, val speed: Float? = null, val positionKnown: Boolean = false,
    val actions: RemoteActions = RemoteActions(), val queue: List<RemoteItem>? = null,
    val activeItem: Long? = null, val shuffleMode: Int? = null, val repeatMode: Int? = null
) {
    val via get() = "Via $label"
}
internal data class SessionSummary(val title: String?, val actions: Long, val duration: Long)
internal data class SourceChoice(val pkg: String, val label: String, val identity: Int?)
internal data class ConnectStatus(
    val enabled: Boolean, val granted: Boolean, val listener: Boolean,
    val selected: String?, val label: String, val sources: List<SourceChoice>,
    val reason: String, val callbacks: Boolean
)

// Kept separate from the track snapshot. Time samples never recompose the album.
internal data class SessionClock(val position: Long?, val stamp: Long, val speed: Float?,
    val moving: Boolean, val duration: Long) {
    fun estimate(now: Long = SystemClock.elapsedRealtime()): Long? {
        val base = position ?: return null
        val delta = if (moving && stamp in 1..now && speed != null)
            (now-stamp).toDouble()*speed else 0.0
        return (base+delta).toLong().coerceIn(0L,if (duration>0) duration else Long.MAX_VALUE)
    }
}

internal class ExternalPlaybackBridge(private val app: Astraly) {
    companion object { const val TIDAL = "com.aspiro.tidal" }
    private val settings = app.getSharedPreferences("astraly_connect",Context.MODE_PRIVATE)
    private val manager = app.getSystemService(MediaSessionManager::class.java)
    private val component = ComponentName(app,ConnectListener::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var enabled = settings.getBoolean("enabled",false)
    private var selected = settings.getString("source",null)?.takeIf { enabled && it != app.packageName }
    private val _preferred = MutableStateFlow(settings.getString("preferred",null)?.let { ProviderRegistry[it] })
    val preferred = _preferred.asStateFlow()
    fun prefer(service: ConnectProvider?) {
        settings.edit().putString("preferred",service?.pkg).apply()
        _preferred.value=service
    }

    private var visible = false
    private var bound = false
    private var watching = false
    private var permitted = false
    private var serial = 0
    private var pin: MediaSession.Token? = null
    private var choices = emptyMap<Int,MediaController>()
    private var current: MediaController? = null
    private var callback: MediaController.Callback? = null
    private var compat: MediaControllerCompat? = null
    private var modes: MediaControllerCompat.Callback? = null
    private var reconcile: Job? = null
    private var afterSeek: Job? = null
    private var previousTrack: String? = null
    private var staleStamp: Long? = null
    @Volatile private var art: Pair<String,Any>? = null
    private var metadata = RemoteSession("","")
    private val changed = MediaSessionManager.OnActiveSessionsChangedListener { active ->
        if (watching && tracking()) guarded { sessions(active.orEmpty(), refreshCurrent=false) }
    }

    private val _remote = MutableStateFlow(selected?.let { PlaybackState(remote=RemoteSession(it,label(it))) })
    val remote = _remote.asStateFlow()
    val clock = MutableStateFlow(SessionClock(null,0,null,false,0))
    private val _status = MutableStateFlow(ConnectStatus(enabled,false,false,selected,label(selected),
        emptyList(),if (enabled) "Aguardando conexão" else "Desativado",false))
    val status = _status.asStateFlow()
    val external get() = selected != null
    val direct = DirectPlayback(app) { pkg, controller ->
        enabled && tracking() && bound && pkg == selected && permitted && allowed() &&
            current === controller && (controller == null && choices.values.none { it.packageName == pkg } ||
                controller != null && controller.packageName == pkg && controller.sessionToken == pin)
    }

    private fun tracking(): Boolean = visible || order.monitoring
    val order: ConnectQueue = ConnectQueue(app,direct,{ selected },{ target,restart ->
        val pkg=selected
        if(pkg!=null && current!=null) direct.start(pkg,current,target,restart=restart)
    },::checkBoundary)

    init {
        // A queue may finish or be superseded while the activity is stopped.
        // Detach outside the current callback, unless a new request took over.
        app.scope.launch {
            order.view.collect { state ->
                if(!visible && watching && !state.active) handler.post {
                    if(!visible && watching && !order.monitoring) foreground(false)
                }
            }
        }
    }

    private fun checkBoundary() {
        val c=current ?: return
        if(!bound || !enabled || c.packageName!=selected || c.sessionToken!=pin || !allowed()) return
        guarded {
            readMetadata(c.metadata)
            readState(c.playbackState,boundary=true)
        }
    }

    fun playlist(tracks: List<Track>,index: Int) {
        val pkg=selected ?: return
        if(!visible || !bound || !permitted || !allowed() || current==null) {
            app.messages.tryEmit("Abra uma sessão no Connect para reproduzir a playlist.")
            return
        }
        val target = tracks.getOrNull(index)?.identity() ?: return
        val actions = metadata.actions
        if (direct.officialSequence(pkg,tracks,index,actions) && metadata.queue?.size == tracks.size &&
            metadata.shuffleMode !in listOf(1,2) && metadata.repeatMode != 1) {
            request(target)
            return
        }
        val next = tracks.getOrNull(index+1)
        if (!direct.routable(pkg,direct.chosen(pkg,target),actions) ||
            next!=null && !direct.routable(pkg,direct.chosen(pkg,next.identity()),actions)) {
            app.messages.tryEmit("Sequência indisponível nesta sessão. Solicitando somente a faixa escolhida.")
            request(target)
            return
        }
        order.start(pkg,tracks,index)
    }

    fun request(target: MediaIdentity, test: DirectMethod? = null, link: String? = null) {
        val pkg = selected ?: return
        if (!permitted || !bound || !visible || !allowed()) {
            app.messages.tryEmit("Confira o acesso às notificações no Astraly Connect.")
            return
        }
        if (current == null && choices.values.any { it.packageName == pkg }) {
            app.messages.tryEmit("Selecione a sessão no Astraly Connect.")
            return
        }
        order.clear()
        val wanted=if(test==null && link==null) direct.chosen(pkg,target) else target
        direct.start(pkg,current,wanted,test,link)
    }
    fun tryLink(requestId: Long, link: String) {
        direct.offeredTarget(requestId)?.let { request(it,link=link) }
    }
    fun openFallback(requestId: Long) {
        selected?.let { direct.open(requestId,it,current) }
    }

    fun image(key: String) = art?.takeIf { it.first == key }?.second
        ?.takeUnless { it is android.graphics.Bitmap && it.isRecycled }

    private fun label(pkg: String?): String {
        if (pkg == null) return "Astraly"
        ProviderRegistry[pkg]?.let { return it.label }
        return try {
            val pm = app.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString().take(64)
        } catch (_: android.content.pm.PackageManager.NameNotFoundException) { pkg }
        catch (_: SecurityException) { pkg }
    }
    fun launch(pkg: String): Intent? = try {
        app.packageManager.getLaunchIntentForPackage(pkg)?.setPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    } catch (_: SecurityException) { null }

    private fun allowed(): Boolean = try {
        if (Build.VERSION.SDK_INT >= 27)
            app.getSystemService(NotificationManager::class.java)?.isNotificationListenerAccessGranted(component) == true
        else app.packageName in NotificationManagerCompat.getEnabledListenerPackages(app)
    } catch (_: SecurityException) { false }

    fun foreground(value: Boolean) {
        visible = value
        if (visible) refresh() else {
            reconcile?.cancel()
            reconcile=null
            if(order.monitoring) return
            // Preserve the screen while stopped. No controller or polling survives.
            val last = _remote.value
            // A single selected app can recreate its session while we are away.
            // Keep the exact token if there were multiple sessions for this app.
            if (choices.values.count { it.packageName == selected } == 1) pin = null
            stop("Em segundo plano")
            _remote.value = last?.copy(playing=false,advancing=false,hasNext=false,
                remote=last.remote?.copy(actions=RemoteActions(),positionKnown=false))
        }
    }
    fun listener(value: Boolean) {
        bound = value
        if (tracking()) refresh()
    }
    fun enable(value: Boolean) {
        enabled = value
        settings.edit().putBoolean("enabled",value).apply()
        if (!value && selected != null) choose(null) else refresh()
    }
    fun choose(source: SourceChoice?) {
        val pkg = source?.pkg
        if (pkg != null && (!enabled || !permitted || !bound || !allowed() || pkg == app.packageName)) return
        val chosen = source?.identity?.let { choices[it] }
        if (source?.identity != null && chosen?.packageName != pkg) return
        if (pkg != null && chosen == null &&
            (ProviderRegistry[pkg]==null || launch(pkg)==null || choices.values.any { it.packageName==pkg })) return
        if (pkg==selected && (chosen?.sessionToken==pin || source==null)) return
        if (pkg != null && selected == null && app.playback.state.value.playing) app.playback.toggle()
        order.clear()
        selected = pkg
        pin = chosen?.sessionToken
        settings.edit().putString("source",pkg).apply()
        detach()
        refresh()
    }
    private fun publish(reason: String) {
        val apps = choices.map { (id,c) -> SourceChoice(c.packageName,label(c.packageName),id) }.toMutableList()
        if (enabled && permitted) ConnectProvider.entries.forEach { provider ->
            if (apps.none { it.pkg==provider.pkg } && launch(provider.pkg)!=null)
                apps.add(SourceChoice(provider.pkg,provider.label,null))
        }
        selected?.let { pkg -> if (apps.none { it.pkg == pkg }) apps.add(SourceChoice(pkg,label(pkg),null)) }
        _status.value = ConnectStatus(enabled,permitted,bound,selected,label(selected),
            apps.sortedBy { it.pkg != TIDAL },reason,callback != null)
    }
    // Read only on demand while the central is visible. No second subscription,
    // personal notifications, artwork decoding or background survey of other apps.
    suspend fun describe(choice: SourceChoice): SessionSummary? {
        if (!visible || !enabled || !permitted || !bound || !allowed()) return null
        val key=choice.identity ?: return null
        val c=choices[key]?.takeIf { it.packageName==choice.pkg } ?: return null
        val snapshot=withContext(Dispatchers.IO) {
            try {
                val data=c.metadata
                val state=c.playbackState
                val title=data?.getText(MediaMetadata.METADATA_KEY_TITLE)
                    ?: data?.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                SessionSummary(title?.toString()?.take(200),state?.actions ?: 0L,
                    data?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L)
            } catch (e: CancellationException) { throw e }
              catch (_: RuntimeException) { null }
        }
        return snapshot?.takeIf { visible && enabled && allowed() && choices[key]?.sessionToken==c.sessionToken }
    }

    fun refresh() {
        permitted = allowed()
        if (!enabled || !tracking()) return stop("Desativado")
        if (!permitted) return stop("Permissão necessária")
        if (!bound) {
            stop("Serviço desconectado")
            try { NotificationListenerService.requestRebind(component) } catch (_: RuntimeException) { }
            return
        }
        val api = manager ?: return stop("Sessões indisponíveis")
        guarded {
            if (!watching) {
                api.addOnActiveSessionsChangedListener(changed,component,handler)
                watching = true
            }
            sessions(api.getActiveSessions(component))
        }
    }
    private fun guarded(block: () -> Unit) {
        try { block() }
        catch (cancel: CancellationException) { throw cancel }
        catch (_: SecurityException) { permitted = allowed(); stop(if (permitted) "Sessão indisponível" else "Permissão necessária") }
        catch (_: RuntimeException) {
            val failed = current ?: return stop("Sessões indisponíveis")
            // One dead binder must not discard discovery for the other services.
            choices = choices.filterValues { it.sessionToken != failed.sessionToken }
            detach()
            if (choices.values.none { it.packageName == selected }) pin = null
            publish("Sessão indisponível")
        }
    }
    private fun stop(reason: String) {
        if (watching) {
            watching = false
            try { manager?.removeOnActiveSessionsChangedListener(changed) } catch (_: RuntimeException) { }
        }
        choices = emptyMap()
        detach()
        publish(reason)
    }

    private fun sessions(list: List<MediaController>, refreshCurrent: Boolean = true) {
        val ids = choices.entries.associate { it.value.sessionToken to it.key }
        choices = buildMap {
            val tokens = mutableSetOf<MediaSession.Token>()
            for (candidate in list) {
                // A disconnected provider must not take down an unrelated controller.
                val pkg = try { candidate.packageName } catch (e: CancellationException) { throw e }
                    catch (_: RuntimeException) { continue }
                if (pkg.isNullOrBlank() || pkg==app.packageName || !tokens.add(candidate.sessionToken)) continue
                put(ids[candidate.sessionToken] ?: ++serial,candidate)
            }
        }
        val options = choices.filterValues { it.packageName == selected }
        val match = options.entries.firstOrNull { it.value.sessionToken == pin }
            ?: options.entries.singleOrNull()?.takeIf { pin == null }
        if (match == null) {
            if (options.isEmpty()) pin = null
            detach()
            publish(when {
                selected == null -> "Astraly"
                options.isNotEmpty() -> "Selecione a sessão"
                else -> "Aguardando reprodução"
            })
            return
        }
        val controller = match.value
        if (current?.sessionToken != controller.sessionToken) {
            detach()
            pin = controller.sessionToken
            current = controller
            metadata = RemoteSession(controller.packageName,label(controller.packageName),match.key)
            register(controller)
        } else if (!refreshCurrent) {
            // Other apps may start or stop without changing this controller.
            // Its callbacks already carry all track, artwork and queue updates.
            publish(if (track == null) "Aguardando reprodução" else "Conectado")
            return
        }
        val active = current ?: return
        readQueue(active.queue)
        readMetadata(active.metadata)
        readState(active.playbackState)
        publish(if (_remote.value?.current == null) "Aguardando reprodução" else "Conectado")
    }
    private fun detach() {
        if(current!=null) order.detached()
        direct.detach(selected,!visible || current == null && bound && permitted)
        reconcile?.cancel()
        afterSeek?.cancel()
        val old = current
        current = null
        try { callback?.let { old?.unregisterCallback(it) } } catch (_: RuntimeException) { }
        try { modes?.let { compat?.unregisterCallback(it) } } catch (_: RuntimeException) { }
        callback = null
        modes = null
        compat = null
        art = null
        previousTrack = null
        track = null
        staleStamp = null
        metadata = RemoteSession(selected.orEmpty(),label(selected))
        clock.value = SessionClock(null,0,null,false,0)
        _remote.value = selected?.let { PlaybackState(remote=metadata) }
    }

    private fun register(c: MediaController) {
        val cb = object : MediaController.Callback() {
            private fun update(action: () -> Unit) {
                if (current === c && callback === this) guarded(action)
            }
            override fun onPlaybackStateChanged(state: PlatformState?) = update { readState(state) }
            override fun onMetadataChanged(data: MediaMetadata?) = update {
                readMetadata(data)
                readState(c.playbackState)
                publish(if (_remote.value?.current == null) "Aguardando reprodução" else "Conectado")
            }
            override fun onQueueChanged(queue: MutableList<MediaSession.QueueItem>?) = update {
                readQueue(queue)
                readState(c.playbackState)
            }
            override fun onSessionDestroyed() = update {
                choices = choices.filterValues { it.sessionToken != c.sessionToken }
                detach()
                if (choices.values.none { it.packageName == selected }) pin = null
                publish("Sessão encerrada")
            }
        }
        callback = cb
        c.registerCallback(cb,handler)
    }

    private fun reconcileWhilePlaying(c: MediaController, moving: Boolean) {
        if (!moving || !visible) {
            reconcile?.cancel()
            reconcile = null
        } else if (reconcile?.isActive != true) {
            reconcile = app.scope.launch {
                while (isActive && current === c) {
                    delay(10_000)
                    if (current === c) guarded { readState(c.playbackState) }
                }
            }
        }
    }

    private fun readQueue(items: List<MediaSession.QueueItem>?) {
        direct.queue(items,metadata.packageName)
        metadata = metadata.copy(queue=items?.map {
            RemoteItem(it.queueId,it.description.title?.toString(),it.description.subtitle?.toString())
        })
    }

    private var track: Track? = null
    private fun readMetadata(data: MediaMetadata?) {
        fun text(key: String) = data?.getText(key)?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val title = text(MediaMetadata.METADATA_KEY_TITLE) ?: text(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        val album = text(MediaMetadata.METADATA_KEY_ALBUM)
        val albumArtist = text(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
        val artist = text(MediaMetadata.METADATA_KEY_ARTIST) ?: text(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: albumArtist
        val duration = data?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 } ?: 0L
        val number = data?.getLong(MediaMetadata.METADATA_KEY_TRACK_NUMBER)?.takeIf { it > 0 }
        metadata = metadata.copy(albumArtist=albumArtist,trackNumber=number)
        val mediaId = text(MediaMetadata.METADATA_KEY_MEDIA_ID)
        val id = listOf(metadata.packageName,mediaId,title,artist,album,number).joinToString("\u0000")
        val key = "connect:" + UUID.nameUUIDFromBytes(id.toByteArray())
        if (previousTrack != key) {
            afterSeek?.cancel()
            staleStamp = if (previousTrack != null) clock.value.stamp.takeIf { it > 0 && it < SystemClock.elapsedRealtime()-1000 } else null
            previousTrack = key
            art = null
        }
        val image: Any? = data?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: data?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: data?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: listOf(MediaMetadata.METADATA_KEY_ALBUM_ART_URI,MediaMetadata.METADATA_KEY_ART_URI,
                MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI).firstNotNullOfOrNull { name ->
                text(name)?.let(Uri::parse)?.takeIf { it.scheme == "content" || it.scheme == "https" }
            }
        if (image != art?.second) art = image?.takeUnless { it is android.graphics.Bitmap && it.isRecycled }?.let { "connect-art:${UUID.randomUUID()}" to it }
        track = if (data == null || (title == null && artist == null && album == null && mediaId == null)) null
            else Track(key,title.orEmpty(),artist.orEmpty(),art?.first,duration,album=album)
        direct.metadata(track,data,metadata)
    }

    // Android's framework transport has no shuffle/repeat setters. Only use
    // the AndroidX compatibility transport when those standard bits are advertised.
    private fun modesFor(c: MediaController) {
        if (compat != null) return
        val token = MediaSessionCompat.Token.fromToken(c.sessionToken) ?: return
        val control = MediaControllerCompat(app,token)
        val cb = object : MediaControllerCompat.Callback() {
            private fun sync() {
                if (current === c && modes === this) guarded { readState(c.playbackState) }
            }
            override fun onSessionReady() = sync()
            override fun onRepeatModeChanged(repeatMode: Int) = sync()
            override fun onShuffleModeChanged(shuffleMode: Int) = sync()
        }
        compat = control
        modes = cb
        control.registerCallback(cb,handler)
    }

    private fun readState(state: PlatformState?,boundary: Boolean=false) {
        val c = current ?: return
        val mask = state?.actions ?: 0L
        fun supports(bit: Long) = mask and bit != 0L
        val toggle = supports(PlatformState.ACTION_PLAY_PAUSE)
        val shuffle = supports(PlaybackStateCompat.ACTION_SET_SHUFFLE_MODE)
        val repeat = supports(PlaybackStateCompat.ACTION_SET_REPEAT_MODE)
        var shuffleMode: Int? = null
        var repeatMode: Int? = null
        if (shuffle || repeat) try {
            modesFor(c)
            if (shuffle) shuffleMode = compat?.shuffleMode?.takeIf { it in 0..2 }
            if (repeat) repeatMode = compat?.repeatMode?.takeIf { it in 0..3 }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: RuntimeException) {
            // Missing compat extensions must not disable the framework transport.
        }
        val duration = track?.durationMs ?: 0L
        val stamp = state?.lastPositionUpdateTime ?: 0L
        if (stamp != staleStamp) staleStamp = null
        val position = state?.position?.takeIf { it >= 0 && staleStamp == null }
        val mode = state?.state
        val speed = state?.playbackSpeed?.takeIf { it.isFinite() }
        val buffering = mode == PlatformState.STATE_BUFFERING || mode == PlatformState.STATE_CONNECTING
        val moving = mode == PlatformState.STATE_PLAYING && speed != null && speed > 0f
        val actions = RemoteActions(
            supports(PlatformState.ACTION_PLAY) || toggle,
            supports(PlatformState.ACTION_PAUSE) || toggle,
            supports(PlatformState.ACTION_SKIP_TO_PREVIOUS),supports(PlatformState.ACTION_SKIP_TO_NEXT),
            supports(PlatformState.ACTION_SEEK_TO) && duration > 0,
            supports(PlatformState.ACTION_SKIP_TO_QUEUE_ITEM),
            shuffleMode != null,repeatMode != null,
            direct=mask and (PlatformState.ACTION_PLAY_FROM_MEDIA_ID or PlatformState.ACTION_PLAY_FROM_SEARCH or PlatformState.ACTION_PLAY_FROM_URI),
            hasId=direct.hasId,hasUri=direct.hasUri
        )
        metadata = metadata.copy(mode=mode,speed=speed,positionKnown=position != null,actions=actions,
            activeItem=state?.activeQueueItemId?.takeUnless { it == MediaSession.QueueItem.UNKNOWN_ID.toLong() },
            shuffleMode=shuffleMode,repeatMode=repeatMode)
        val pauseAvailable = mode == PlatformState.STATE_PLAYING || (buffering && actions.pause)
        _remote.value = PlaybackState(current=track,playing=pauseAvailable,advancing=moving,
            buffering=buffering,
            failed=mode == PlatformState.STATE_ERROR,duration=duration,hasNext=actions.next,
            shuffle=(shuffleMode ?: 0)>0,repeat=repeatMode ?: 0,remote=metadata)
        clock.value = SessionClock(position,stamp,speed,moving,duration)
        // Position timestamps and metadata often arrive separately. An old
        // position suppresses clock extrapolation, not a real PLAYING state.
        direct.observe(c, mode ?: PlatformState.STATE_NONE)
        order.observe(mode ?: PlatformState.STATE_NONE,clock.value,boundary)
        reconcileWhilePlaying(c,moving)
    }

    enum class Command { PLAY, PAUSE, PREVIOUS, NEXT, SEEK, QUEUE, SHUFFLE, REPEAT }

    fun send(command: Command, value: Long = 0L) {
        val c = current ?: return
        if (!visible || !bound || !enabled || c.packageName != selected || c.sessionToken != pin) return
        if (!allowed()) { refresh(); return }

        guarded {
            // Recheck immediately before dispatch. Never fall through to the
            // native engine when an app withdraws a control or ignores a seek.
            val live = c.playbackState
            // Do not change queue state on a seek/pause that cannot be sent.
            if (command==Command.SEEK && (live==null || live.actions and PlatformState.ACTION_SEEK_TO==0L ||
                    clock.value.duration<=0)) return@guarded
            if (command==Command.PAUSE && (live==null ||
                    live.actions and (PlatformState.ACTION_PAUSE or PlatformState.ACTION_PLAY_PAUSE)==0L)) return@guarded
            if(order.command(command)) return@guarded
            if(!order.monitoring) direct.interrupt()
            readState(live)
            if(current !== c) return@guarded
            val actions = metadata.actions
            val controls = c.transportControls
            when (command) {
                Command.PLAY -> if (actions.play && live?.state != PlatformState.STATE_PLAYING) controls.play()
                Command.PAUSE -> if (actions.pause) controls.pause()
                Command.NEXT -> if (actions.next) controls.skipToNext()
                Command.PREVIOUS -> if (actions.previous) controls.skipToPrevious()
                Command.SEEK -> if (actions.seek) {
                    controls.seekTo(value.coerceIn(0,clock.value.duration))
                    afterSeek?.cancel()
                    afterSeek = app.scope.launch {
                        delay(750)
                        if (current === c) guarded { readState(c.playbackState) }
                    }
                }
                Command.QUEUE -> if (actions.queue && value != MediaSession.QueueItem.UNKNOWN_ID.toLong() &&
                    metadata.queue?.count { it.id == value } == 1) controls.skipToQueueItem(value)
                Command.SHUFFLE -> if (actions.shuffle)
                    compat?.transportControls?.setShuffleMode(if (metadata.shuffleMode == 0) 1 else 0)
                Command.REPEAT -> if (actions.repeat)
                    compat?.transportControls?.setRepeatMode(when (metadata.repeatMode) { 0 -> 1; 1 -> 2; else -> 0 })
            }
        }
    }
}
