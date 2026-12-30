package com.andrewdebug.astraly.ui

import android.media.AudioManager
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import androidx.navigation.toRoute
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.PlaybackState
import com.andrewdebug.astraly.ui.WheelPage.*

internal enum class WheelPage(val title: String, val icon: Int = 1) {
    HOME("Início"), NOW("Tocando agora",0), MUSIC("Música"), SEARCH("Buscar",2), FILES("Downloads",3),
    QUEUE("Fila de reprodução",4), VERSES("Letras sincronizadas",5), LAB("Audio Lab",6),
    CONNECT("Astraly Connect",7), SETTINGS("Ajustes",8), SONGS("Todas as músicas"), ARTISTS("Artistas",12),
    ALBUMS("Álbuns",11), MIXES("Playlists",4), LIKES("Favoritos",9), HISTORY("Histórico",10),
    MIX("Playlist"), OFFLINE("Álbum"), EDIT("Organizar playlist"), MANAGE("Organizar fila"),
    FLOW("Cover Flow",11), OPTIONS("Opções da faixa"), COLLECTION("Click Wheel Collection"), GALLERY("Interfaces"), PREFERENCES("Preferências"),
    STATS("Estatísticas"), ABOUT("Sobre"), LOOK("Aparência"), STUDIO("Click Wheel Studio",8)
}

internal val mainMenu = listOf(NOW,MUSIC,FLOW,SEARCH,FILES,QUEUE,VERSES,LAB,CONNECT,SETTINGS)
internal val musicMenu = listOf(SONGS,ARTISTS,ALBUMS,MIXES,LIKES,HISTORY)
internal val shortcuts = listOf(LIKES,QUEUE,LAB,SEARCH)

internal class WheelNav(val nav: NavHostController, val kind: WheelKind, val clear: () -> Unit) {
    var artist by mutableStateOf<CatalogRoute?>(null)
    var studio by mutableStateOf<WheelKind?>(null)
    var connect by mutableStateOf(false)
    var audio by mutableStateOf(false)
    fun explore(value: CatalogRoute?) {
        if (!nav.readyForInput()) return
        artist=value
        nav.navigate(FLOW.name) { launchSingleTop=true }
    }
    fun go(page: WheelPage) {
        if (!nav.readyForInput()) return
        clear()
        when(page) {
            FLOW -> explore(null)
            HOME -> nav.popBackStack(HOME.name,false)
            STUDIO -> studio=kind
            CONNECT -> connect=true
            else -> nav.navigate(page.name) { launchSingleTop=true }
        }
    }
    fun back() {
        if (!nav.readyForInput()) return
        clear()
        if(nav.previousBackStackEntry != null) nav.popBackStack()
    }
    fun detail(route: CatalogRoute) {
        if (!nav.readyForInput()) return
        clear()
        val entry = nav.currentBackStackEntry ?: return
        if(!entry.destination.hasRoute<CatalogRoute>() || entry.toRoute<CatalogRoute>().id != route.id)
            nav.navigate(route)
    }
}

private data class DialOwner(val entry: String?, val track: String?, val provider: String?, val token: Int?)
internal class Scrub {
    var adjusting by mutableStateOf(false)
    var pending by mutableStateOf<Long?>(null)
    fun switch() { adjusting = !adjusting; pending = null }
}

