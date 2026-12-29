package com.andrewdebug.astraly.ui

import android.media.AudioManager
import android.provider.Settings
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.WheelStyle
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.ui.WheelPage.*
import com.andrewdebug.astraly.ui.pack.*

internal class UiDocument(val pack: UiPack, val images: Map<String,ImageBitmap>) {
    fun color(token: String) = Color(android.graphics.Color.parseColor(pack.hex(token)))
    val kind=WheelKind.entries.first { it.name.lowercase()==pack.theme.wheel }
    val style=with(pack.theme) {
        WheelStyle(glass=color("surface").toArgb(),accent=color("accent").toArgb(),
            dial=color("dial").toArgb(),body=color("surface").toArgb(),menuMode=2,
            type=when(font) { "mono" -> 2; "serif" -> 3; else -> 1 },
            sensitivity=sensitivity,feedback=feedback)
    }
}

@Composable
internal fun UiToolbar(document: UiDocument, model: MusicViewModel, routes: WheelNav, face: Face) {
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically) {
        Letter(face,document.pack.manifest.name,Modifier.weight(1f).padding(start=10.dp),14,strong=true)
        TextButton({ routes.go(GALLERY) }) { Letter(face,"Interfaces",size=13) }
        Box {
            var open by remember { mutableStateOf(false) }
            TextButton({ open=true }) { Letter(face,"Menu",size=13) }
            DropdownMenu(expanded=open,onDismissRequest={ open=false }) {
                for(page in listOf(HOME,SEARCH,MUSIC,ALBUMS,ARTISTS,MIXES,LIKES,FILES,QUEUE,VERSES,CONNECT,SETTINGS)) {
                    DropdownMenuItem(text={ Text(page.title) },onClick={
                        open=false
                        routes.go(page)
                    })
                }
                DropdownMenuItem(text={ Text("Voltar à Nebula") },onClick={
                    open=false
                    model.selectInterface(Identity.NEBULA.id)
                })
            }
        }
    }
}

internal class UiSession(
    val doc: UiDocument, val model: MusicViewModel, val state: PlaybackState, val routes: WheelNav,
    val face: Face, val dial: DialActions, val volume: AudioManager?, val back: () -> Unit,
    val push: (String)->Unit, val preview: Boolean=false
) {
    private val song=state.current
    private val player=model.playback
    fun enabled(n: UiNode): Boolean = when(n.action) {
        null -> false
        "playPause" -> song!=null && state.canToggle
        "nextTrack" -> state.hasNext
        "previousTrack" -> song!=null && state.canPrevious
        "seek" -> song!=null && state.canSeek
        "setVolume" -> volume?.isVolumeFixed==false
        "toggleFavorite" -> song!=null && !state.external && !song.id.startsWith("connect:")
        "toggleShuffle" -> state.canShuffle
        "toggleRepeat" -> state.canRepeat
        "openAlbum" -> song?.albumRoute(state.remote?.albumArtist)!=null
        "openArtist" -> !song?.artist.isNullOrBlank()
        "openLyrics" -> song!=null
        "openAudioLab" -> !state.external && song!=null
        else -> true
    }

    fun dispatch(n: UiNode) {
        if(preview) return
        val live=player.state.value
        if(!enabled(n) || live!=state || routes.nav.currentDestination?.route!=HOME.name) return
        when(n.action) {
            "playPause" -> player.toggle()
            "nextTrack" -> player.next()
            "previousTrack" -> player.previous()
            "seek" -> player.seek((live.duration*(requireNotNull(n.value)/100.0)).toLong())
            "setVolume" -> volume?.let {
                try {
                    val stream=AudioManager.STREAM_MUSIC
                    val step=it.getStreamMaxVolume(stream)*requireNotNull(n.value)/100
                    it.setStreamVolume(stream,step,AudioManager.FLAG_SHOW_UI)
                } catch (_: SecurityException) { /* fixed by device policy */ }
            }
            "toggleFavorite" -> song?.let { model.save { favorite(it) } }
            "toggleShuffle" -> player.shuffle()
            "toggleRepeat" -> player.repeat()
            "navigate" -> {
                val target=requireNotNull(n.target)
                if(target in doc.pack.pages) push(target) else routes.go(WheelPage.valueOf(target))
            }
            "goBack" -> back()
            "search" -> routes.go(SEARCH)
            "openAlbum" -> song?.albumRoute(state.remote?.albumArtist)?.let(routes::detail)
            "openArtist" -> song?.let { routes.detail(it.artistRoute()) }
            "openQueue" -> routes.go(QUEUE)
            "openLyrics" -> routes.go(VERSES)
            "openAudioLab" -> routes.go(LAB)
            "openConnect" -> routes.go(CONNECT)
        }
    }

    @Composable
    fun read(field: String): String {
        if(preview) return when(field) {
            "title" -> "Sua música"
            "artist" -> "Artista"
            "album" -> "Álbum"
            else -> "—"
        }
        val value=when(field) {
            "title" -> song?.title
            "artist" -> song?.artist
            "album" -> song?.album
            "state" -> when {
                state.failed -> "Indisponível"
                state.buffering -> "Carregando"
                state.playing -> "Tocando"
                song!=null -> "Em pausa"
                else -> "Parado"
            }
            "source" -> state.remote?.via ?: "Astraly"
            "connect" -> {
                val status by player.connect.status.collectAsStateWithLifecycle()
                when {
                    !status.enabled -> "Desativado"
                    !status.granted -> "Permissão necessária"
                    status.callbacks -> status.label
                    else -> "Aguardando sessão"
                }
            }
            "audio" -> if(state.external) null else state.audioLabel
            "volume" -> mediaVolume(volume)
            "favorite","favorites" -> {
                val lib by model.library.collectAsStateWithLifecycle()
                if(field=="favorites") lib.favorites.size.toString()
                else if(song==null || state.external) null
                else if(lib.favorites.any { it.id==song.id }) "Favorita" else "Favoritar"
            }
            "queue" -> if(state.external) state.remote?.queue?.size?.toString() else state.upcoming.size.toString()
            "shuffle" -> if(state.external && state.remote?.shuffleMode==null) null else if(state.shuffle) "Aleatório" else "Em ordem"
            "repeat" -> if(state.external && state.remote?.repeatMode==null) null else when(state.repeat) {
                1 -> "Repetir faixa"
                2 -> "Repetir tudo"
                else -> "Sem repetição"
            }
            "duration" -> state.duration.takeIf { it>0 }?.let(::time)
            "position","progress" -> {
                val ms by player.position.collectAsStateWithLifecycle(player.positionMs)
                if(song==null || state.remote?.positionKnown==false) null
                else if(field=="position") time(ms)
                else if(state.duration>0) ((ms.toDouble()/state.duration).coerceIn(0.0,1.0)*100).toInt().toString()+"%" else null
            }
            else -> null
        }
        return value ?: "—"
    }
}

