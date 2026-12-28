package com.andrewdebug.astraly.ui

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.ui.RetroKind.*
import com.andrewdebug.astraly.ui.WheelPage.*

private val LocalDeck=compositionLocalOf<RetroDeck> { error("Missing Retro console") }

@Composable
internal fun RetroConsole(k: RetroKit,model: MusicViewModel,state: PlaybackState,routes: WheelNav,
                          page: WheelPage?,back: ()->Unit,screen: @Composable ()->Unit) {
    var studio by rememberSaveable { mutableStateOf(false) }
    if(studio) RetroStudio(model,k.kind,state.current) { studio=false }
    // Keep the cassette side, compartment and live command bindings across submenus.
    val deck=retroDeck(k,model,state,routes) { studio=true }
    CompositionLocalProvider(LocalDeck provides deck) {
        deck.Navigation(page==HOME || page==NOW,page?.title ?: "Catálogo",back,{ routes.go(HOME) },screen)
    }
}

@Composable
internal fun RetroPage(k: RetroKit,model: MusicViewModel,state: PlaybackState,routes: WheelNav,page: WheelPage) {
    val deck=LocalDeck.current
    when(page) {
        MUSIC -> WheelList(buildList {
            val order=when(k.kind) {
                JUKE -> listOf(ARTISTS,ALBUMS,QUEUE,LIKES)
                BOOM -> listOf(MIXES,FILES,SEARCH)
                RACK -> listOf(QUEUE,LAB,ALBUMS)
                VINYL -> listOf(FLOW,ALBUMS,ARTISTS)
                else -> listOf(SEARCH,SONGS,MIXES)
            }
            val pages=(order+musicMenu+listOf(SEARCH,FILES,FLOW,QUEUE,VERSES,LAB,CONNECT,OPTIONS,SETTINGS)).distinct()
            pages.forEachIndexed { i,p ->
                val label=when(k.kind) {
                    JUKE -> ('A'+i/5).toString()+(i%5+1)+"   "+p.title
                    CRT -> (i+1).toString().padStart(2,'0')+"  "+p.title.uppercase()
                    else -> p.title
                }
                add(Option(label,symbol=p.icon) { routes.go(p) })
            }
        },directory=true)
        SETTINGS -> WheelList(buildList {
            add(Option("Retro Studio",k.kind.title,8) { deck.press(DeckKey.STUDIO) })
            add(Option("Todas as interfaces",symbol=8) { routes.go(GALLERY) })
            if(!state.external) add(Option("Equalizador e áudio",symbol=6) { routes.audio=true })
            listOf(CONNECT,PREFERENCES,STATS,ABOUT).forEach { p -> add(Option(p.title,symbol=p.icon) { routes.go(p) }) }
        })
        else -> deck.Surface()
    }
}
