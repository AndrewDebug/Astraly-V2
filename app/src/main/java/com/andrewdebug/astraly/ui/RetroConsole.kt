package com.andrewdebug.astraly.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.ui.WheelPage.*

internal val LocalRetroDeck=compositionLocalOf<RetroDeck?> { null }

@Composable
internal fun RetroConsole(k:RetroKit,model:MusicViewModel,state:PlaybackState,routes:WheelNav,
                          page:WheelPage?,back:()->Unit,screen:@Composable ()->Unit) {
    var studio by rememberSaveable { mutableStateOf(false) }
    if(studio) RetroStudio(model,k.kind,state.current) { studio=false }
    val deck=retroDeck(k,model,state,routes) { studio=true }
    val active=when(page) {
        HOME,NOW -> DeckKey.HOME
        SEARCH -> DeckKey.SEARCH
        MUSIC,SONGS,ALBUMS,ARTISTS,MIXES,MIX,EDIT,FILES,OFFLINE,LIKES,HISTORY -> DeckKey.MENU
        SETTINGS,STATS,LOOK,PREFERENCES,ABOUT -> DeckKey.SETTINGS
        GALLERY -> DeckKey.GALLERY
        else -> null
    }
    CompositionLocalProvider(LocalRetroDeck provides deck) {
        deck.Navigation(active,if(page==MUSIC) "Biblioteca" else page?.title ?: "Catálogo",back,screen)
    }
}

@Composable
internal fun RetroPage(k:RetroKit,model:MusicViewModel,state:PlaybackState,routes:WheelNav,page:WheelPage) {
    val deck=checkNotNull(LocalRetroDeck.current)
    when(page) {
        MUSIC -> Column {
            Row(Modifier.fillMaxWidth().padding(vertical=6.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                deck.Key(DeckKey.QUEUE,Modifier.weight(1f),deck.dock,"Fila",tint=Color.White)
                if(state.current!=null) deck.Key(DeckKey.LYRICS,Modifier.weight(1f),deck.dock,"Letras",tint=Color.White)
            }
            WheelList(buildList {
                for(p in listOf(ALBUMS,ARTISTS,MIXES,LIKES,FILES,SONGS,HISTORY,FLOW)) {
                    add(Option(p.title,symbol=p.icon) { routes.go(p) })
                }
            })
        }
        SETTINGS -> WheelList(buildList {
            add(Option("Retro Studio",k.kind.title,8) { deck.press(DeckKey.STUDIO) })
            add(Option("Todas as interfaces",symbol=8) { routes.go(GALLERY) })
            add(Option("Astraly Connect",state.remote?.via ?: "Astraly",7) { routes.go(CONNECT) })
            if(!state.external) add(Option("Equalizador e áudio",symbol=6) { routes.audio=true })
            add(Option("Audio Lab",symbol=6) { routes.go(LAB) })
            if(state.current!=null) add(Option("Opções da faixa",state.current.title,0) { routes.go(OPTIONS) })
            for(p in listOf(PREFERENCES,STATS,ABOUT)) add(Option(p.title,symbol=p.icon) { routes.go(p) })
        })
        else -> deck.Surface()
    }
}

// Wheel data and actions, touch-first presentation. No wheel cursor, miniature
// selection pane or focus-dependent activation inside the Retro utility screens.
@Composable
internal fun RetroDeck.Directory(options:List<Option>,empty:String) {
    if(options.isEmpty()) {
        Box(Modifier.fillMaxSize(),Alignment.Center) { Stamp(empty,ink,15,lines=4,center=true) }
        return
    }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(vertical=6.dp)) {
        items(options.size) { i ->
            val item=options[i]
            val icon=when(item.symbol) {
                0 -> Icons.Rounded.PlayArrow
                2 -> DeckKey.SEARCH.icon
                3 -> DeckKey.FILES.icon
                4 -> DeckKey.PLAYLISTS.icon
                5 -> DeckKey.LYRICS.icon
                6 -> DeckKey.LAB.icon
                7 -> DeckKey.SOURCE.icon
                8 -> DeckKey.SETTINGS.icon
                9 -> Icons.Rounded.Favorite
                10 -> Icons.Rounded.History
                11 -> DeckKey.ALBUMS.icon
                12 -> DeckKey.ARTISTS.icon
                else -> Icons.Rounded.MusicNote
            }
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Row(Modifier.weight(1f).heightIn(min=56.dp)
                    .clickable(enabled=item.enabled,role=Role.Button,onClick=item.run)
                    .padding(horizontal=9.dp,vertical=7.dp),
                    horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
                    if(item.song!=null || item.art!=null) {
                        val tile=Modifier.size(42.dp).clip(if(item.symbol==12) CircleShape else RoundedCornerShape(5.dp))
                        if(item.song!=null) Cover(item.song,tile) else Cover(item.art,tile)
                    } else Icon(icon,null,Modifier.size(22.dp),tint=readout)
                    Column(Modifier.weight(1f)) {
                        Stamp(item.title,ink,16,font=font,bold=true,lines=2)
                        item.note?.let { Stamp(it,ink.copy(.75f),13,font=font,lines=3) }
                    }
                    if(item.enabled && item.more==null)
                        Icon(Icons.Rounded.ChevronRight,null,Modifier.size(18.dp),tint=readout)
                }
                item.more?.let { more ->
                    Box(Modifier.size(48.dp).clickable(role=Role.Button,onClick=more),Alignment.Center) {
                        Icon(Icons.Rounded.MoreHoriz,"Mais opções de "+item.title,tint=ink)
                    }
                }
            }
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(.12f)))
        }
    }
}
