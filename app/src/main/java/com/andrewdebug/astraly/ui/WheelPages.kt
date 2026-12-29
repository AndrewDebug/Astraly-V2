package com.andrewdebug.astraly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.ui.WheelPage.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun directoryOptions(p: WheelPage, f: Face, state: PlaybackState, go: (WheelPage)->Unit): List<Option> {
    val pages = when {
        p==MUSIC -> musicMenu
        f.kind==WheelKind.MOD -> listOf(shortcuts[f.style.shortcut])+mainMenu.filterNot { it==shortcuts[f.style.shortcut] }
        f.kind==WheelKind.HIFI -> listOf(NOW,LAB,QUEUE)+mainMenu.drop(1).filterNot { it==LAB || it==QUEUE }
        else -> mainMenu
    }
    return pages.map { dest ->
        val note = when(dest) {
            NOW -> state.current?.title?.takeUnless { f.kind==WheelKind.CARBON }
            CONNECT -> state.remote?.via
            MUSIC -> if(f.kind==WheelKind.MOD) "Biblioteca" else null
            else -> null
        }
        Option(dest.title,note,dest.icon,song=state.current.takeIf { dest==NOW }) { go(dest) }
    }
}

@Composable
internal fun Directory(p: WheelPage,state: PlaybackState,routes: WheelNav,model: MusicViewModel) {
    val library by model.library.collectAsStateWithLifecycle()
    val context = remember(library) {
        (library.history.asSequence()+library.favorites.asSequence()+library.downloads.asSequence())
            .distinctBy { it.albumId ?: it.cover ?: it.id }.take(4).toList()
    }
    val f=checkNotNull(LocalDisplay.current).face
    val options=directoryOptions(p,f,state,routes::go)
    if(f.kind==WheelKind.CLOUD) Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) { WheelList(options,true,context=context) }
        Row(Modifier.fillMaxWidth().background(f.edge).clickable { routes.go(NOW) }.padding(horizontal=12.dp,vertical=4.dp)) {
            Letter(f,"☁  "+(state.current?.title ?: f.label),Modifier.weight(1f),size=11,strong=true)
            Letter(f,"★  ♫  ♥",size=11,ink=f.signal)
        }
    } else WheelList(options,true,context=context)
}

@Composable
internal fun WheelSettings(model: MusicViewModel,p: WheelPage,routes: WheelNav,state: PlaybackState) {
    val desk = LocalDiscDesk.current
    val library by model.library.collectAsStateWithLifecycle()
    val song = state.current
    val open = LocalCatalog.current
    if(p==SETTINGS) {
        WheelList(buildList {
            listOf(STUDIO,COLLECTION,GALLERY,CONNECT).forEach { add(Option(it.title,symbol=it.icon){ routes.go(it) }) }
            if(!state.external) add(Option("Áudio e efeitos",symbol=6) { routes.audio=true })
            listOf(PREFERENCES,STATS,ABOUT).forEach { add(Option(it.title,symbol=8){ routes.go(it) }) }
        },true)
        return
    }
    if(song==null) return WheelList(emptyList(),empty="Sem reprodução")
    val player = model.playback
    var more by remember(song.id) { mutableStateOf(false) }
    if(more && !state.external) TrackActions(model,song,null,{ more=false }){ player.playNow(song) }
    WheelList(buildList {
        add(Option(song.artist,symbol=12) { open(song.artistRoute()) })
        song.albumRoute(state.remote?.albumArtist)?.let { route ->
            add(Option(route.name,symbol=11,art=song.cover) { open(route) })
        }
        if(!state.external) {
            val saved = library.favorites.any { it.id==song.id }
            add(Option(if(saved) "Retirar dos favoritos" else "Favoritar",symbol=9){ model.save { favorite(song) } })
            add(Option("Mais ações da faixa") { more=true })
        }
        if(state.canShuffle) add(Option("Aleatório",if(state.shuffle) "Ativado" else null){ player.shuffle() })
        if(state.canRepeat) add(Option("Repetição",when(state.repeat){ 1 -> "Faixa"; 2 -> "Todas"; else -> null }){ player.repeat() })
        listOf(QUEUE,VERSES,LAB,CONNECT).forEach { add(Option(it.title,symbol=it.icon){ routes.go(it) }) }
        if(desk!=null) add(Option("Explorar estojo físico",symbol=11) {
            desk.go(DiscPage.BOX,desk.playing(song,model.discShelf.value))
        })
    })
}

