package com.andrewdebug.astraly.playback

import com.andrewdebug.astraly.Astraly
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.data.MediaIdentity
import com.andrewdebug.astraly.data.identity
import com.andrewdebug.astraly.playback.ExternalPlaybackBridge.Command
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

// The UI owns this facade. The playback service, audio processors and native
// MediaSession continue to see only Playback and its original queue.
@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackRouter internal constructor(private val app: Astraly, scope: CoroutineScope) {
    private val native = app.playback
    internal val connect = app.connect
    val external get() = connect.external
    private val visual = MutableStateFlow(connect.remote.value ?: native.state.value)
    val state = visual.asStateFlow()

    init {
        scope.launch {
            native.state.collect { if (!external) visual.value = it }
        }
        scope.launch {
            combine(connect.remote,connect.order.view) { original, managed ->
                val remote=original?.remote
                val plan=managed.plan
                if(original==null || remote==null || plan==null || !managed.active || plan.source!=remote.packageName)
                    original ?: native.state.value
                else original.copy(hasNext=plan.step(1)!=null,shuffle=plan.shuffle,repeat=plan.repeat,
                    remote=remote.copy(actions=remote.actions.copy(previous=plan.step(-1)!=null,
                        next=plan.step(1)!=null,shuffle=true,repeat=true)))
            }.collect { visual.value=it }
        }
    }

    internal val positionMs get() = if (external) connect.clock.value.estimate() ?: 0L else native.positionMs
    internal val advancing get() = if (external) connect.clock.value.let { it.moving && it.position != null && it.stamp > 0 } else native.advancing
    internal val positionChanges = state.map { it.remote?.packageName }.distinctUntilChanged().flatMapLatest { pkg ->
        if (pkg == null) native.positionChanges else connect.clock.map { it.stamp }
    }
    val position = positionChanges.transformLatest {
        emit(positionMs)
        while (advancing) {
            delay(if (external) 250L else 350L)
            emit(positionMs)
        }
    }
    private fun sameSession(): Boolean {
        val shown = state.value.remote ?: return false
        val actual = connect.remote.value?.remote ?: return false
        return shown.packageName == connect.status.value.selected && actual.packageName == shown.packageName &&
            shown.identity == actual.identity
    }

    private fun route(action: Command, value: Long = 0L, local: () -> Unit) {
        if (external != state.value.external) return
        if (external) {
            if (sameSession()) connect.send(action,value)
        } else local()
    }
    fun toggle() = route(if (state.value.playing) Command.PAUSE else Command.PLAY) { native.toggle() }
    fun pause() = route(Command.PAUSE) { if (native.state.value.playing) native.toggle() }
    fun previous() = route(Command.PREVIOUS) { native.previous() }
    fun next() = route(Command.NEXT) { native.next() }
    fun seek(ms: Long) = route(Command.SEEK,ms) { native.seek(ms) }
    fun repeat() = route(Command.REPEAT) { native.repeat() }
    fun shuffle() = route(Command.SHUFFLE) { native.shuffle() }
    internal fun select(item: RemoteItem, session: RemoteSession) {
        if (session.identity != null && session.packageName == connect.status.value.selected &&
            session.identity == connect.remote.value?.remote?.identity &&
            session.queue?.contains(item) == true) connect.send(Command.QUEUE,item.id)
    }
    internal fun resumeExternal(track: Track) {
        if (external && state.value.current?.id == track.id) route(Command.PLAY) {}
    }
    internal fun nativeOnly(): Boolean {
        if (!external) return !state.value.external
        app.messages.tryEmit("Selecione Astraly no Connect para usar a reprodução nativa.")
        return false
    }
    internal fun request(target: MediaIdentity) {
        if (external && sameSession())
            connect.request(target)
    }
    fun playNow(track: Track) {
        if (external) request(track.identity())
        else if (nativeOnly() && !track.id.startsWith("connect:")) native.playNow(track)
    }
    fun playAll(tracks: List<Track>, start: Int = 0) {
        if (external) {
            if(!sameSession()) return
            if(tracks.size>1) connect.playlist(tracks,start)
            else tracks.getOrNull(start)?.let(::playNow)
        }
        else if (nativeOnly() && tracks.none { it.id.startsWith("connect:") }) native.playAll(tracks,start)
    }
    internal fun appendAlbum(tracks: List<Track>) {
        if(external) {
            val pkg=connect.status.value.selected ?: return
            if(sameSession()) connect.order.append(pkg,tracks)
        } else tracks.forEach { enqueue(it) }
    }
    fun enqueue(track: Track, next: Boolean = false) {
        if (!track.id.startsWith("connect:") && nativeOnly()) native.enqueue(track,next)
    }
    fun playIndex(index: Int) { if (nativeOnly()) native.playIndex(index) }
    fun remove(index: Int) { if (nativeOnly()) native.remove(index) }
    fun clear() { if (nativeOnly()) native.clear() }
    internal fun stopRadio() { if (nativeOnly()) native.stopRadio() }
    internal val compareOriginal get() = native.compareOriginal
    internal val echoStatus get() = native.echoStatus
    internal val telemetry get() = native.telemetry
    internal fun clearStatistics() = native.clearStatistics()
}
