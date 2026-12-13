package com.andrewdebug.astraly.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val Context.homeCache by preferencesDataStore("home_cache")
private val json = Json { ignoreUnknownKeys = true }

data class ShelfState<T>(
    val items: List<T> = emptyList(),
    val loading: Boolean = true,
    val failed: Boolean = false,
)

// Each shelf owns its job and its cache key. Updating one never waits for another's network call.
class HomeShelf<T> internal constructor(
    private val scope: CoroutineScope,
    private val cache: DataStore<Preferences>,
    name: String,
    itemSerializer: KSerializer<T>,
    private val load: suspend () -> List<T>,
) {
    private val key = stringPreferencesKey(name)
    private val serializer = ListSerializer(itemSerializer)
    private val mutable = MutableStateFlow(ShelfState<T>())
    val state = mutable.asStateFlow()
    private var job: Job? = null

    init { refresh() }

    fun refresh() {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) {
            val previous = mutable.value.items.ifEmpty { readCache() }
            mutable.value = ShelfState(items = previous)
            val items = try {
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            if (items.isEmpty()) {
                mutable.value = ShelfState(previous, loading = false, failed = true)
                return@launch
            }
            mutable.value = ShelfState(items, loading = false)
            if (items != previous) {
                try {
                    cache.edit { it[key] = json.encodeToString(serializer, items) }
                } catch (_: IOException) {
                    // Fresh results are still available for the rest of this session.
                }
            }
        }
    }

    private suspend fun readCache(): List<T> = try {
        cache.data.first()[key]?.let { json.decodeFromString(serializer, it) }.orEmpty()
    } catch (_: IOException) {
        emptyList()
    } catch (_: SerializationException) {
        emptyList()
    }
}

class HomeFeed(
    context: Context,
    scope: CoroutineScope,
    store: LibraryStore,
    private val catalog: MusicCatalog,
) {
    private val cache = context.homeCache
    private val profile = store.library.stateIn(scope, SharingStarted.Eagerly, null)
    val recent = profile.map { it?.history?.take(6) }.stateIn(scope, SharingStarted.Eagerly, null)

    val madeForYou = HomeShelf(scope, cache, "personal", Track.serializer()) {
        val library = profile.filterNotNull().first()
        val artists = library.topArtists()
        val queries = artists.take(2).ifEmpty { listOf("Novidades da música brasileira", "Pop Brasil") }
        val discoveries = mix(queries) { catalog.search(it).tracks.take(12) }.distinctBy { it.id }
        val favorites = library.history.sortedByDescending { library.playCounts[it.id] ?: 1 }.take(3)
        if (discoveries.isEmpty()) emptyList()
        else (discoveries.take(4) + favorites + discoveries).distinctBy { it.id }.take(18)
    }

    val trending = HomeShelf(scope, cache, "brasil", Track.serializer()) {
        available { catalog.trending() }.ifEmpty { catalog.search("Top Brasil").tracks }.take(20)
    }

    val albums = HomeShelf(scope, cache, "albums", CollectionItem.serializer()) {
        val artists = profile.filterNotNull().first().topArtists()
        val queries = artists.take(2).ifEmpty { listOf("MPB", "Pop Brasil") }
        collections(queries, Category.ALBUMS)
    }

    val artists = HomeShelf(scope, cache, "artists", CollectionItem.serializer()) {
        val artists = profile.filterNotNull().first().topArtists()
        collections(artists.take(2) + "Brasil", Category.ARTISTS)
    }

    fun refresh() {
        madeForYou.refresh()
        trending.refresh()
        albums.refresh()
        artists.refresh()
    }

    private fun Library.topArtists(): List<String> =
        history.filter { it.artist.isNotBlank() }.groupBy { it.artist }.entries
            .sortedByDescending { (_, songs) -> songs.sumOf { playCounts[it.id] ?: 1 } }
            .map { it.key }

    private suspend fun collections(queries: List<String>, category: Category) =
        mix(queries) { catalog.search(it, category).collections }.distinctBy { it.url }.take(15)

    private suspend fun <T> mix(queries: List<String>, search: suspend (String) -> List<T>): List<T> =
        coroutineScope {
            val lists = queries.distinct().map { query -> async { available { search(query) } } }.awaitAll()
            buildList {
                for (i in 0 until (lists.maxOfOrNull { it.size } ?: 0)) {
                    for (list in lists) if (i < list.size) add(list[i])
                }
            }
        }

    private suspend fun <T> available(block: suspend () -> List<T>): List<T> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }
}