private class SongMenu(val song: Track, val play: () -> Unit)
@Composable
private fun songOptions(model: MusicViewModel): (SongMenu) -> Unit {
    var menu by remember { mutableStateOf<SongMenu?>(null) }
    menu?.let { TrackActions(model,it.song,null,{ menu=null },play=it.play) }
    return { menu=it }
}

private fun songRow(song: Track, show: (SongMenu)->Unit, play: ()->Unit) =
    Option(song.title,song.artist,art=song.cover,song=song,more={ show(SongMenu(song,play)) },run=play)

@Composable
internal fun WheelLibrary(model: MusicViewModel,routes: WheelNav,p: WheelPage,mix: String,record: String,
                          selectMix: (String)->Unit,selectRecord: (String)->Unit) {
    val library by model.library.collectAsStateWithLifecycle()
    val albums by model.albums.collectAsStateWithLifecycle()
    val shelf = if(p==MIXES || p==MIX || p==EDIT) rememberShelf(library) else emptyList()
    val row = shelf.find { it.key==mix }
    if(p==MIX || p==EDIT) return WheelPlaylist(model,routes,library,row,mix,p==EDIT,selectMix)
    val show = songOptions(model)
    val player = model.playback
    val revision by model.historyRevision.collectAsStateWithLifecycle()
    var limit by rememberSaveable { mutableIntStateOf(80) }
    val songs by produceState<List<Track>?>(null,library,albums,p,mix,record,limit,revision) {
        value = withContext(Dispatchers.Default) {
            when(p) {
                MIXES -> emptyList()
                HISTORY -> try { model.history("",LibraryOrder.ADDED,limit+1).map { it.track } }
                    catch (_: java.io.IOException) { library.history }
                FILES -> library.downloads
                LIKES -> library.favorites
                OFFLINE -> albums.find { it.id==record }?.tracks.orEmpty()
                else -> {
                    val all = (library.downloads+library.favorites+library.playlists.values.flatten()+
                        albums.flatMap { it.tracks }+library.history).distinctBy { it.id }
                    when(p) {
                        ARTISTS -> all.filter { it.artist.isNotBlank() }.distinctBy { it.artistId ?: it.artist }
                            .sortedBy { it.artist.lowercase() }
                        ALBUMS -> {
                            val local = albums.mapTo(hashSetOf()) { it.id }
                            all.filter { !it.album.isNullOrBlank() && it.albumId !in local }
                                .distinctBy { it.albumId ?: (it.artist+"/"+it.album) }.sortedBy { it.album?.lowercase() }
                        }
                        else -> all.sortedBy { it.title.lowercase() }
                    }
                }
            }
        }
    }
    val transfers = if(p==FILES) model.transfers.collectAsStateWithLifecycle().value.values.toList() else emptyList()
    // Do not replace restored scroll/selection with a temporary one-row empty menu.
    val entries = songs ?: return WheelList(emptyList(),empty="Carregando…")
    WheelList(buildList {
        when(p) {
            MIXES -> {
                add(Option("Criar playlist",symbol=4){ selectMix(""); routes.go(EDIT) })
                shelf.forEach { list -> add(Option(list.mix.name,list.status,4,list.mix.tracks.firstOrNull()?.cover) {
                    selectMix(list.key); routes.go(MIX)
                }) }
            }
            ALBUMS -> {
                albums.forEach { album -> add(Option(album.title,"Offline · "+trackCount(album.tracks.size),11,
                    album.tracks.firstOrNull()?.cover,album.tracks.firstOrNull()){ selectRecord(album.id); routes.go(OFFLINE) }) }
                entries.forEach { song -> song.albumRoute(null)?.let { route ->
                    add(Option(song.album.orEmpty(),song.artist,11,song.cover,song){ routes.detail(route) })
                } }
            }
            ARTISTS -> entries.forEach { song -> add(Option(song.artist,symbol=12,art=song.cover){ routes.detail(song.artistRoute()) }) }
            else -> {
                transfers.forEach { job ->
                    val resume = job.paused || job.failed
                    val action = if(resume) DownloadAction.RESUME else DownloadAction.PAUSE
                    val label = if(resume) "Retomar" else "Pausar"
                    add(Option(label+" · "+job.track.title,job.stage,3) { model.controlDownload(job.track.id,action) })
                }
                entries.forEachIndexed { index,song -> add(songRow(song,show){ player.playAll(entries,index) }) }
                if(p==HISTORY && entries.size>limit) add(Option("Ver mais"){ limit+=80 })
            }
        }
        if(isEmpty()) add(Option("Buscar música","Nenhum item",2){ routes.go(SEARCH) })
    })
}

