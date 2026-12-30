package com.andrewdebug.astraly.playback

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState as State
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import com.andrewdebug.astraly.Astraly
import com.andrewdebug.astraly.data.*
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class DirectMethod(val label: String, val action: Long) {
    ID("ID da sessão",State.ACTION_PLAY_FROM_MEDIA_ID),
    SEARCH("Pesquisa",State.ACTION_PLAY_FROM_SEARCH),
    URI("URI oficial",State.ACTION_PLAY_FROM_URI)
}

internal enum class Confirmation { IDLE, WAITING, OPTIONS, LISTENING, CONFIRMED, ENDED }

internal data class DirectReport(
    val requestId: Long = 0L, val phase: Confirmation = Confirmation.IDLE,
    val requested: String? = null, val confirmed: String? = null,
    val method: String? = null, val origin: String? = null,
    val album: String? = null, val version: String? = null, val candidate: String? = null,
    val evidence: Evidence? = null, val identifiers: String? = null, val alternative: Boolean = false,
    val reason: String? = null, val elapsed: Long? = null, val fallback: String? = null,
) {
    val pending get() = phase == Confirmation.WAITING
    val offer get() = phase == Confirmation.OPTIONS
}

private const val WAIT_MS = 12_000L
private const val NOTICE_MS = 15_000L
private const val LATE_MS = 60_000L

// Main-thread owned. Only the selected session can settle this attempt.
// A user-initiated handoff may start a new session in that same package.
private data class Attempt(
    val id: Long, val target: MediaIdentity, val token: MediaSession.Token?,
    val initial: MediaIdentity?, val expected: MediaIdentity, val uri: Uri?,
    val started: Long = SystemClock.elapsedRealtime()
) {
    val elapsed get() = SystemClock.elapsedRealtime() - started
}

private data class Reference(val identity: MediaIdentity, val uri: Uri?, val origin: String, val slot: Long? = null)
private data class Handoff(val label: String, val intent: Intent)

private fun MediaIdentity.extras() = Bundle().apply {
    putString(SearchManager.QUERY,query)
    putString(MediaStore.EXTRA_MEDIA_FOCUS, when (kind) {
        Subject.TRACK -> MediaStore.Audio.Media.ENTRY_CONTENT_TYPE
        Subject.ALBUM -> MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE
        Subject.ARTIST -> MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE
    })
    putString(MediaStore.EXTRA_MEDIA_ARTIST,artist)
    if (kind == Subject.TRACK) putString(MediaStore.EXTRA_MEDIA_TITLE,title)
    album?.let { putString(MediaStore.EXTRA_MEDIA_ALBUM,it) }
}

