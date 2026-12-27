package com.andrewdebug.astraly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewdebug.astraly.data.*
import kotlinx.coroutines.*

private enum class ShelfSource(val label: String) {
    LIBRARY("Biblioteca"),ALBUMS("Álbuns"),ARTIST("Discografia"),FAVORITES("Favoritos"),
    HISTORY("Histórico"),PHYSICAL("Coleção física"),EXPLORE("Descobertas")
}

private fun groupRecords(songs: List<Track>)=songs.asSequence().filter { !it.album.isNullOrBlank() }
    .groupBy { it.discKey() }.values.map { discFrom(it.first(),it) }

private suspend fun MusicViewModel.discography(artist: CatalogRoute): List<DiscRecord> {
    val route=if(artist.id.startsWith("resolve:")) resolver.resolve(artist) ?: return emptyList() else artist
    var page=metadata.load(route.id,false,route.name,null)
    for(i in page.sections.indices) {
        if(page.sections[i].kind==SectionKind.RELATED) continue
        var budget=3
        while(page.sections[i].cards.isNotEmpty() && page.sections[i].next!=null && budget-- > 0) {
            page=metadata.more(route.id,page,i)
        }
    }
    return page.sections.filterNot { it.kind==SectionKind.RELATED }.flatMap { it.cards }.map {
        DiscRecord("album:"+it.id,it.name,page.name,it.cover,emptyList(),it.year.orEmpty())
    }
}

@Composable
private fun FlowOptions(options: List<Option>,empty: String="Nenhum item") {
    if(LocalDisplay.current!=null) WheelList(options,empty=empty)
    else LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(bottom=LocalBottomSpace.current+12.dp)) {
        if(options.isEmpty()) item { Text(empty,Modifier.padding(20.dp)) }
        items(options) { item ->
            Row(Modifier.fillMaxWidth().clickable(enabled=item.enabled,role=Role.Button,onClick=item.run)
                .heightIn(min=56.dp).padding(horizontal=18.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
                if(item.art!=null) Cover(item.art,Modifier.size(42.dp),item.song?.id)
                Column(Modifier.weight(1f).padding(horizontal=9.dp)) {
                    Text(item.title,style=MaterialTheme.typography.titleMedium)
                    item.note?.let { Text(it,style=MaterialTheme.typography.bodySmall) }
                }
                if(item.enabled) Text("›")
            }
        }
    }
}