@Composable
internal fun WheelQueue(model: MusicViewModel,routes: WheelNav,state: PlaybackState) {
    val remote = state.remote
    val managed by model.playback.connect.order.view.collectAsStateWithLifecycle()
    val queue = remote?.queue.orEmpty()
    val counts = remember(queue) { queue.groupingBy { it.id }.eachCount() }
    val player = model.playback
    val show = songOptions(model)
    WheelList(buildList {
        state.current?.let { song -> add(Option(song.title,song.artist,0,song.cover,song){ routes.go(NOW) }) }
        if(remote==null) {
            if(state.current!=null) add(Option("Organizar fila",symbol=4){ routes.go(MANAGE) })
            state.upcoming.forEach { item ->
                add(songRow(item.track,show){ if(item in player.state.value.upcoming) player.playIndex(item.index) })
            }
        } else {
            managed.plan?.takeIf { it.source==remote.packageName }?.let { p ->
                add(Option("Sequência Astraly",managed.phase.label,enabled=false){})
                p.order.forEachIndexed { i,n ->
                    val t=p.tracks[n]
                    add(Option((if(i==p.cursor) "● " else "")+t.title,t.artist,art=t.cover) {
                        player.connect.order.select(i)
                    })
                }
                add(Option("Encerrar sequência") { player.connect.order.clear() })
                add(Option("Fila de "+remote.label,enabled=false){})
            }
            if(queue.isEmpty()) add(Option("Fila não disponibilizada",remote.via,enabled=false){})
            queue.forEach { item ->
                val current = item.id==remote.activeItem
                val enabled = remote.actions.queue && item.id!=-1L && counts[item.id]==1 && !current
                add(Option(item.title ?: "—",item.artist,if(current) 0 else 1,enabled=enabled){
                    player.select(item,remote)
                })
            }
        }
    })
}

