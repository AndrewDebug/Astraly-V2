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
import com.andrewdebug.astraly.data.Category
import com.andrewdebug.astraly.data.CatalogRepository
import com.andrewdebug.astraly.data.HomeFeed
import com.andrewdebug.astraly.data.Library
import com.andrewdebug.astraly.data.LibraryStore
import com.andrewdebug.astraly.data.Results
import com.andrewdebug.astraly.data.Track
import com.andrewdebug.astraly.playback.PlaybackService
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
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
)

class MusicViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as Astraly
    private val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
    private var controller: MediaController? = null
    val playback = app.playback
    val covers = app.offline.covers
    val settings = app.settings
    internal val appearance = app.store.appearance.stateIn(viewModelScope, SharingStarted.Eagerly, Appearance())
    internal fun customize(change: Appearance.() -> Appearance) = save { updateAppearance(change) }
    val messages = app.messages
    val library = app.store.library.stateIn(viewModelScope, SharingStarted.Eagerly, Library())
    val transfers = app.offline.transfers.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val home = HomeFeed(app, viewModelScope, app.store, app.catalog)
    var search by mutableStateOf(SearchState())
        private set
    var cacheBytes by mutableStateOf(0L)
        private set
    var audioBytes by mutableStateOf(0L)
        private set
    internal val metadata = CatalogRepository(app.http, app.catalog)
    private var searchJob: Job? = null

    init {
        connect()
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
        search = SearchState(query, search.category)
    }

    fun submit(query: String = search.query, category: Category = search.category) {
        val text = query.trim()
        searchJob?.cancel()
        search = SearchState(text, category)
        if (text.isBlank()) return
        save { searched(text) }
        loadResults { app.catalog.search(text, category) }
    }

    fun retry() = submit()

    private fun loadResults(block: suspend () -> Results) {
        searchJob?.cancel()
        search = search.copy(results = null, loading = true, error = false)
        searchJob = viewModelScope.launch {
            try {
                val result = block()
                search = search.copy(loading = false, results = result)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                search = search.copy(loading = false, error = true)
            }
        }
    }

    fun download(track: Track) {
        val transfer = transfers.value[track.id]
        if (transfer != null && !transfer.failed) app.offline.cancel(track.id)
        else app.offline.enqueue(track)
    }

    fun removeDownload(track: Track) = save { app.offline.remove(track.id) }
    fun cancelDownload(id: String) = app.offline.cancel(id)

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