@Composable
internal fun WheelExperience(model: MusicViewModel, kind: WheelKind, document: UiDocument?=null, retro: RetroKit?=null) {
    val style = retro?.skin ?: document?.style ?: LocalShelves.current[kind.id]?.wheel ?: kind.defaults
    val motion = retro?.moving ?: nostalgiaMotion()
    val f = remember(kind,style,motion) { Face(kind,style,motion) }
    val nav = rememberNavController()
    val focus = LocalFocusManager.current
    val routes = remember(nav,focus,kind) { WheelNav(nav,kind) { focus.clearFocus() } }
    val desk = remember(model) { DiscDesk(model) }
    val player = model.playback
    val state by player.state.collectAsStateWithLifecycle()
    if(state.external) SessionAlbumArt(desk,state)
    val song = state.current
    val messages = remember { SnackbarHostState() }
    LaunchedEffect(model) { model.messages.collect { messages.showSnackbar(it) } }
    val base = LocalFoundation.current
    val look = remember(f,base) { base.copy(theme=ThemeMode.DARK, palette=Palette.CUSTOM,
        custom=f.signal.toArgb() and 0xffffff, glass=Glass(GlassMode.OFF), backdrop=PlayerBackdrop.BLACK) }
    val colors = remember(f) { tonalScheme(f.signal,light=f.text!=Color.White,black=false).copy(
        background=f.glass,surface=f.glass,onSurface=f.text,onBackground=f.text,
        primary=f.signal,onPrimary=contrast(f.signal),primaryContainer=f.accent,onPrimaryContainer=contrast(f.accent),
        surfaceContainer=lerp(f.glass,f.text,.067f),surfaceContainerHigh=lerp(f.glass,f.text,.11f),
        onSurfaceVariant=f.quiet,outlineVariant=f.edge) }
    ImmersiveSystemBars(false,kind==WheelKind.SILVER && !f.graphite)
    CompositionLocalProvider(LocalWheelRoutes provides routes, LocalDiscDesk provides desk, LocalCatalog provides routes::detail,
        LocalVersions provides { query -> model.submit(query,Category.ALL); routes.go(SEARCH) },
        LocalPlayingTrack provides song?.id?.takeIf { state.advancing },
        LocalAppearance provides look,LocalGlass provides look.glass,
        LocalGlassPreview provides remember { mutableStateOf<Glass?>(null) },
        LocalSpacing provides Spacing(12.dp,medium=8.dp,large=12.dp,section=14.dp),
        LocalContentColor provides f.text) {
        MaterialTheme(colorScheme=colors) {
            val backdrop = when(kind) {
                WheelKind.SILVER -> if(f.graphite) listOf(Color(0xff09090b),Color(0xff18181b),Color(0xff09090b))
                    else listOf(Color(0xffe4e4e7),Color(0xffd4d4d8),Color(0xffe4e4e7))
                WheelKind.CARBON -> listOf(Color(0xff070709),Color(0xff070709))
                else -> listOf(Color(0xff090a0e),Color(0xff0c0d12),Color(0xff090a0e))
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(backdrop))
                .windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.mandatorySystemGestures))) {
                WheelDeck(model,routes,f,state,document,retro)
                Column(Modifier.align(Alignment.BottomCenter)) {
                    if(state.external) ConnectNotice(player)
                    SnackbarHost(messages)
                }
                routes.studio?.let { selected -> WheelStudio(model,selected,song) { routes.studio=null } }
                if(routes.connect) ConnectSheet(player) { routes.connect=false }
                if(routes.audio && !state.external) AudioCenter(model) { routes.audio=false }
                if(state.external) LaunchedEffect(Unit) { routes.audio=false }
            }
        }
        if(desk.current != null) InterfaceTheme(Identity.DISC) { DiscHost(desk) }
    }
}

