package com.andrewdebug.astraly.ui

import android.app.Application
import android.content.ComponentName
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.andrewdebug.astraly.Astraly
import com.andrewdebug.astraly.data.Appearance
import com.andrewdebug.astraly.data.EchoSettings
import com.andrewdebug.astraly.data.Welcome
import com.andrewdebug.astraly.data.Category
import com.andrewdebug.astraly.data.DownloadAction
import com.andrewdebug.astraly.data.HomeFeed
import com.andrewdebug.astraly.data.Library
import com.andrewdebug.astraly.data.LibraryOrder
import com.andrewdebug.astraly.data.LibraryStore
import com.andrewdebug.astraly.data.ListeningPeriod
import com.andrewdebug.astraly.data.LyricSource
import com.andrewdebug.astraly.data.LyricSources
import com.andrewdebug.astraly.data.isImport
import com.andrewdebug.astraly.data.LyricsQuery
import com.andrewdebug.astraly.data.LyricsRepository
import com.andrewdebug.astraly.data.CatalogPages
import com.andrewdebug.astraly.data.MusicSource
import com.andrewdebug.astraly.data.TidalItem
import com.andrewdebug.astraly.data.TidalFailure
import com.andrewdebug.astraly.data.isTidal
import com.andrewdebug.astraly.data.OfflineAlbum
import com.andrewdebug.astraly.data.Results
import com.andrewdebug.astraly.data.RadioSeed
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.playback.PlaybackService
import com.andrewdebug.astraly.playback.QueueItem
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SearchState(
    val query: String = "",
    val category: Category = Category.SONGS,
    val results: Results? = null,
    val loading: Boolean = false,
    val error: Boolean = false,
    val more: Boolean = false,
)

class MusicViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as Astraly
    private val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
    private var controller: MediaController? = null
    val playback = app.playback
    internal val tidal get() = app.tidal
    internal val tidalAudio = app.store.tidalAudio
    internal var source by mutableStateOf(MusicSource.YOUTUBE)
        private set
    internal var tidalSearch by mutableStateOf(TidalSearch())
        private set
    private var tidalJob: Job? = null
    private var tidalPages: CatalogPages<List<TidalItem>>? = null
    val covers = app.offline.covers
    private val lyrics = LyricsRepository(app.http, application.noBackupFilesDir.resolve("lyrics"))
    internal val sources = app.store.sources
    internal fun importLyrics(query: LyricsQuery, uri: android.net.Uri) = save {
        try {
            val choice = lyrics.importFile(query) { app.contentResolver.openInputStream(uri) }
            chooseLyrics(query.id, choice)
            messages.tryEmit("Letra importada")
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { messages.tryEmit("Use LRC ou TTML em UTF-8 de até 512 KiB para esta faixa") }
    }
    internal suspend fun hasImport(id: String) = lyrics.hasImport(id)
    internal fun removeImport(id: String, refresh: () -> Unit) = save {
        lyrics.removeImport(id)
        if (lyricChoice(id).first().isImport) chooseLyrics(id, 0)
        refresh()
    }
    internal suspend fun lyricsFor(query: LyricsQuery, retry: Boolean, sources: com.andrewdebug.astraly.data.LyricSources) =
        lyrics.get(query, query.id in app.offline.available.value, retry, sources)
    internal fun lyricChoice(id: String) = app.store.lyricChoice(id)
    internal suspend fun calibration(id: String, revision: String) = app.store.calibration(id, revision)
    internal suspend fun alternatives(query: LyricsQuery, sources: Set<LyricSource>) = lyrics.alternatives(query, sources)
    val settings = app.settings
    internal val visualizer = app.store.visualizer
    internal val compatibility = app.store.compatibility.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    internal val sounds = app.store.soundLibrary
    internal val outputRoute = app.store.route
    internal val audio = app.store.audio.stateIn(viewModelScope, SharingStarted.Eagerly, EchoSettings())
    internal fun effect(change: EchoSettings.() -> EchoSettings) = save { updateAudio(change) }
    internal var welcome by mutableStateOf<Welcome?>(null)
        private set

    internal var reviewingWelcome by mutableStateOf(false)

    private var selectedSources: Set<LyricSource> = emptySet()

    internal fun setWelcomeLyrics(current: LyricSources, active: Boolean) {
        if (!active) selectedSources = current.enabled
        val enabled = if (active) selectedSources.ifEmpty { current.order.toSet() } else emptySet()
        save { setSources(current.copy(enabled = enabled)) }
    }

    internal fun finishWelcome() {
        reviewingWelcome = false
        if (welcome == Welcome.DONE) return
        welcome = Welcome.DONE
        save { completeWelcome() }
    }

    internal val appearance = app.store.appearance.stateIn(viewModelScope, SharingStarted.Eagerly, Appearance())
    internal fun customize(change: Appearance.() -> Appearance) = save { updateAppearance(change) }
    val messages = app.messages
    internal val statisticsEnabled = app.store.statisticsEnabled
    internal val statsRevision = app.store.events.stats.revision
    internal suspend fun musicReport(period: ListeningPeriod) =
        app.store.events.stats.report(period, app.store.events.pendingHistory(app.store))
    internal suspend fun weeklySummary(period: ListeningPeriod) =
        app.store.events.stats.weekly(period, app.store.events.pendingHistory(app.store))
    internal val historyRevision = app.store.events.revision
    internal suspend fun history(filter: String, order: LibraryOrder, limit: Int) =
        app.store.events.list(app.store.events.pendingHistory(app.store), filter, order, limit)
    val library = combine(app.store.library, app.offline.available) { stored, available ->
        // Only count existing, completed files. Never delete metadata on a failed storage lookup.
        stored.copy(downloads = stored.downloads.filter { it.id in available })
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.Eagerly, Library())
    val albums = app.offline.albums.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val transfers = app.offline.transfers.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val home = HomeFeed(app, viewModelScope, app.store, app.catalog)
    var search by mutableStateOf(SearchState())
        private set
    var cacheBytes by mutableStateOf(0L)
        private set
    var audioBytes by mutableStateOf(0L)
        private set
    internal val metadata = app.metadata
    private var pages: CatalogPages<Results>? = null
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            welcome = try {
                kotlinx.coroutines.withTimeoutOrNull(2500) { app.store.welcome(app) } ?: Welcome.DONE
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) { Welcome.DONE }
        }
        connect()
        save { app.offline.recover() }
        // Observe completed additions only. Never scan the existing library over the network
        // at startup or block an audio worker on the availability of lyrics.
        viewModelScope.launch(Dispatchers.IO) {
            var previous: Set<String>? = null
            app.store.library.map { it.downloads }.distinctUntilChanged().collect { tracks ->
                val known = previous
                previous = tracks.mapTo(hashSetOf()) { it.id }
                if (known != null) for (track in tracks) {
                    if (track.id in known) continue
                    val query = LyricsQuery.from(track, track.durationMs) ?: continue
                    lyrics.get(query.copy(selection = app.store.lyricChoice(track.id).first()), downloaded = true, retry = false, sources = app.store.sources.first())
                }
            }
        }
    }

    private fun connect() {
        viewModelScope.launch {
            try {
                controller = MediaController.Builder(app, token).buildAsync().await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                messages.tryEmit("Não foi possível iniciar o serviço de áudio")
            }
        }
    }

    internal suspend fun radioTracks(seed: RadioSeed): List<Track> {
        val suggestions = app.discovery.next(seed, app.store.library.first(), setOfNotNull(seed.song?.id), 0)
        if (suggestions.isEmpty()) return emptyList()
        return (listOfNotNull(seed.song) + suggestions).distinctBy { it.id }
    }

    internal fun startRadio(seed: RadioSeed, tracks: List<Track>) {
        val session = controller
        if (session == null || !session.isConnected) {
            messages.tryEmit("Aguarde a conexão com o player.")
            return
        }
        playback.startRadio(seed, tracks, session)
    }

    // Unlike the Previous button, a swipe should never restart the current song.
    internal fun previousFromArtwork(trackId: String): Boolean {
        val session = controller ?: return false
        if (session.currentMediaItem?.mediaId != trackId ||
            !session.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) ||
            !session.hasPreviousMediaItem()
        ) return false
        session.seekToPreviousMediaItem()
        return true
    }

    internal fun moveUpcoming(from: Int, to: Int, expected: List<QueueItem>) {
        val state = playback.state.value
        if (from == to || state.upcoming != expected) return
        val first = expected.getOrNull(from) ?: return
        val last = expected.getOrNull(to) ?: return
        val session = controller ?: return
        if (maxOf(first.index, last.index) >= session.mediaItemCount) return
        if (session.getMediaItemAt(first.index).mediaId != first.track.id ||
            session.getMediaItemAt(last.index).mediaId != last.track.id) return
        if (state.shuffle) playback.moveShuffled(first.index, last.index)
        else if (session.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) {
            session.moveMediaItem(first.index, last.index)
        }
    }

    override fun onCleared() {
        controller?.release()
    }

    fun save(action: suspend LibraryStore.() -> Unit) {
        viewModelScope.launch {
            try { app.store.action() } catch (_: IOException) { messages.tryEmit("Erro ao salvar alterações") }
        }
    }

    fun editQuery(query: String) {
        searchJob?.cancel()
        clearTidal()
        pages = null
        search = SearchState(query, search.category)
    }

    fun submit(query: String = search.query, category: Category = search.category) {
        searchFrom(source, query, category)
    }

    internal fun clearTidal() {
        tidalJob?.cancel()
        tidalPages = null
        tidalSearch = TidalSearch()
    }

    internal fun moreTidal() {
        val cursor = tidalPages ?: return
        if (tidalSearch.loading || !cursor.hasMore) return
        tidalSearch = tidalSearch.copy(loading = true, error = null)
        tidalJob = viewModelScope.launch {
            try {
                val page = cursor.next()
                if (tidalPages === cursor) tidalSearch = tidalSearch.copy(
                    rows = (tidalSearch.rows + page).distinctBy { it.kind to it.id },
                    more = cursor.hasMore, loading = false)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (tidalPages === cursor) tidalSearch = tidalSearch.copy(loading = false, more = true,
                    error = (e as? TidalFailure)?.reason ?: "Não foi possível consultar o TIDAL.")
            }
        }
    }

    internal fun searchFrom(origin: MusicSource, query: String = search.query, category: Category = search.category,
        reference: Track? = null) {
        clearTidal()
        source = origin
        val text = query.trim()
        searchJob?.cancel()
        search = SearchState(text, category)
        pages = null
        if (text.isBlank()) return
        if (origin != MusicSource.YOUTUBE) {
            tidalSearch = TidalSearch(reference = reference, submitted = true)
            tidalPages = tidal.pages(text, category)
            if (tidal.connection.value == com.andrewdebug.astraly.data.Connection.CONNECTED) moreTidal()
            if (origin == MusicSource.TIDAL) return
        }
        save { searched(text) }
        val source = app.catalog.pages(text, category)
        pages = source
        moreResults(source.firstPages)
    }

    fun retry() = moreResults(1)

    private fun moreResults(count: Int) {
        val source = pages ?: return
        if (search.loading || !source.hasMore) return
        search = search.copy(loading = true, error = false)
        searchJob = viewModelScope.launch {
            var failed = false
            repeat(count) {
                try {
                    val result = source.next()
                    if (pages !== source) return@launch
                    search = search.copy(results = result)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (pages !== source) return@launch
                    failed = true
                    source.deferFailedPage()
                }
            }
            search = search.copy(loading = false, error = failed, more = source.hasMore)
        }
    }

    fun download(tracks: List<Track>, album: OfflineAlbum? = null) = save {
        if (tracks.none { it.isTidal }) app.offline.enqueue(tracks, album)
    }

    fun removeDownload(track: Track) = save { app.offline.remove(track.id) }
    fun controlDownload(id: String, action: DownloadAction) = save { app.offline.control(id, action) }

    @OptIn(ExperimentalCoilApi::class)
    fun storage(clear: Boolean = false) {
        viewModelScope.launch {
            val loader = app.imageLoader
            if (clear) loader.memoryCache?.clear()
            val sizes = withContext(Dispatchers.IO) {
                if (clear) loader.diskCache?.clear()
                (loader.diskCache?.size ?: 0L) to app.offline.storageBytes()
            }
            cacheBytes = sizes.first
            audioBytes = sizes.second
        }
    }
}