internal class DirectPlayback(
    private val app: Astraly,
    private val authorized: (String,MediaController?) -> Boolean
) {
    private val links = app.getSharedPreferences("confirmed_media",Context.MODE_PRIVATE)
    private val _report = MutableStateFlow(DirectReport())
    val report = _report.asStateFlow()
    private var current: Reference? = null
    val observed get() = current?.identity
    private var prepared = emptyMap<MediaIdentity,Reference?>()
    fun prepare(targets: List<MediaIdentity>) {
        prepared=targets.take(2).associateWith(::reference)
    }
    fun validTrackLink(source: String, value: String) = ProviderRegistry.link(source,value,Subject.TRACK) != null
    val hasId get() = current?.identity?.externalId != null
    val hasUri get() = current?.uri != null
    private var queue = emptyList<Reference>()
    private var sequence = 0L
    private var active: Attempt? = null
    private var handoff: Handoff? = null
    private var job: Job? = null
    private var pkg = ""

    private fun clear() {
        job?.cancel()
        job = null
        active = null
        handoff = null
    }

    private fun end(reason: String) {
        val attempt = active ?: return
        clear()
        _report.value = _report.value.copy(phase=Confirmation.ENDED,reason=reason,elapsed=attempt.elapsed,fallback=null)
    }

    fun detach(source: String?, background: Boolean) {
        prepared=emptyMap()
        current = null
        queue = emptyList()
        if (source != pkg) {
            pkg = source.orEmpty()
            clear()
            _report.value = DirectReport()
        } else if (!background) {
            end("Sessão interrompida")
        } else if (active != null) {
            // Never restore a notice after navigation to another application.
            listenOnly("Aguardando retorno da sessão")
        }
    }

    fun metadata(track: Track?, data: MediaMetadata?, session: RemoteSession) {
        val id = data?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)?.takeIf { it.isNotBlank() && it.length <= 512 }
        val number = session.trackNumber
        val year = data?.getLong(MediaMetadata.METADATA_KEY_YEAR)?.takeIf { it in 1000..9999 }?.toString()
        val isrc = id?.takeIf { it.startsWith("urn:isrc:",true) }?.substringAfterLast(':')
            ?.uppercase()?.takeIf { it.matches(Regex("[A-Z]{2}[A-Z0-9]{3}[0-9]{7}")) }
        val value = track?.identity()?.copy(provider=session.packageName,externalId=id,
            albumArtist=session.albumArtist,number=number,year=year,isrc=isrc,
            disc=data?.getLong(MediaMetadata.METADATA_KEY_DISC_NUMBER)?.takeIf { it>0 })
        val uri = ProviderRegistry.link(session.packageName,data?.getString(MediaMetadata.METADATA_KEY_MEDIA_URI),Subject.TRACK)
            ?: ProviderRegistry.link(session.packageName,id,Subject.TRACK)
        current = value?.let { Reference(it,uri,"Metadados da sessão") }
    }

    fun queue(items: List<MediaSession.QueueItem>?, source: String) {
        prepared=emptyMap()
        queue = items.orEmpty().mapNotNull { item ->
            val d = item.description
            val id = d.mediaId?.takeIf { it.isNotBlank() && it.length <= 512 } ?: return@mapNotNull null
            val identity = MediaIdentity(Subject.TRACK,d.title?.toString() ?: return@mapNotNull null,
                d.subtitle?.toString() ?: return@mapNotNull null, d.description?.toString(),
                provider=source,externalId=id)
            val uri = ProviderRegistry.link(source,d.mediaUri?.toString(),Subject.TRACK)
                ?: ProviderRegistry.link(source,id,Subject.TRACK)
            Reference(identity,uri,"Fila da sessão",item.queueId.takeIf { it>=0 })
        }
    }

    private fun key(target: MediaIdentity, source: String=pkg) = UUID.nameUUIDFromBytes(
        listOf("release-v2",source,target.kind,target.nativeAlbum,target.nativeId,target.title.mediaKey(),target.artist.creditKey(),
            target.album?.mediaKey(),target.duration).joinToString("\u0000").toByteArray()).toString()

    private fun reference(target: MediaIdentity): Reference? {
        if (target.kind != Subject.TRACK || target.provider!=null && target.provider!=pkg) return null
        if (target.provider==pkg && target.externalId!=null) return Reference(target,null,"Escolha autorizada")
        if (ProviderRegistry[pkg]!=null && target.nativeId!=null) {
            val key=key(target)
            val id=links.getString("id:$key",null)
            val uri=ProviderRegistry.link(pkg,links.getString("uri:$key",null),target.kind)
            if(id!=null || uri!=null) {
                val known=target.copy(provider=pkg,externalId=id)
                val slot=queue.singleOrNull { known.matches(it.identity) }?.slot
                return Reference(known,uri,"Correspondência confirmada",slot)
            }
        }
        return queue.singleOrNull { target.matches(it.identity) } ?: current?.takeIf { target.matches(it.identity) }
    }

    fun routable(source: String, target: MediaIdentity, actions: RemoteActions): Boolean {
        if (source != pkg || !target.valid || target.provider?.let { it != source } == true) return false
        val ref = reference(target)
        return actions.direct and State.ACTION_PLAY_FROM_SEARCH != 0L ||
            (actions.direct and State.ACTION_PLAY_FROM_MEDIA_ID != 0L && ref?.identity?.externalId != null) ||
            (actions.direct and State.ACTION_PLAY_FROM_URI != 0L && ref?.uri != null) ||
            (actions.queue && ref?.slot != null && queue.count { it.slot == ref.slot } == 1)
    }

    // Delegate only when the session exposes exactly the requested order and
    // enough evidence for every entry. A physical tracklist is never a queue.
    fun officialSequence(source: String, tracks: List<Track>, index: Int, actions: RemoteActions): Boolean {
        if (!actions.queue || pkg!=source || tracks.size!=queue.size || index !in queue.indices) return false
        if (queue.mapNotNull { it.slot }.toSet().size!=queue.size) return false
        return tracks.indices.all { i ->
            val target=chosen(source,tracks[i].identity())
            val ref=queue[i]
            ref.identity.provider==source && target.matches(ref.identity) &&
                (i!=index || reference(target)?.slot==ref.slot)
        }
    }

    // A different take can only be accepted by the listener. Never teach the
    // exact-match cache about it. An opt-in alternative has a separate namespace.
    fun chosen(source: String, target: MediaIdentity): MediaIdentity {
        if(source!=ExternalPlaybackBridge.TIDAL || target.nativeId==null || target.kind!=Subject.TRACK) return target
        val name="choice:"+key(target,source)
        val id=links.getString(name,null) ?: return target
        val title=links.getString("$name:title",null) ?: return target
        return MediaIdentity(Subject.TRACK,title,target.artist,links.getString("$name:album",null),
            provider=source,externalId=id)
    }

    fun accept(requestId: Long, remember: Boolean): MediaIdentity? {
        val target=offeredTarget(requestId) ?: return null
        val result=current ?: return null
        if(!report.value.alternative || result.identity.summary!=report.value.candidate) return null
        val id=result.identity.externalId
        if(remember && pkg==ExternalPlaybackBridge.TIDAL && target.nativeId!=null &&
            id!=null && id.matches(Regex("[1-9][0-9]{0,18}"))) {
            val name="choice:"+key(target)
            links.edit().putString(name,id).putString("$name:title",result.identity.title)
                .putString("$name:album",result.identity.album).apply()
        }
        clear()
        _report.value=_report.value.copy(phase=Confirmation.ENDED,reason="Outra versão aceita explicitamente",
            alternative=false,fallback=null)
        return result.identity
    }
    val canRemember get()=pkg==ExternalPlaybackBridge.TIDAL && active?.target?.nativeId!=null &&
        observed?.externalId?.matches(Regex("[1-9][0-9]{0,18}"))==true

    fun observe(controller: MediaController, mode: Int) {
        val attempt = active ?: return
        if (controller.packageName != pkg || attempt.token != null && controller.sessionToken != attempt.token) {
            end("Sessão alterada")
            return
        }
        if (attempt.elapsed >= LATE_MS) return end("Prazo de confirmação encerrado")
        val result = current ?: return
        if (mode != State.STATE_PLAYING || result.identity.provider != pkg) return

        val actual=result.identity
        val evidence=attempt.expected.evidence(actual)
        val alternative=attempt.target.kind==Subject.TRACK && actual.valid &&
            attempt.target.primary.creditKey()==actual.primary.creditKey() &&
            attempt.target.composition==actual.composition && evidence==Evidence.CONFLICT &&
            actual!=attempt.initial
        _report.value=_report.value.copy(candidate=actual.summary,evidence=evidence,alternative=alternative,
            identifiers=listOfNotNull("ID externo".takeIf { actual.externalId!=null },"ISRC".takeIf { actual.isrc!=null },
                actual.number?.let { "Faixa $it" },actual.disc?.let { "Disco $it" }).joinToString())
        if (evidence.accepted) {
            confirm(attempt,result)
        } else if (alternative) {
            if (_report.value.pending && _report.value.reason!="Conferindo edição") {
                _report.value=_report.value.copy(reason="Conferindo edição")
                job?.cancel()
                job=app.scope.launch {
                    delay(1800)
                    if(active===attempt && report.value.pending) {
                        if(report.value.alternative) offer(attempt,"A sessão informou outra gravação ou edição")
                        else listenOnly("Metadados em atualização")
                    }
                }
            }
        } else if (attempt.initial?.differentContent(result.identity) == true &&
            attempt.target.differentContent(result.identity)) {
            // An intervening track invalidates the notice and all its actions.
            // During a rapid A -> B selection the callback for A can arrive
            // first. Keep only the bounded listener for B in that case.
            if (_report.value.pending) listenOnly("A sessão mudou de faixa")
            else if (_report.value.offer) end("A sessão mudou de faixa")
        }
    }

    private fun confirm(attempt: Attempt, result: Reference) {
        val target = attempt.target
        clear()
        if (ProviderRegistry[pkg]!=null && result.identity.provider==pkg && target.kind == Subject.TRACK && target.nativeId != null &&
            target.duration != null && result.identity.duration != null && target.album != null &&
            target.matches(result.identity)) {
            // A tolerant playback match must never teach the transport a
            // permanent ID for another edition.
            val key = key(target)
            // Opaque session IDs stay in memory. Persist only a stable catalog ID or a sanitized link.
            val numeric = result.identity.externalId?.takeIf {
                pkg==ExternalPlaybackBridge.TIDAL && it.matches(Regex("[1-9][0-9]{0,18}"))
            }
            links.edit().putString("id:$key",numeric).putString("uri:$key",result.uri?.toString()).apply()
        }
        _report.value = _report.value.copy(confirmed=result.identity.summary,candidate=result.identity.summary,
            evidence=attempt.expected.evidence(result.identity),alternative=false,elapsed=attempt.elapsed,
            reason="Reprodução correspondente observada",phase=Confirmation.CONFIRMED,fallback=null)
    }

    fun start(source: String, controller: MediaController?, target: MediaIdentity,
              test: DirectMethod? = null, userLink: String? = null, restart: Boolean = false) {
        if (!authorized(source,controller) || target.provider!=null && target.provider!=source) return
        val prior = active
        if (test == null && userLink == null && prior != null && prior.target == target && source == pkg &&
            prior.token == controller?.sessionToken && _report.value.pending) return
        clear()
        pkg = source
        val ref = (prepared[target] ?: reference(target))?.takeIf { it.identity.provider==source }
        val id = ref?.identity?.externalId
        val uri = if (userLink != null) ProviderRegistry.link(source,userLink,target.kind) else ref?.uri
        val requestId = ++sequence
        _report.value = DirectReport(requestId=requestId,requested=target.label,album=target.album,version=target.version,origin=when {
            userLink != null -> "Link informado"
            ref != null -> ref.origin
            else -> "Título completo, artista e álbum disponível"
        })
        if (!target.valid || userLink != null && uri == null) {
            _report.value = _report.value.copy(phase=Confirmation.ENDED,
                reason=if (!target.valid) "Metadados insuficientes" else "Link incompatível")
            app.messages.tryEmit(_report.value.reason.orEmpty())
            return
        }

        val live = try { controller?.playbackState } catch (_: RuntimeException) { null }
        val method = DirectMethod.entries.firstOrNull { method ->
            (test == null || test == method) && (userLink == null || method == DirectMethod.URI) &&
                (method != DirectMethod.ID || id != null) && (method != DirectMethod.URI || uri != null) &&
                live != null && live.actions and method.action != 0L
        }
        val slot=ref?.slot?.takeIf { candidate ->
            test==null && userLink==null && live!=null && live.activeQueueItemId!=candidate &&
                live.actions and State.ACTION_SKIP_TO_QUEUE_ITEM!=0L && queue.count { it.slot==candidate }==1
        }
        val expected = if (method == DirectMethod.ID || slot!=null) target.copy(provider=source,externalId=id,
            isrc=target.isrc ?: ref?.identity?.isrc) else target
        val attempt = Attempt(requestId,target,controller?.sessionToken,current?.identity,expected,uri)
        active = attempt
        val playing = current
        if (!restart && test == null && userLink == null && target.kind == Subject.TRACK && live?.state == State.STATE_PLAYING &&
            playing != null && playing.identity.provider == source && expected.confirmsPlayback(playing.identity)) {
            _report.value = _report.value.copy(method="Faixa já em reprodução")
            confirm(attempt,playing)
            return
        }
        if (method == null && slot==null || controller == null) {
            val reason = if (controller == null) "Sessão indisponível" else "Método ou identificação indisponível"
            if (test != null) end(reason) else offer(attempt,reason)
            return
        }
        _report.value = _report.value.copy(method=if(slot!=null) "Item da fila externa" else method?.label,reason="Aguardando confirmação",phase=Confirmation.WAITING)
        try {
            // Dispatch exactly once. A delayed callback is not evidence that
            // the app rejected the command, so never automatically replay it.
            val controls = controller.transportControls
            if(slot!=null) controls.skipToQueueItem(slot) else when (requireNotNull(method)) {
                DirectMethod.ID -> controls.playFromMediaId(requireNotNull(id),target.extras())
                DirectMethod.SEARCH -> controls.playFromSearch(target.query,target.extras())
                DirectMethod.URI -> controls.playFromUri(requireNotNull(uri),target.extras())
            }
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            end("Pedido cancelado")
            throw cancel
        } catch (_: RuntimeException) {
            if (test != null) end("Comando indisponível") else offer(attempt,"Comando indisponível")
            return
        }
        if (active !== attempt) return
        job = app.scope.launch {
            delay(WAIT_MS)
            if (active !== attempt) return@launch
            if (!authorized(source,controller)) return@launch end("Sessão ou acesso alterado")
            if (attempt.elapsed >= LATE_MS) return@launch end("Prazo de confirmação encerrado")
            if (test != null) listenOnly("Sem confirmação da sessão")
            else offer(attempt,"Sem confirmação da sessão")
        }
    }

    private fun offer(attempt: Attempt, reason: String) {
        if (active !== attempt) return
        handoff = fallback(attempt.target,attempt.uri)
        _report.value = _report.value.copy(phase=Confirmation.OPTIONS,reason=reason,
            elapsed=attempt.elapsed,fallback=handoff?.label)
        job = app.scope.launch {
            delay(NOTICE_MS)
            if (active === attempt) listenOnly(reason)
        }
    }

    private fun listenOnly(reason: String) {
        val attempt = active ?: return
        if (_report.value.phase == Confirmation.LISTENING) return
        job?.cancel()
        handoff = null
        _report.value = _report.value.copy(phase=Confirmation.LISTENING,reason=reason,
            elapsed=attempt.elapsed,fallback=null)
        job = app.scope.launch {
            delay((LATE_MS-attempt.elapsed).coerceAtLeast(0L))
            if (active === attempt) end("Prazo de confirmação encerrado")
        }
    }

    private fun fallback(target: MediaIdentity, uri: Uri?): Handoff? {
        fun resolve(intent: Intent, label: String): Handoff? {
            intent.setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val component = intent.resolveActivity(app.packageManager) ?: return null
            if (component.packageName != pkg) return null
            return Handoff(label,intent.setComponent(component))
        }
        return try {
            uri?.let { resolve(Intent(Intent.ACTION_VIEW,it),"Abrir conteúdo") }
                ?: resolve(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtras(target.extras()),"Solicitar por pesquisa")
                ?: resolve(Intent(Intent.ACTION_SEARCH).putExtra(SearchManager.QUERY,target.query),"Pesquisar no aplicativo")
                ?: app.packageManager.getLaunchIntentForPackage(pkg)?.let { resolve(it,"Abrir aplicativo") }
        } catch (_: RuntimeException) { null }
    }

    fun interrupt() = end("Outro comando foi solicitado")

    fun offeredTarget(requestId: Long): MediaIdentity? =
        active?.takeIf { it.id == requestId && _report.value.offer }?.target

    fun dismiss(requestId: Long) {
        if (offeredTarget(requestId) != null) listenOnly("Aviso dispensado")
    }

    fun open(requestId: Long, source: String, controller: MediaController?) {
        val action = handoff ?: return
        val target = offeredTarget(requestId) ?: return
        if (source != pkg || !authorized(pkg,controller)) return
        try {
            app.startActivity(action.intent)
            clear()
            active = Attempt(++sequence,target,null,current?.identity,target,null)
            _report.value = _report.value.copy(requestId=sequence,method=action.label,phase=Confirmation.IDLE,fallback=null)
            listenOnly("Aplicativo aberto · aguardando a sessão")
        } catch (_: RuntimeException) {
            end("Não foi possível abrir o aplicativo")
            app.messages.tryEmit("Não foi possível abrir o aplicativo selecionado.")
        }
    }
}
