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

internal data class DirectReport(
    val requested: String? = null, val confirmed: String? = null,
    val method: String? = null, val origin: String? = null,
    val reason: String? = null, val elapsed: Long? = null, val fallback: String? = null,
    val pending: Boolean = false, val offer: Boolean = false
)

private data class Reference(val identity: MediaIdentity, val uri: Uri?, val origin: String)
private data class Handoff(val label: String, val intent: Intent)

// Only public TIDAL share links, never stream URLs, arbitrary deep links or
// signed query strings. A session's opaque mediaId is NOT a TIDAL URL.
private fun tidalLink(value: String?, kind: Subject): Uri? {
    val uri = value?.let(Uri::parse) ?: return null
    if (uri.scheme != "https" || uri.authority !in setOf("tidal.com","www.tidal.com","listen.tidal.com")) return null
    val path = uri.pathSegments.dropWhile { it == "browse" }
    if (path.size !in 2..3 || path.first() != kind.name.lowercase() ||
        !path.last().matches(Regex("[1-9][0-9]{0,18}"))) return null
    return Uri.parse("https://tidal.com/${path.first()}/${path.last()}")
}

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
    fun validTrackLink(value: String) = tidalLink(value,Subject.TRACK) != null
    val hasId get() = current?.identity?.externalId != null
    val hasUri get() = current?.uri != null
    private var queue = emptyList<Reference>()
    private var request: MediaIdentity? = null
    val lastTarget get() = request
    private var handoff: Handoff? = null
    private var job: Job? = null
    private var started = 0L
    private var handedOff = false
    private var pkg = ""
    private var initial: MediaIdentity? = null
    private var initialPlaying = false
    private var state = State.STATE_NONE
    private val elapsed get() = SystemClock.elapsedRealtime() - started

    fun detach(source: String?, background: Boolean) {
        if (!handedOff || source != pkg || !background) job?.cancel()
        current = null
        queue = emptyList()
        if (!handedOff || !background) initial = null
        state = State.STATE_NONE
        handoff = null
        if (source != pkg || (!background && handedOff)) {
            _report.value = DirectReport()
            request = null
            handedOff = false
        } else if (!background || !handedOff) {
            if (_report.value.pending) _report.value = _report.value.copy(
                reason="Sessão interrompida",elapsed=elapsed,pending=false)
            request = null
            handedOff = false
        }
        _report.value = _report.value.copy(offer=false)
    }

    fun metadata(track: Track?, data: MediaMetadata?, session: RemoteSession) {
        val id = data?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)?.takeIf { it.isNotBlank() && it.length <= 512 }
        val number = session.trackNumber
        val year = data?.getLong(MediaMetadata.METADATA_KEY_YEAR)?.takeIf { it in 1000..9999 }?.toString()
        val isrc = id?.takeIf { it.startsWith("urn:isrc:",true) }?.substringAfterLast(':')
            ?.uppercase()?.takeIf { it.matches(Regex("[A-Z]{2}[A-Z0-9]{3}[0-9]{7}")) }
        val value = track?.identity()?.copy(provider=session.packageName,externalId=id,
            albumArtist=session.albumArtist,number=number,year=year,isrc=isrc)
        val uri = if (session.packageName == ExternalPlaybackBridge.TIDAL)
            tidalLink(data?.getString(MediaMetadata.METADATA_KEY_MEDIA_URI),Subject.TRACK)
                ?: tidalLink(id,Subject.TRACK) else null
        current = value?.let { Reference(it,uri,"Metadados da sessão") }
    }

    fun queue(items: List<MediaSession.QueueItem>?, source: String) {
        queue = items.orEmpty().mapNotNull { item ->
            val d = item.description
            val id = d.mediaId?.takeIf { it.isNotBlank() && it.length <= 512 } ?: return@mapNotNull null
            val identity = MediaIdentity(Subject.TRACK,d.title?.toString() ?: return@mapNotNull null,
                d.subtitle?.toString() ?: return@mapNotNull null, d.description?.toString(),
                provider=source,externalId=id)
            val uri = if (source == ExternalPlaybackBridge.TIDAL) tidalLink(d.mediaUri?.toString(),Subject.TRACK) else null
            Reference(identity,uri,"Fila da sessão")
        }
    }

    private fun key(target: MediaIdentity) = UUID.nameUUIDFromBytes(
        listOf(pkg,target.kind,target.nativeId,target.title.mediaKey(),target.artist.creditKey(),
            target.album?.mediaKey(),target.duration).joinToString("\u0000").toByteArray()).toString()

    private fun reference(target: MediaIdentity): Reference? {
        current?.takeIf { target.kind == Subject.TRACK && target.matches(it.identity) }?.let { return it }
        if (target.kind != Subject.TRACK) return null
        queue.singleOrNull { target.matches(it.identity) }?.let { return it }
        if (pkg != ExternalPlaybackBridge.TIDAL || target.nativeId == null) return null
        val key = key(target)
        val id = links.getString("id:$key",null)
        val uri = tidalLink(links.getString("uri:$key",null),target.kind)
        if (id == null && uri == null) return null
        return Reference(target.copy(provider=pkg,externalId=id),uri,"Correspondência confirmada")
    }

    fun observe(mode: Int) {
        state = mode
        val target = request ?: return
        val result = current ?: return
        if (!_report.value.pending || state != State.STATE_PLAYING || result.identity.provider != pkg) return
        if (handedOff && elapsed > 90_000L) {
            _report.value = _report.value.copy(pending=false,reason="Retorno fora do prazo",elapsed=elapsed)
            return
        }
        if (initialPlaying && initial == result.identity || !target.matches(result.identity)) return
        job?.cancel()
        if (pkg == ExternalPlaybackBridge.TIDAL && target.kind == Subject.TRACK && target.nativeId != null &&
            target.duration != null && result.identity.duration != null && target.album != null) {
            // Persist only numeric IDs actually reported for a confirmed match.
            // Do not persist arbitrary session strings, access tokens or URIs with parameters.
            val key = key(target)
            val numeric = result.identity.externalId?.takeIf { it.matches(Regex("[1-9][0-9]{0,18}")) }
            links.edit().putString("id:$key",numeric).putString("uri:$key",result.uri?.toString()).apply()
        }
        _report.value = _report.value.copy(confirmed=result.identity.label,elapsed=elapsed,
            reason="Reprodução correspondente observada",pending=false,offer=false)
        handedOff = false
    }

    fun start(source: String, controller: MediaController?, target: MediaIdentity,
              test: DirectMethod? = null, userLink: String? = null) {
        if (!authorized(source,controller)) return
        if (target == request && _report.value.pending && test == null && userLink == null) return
        job?.cancel()
        pkg = source
        request = target
        started = SystemClock.elapsedRealtime()
        initial = current?.identity
        initialPlaying = state == State.STATE_PLAYING
        handedOff = false
        handoff = null
        val ref = reference(target)
        val id = ref?.identity?.externalId
        val uri = if (userLink != null && source == ExternalPlaybackBridge.TIDAL) tidalLink(userLink,target.kind) else ref?.uri
        _report.value = DirectReport(requested=target.label,origin=when {
            userLink != null -> "Link informado"
            ref != null -> ref.origin
            else -> "Título e artista"
        })
        if (!target.valid || userLink != null && uri == null) {
            _report.value = _report.value.copy(reason=if (!target.valid) "Metadados insuficientes" else "Link incompatível")
            app.messages.tryEmit(_report.value.reason.orEmpty())
            return
        }
        job = app.scope.launch {
            val methods = if (test != null) listOf(test) else DirectMethod.entries
            for (method in methods) {
                if (userLink != null && method != DirectMethod.URI) continue
                val c = controller ?: break
                if (!authorized(pkg,c)) return@launch
                if (method == DirectMethod.ID && id == null || method == DirectMethod.URI && uri == null) continue
                try {
                    val live = c.playbackState ?: continue
                    if (live.actions and method.action == 0L) continue
                    _report.value = _report.value.copy(method=method.label,reason="Aguardando confirmação",pending=true)
                    val controls = c.transportControls
                    when (method) {
                        DirectMethod.ID -> controls.playFromMediaId(requireNotNull(id),target.extras())
                        DirectMethod.SEARCH -> controls.playFromSearch(target.query,target.extras())
                        DirectMethod.URI -> controls.playFromUri(requireNotNull(uri),target.extras())
                    }
                    delay(5000)
                    if (!_report.value.pending) return@launch
                    if (!authorized(pkg,c)) {
                        _report.value = _report.value.copy(pending=false,elapsed=elapsed,reason="Sessão ou acesso alterado")
                        return@launch
                    }
                    // Never override an intervening track change or a slow start.
                    if (current?.identity != initial || state != live.state || state == State.STATE_BUFFERING ||
                        initialPlaying && initial?.let(target::matches) == true) break
                } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                  catch (_: RuntimeException) { break }
            }
            val reason = when {
                controller == null -> "Sessão indisponível"
                _report.value.method == null -> "Método ou identificação indisponível"
                initialPlaying && initial == current?.identity -> "Sem nova confirmação da sessão"
                current?.identity != initial -> "Faixa ou edição diferente da solicitada"
                else -> "Reprodução não confirmada"
            }
            if (_report.value.origin == "Correspondência confirmada" && _report.value.method != null &&
                target.nativeId != null && current?.identity != initial) {
                val key = key(target)
                links.edit().remove("id:$key").remove("uri:$key").apply()
            }
            handoff = fallback(target,uri.takeUnless { current?.identity != initial && ref?.origin == "Correspondência confirmada" })
            _report.value = _report.value.copy(reason=reason,elapsed=elapsed,pending=false,
                fallback=handoff?.label,offer=test == null)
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

    fun interrupt() {
        if (!_report.value.pending) return
        job?.cancel()
        handedOff = false
        _report.value = _report.value.copy(pending=false,elapsed=elapsed,reason="Outro comando foi solicitado")
    }

    fun dismiss() { _report.value = _report.value.copy(offer=false) }

    fun open(source: String, controller: MediaController?) {
        val action = handoff ?: return
        if (source != pkg || !authorized(pkg,controller)) return
        dismiss()
        try {
            app.startActivity(action.intent)
            handedOff = true
            started = SystemClock.elapsedRealtime()
            _report.value = _report.value.copy(pending=true,method=action.label,elapsed=null,
                reason="Aplicativo aberto · reprodução não confirmada")
            job = app.scope.launch {
                delay(15_000)
                if (_report.value.pending) _report.value = _report.value.copy(pending=false,
                    elapsed=elapsed,reason="Sem confirmação da sessão")
            }
        } catch (_: RuntimeException) {
            _report.value = _report.value.copy(reason="Não foi possível abrir o aplicativo")
            app.messages.tryEmit("Não foi possível abrir o aplicativo selecionado.")
        }
    }
}
