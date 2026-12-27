package com.andrewdebug.astraly.playback

import com.andrewdebug.astraly.data.Track
import kotlinx.serialization.Serializable

internal enum class QueuePhase(val label: String) {
    LOADING("Carregando"), PLAYING("Reproduzindo"), PAUSED("Pausada"), SEEKING("Buscando posição"),
    FINISHED("Concluída"), MANUAL("Troca manual"), DISCONNECTED("Desconectada"), UNCONFIRMED("Sem confirmação")
}

// Keep immutable source order, including duplicate recordings. Only the permutation
// changes on shuffle. Repeat modes follow the existing player (off, one, all).
@Serializable
internal data class QueuePlan(
    val source: String, val tracks: List<Track>, val order: List<Int>,
    val cursor: Int, val shuffle: Boolean=false, val repeat: Int=0
) {
    val item get()=tracks[order[cursor]]
    fun valid() = cursor in order.indices && repeat in 0..2 && order.size==tracks.size &&
        order.toSet().size==tracks.size && order.all { it in tracks.indices }
    fun step(delta: Int, automatic: Boolean=false): Int? {
        if(automatic && repeat==1) return cursor
        val next=cursor+delta
        return when {
            next in order.indices -> next
            repeat==2 -> Math.floorMod(next,order.size)
            else -> null
        }
    }
    fun shuffled(): QueuePlan {
        val current=order[cursor]
        val next=if(shuffle) tracks.indices.toList()
            else order.take(cursor+1)+order.drop(cursor+1).shuffled()
        return copy(order=next,cursor=next.indexOf(current),shuffle=!shuffle)
    }
}

internal data class QueueView(val plan: QueuePlan?=null,val phase: QueuePhase=QueuePhase.DISCONNECTED) {
    val active get()=plan!=null && phase!=QueuePhase.DISCONNECTED && phase!=QueuePhase.MANUAL &&
        phase!=QueuePhase.FINISHED && phase!=QueuePhase.UNCONFIRMED
    val next get()=plan?.let { p -> p.step(1,true)?.let { p.tracks[p.order[it]] } }
}