@Composable
internal fun CoverFlowBrowser(model: MusicViewModel,initialArtist: CatalogRoute?=null,
                              embedded: Boolean=false,back: ()->Unit) {
    val face=LocalDisplay.current?.face
    val desk=LocalDiscDesk.current
    val library by model.library.collectAsStateWithLifecycle()
    val shelf by model.discShelf.collectAsStateWithLifecycle()
    val vault by model.vault.collectAsStateWithLifecycle()
    val feed by model.home.albums.state.collectAsStateWithLifecycle()
    val playing by model.playback.state.collectAsStateWithLifecycle()
    var source by rememberSaveable { mutableStateOf(if(initialArtist!=null) ShelfSource.ARTIST else ShelfSource.LIBRARY) }
    var artist by remember { mutableStateOf(initialArtist) }
    var menu by rememberSaveable { mutableStateOf(false) }
    var detail by remember { mutableStateOf<DiscRecord?>(null) }
    var index by rememberSaveable(source,artist) { mutableIntStateOf(0) }
    var studio by remember { mutableStateOf(false) }
    var style by rememberFlowStyle()
    var failed by remember(source,artist) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val profile=artist ?: playing.current?.artistRoute()
    val historyRevision by model.historyRevision.collectAsStateWithLifecycle()
    // A new collection must not keep interactive covers from a pending request.
    val records by key(source,artist) {
    produceState<List<DiscRecord>?>(null,source,shelf,library,
            if(source==ShelfSource.PHYSICAL) vault else null,
            if(source==ShelfSource.EXPLORE) feed else null,if(source==ShelfSource.ARTIST) profile else null,
            if(source==ShelfSource.HISTORY) historyRevision else null,retry) {
            failed=false
            val filter=source
            value=try {
                withContext(Dispatchers.IO) {
                    val albums=shelf.filter { it.print==null && !it.key.startsWith("playlist:") }
                    val result=when(filter) {
                        ShelfSource.LIBRARY -> albums+groupRecords(library.history)
                        ShelfSource.ALBUMS -> albums.sortedBy { it.title.mediaKey() }
                        ShelfSource.PHYSICAL -> shelf.filter { it.print!=null || it.key in vault.records ||
                            it.key in vault.selections || it.key in vault.personal }
                        ShelfSource.FAVORITES -> groupRecords(library.favorites)
                        ShelfSource.HISTORY -> groupRecords(model.history("",LibraryOrder.ADDED,240).map { it.track })
                        ShelfSource.ARTIST -> profile?.let { model.discography(it) }.orEmpty()
                        ShelfSource.EXPLORE -> feed.items.map { item ->
                            val route=item.route(true)
                            DiscRecord("album:"+route.id,item.title,item.subtitle,item.cover,emptyList())
                        }
                    }
                    val existing=shelf.associateBy { it.key }
                    result.distinctBy { it.key }.map { existing[it.key] ?: it }
                }
            } catch(e: CancellationException) { throw e }
            catch(_: Exception) { failed=true; emptyList() }
        }
    }
    val rows=records.orEmpty()
    val selected=rows.getOrNull(index.coerceIn(0,rows.lastIndex.coerceAtLeast(0)))
    val show=detail
    fun pop() {
        when {
            menu -> menu=false
            detail!=null -> detail=null
            else -> back()
        }
    }
    WheelBack(menu || show!=null) { pop() }
    BackHandler(LocalTabVisible.current && !embedded) { pop() }
    val ground=style.surface(face)
    val ink=contrast(ground)
    val display=face ?: remember { Face(WheelKind.SILVER,WheelKind.SILVER.defaults,false) }
    CompositionLocalProvider(LocalAlbumPhotos provides remember(vault) { vault.artwork() }) {
        if(studio) CoverFlowStudio(style,rows,vault,index,{ studio=false }) { style=it; studio=false }
        Column(Modifier.fillMaxSize().padding(bottom=if(face==null) LocalBottomSpace.current else 0.dp)) {
            if(face==null) ReturnStrip(if(show!=null) show.title else "Cover Flow",::pop)
            if(menu) {
                FlowOptions(buildList {
                    ShelfSource.entries.forEach { choice ->
                        add(Option(choice.label,if(choice==ShelfSource.ARTIST) profile?.name else null) {
                            if(choice==ShelfSource.ARTIST) artist=profile
                            source=choice; index=0; menu=false; detail=null; retry++
                        })
                    }
                    add(Option("Cover Flow Studio",symbol=8){ studio=true })
                })
            } else if(show!=null) {
                key(show.key) { FlowAlbum(model,show) { route ->
                    artist=route; source=ShelfSource.ARTIST; index=0; detail=null
                } }
            } else {
                val label=if(source==ShelfSource.ARTIST) profile?.name ?: source.label else source.label
                val compact=face!=null
                Column(Modifier.fillMaxSize().background(ground),horizontalAlignment=Alignment.CenterHorizontally) {
                    Row(Modifier.fillMaxWidth().heightIn(min=if(compact) 28.dp else 46.dp).padding(horizontal=10.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Letter(display,"▾  "+label,Modifier.weight(1f).clickable { menu=true }.padding(vertical=6.dp),
                            if(compact) 12 else 16,ink,strong=true)
                        if(selected!=null) Letter(display,"${index.coerceIn(rows.indices)+1} / ${rows.size}",
                            size=11,ink=ink.copy(.72f))
                        Letter(display,"Studio",Modifier.clickable { studio=true }.padding(7.dp),12,ink,strong=true)
                    }
                    if(selected==null) {
                        BindWheel({ false },{ menu=true })
                        Box(Modifier.weight(1f).fillMaxWidth().clickable { menu=true },Alignment.Center) {
                            Letter(display,when {
                                records==null -> "Carregando…"
                                failed -> "Não foi possível carregar · escolher coleção"
                                else -> "Escolher outra coleção"
                            },size=14,ink=ink,lines=2)
                        }
                    } else {
                        var stable by remember(selected.key) { mutableStateOf(false) }
                        LaunchedEffect(selected.key) { delay(650); stable=true }
                        if(stable && vault.edition(selected.key)==null && selected.cover==null)
                            locatePressing(desk,selected,vault)
                        key(source,artist) {
                            FlowStage(rows,vault,style,index,{index=it},{detail=it},Modifier.weight(1f).fillMaxWidth())
                        }
                        Column(Modifier.fillMaxWidth().clickable(role=Role.Button,onClickLabel="Abrir álbum") { detail=selected }
                            .padding(horizontal=10.dp,vertical=if(compact) 4.dp else 18.dp),
                            horizontalAlignment=Alignment.CenterHorizontally) {
                            Letter(display,selected.title,size=if(compact) 14 else 23,ink=ink,strong=true,
                                lines=if(compact) 1 else 2,center=true)
                            Letter(display,listOf(selected.artist,selected.year).filter { it.isNotBlank() }.joinToString(" · "),
                                size=if(compact) 11 else 15,ink=ink.copy(.74f),center=true)
                            if(!compact) Letter(display,"Abrir álbum  ›",Modifier.padding(top=15.dp),14,ink,strong=true)
                        }
                        if(embedded && face!=null) Letter(display,"Coleções",Modifier.clickable { menu=true },11,ink)
                    }
                }
            }
        }
    }
}

@Composable
private fun FlowAlbum(model: MusicViewModel,seed: DiscRecord,discography: (CatalogRoute)->Unit) {
    var album by remember { mutableStateOf(seed) }
    var loading by remember { mutableStateOf(false) }
    var add by remember { mutableStateOf(false) }
    val desk=LocalDiscDesk.current
    val catalog=LocalCatalog.current
    val player=model.playback
    val songs=album.songs
    val first=songs.firstOrNull()
    val route=album.route?.let { CatalogRoute(it,album.title,true,album.cover,album.artist) }
        ?: first?.albumRoute(album.artist)
    LaunchedEffect(seed.key) {
        if(seed.ordered || seed.print!=null || route==null) return@LaunchedEffect
        loading=true
        try {
            val target=if(route.id.startsWith("resolve:")) model.resolver.resolve(route) ?: return@LaunchedEffect else route
            var page=model.metadata.load(target.id,true,target.name,null)
            if(page.name.editionTag()!=seed.title.editionTag()) return@LaunchedEffect
            val pos=page.sections.indexOfFirst { it.kind==SectionKind.TRACKS }
            if(pos<0) return@LaunchedEffect
            var budget=12
            while(page.sections[pos].next!=null && budget-- > 0) page=model.metadata.more(target.id,page,pos)
            val list=page.sections[pos]
            if(list.next!=null || list.tracks.isEmpty()) return@LaunchedEffect
            val full=list.tracks.map { it.copy(album=page.name,albumId=target.id,cover=it.cover ?: page.cover) }
            album=seed.copy(title=page.name,artist=page.artists.firstOrNull()?.name ?: seed.artist,
                cover=seed.cover ?: page.cover,year=page.year ?: seed.year,songs=full,ordered=true)
        } catch(e: CancellationException) { throw e }
        catch(_: Exception) { /* Keep the available offline list. */ }
        finally { loading=false }
    }
    if(add) PlaylistDialog(model,batch=songs) { add=false }
    val artist=first?.artistRoute() ?: CatalogRoute("resolve:artist:"+album.key,album.artist,evidenceAlbum=album.title)
    val complete=album.ordered || album.print!=null
    val local=songs.isNotEmpty() && songs.none { it.id.startsWith("connect:") }
    FlowOptions(buildList {
        add(Option(album.title,listOf(album.artist,album.year,if(loading) "Buscando faixas…" else trackCount(songs.size))
            .filter { it.isNotBlank() }.joinToString(" · "),11,album.cover,enabled=false){})
        if(local) {
            add(Option(if(complete) "Reproduzir álbum" else "Ouvir faixas disponíveis",symbol=0) { player.playAll(songs) })
            add(Option("Adicionar à fila",symbol=4) { player.appendAlbum(songs); model.messages.tryEmit("Adicionado à fila") })
            add(Option("Adicionar à playlist",symbol=4) { add=true })
        } else if(player.external && album.print==null) {
            add(Option("Solicitar álbum no Connect") { player.request(album.identity()) })
        }
        if(desk!=null) add(Option("Abrir estojo físico",symbol=11){ desk.go(DiscPage.BOX,album) })
        if(route!=null) add(Option("Página do álbum",symbol=11){ catalog(route) })
        if(album.print==null) {
            add(Option("Discografia · "+album.artist,symbol=12){ discography(artist) })
            add(Option("Página do artista",symbol=12){ catalog(artist) })
        }
        songs.forEachIndexed { i,t ->
            add(Option(t.title,t.artist,song=t,enabled=local || player.external){
                if(local) player.playAll(songs,i) else player.playNow(t)
            })
        }
    })
}