@Composable
private fun WheelDeck(model: MusicViewModel, routes: WheelNav, f: Face, state: PlaybackState, document: UiDocument?, retro: RetroKit?) {
    val nav = routes.nav
    val entry by nav.currentBackStackEntryAsState()
    val page = WheelPage.entries.find { it.name==entry?.destination?.route }
    val selector = remember { Selector() }
    val volume = LocalContext.current.getSystemService(AudioManager::class.java)
    val player = model.playback
    val song = state.current
    val owner = DialOwner(entry?.id,song?.id,state.remote?.packageName,state.remote?.identity)
    val scrub = remember(owner,state.canSeek) { Scrub() }
    fun active(): Boolean {
        val live = player.state.value
        return nav.currentBackStackEntry == entry && live.current?.id == owner.track &&
            live.remote?.packageName == owner.provider && live.remote?.identity == owner.token
    }
    fun back() {
        val handler=entry?.let { selector.backs[it.id] }
        if(handler!=null) handler() else routes.back()
    }
    val now = page==NOW && song!=null
    var volumeOverride by remember(entry) { mutableStateOf(false) }
    val volumePage = now || volumeOverride
    val actions = DialActions(owner, { button ->
        when(button) {
            DialKey.CENTER -> true
            DialKey.MENU -> true
            DialKey.NEXT -> song!=null && state.hasNext
            DialKey.PLAY -> song!=null && state.canToggle
            DialKey.PREVIOUS -> song!=null && state.canPrevious
        }
    }, { button ->
        if(active()) when(button) {
            DialKey.MENU -> if(scrub.adjusting) scrub.switch() else back()
            DialKey.PLAY -> player.toggle()
            DialKey.NEXT -> player.next()
            DialKey.PREVIOUS -> player.previous()
            DialKey.CENTER -> when {
                now && state.canSeek -> scrub.switch()
                now -> routes.go(OPTIONS)
                else -> entry?.let { selector[it.id]?.confirm?.invoke() }
            }
        }
    }, { routes.go(HOME) }, { n ->
        when {
            !active() -> false
            now && scrub.adjusting && state.canSeek -> {
                val old = scrub.pending ?: player.positionMs
                val target = (old+n*(state.duration/72).coerceIn(1000L,10000L)).coerceIn(0L,state.duration)
                scrub.pending = target
                target!=old
            }
            volumePage && volume!=null && !volume.isVolumeFixed -> try {
                volume.adjustStreamVolume(AudioManager.STREAM_MUSIC, if(n>0) AudioManager.ADJUST_RAISE
                    else AudioManager.ADJUST_LOWER,AudioManager.FLAG_SHOW_UI)
                false
            } catch (_: SecurityException) { false }
            else -> entry?.let { selector[it.id]?.turn?.invoke(n) } ?: false
        }
    }, { completed ->
        val target = scrub.pending
        scrub.pending = null
        if(completed && target!=null && active() && player.state.value.canSeek) player.seek(target)
    }, !volumePage, if(now && state.canSeek) "Alternar progresso e volume" else if(now) "Opções da faixa" else "Confirmar seleção")
    val artwork = remember(state.remote?.packageName) { PlayerArtworkState() }
    var mix by rememberSaveable { mutableStateOf("") }
    var record by rememberSaveable { mutableStateOf("") }
    val content: @Composable () -> Unit = {
        Column(Modifier.fillMaxSize()) {
            if(document!=null) UiToolbar(document,model,routes,f)
            if(retro==null && (document==null || page!=HOME)) DisplayBar(f,page?.title ?: "Catálogo",page==HOME,state,::back,
                { if(song!=null && page!=NOW) routes.go(NOW) else routes.go(CONNECT) },
                mode=when { scrub.adjusting -> "SEEK"; volumePage -> "VOL"; else -> "NAV" },
                toggle=if(now || volume?.isVolumeFixed!=false) null
                    else ({ volumeOverride=!volumeOverride }))
            NavHost(nav,HOME.name,Modifier.weight(1f),
                enterTransition={ when(f.kind) {
                    WheelKind.SILVER,WheelKind.CLEAR -> slideInHorizontally(tween(f.speed)) { it/3 } + fadeIn(tween(f.speed))
                    WheelKind.PRISM,WheelKind.MOD -> slideInVertically(tween(f.speed)) { it/7 } + fadeIn(tween(f.speed))
                    WheelKind.PIXEL -> slideInVertically(tween(f.speed)) { 8 }
                    else -> fadeIn(tween(f.speed))
                } },
                exitTransition={ fadeOut(tween(f.speed/2)) },
                popEnterTransition={ fadeIn(tween(f.speed)) },
                popExitTransition={ fadeOut(tween(f.speed/2)) }) {
                WheelPage.entries.forEach { p ->
                    composable(p.name) { node ->
                        CompositionLocalProvider(LocalDisplay provides Display(f,selector,node.id,song)) {
                            if(retro!=null && p in setOf(HOME,NOW,MUSIC,SETTINGS)) {
                                RetroPage(retro,model,state,routes,p)
                            } else when(p) {
                                HOME -> if(document!=null) UiHome(document,model,state,routes,f,actions,volume)
                                    else Directory(p,state,routes,model)
                                MUSIC -> Directory(p,state,routes,model)
                                NOW -> if(song==null) WheelList(listOf(Option("Buscar música",symbol=2){ routes.go(SEARCH) },
                                    Option("Astraly Connect",symbol=7){ routes.go(CONNECT) })) else
                                    WheelPlayer(f,state,song,model,scrub,routes::go)
                                FLOW -> CoverFlowBrowser(model,routes.artist,back=routes::back)
                                SEARCH -> WheelSearch(model)
                                QUEUE -> WheelQueue(model,routes,state)
                                MANAGE -> WheelManageQueue(model,state.upcoming)
                                SETTINGS,OPTIONS -> WheelSettings(model,p,routes,state)
                                VERSES -> if(song!=null) key(song.id) { WheelVerses(model,state,song) }
                                    else WheelList(listOf(Option("Escolher música") { routes.go(MUSIC) }))
                                LAB -> if(song!=null && !state.external) WheelLab(model,state,song,artwork)
                                    else WheelList(listOf(Option("Audio Lab requer reprodução nativa","Selecionar fonte",7){ routes.go(CONNECT) }))
                                COLLECTION -> WheelList(buildList {
                                    WheelKind.entries.forEach { design ->
                                        val group = design.group
                                        add(Option(design.title,if(design==f.kind) "Em uso" else group,8) {
                                            routes.studio=design
                                        })
                                    }
                                    add(Option("Todas as interfaces",symbol=8) { routes.go(GALLERY) })
                                })
                                GALLERY,PREFERENCES,STATS,ABOUT,LOOK -> WheelDialog(routes::back) {
                                    when(p) {
                                        GALLERY -> InterfaceGallery(model,routes::back)
                                        PREFERENCES -> Column {
                                            ReturnStrip(p.title,routes::back)
                                            SettingsScreen(model,{ routes.go(GALLERY) },{ routes.go(ABOUT) },
                                                { routes.go(STATS) },{ routes.go(LOOK) })
                                        }
                                        STATS -> StatisticsScreen(model,false,routes::back)
                                        ABOUT -> AboutScreen(routes::back)
                                        else -> AppearanceScreen(model,routes::back)
                                    }
                                }
                                else -> WheelLibrary(model,routes,p,mix,record,{ mix=it },{ record=it })
                            }
                        }
                    }
                }
                composable<CatalogRoute> { node ->
                    CompositionLocalProvider(LocalDisplay provides Display(f,selector,node.id,song)) {
                        CatalogScreen(model,node.toRoute<CatalogRoute>(),routes::back)
                    }
                }
            }
        }
    }
    if(retro!=null) RetroConsole(retro,model,state,routes,page,::back,content)
    else if(document==null) WheelFace(f,actions,state.playing,studio={ routes.go(STUDIO) },
        collection={ routes.go(COLLECTION) },screen=content)
    else Box(Modifier.fillMaxSize().background(f.glass)) { content() }
}

