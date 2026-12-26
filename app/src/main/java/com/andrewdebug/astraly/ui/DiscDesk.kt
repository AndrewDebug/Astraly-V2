package com.andrewdebug.astraly.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import com.andrewdebug.astraly.data.*
import com.andrewdebug.astraly.playback.PlaybackState
import kotlinx.coroutines.launch

import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player

internal enum class DiscPage(val label: String) {
    CREATOR("Disc Creator"), SHELF("Estante"), BOX("Estojo"), DECK("CD Player"), DVD("DVD"), BOOK("Encarte"),
    EDITIONS("Edições"), EXTRAS("Extras"), BURN("Burn Your CD"), CHANGER("Disc Changer"),
    PASSPORT("Disc Passport"), ROOM("Listening Room"), DISPLAY("Exposição"), LAB("Audio Lab"), LYRICS("Letras")
}

internal data class Visit(val page: DiscPage, val record: DiscRecord?, val preview: DiscEdition? = null) {
    val id get() = page.name + "/" + record?.key.orEmpty() + "/" + preview?.pressing?.id.orEmpty()
}

internal class DiscDesk(val model: MusicViewModel) {
    private var path by mutableStateOf(emptyList<Visit>())
    val current get() = path.lastOrNull()
    val inspect get() = current?.preview
    val lookups = mutableMapOf<String, SleeveTask>()
    var mounted by mutableStateOf<DiscRecord?>(null)
    var studio by mutableStateOf(false)
    var duplicate by mutableStateOf(false)
    var returnedKey by mutableStateOf<String?>(null)
    val screenKeys get() = path.map { it.id }
    fun go(page: DiscPage, record: DiscRecord? = current?.record, preview: DiscEdition? = null) {
        // Keep the inspected pressing through its artwork and credits, never across albums.
        val retained = inspect?.takeIf {
            record?.key == current?.record?.key && (page == DiscPage.BOOK || page == DiscPage.DVD ||
                page == DiscPage.EXTRAS || page == DiscPage.BOX)
        }
        val item = Visit(page, record, preview ?: retained)
        if (current == item) return
        val prior = path.indexOfLast { it.id == item.id }
        path = if (prior < 0) path.takeLast(10) + item else path.take(prior) + item
    }
    fun close() { path = emptyList(); studio = false; duplicate = false }
    fun back() { if (path.size <= 1) close() else path = path.dropLast(1) }
    fun burn(record: DiscRecord?, copy: Boolean = false) { duplicate = copy; go(DiscPage.BURN, record) }
    fun visitAfterBurn(record: DiscRecord) {
        path = path.takeWhile { it.page == DiscPage.SHELF } + Visit(DiscPage.BOX, record)
    }
    fun play(record: DiscRecord, start: Int = 0, journey: Boolean = false) {
        if (start !in record.songs.indices) return
        val audio = model.playback
        if (audio.external) {
            val edition = model.vault.value.edition(record.key)
            val song = record.songs[start]
            returnedKey = null
            when {
                journey && (record.ordered || record.fromSession && song.album != null) ->
                    audio.request(record.identity(edition))
                record.fromSession && audio.state.value.current?.id == song.id -> audio.resumeExternal(song)
                else -> audio.playNow(song)
            }
            return
        }
        if (record.songs.any { it.id.startsWith("connect:") }) return
        if (journey) {
            if (audio.state.value.shuffle) audio.shuffle()
            if (audio.state.value.repeat == Player.REPEAT_MODE_ONE) audio.repeat()
        }
        mounted = record
        returnedKey = null
        audio.playAll(record.songs, start)
    }
    fun playing(song: Track, shelf: List<DiscRecord>): DiscRecord {
        if (song.id.startsWith("connect:")) {
            val artist = model.playback.state.value.remote?.albumArtist ?: song.artist
            val release = song.copy(artist=artist)
            return discFrom(release)
        }
        return mounted?.takeIf { record -> record.songs.any { it.id == song.id } }
            ?: shelf.firstOrNull { it.key == song.discKey() && it.songs.any { t -> t.id == song.id } }
            ?: shelf.filter { it.ordered && song.albumId.isNullOrBlank() && it.songs.any { t -> t.id == song.id } }.singleOrNull()
            ?: discFrom(song)
    }
}

internal val LocalDiscDesk = staticCompositionLocalOf<DiscDesk?> { null }

