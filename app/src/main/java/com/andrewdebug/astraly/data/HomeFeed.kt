package com.andrewdebug.astraly.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import java.time.LocalDate
import com.andrewdebug.astraly.Astraly
import kotlin.random.Random
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.delay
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
import kotlinx.coroutines.ensureActive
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
    private val contextKey: suspend () -> String = { "general" },
    private val load: suspend () -> List<T>,
) {
    private val key = stringPreferencesKey(name)
    private val identity = stringPreferencesKey(name + "_profile")
    private val serializer = ListSerializer(itemSerializer)
    private val mutable = MutableStateFlow(ShelfState<T>())
    val state = mutable.asStateFlow()
    private var job: Job? = null

    private var activeKey: String? = null
    init { refresh() }

    internal fun invalidate() {
        job?.cancel()
        job = null
        mutable.value = ShelfState()
        refresh()
    }

    fun refresh() {
        if (job?.isActive == true) return
        mutable.value = mutable.value.copy(loading = true)
        job = scope.launch(Dispatchers.IO) {
            val signature = contextKey()
            val previous = if (activeKey == signature) mutable.value.items else readCache(signature)
            coroutineContext.ensureActive()
            activeKey = signature
            mutable.value = ShelfState(items = previous)
            val items = try {
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            coroutineContext.ensureActive()
            if (items.isEmpty()) {
                mutable.value = ShelfState(previous, loading = false, failed = true)
                return@launch
            }
            mutable.value = ShelfState(items, loading = false)
            if (items != previous) {
                try {
                    cache.edit {
                        it[key] = json.encodeToString(serializer, items)
                        it[identity] = signature
                    }
                } catch (_: IOException) {
                    // Fresh results are still available for the rest of this session.
                }
            }
        }
    }

    private suspend fun readCache(signature: String): List<T> = try {
        cache.data.first().takeIf { it[identity] == signature }?.get(key)?.let { json.decodeFromString(serializer, it) }.orEmpty()
    } catch (_: IOException) {
        emptyList()
    } catch (_: SerializationException) {
        emptyList()
    }
}

class HomeFeed(
    context: Astraly,
    scope: CoroutineScope,
    store: LibraryStore,
    private val catalog: MusicCatalog,
) {
    private val cache = context.homeCache
    private val discovery = context.discovery
    private val profile = store.library.map { it.copy(searches = emptyList(), downloads = emptyList()) }
        .distinctUntilChanged().map { Taste(it) }.flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, null)
    private suspend fun taste() = profile.filterNotNull().first()
    private val day = LocalDate.now().toEpochDay()
    private val week = (day + 3) / 7
    val recent = profile.map { it?.library?.history?.take(6) }.stateIn(scope, SharingStarted.Eagerly, null)
    internal val hasTaste = profile.map { !it?.seeds.isNullOrEmpty() }.stateIn(scope, SharingStarted.Eagerly, false)
    private val anchor = MutableStateFlow<Track?>(null)
    internal val becauseOf = anchor.asStateFlow()

    val madeForYou = HomeShelf(scope, cache, "personal", Track.serializer(), { taste().signature }) {
        val taste = taste()
        if (taste.seeds.isEmpty()) {
            mix(listOf("Novidades da música brasileira", "Pop Brasil")) { catalog.search(it).tracks.take(12) }
                .distinctBy { it.id }.take(18)
        } else {
            val songs = mix(taste.seeds.take(4)) { discovery.songs(RadioSeed(it)) }
            taste.rank(songs + taste.familiar).balanced(18, 6)
        }
    }

    val trending = HomeShelf(scope, cache, "brasil", Track.serializer()) {
        available { catalog.trending() }.ifEmpty { catalog.search("Top Brasil").tracks }.take(20)
    }

    val albums = HomeShelf(scope, cache, "albums", CollectionItem.serializer(), { taste().signature }) {
        val seeds = taste().seeds.take(4)
        if (seeds.isEmpty()) collections(listOf("MPB", "Pop Brasil"), Category.ALBUMS)
        else mix(seeds) { seed ->
            val artist = discovery.artist(RadioSeed(seed))
            val releases = artist?.sections.orEmpty()
                .filter { it.kind == SectionKind.ALBUMS || it.kind == SectionKind.STUDIO }
                .flatMap { it.cards }.map { CollectionItem(it.name, artist?.name ?: seed.artist,
                    it.cover, it.id, artist?.artists?.firstOrNull()?.id ?: seed.artistId) }
            releases.ifEmpty {
                catalog.search(seed.artist, Category.ALBUMS).collections.filter {
                    if (seed.artistId != null && it.artistId != null) it.artistId == seed.artistId
                    else it.subtitle.equals(seed.artist, true)
                }
            }.take(5)
        }.distinctBy { it.url }.take(15)
    }

    val artists = HomeShelf(scope, cache, "artists", CollectionItem.serializer(), { taste().signature }) {
        val seeds = taste().seeds.take(4)
        if (seeds.isEmpty()) collections(listOf("Brasil", "MPB"), Category.ARTISTS)
        else mix(seeds) { seed ->
            val artist = discovery.artist(RadioSeed(seed))
            val id = artist?.artists?.firstOrNull()?.id ?: seed.artistId
            if (id != null) listOf(CollectionItem(artist?.name ?: seed.artist, "Artista",
                artist?.cover, "https://music.youtube.com/channel/$id"))
            else catalog.search(seed.artist, Category.ARTISTS).collections.filter { it.title.equals(seed.artist, true) }.take(1)
        }.distinctBy { it.url }
    }

    val because = HomeShelf(scope, cache, "because", Track.serializer(), {
        taste().library.history.firstOrNull().also { anchor.value = it }?.id.orEmpty()
    }) {
        val seed = anchor.value
        if (seed == null) emptyList() else {
            val taste = taste()
            taste.rank(discovery.related(RadioSeed(seed))).filterNot { it.id in taste.recentIds }.balanced(15, 5)
        }
    }

    val weekly = HomeShelf(scope, cache, "weekly", Track.serializer(), { "$week|${taste().signature}" }) {
        val taste = taste()
        val seeds = taste.seeds.take(4).shuffled(Random(week)).take(2)
        val pool = mix(seeds) { discovery.related(RadioSeed(it), (week % 52).toInt()) }
        taste.rank(pool.filterNot { it.id in taste.known }.shuffled(Random(week))).balanced(20, 5)
    }

    // A session snapshot keeps mix membership stable when opening a card or playing a track.
    private val generation = MutableStateFlow(0)
    private data class MixInput(
        val taste: Taste, val personal: ShelfState<Track>, val weekly: ShelfState<Track>, val revision: Int
    )

    internal val mixes = combine(profile.filterNotNull(), madeForYou.state, weekly.state, generation, ::MixInput)
        .map { if (it.personal.loading || it.weekly.loading) null else it }
        .filterNotNull().distinctUntilChanged { a, b ->
            // Keep stable mixes between plays, but refresh when the catalog or eligibility changes.
            a.revision == b.revision && a.taste.signature == b.taste.signature &&
                a.personal.items == b.personal.items && a.weekly.items == b.weekly.items &&
                a.taste.library.history.isEmpty() == b.taste.library.history.isEmpty() &&
                (a.taste.library.history.size > 20) == (b.taste.library.history.size > 20)
        }
        .map { it.taste.mixes(it.personal.items, it.weekly.items, day) }
        .flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, emptyList())

    init {
        scope.launch {
            var signature = taste().signature
            var history = taste().library.history.isNotEmpty()
            var personal = taste().seeds.isNotEmpty()
            profile.filterNotNull().collectLatest { updated ->
                delay(1200)
                if (updated.signature != signature) {
                    signature = updated.signature
                    madeForYou.invalidate()
                    albums.invalidate()
                    artists.invalidate()
                    weekly.invalidate()
                    if (personal != updated.seeds.isNotEmpty()) {
                        personal = updated.seeds.isNotEmpty()
                        generation.value++
                    }
                }
                if (updated.library.history.isNotEmpty() != history ||
                    anchor.value?.let { seed -> updated.library.history.none { it.id == seed.id } } == true) {
                    history = updated.library.history.isNotEmpty()
                    because.invalidate()
                }
            }
        }
    }

    fun refresh() {
        madeForYou.refresh()
        trending.refresh()
        albums.refresh()
        artists.refresh()
        because.refresh()
        weekly.refresh()
        generation.value++
    }

    private suspend fun collections(queries: List<String>, category: Category) =
        mix(queries) { catalog.search(it, category).collections }.distinctBy { it.url }.take(15)

    private suspend fun <Q, T> mix(queries: List<Q>, search: suspend (Q) -> List<T>): List<T> =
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