@Composable
internal fun mediaVolume(audio: AudioManager?): String? {
    if(audio==null) return null
    val resolver=LocalContext.current.contentResolver
    fun percent(): String {
        val stream=AudioManager.STREAM_MUSIC
        return (audio.getStreamVolume(stream)*100/audio.getStreamMaxVolume(stream).coerceAtLeast(1)).toString()+"%"
    }
    var value by remember(audio) { mutableStateOf(percent()) }
    DisposableEffect(resolver,audio) {
        val watcher=object: ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { value=percent() }
        }
        try { resolver.registerContentObserver(Settings.System.CONTENT_URI,true,watcher) }
        catch (_: SecurityException) { }
        onDispose { resolver.unregisterContentObserver(watcher) }
    }
    return value
}

@Composable
internal fun UiHome(doc: UiDocument, model: MusicViewModel, state: PlaybackState, routes: WheelNav,
                    face: Face, actions: DialActions, volume: AudioManager?) {
    val start=doc.pack.navigation.start
    var stack by rememberSaveable(doc.pack.key) { mutableStateOf(arrayListOf(start)) }
    val page=stack.lastOrNull()?.takeIf { it in doc.pack.pages } ?: start
    fun back() {
        if(stack.size>1) stack=ArrayList(stack.dropLast(1))
        else routes.go(GALLERY)
    }
    BackHandler(stack.size>1) { back() }
    val screen=LocalDisplay.current
    val wheel=DialActions(actions.owner to page,actions.enabled,
        { if(it==DialKey.MENU) screen?.let { s -> s.selector.backs[s.owner] }?.invoke() ?: back() else actions.click(it) },
        { stack=arrayListOf(start) },actions.rotate,actions.finish,actions.accelerating)
    val session=UiSession(doc,model,state,routes,face,wheel,volume,::back,{ next ->
        val index=stack.indexOf(next)
        stack=if(index<0) ArrayList(stack+next) else ArrayList(stack.take(index+1))
    })
    key(page) {
        UiTree(session,doc.pack.pages.getValue(page),Modifier.fillMaxSize(),doc.pack.navigation.transition)
    }
}