@Composable
internal fun mechanicalClick(): () -> Unit {
    val view = LocalView.current
    val sound = LocalDesign.current.disc.sounds
    val haptic = playerTick()
    return {
        haptic()
        if (sound) view.playSoundEffect(android.view.SoundEffectConstants.CLICK)
    }
}

@Composable
internal fun discTime(ms: Int): Int {
    if (LocalMotion.current != Motion.NORMAL || !playerMotionEnabled()) return 0
    return (ms * listOf(1f, .67f, 1.32f)[LocalDesign.current.disc.tempo]).toInt()
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun DiscHost(desk: DiscDesk) {
    val visit = desk.current ?: return
    val model = desk.model
    val shelf by model.discShelf.collectAsStateWithLifecycle()
    val vault by model.vault.collectAsStateWithLifecycle()
    val state by model.playback.state.collectAsStateWithLifecycle()
    val song = state.current
    val playing = remember(song, shelf, desk.mounted, state.remote?.albumArtist) { song?.let { desk.playing(it, shelf) } }
    val externalVisit = visit.record?.fromSession == true
    val deckMatches = visit.page == DiscPage.DECK && state.external && song != null &&
        visit.record?.identity()?.matches(song.identity().copy(albumArtist=state.remote?.albumArtist)) == true
    val follow = deckMatches || (externalVisit && state.external && visit.page in listOf(DiscPage.DECK, DiscPage.BOX, DiscPage.BOOK) &&
        visit.preview == null) || visit.page in listOf(DiscPage.DISPLAY, DiscPage.ROOM, DiscPage.LYRICS, DiscPage.LAB)
    val record = if (follow) playing else visit.record?.let { initial ->
        shelf.firstOrNull { it.key == initial.key && (!initial.ordered || it.ordered) } ?: initial
    } ?: playing
    val edition = record?.let { vault.edition(it.key) }
    val stack = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val retained = remember { mutableSetOf<String>() }
    val openKeys = desk.screenKeys
    LaunchedEffect(openKeys) {
        (retained - openKeys.toSet()).forEach(stack::removeState)
        retained.clear()
        retained.addAll(openKeys)
    }
    val full = visit.page == DiscPage.DISPLAY
    val open = LocalCatalog.current
    val versions = LocalVersions.current
    var cancelCreator by remember(visit.id) { mutableStateOf(false) }
    Dialog({ if (visit.page == DiscPage.CREATOR) cancelCreator = true else desk.back() }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        DisposableEffect(view, full) {
            val window = (view.parent as? DialogWindowProvider)?.window
            val bars = window?.let { WindowCompat.getInsetsController(it, view) }
            if (full) {
                bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                bars?.hide(WindowInsetsCompat.Type.systemBars())
            }
            onDispose { if (full) bars?.show(WindowInsetsCompat.Type.systemBars()) }
        }
        val artwork = remember(song?.id) { PlayerArtworkState() }
        CompositionLocalProvider(LocalTabVisible provides true, LocalBottomSpace provides 0.dp,
            LocalAlbumPhotos provides remember(vault) { vault.artwork() },
            LocalSharedCovers provides null, LocalGlassSource provides null,
            LocalCatalog provides { desk.close(); open(it) },
            LocalVersions provides { desk.close(); versions(it) }) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                when {
                    visit.page == DiscPage.LYRICS && song != null -> LyricsScreen(model, state, song, artwork, desk::back)
                    visit.page == DiscPage.LAB && state.external -> ExternalAudioNotice(state,desk::back)
                    visit.page == DiscPage.LAB && song != null -> AudioLab(model, state, song, artwork, desk::back)
                    else -> Column(Modifier.fillMaxSize().discSafeBounds()) {
                        if (!full && visit.page != DiscPage.CREATOR) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconButton(desk::back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar") }
                                Column(Modifier.weight(1f)) {
                                    Text(visit.page.label, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(when (visit.page) {
                                        DiscPage.SHELF -> "Coleção virtual"
                                        DiscPage.CHANGER -> "Cinco posições"
                                        DiscPage.PASSPORT, DiscPage.BURN -> visit.record?.title ?: "Minha coleção"
                                        else -> desk.inspect?.pressing?.name ?: edition?.pressing?.name
                                            ?: record?.takeIf { it.key in vault.personal }?.let { vault.jackets[it.key]?.title }
                                            ?: record?.title ?: "Disc"
                                    },
                                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                DiscDirectory(desk,record,visit.page,song != null,(desk.inspect ?: edition).hasDvd())
                                IconButton(desk::close) { Icon(Icons.Rounded.Close, "Fechar") }
                            }

                        }
                        val duration = discTime(340)
                        val turn = remember(visit.page) { Animatable(if (duration == 0) 1f else 0f) }
                        LaunchedEffect(visit.page) { turn.animateTo(1f, tween(duration)) }
                        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().graphicsLayer {
                            alpha = .58f + turn.value * .42f
                            translationY = 18.dp.toPx() * (1f - turn.value)
                        }) {
                            stack.SaveableStateProvider(visit.id) {
                                when {
                                    visit.page == DiscPage.SHELF -> DiscShelves(desk, shelf, vault)
                                    visit.page == DiscPage.BURN -> DiscBurn(desk, visit.record)
                                    visit.page == DiscPage.CHANGER -> DiscChanger(desk, shelf, vault, state)
                                    visit.page == DiscPage.PASSPORT -> Passport(desk, shelf, visit.record)
                                    record == null -> Column(Modifier.padding(22.dp)) {
                                        Text("Escolha um disco para começar.")
                                        TextButton({ desk.go(DiscPage.SHELF, null) }) { Text("Abrir estante") }
                                        TextButton(desk::close) { Text("Fechar") }
                                    }
                                    visit.page == DiscPage.CREATOR -> DiscCreator(desk, record, vault, cancelCreator) { cancelCreator = false }
                                    visit.page == DiscPage.BOX -> Unbox(desk, record, desk.inspect ?: edition, vault)
                                    visit.page == DiscPage.DECK -> CDPlayer(desk, record, edition, state)
                                    visit.page == DiscPage.DVD -> DirectorMenu(desk, record, desk.inspect ?: edition)
                                    visit.page == DiscPage.BOOK -> Booklet(desk, record, desk.inspect ?: edition)
                                    visit.page == DiscPage.EDITIONS -> EditionViewer(desk, record, vault)
                                    visit.page == DiscPage.EXTRAS -> DvdExtras(desk, record, desk.inspect ?: edition)
                                    visit.page == DiscPage.DISPLAY || visit.page == DiscPage.ROOM ->
                                        ListeningSpace(desk, record, edition, state, full)
                                    else -> TextButton(desk::back) { Text("Voltar") }
                                }
                            }
                        }
                    }
                }
            }
            if (desk.studio) CustomStudio(model, initial = Identity.DISC.id) { desk.studio = false }
        }
    }
}

