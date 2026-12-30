package com.andrewdebug.astraly.playback

import android.media.session.PlaybackState as State
import android.os.SystemClock
import android.util.AtomicFile
import com.andrewdebug.astraly.Astraly
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.QueuePhase.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// Main-thread owner. No wake lock or background service. A deadline only asks
// the bridge to reread the pinned controller. It cannot advance playback itself.
internal class ConnectQueue(
    private val app: Astraly, private val direct: DirectPlayback,
    private val source: ()->String?, private val dispatch: (MediaIdentity,Boolean)->Unit,
    private val recheck: ()->Unit
) {
    private val mutable=MutableStateFlow(QueueView())
    val view=mutable.asStateFlow()
    private val store=AtomicFile(File(app.filesDir,"connect-order.json"))
    private val writes=Channel<QueuePlan?>(Channel.CONFLATED)
    private var edited=false
    private var expected: MediaIdentity?=null
    private var last: SessionClock?=null
    private var edge: Job?=null
    private var waitFor: Long?=null
    private var seekStamp: Long?=null
    private var pauseRequested=false
    private var restartStamp: Long?=null
    private var generation=0
    private var linked=false
    private var armed=true
    private val plan get()=view.value.plan
    val monitoring get()=view.value.active && linked

    init {
        app.scope.launch {
            val saved=withContext(Dispatchers.IO) {
                try { Json.decodeFromString<QueuePlan>(store.readFully().decodeToString()).takeIf { it.valid() } }
                catch(e: CancellationException) { throw e }
                catch(_: Exception) { null }
            }
            if(!edited && saved!=null && saved.source==source()) {
                publish(saved,DISCONNECTED)
                recheck()
            }
            for(snapshot in writes) withContext(Dispatchers.IO) {
                try {
                    if(snapshot==null) store.delete() else {
                        val data=Json.encodeToString(snapshot).toByteArray()
                        val out=store.startWrite()
                        try { out.write(data); store.finishWrite(out) }
                        catch(e: Exception) { store.failWrite(out); throw e }
                    }
                } catch(e: CancellationException) { throw e }
                catch(_: Exception) { app.messages.tryEmit("Não foi possível salvar a fila do Connect.") }
            }
        }
        app.scope.launch {
            direct.report.collect { report ->
                if(report.requestId==waitFor && report.phase in setOf(Confirmation.OPTIONS,Confirmation.ENDED,Confirmation.LISTENING)) {
                    phase(UNCONFIRMED)
                }
            }
        }
    }

    private fun publish(p: QueuePlan?,phase: QueuePhase) {
        mutable.value=QueueView(p,phase)
    }
    private fun phase(value: QueuePhase) {
        if(value!=PLAYING) { edge?.cancel(); edge=null }
        publish(plan,value)
    }
    private fun persist(p: QueuePlan?,value: QueuePhase) {
        edited=true
        publish(p,value)
        writes.trySend(p)
    }
    private fun reset() {
        generation++
        edge?.cancel()
        edge=null
        waitFor=null
        last=null
        expected=null
        pauseRequested=false
        seekStamp=null
        restartStamp=null
        linked=false
    }
    fun clear() {
        if(waitFor!=null) direct.interrupt()
        reset()
        armed=false
        persist(null,DISCONNECTED)
    }
    fun detached() {
        reset()
        phase(DISCONNECTED)
    }
    private fun suspendOrder(reason: QueuePhase) {
        reset()
        armed=false
        phase(reason)
    }
    private fun target(p: QueuePlan,i: Int) = direct.chosen(p.source,p.tracks[p.order[i]].identity())
    private fun prepare(p: QueuePlan) {
        val next=p.step(1,true)
        direct.prepare(listOfNotNull(next,next?.let { (it+1).takeIf { n -> n in p.order.indices } })
            .distinct().map { target(p,it) })
    }
    fun start(pkg: String,tracks: List<Track>,index: Int) {
        if(index !in tracks.indices || source()!=pkg) return
        if(waitFor!=null && direct.report.value.pending && plan?.tracks==tracks && plan?.cursor==index) return
        play(QueuePlan(pkg,tracks.toList(),tracks.indices.toList(),index))
    }
    fun append(pkg: String,tracks: List<Track>) {
        if(tracks.isEmpty() || pkg!=source()) return
        val old=plan?.takeIf { it.source==pkg }
        val all=old?.tracks.orEmpty()+tracks
        val order=old?.order.orEmpty()+(old?.tracks.orEmpty().size until all.size)
        val updated=old?.copy(tracks=all,order=order) ?: QueuePlan(pkg,all,order,0)
        if(old==null) armed=false
        persist(updated,view.value.phase)
        prepare(updated)
    }
    private fun play(p: QueuePlan) {
        if(p.source!=source() || waitFor!=null && direct.report.value.pending && p==plan) return
        val id=target(p,p.cursor)
        val restart=last!=null && direct.observed?.let(id::confirmsPlayback)==true
        val previousStamp=last?.stamp
        reset()
        armed=true
        expected=id
        linked=true
        restartStamp=previousStamp.takeIf { restart }
        persist(p,LOADING)
        val before=direct.report.value.requestId
        dispatch(id,restart)
        val report=direct.report.value
        if(report.requestId==before) return suspendOrder(UNCONFIRMED)
        waitFor=report.requestId
        if(report.offer || report.phase==Confirmation.ENDED) phase(UNCONFIRMED)
        prepare(p)
        if(report.phase==Confirmation.CONFIRMED) recheck()
    }
    fun select(i: Int) {
        val p=plan ?: return
        if(i in p.order.indices && !(view.value.active && p.cursor==i)) play(p.copy(cursor=i))
    }
    fun substitute(actual: MediaIdentity) {
        if(plan==null || waitFor==null) return
        expected=actual
        waitFor=null
        phase(LOADING)
        recheck()
    }
    fun command(command: ExternalPlaybackBridge.Command): Boolean {
        val p=plan ?: return false
        if(!view.value.active || p.source!=source()) return false
        when(command) {
            ExternalPlaybackBridge.Command.PREVIOUS,ExternalPlaybackBridge.Command.NEXT -> {
                val index=p.step(if(command==ExternalPlaybackBridge.Command.PREVIOUS) -1 else 1)
                if(index!=null && !direct.report.value.pending) play(p.copy(cursor=index))
                return true
            }
            ExternalPlaybackBridge.Command.REPEAT,ExternalPlaybackBridge.Command.SHUFFLE -> {
                val change=if(command==ExternalPlaybackBridge.Command.REPEAT) p.copy(repeat=(p.repeat+1)%3) else p.shuffled()
                persist(change,view.value.phase)
                prepare(change)
                return true
            }
            ExternalPlaybackBridge.Command.PAUSE -> { pauseRequested=true; phase(PAUSED) }
            ExternalPlaybackBridge.Command.PLAY -> pauseRequested=false
            ExternalPlaybackBridge.Command.SEEK -> { seekStamp=last?.stamp ?: 0; phase(SEEKING) }
            ExternalPlaybackBridge.Command.QUEUE -> suspendOrder(MANUAL)
        }
        return false
    }

    private fun advance(p: QueuePlan) {
        val next=p.step(1,true) ?: return suspendOrder(FINISHED)
        phase(FINISHED)
        play(p.copy(cursor=next))
    }

    fun observe(mode: Int,clock: SessionClock,boundary: Boolean) {
        val p=plan ?: return
        if(!armed || p.source!=source()) return
        val actual=direct.observed
        val id=expected ?: target(p,p.cursor)
        val matches=actual!=null && id.confirmsPlayback(actual)
        val prior=last
        val now=SystemClock.elapsedRealtime()
        val close=prior!=null && prior.moving && prior.duration>0 && prior.stamp>0 &&
            (prior.estimate(now) ?: 0)>=prior.duration-700
        if(waitFor!=null) {
            val report=direct.report.value
            if(report.requestId!=waitFor) return suspendOrder(MANUAL)
            if(report.phase!=Confirmation.CONFIRMED || !matches || mode!=State.STATE_PLAYING) return
            if(restartStamp!=null && (clock.stamp==restartStamp || (clock.position ?: 0)>3000)) return
            restartStamp=null
            waitFor=null
        }
        if(mode==State.STATE_PAUSED) {
            pauseRequested=false
            last=null
            phase(PAUSED)
            return
        }
        if(pauseRequested) return
        if(mode==State.STATE_BUFFERING || mode==State.STATE_CONNECTING) {
            last=null
            phase(LOADING)
            return
        }
        if(seekStamp!=null) {
            if(mode!=State.STATE_PLAYING || clock.stamp==seekStamp) return
            seekStamp=null
        }
        if(mode==State.STATE_STOPPED && linked && close && (actual==null || matches)) {
            // Let a native auto-transition settle before deciding to intervene.
            if(boundary) advance(p)
            else {
                edge?.cancel()
                val owner=++generation
                edge=app.scope.launch {
                    delay(240)
                    if(generation==owner && monitoring && last==prior) recheck()
                }
            }
            return
        }
        if(mode!=State.STATE_PLAYING) {
            last=null
            phase(if(mode==State.STATE_STOPPED) FINISHED else DISCONNECTED)
            return
        }
        if(!matches) {
            val next=p.step(1,true)
            if(actual!=null && next!=null && target(p,next).confirmsPlayback(actual)) {
                // The external app got there first. Adopt the real transition without dispatch.
                val moved=p.copy(cursor=next)
                expected=target(p,next)
                persist(moved,PLAYING)
                prepare(moved)
            } else {
                if(actual==null || !actual.valid) { last=null; phase(LOADING) }
                else suspendOrder(MANUAL)
                return
            }
        } else expected=id
        if(!linked) prepare(p)
        linked=true
        phase(PLAYING)
        last=clock
        val pos=clock.estimate(now)
        if(!clock.moving || clock.duration<=0 || pos==null || clock.stamp !in 1..now) {
            edge?.cancel(); edge=null
            return
        }
        // An estimate at the end is not a completion callback. Even after
        // re-reading the controller, require an actual end sample or STOPPED.
        if(boundary && matches && (clock.position ?: -1L)>=clock.duration && close &&
            prior?.duration==clock.duration) {
            advance(plan ?: return)
            return
        }
        if (boundary && pos>=clock.duration) {
            edge=null
            return
        }
        if(prior==clock && edge?.isActive==true) return
        edge?.cancel()
        val owner=++generation
        val remaining=((clock.duration-pos)/(clock.speed ?: 1f).toDouble()).toLong()
        edge=app.scope.launch {
            delay(remaining.coerceIn(0L,86_400_000L)+160L)
            if(generation==owner && monitoring && last==clock) recheck()
        }
    }
}