@Composable
internal fun DisplayBar(f: Face, title: String, home: Boolean, state: PlaybackState, back: () -> Unit, now: () -> Unit,
                        mode: String = "NAV", toggle: (() -> Unit)? = null, preview: Boolean = false) {
    val k=f.kind
    val name=if(home) k.brand else title
    if(k==WheelKind.CARBON || k==WheelKind.SILVER) {
        ClassicReadout(f,name,home,state,back,now,preview,mode,toggle)
        return
    }
    val label=when(k) {
        WheelKind.TERMINAL -> "~/"+name.lowercase()
        WheelKind.HIFI -> name.uppercase()
        WheelKind.CLEAR -> if(home) "A / "+name else name
        else -> name
    }
    val fill=when(k) {
        WheelKind.MINIMAL -> f.glass
        WheelKind.LCD -> f.text
        WheelKind.PIXEL -> lerp(f.glass,f.accent,.16f)
        else -> lerp(f.glass,f.text,.084f)
    }
    val ink=contrast(fill)
    val tint=when(k) {
        WheelKind.LCD, WheelKind.PIXEL, WheelKind.SILVER, WheelKind.MINIMAL -> ink
        else -> f.signal
    }
    val current=state.current
    val readout=state.remote?.via ?: when {
        k==WheelKind.HIFI && state.audioLabel!=null -> state.audioLabel
        current!=null && !home && title!=NOW.title -> current.title
        current==null && home -> "Fonte"
        !home -> k.brand
        else -> ""
    }
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min=29.dp).background(fill),verticalAlignment=Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min=29.dp).clickable(enabled=!home,role=Role.Button,
                onClickLabel="Voltar",onClick=back).padding(horizontal=9.dp),verticalAlignment=Alignment.CenterVertically) {
                if(!home) Letter(f,"‹  ",size=16,ink=tint,strong=true)
                if((k==WheelKind.LCD || k==WheelKind.PIXEL) && f.style.type==0)
                    DotLabel(label,color=tint,scale=1.55.sp)
                else Letter(f,label,size=if(k==WheelKind.MINIMAL) 15 else 12,ink=tint,strong=true)
            }
            Row(Modifier.widthIn(min=44.dp,max=104.dp).heightIn(min=29.dp)
                .clickable(role=Role.Button,onClickLabel=if(current!=null && title!=NOW.title) NOW.title else CONNECT.title,
                    onClick=now).padding(horizontal=7.dp),horizontalArrangement=Arrangement.End,
                verticalAlignment=Alignment.CenterVertically) {
                if(current!=null) Letter(f,if(state.playing) "▶ " else "Ⅱ ",size=10,ink=tint)
                Letter(f,readout,size=11,ink=ink)
            }
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(f.edge))
    }
}