@Composable
internal fun DiscLinks(record: DiscRecord? = null) {
    val desk = LocalDiscDesk.current
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        if (record != null) {
            FilledTonalButton({ desk?.go(DiscPage.BOX, record) }) { Text("Abrir estojo") }
            if (!record.fromSession) TextButton({ desk?.model?.collectDisc { keep(record) }; desk?.go(DiscPage.SHELF, null) }) {
                Text("Guardar na estante")
            }
        } else {
            FilledTonalButton({ desk?.go(DiscPage.SHELF, null) }) { Text("Minha estante") }
            TextButton({ desk?.go(DiscPage.CHANGER, null) }) { Text("Disc Changer") }
            TextButton({ desk?.burn(null) }) { Text("Burn Your CD") }
        }
    }
}

@Composable
internal fun DiscTracks(desk: DiscDesk, record: DiscRecord) {
    val state by desk.model.playback.state.collectAsStateWithLifecycle()
    val song = state.current
    Column {
        record.songs.forEachIndexed { index, track ->
            key(index, track.id) {
                val canPlay = if (state.external) !record.fromSession ||
                    track.id == song?.id && !state.playing && state.remote?.actions?.play == true
                    else !record.fromSession
                Row(Modifier.fillMaxWidth().clickable(enabled = canPlay) { desk.play(record, index) }.heightIn(min = 52.dp),
                    Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                    Text(if (track.id.startsWith("connect:")) "•" else (index + 1).toString().padStart(2, '0'), color = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(track.title, style = MaterialTheme.typography.titleMedium,
                            color = if (track.id == song?.id) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                        Text(track.artist, style = MaterialTheme.typography.bodySmall)
                    }
                    if (track.durationMs > 0) Text(time(track.durationMs), style = MaterialTheme.typography.labelMedium)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}