@Composable
internal fun WheelSearch(model: MusicViewModel) {
    val f = checkNotNull(LocalDisplay.current).face
    val focus = LocalFocusManager.current
    val retro = LocalRetroDeck.current
    val state = model.search
    val library by model.library.collectAsStateWithLifecycle()
    val show = songOptions(model)
    val open = LocalCatalog.current
    fun submit() { focus.clearFocus(); model.submit() }
    Column {
        Row(Modifier.fillMaxWidth().background(f.edge).padding(start=9.dp),verticalAlignment=Alignment.CenterVertically) {
            BasicTextField(state.query,model::editQuery,Modifier.weight(1f).semantics { contentDescription="Busca musical" },
                singleLine=true,textStyle=MaterialTheme.typography.bodyLarge.copy(color=f.text,fontFamily=f.type),
                cursorBrush=SolidColor(f.signal),keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
                keyboardActions=KeyboardActions(onSearch={ submit() }),decorationBox={ field ->
                    Box {
                        if(state.query.isBlank()) Letter(f,"Título, álbum ou artista",ink=f.quiet)
                        field()
                    }
                })
            if(retro!=null) Box(Modifier.heightIn(min=48.dp).clickable(role=Role.Button,onClick=::submit)
                .padding(horizontal=10.dp),Alignment.Center) {
                Stamp("Buscar",retro.readout,14,bold=true)
            } else Box(Modifier.size(width=48.dp,height=36.dp).clickable(role=Role.Button,onClickLabel="Buscar",onClick=::submit),Alignment.Center) {
                Letter(f,"→",size=21)
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            Category.entries.forEach { cat ->
                val on = state.category==cat
                Box(Modifier.heightIn(min=if(retro==null) 33.dp else 48.dp).background(if(on) f.accent else f.glass)
                    .clickable(role=Role.Tab){ focus.clearFocus(); model.submit(category=cat) }.padding(horizontal=10.dp),
                    Alignment.Center) { Letter(f,cat.label,size=12,ink=if(on) contrast(f.accent) else f.text) }
            }
        }
        key(state.query,state.category) {
            WheelList(buildList {
                val result = state.results
                if(result!=null) {
                    result.collections.forEach { item ->
                        val album = state.category==Category.ALBUMS || state.category==Category.ALL && "list=" in item.url
                        add(Option(item.title,item.subtitle,if(album) 11 else 12,item.cover) { open(item.route(album)) })
                    }
                    result.tracks.forEach { song -> add(songRow(song,show){ model.playback.playNow(song) }) }
                } else if(!state.loading && !state.error) library.searches.forEach { query ->
                    add(Option(query,symbol=2){ focus.clearFocus(); model.submit(query) })
                }
                if(state.loading) add(Option("Buscando…",enabled=false){})
                else if(state.error || state.more) add(Option(if(state.error) "Tentar novamente" else "Ver mais"){ model.retry() })
            },empty=if(state.results!=null) "Nenhum resultado" else "Buscar no YouTube Music")
        }
    }
}

@Composable
internal fun WheelCatalog(model: MusicViewModel,route: CatalogRoute,page: CatalogDetail,tracks: List<Track>,
                          complete: Boolean,external: Boolean,variant: Boolean,more: (Int)->Unit) {
    val open = LocalCatalog.current
    val show = songOptions(model)
    val player = model.playback
    val navigation=LocalWheelRoutes.current
    WheelList(buildList {
        if(!route.album && navigation!=null) add(Option("Cover Flow",page.name,11) { navigation.explore(route) })
        add(Option(page.name,if(variant) "YouTube Music · edição convencional" else "YouTube Music",
            art=page.cover ?: route.cover,enabled=false){})
        if(tracks.isNotEmpty()) {
            if(external) {
                val credit = page.artists.firstOrNull()?.name ?: route.artist ?: tracks.first().artist
                val target = if(route.album) MediaIdentity(Subject.ALBUM,page.name,credit,page.name,
                    albumArtist=credit,year=page.year,nativeId=route.id)
                    else MediaIdentity(Subject.ARTIST,page.name,page.name,nativeId=route.id)
                add(Option("Ouvir na fonte externa",symbol=0,enabled=target.valid){ player.request(target) })
            } else add(Option(if(complete) "Tocar em ordem" else "Carregando faixas…",symbol=0,enabled=complete){
                player.playAll(tracks)
            })
        }
        if(route.album) page.artists.forEach { artist ->
            add(Option(artist.name,symbol=12){ open(CatalogRoute(artist.id,artist.name)) })
        }
        page.sections.forEachIndexed { index,section ->
            val related = section.kind==SectionKind.RELATED
            if(section.cards.isNotEmpty()) add(Option(section.kind.title,enabled=false){})
            section.cards.forEach { card ->
                add(Option(card.name,if(related) card.year else listOfNotNull(page.name,card.year).joinToString(" · "),if(related) 12 else 11,card.cover) {
                    open(CatalogRoute(card.id,card.name,!related,card.cover,page.name.takeUnless { related },
                        page.artists.firstOrNull()?.id.takeUnless { related }))
                })
            }
            val songs = if(route.album && section.kind==SectionKind.TRACKS) tracks else section.tracks
            songs.forEachIndexed { i,song -> add(songRow(song,show){ player.playAll(songs,i) }) }
            if(section.next!=null) add(Option("Mais · "+section.kind.title){ more(index) })
        }
    })
}
