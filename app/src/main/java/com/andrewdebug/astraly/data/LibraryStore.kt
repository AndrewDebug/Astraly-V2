package com.andrewdebug.astraly.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.store by preferencesDataStore("astraly")

class LibraryStore(context: Context) {
    private val store = context.store
    private val libraryKey = stringPreferencesKey("library")
    private val bitrateKey = intPreferencesKey("bitrate")
    private val autoplayKey = booleanPreferencesKey("autoplay")
    private val sleepKey = longPreferencesKey("sleep_until")
    private val json = Json { ignoreUnknownKeys = true }
    private val data = store.data.catch {
        if (it is IOException) emit(emptyPreferences()) else throw it
    }

    val library = data.map { it[libraryKey] }.distinctUntilChanged()
        .map { decode(it) }.flowOn(Dispatchers.Default)

    val settings = data.map {
        Settings(
            quality = AudioQuality.fromPreference(it[bitrateKey]),
            autoplay = it[autoplayKey] ?: true,
            sleepUntil = it[sleepKey] ?: 0L,
        )
    }.distinctUntilChanged()

    private fun decode(value: String?): Library =
        value?.let { json.decodeFromString<Library>(it) } ?: Library()

    private suspend fun update(transform: Library.() -> Library) {
        withContext(Dispatchers.Default) {
            store.edit { prefs ->
                prefs[libraryKey] = json.encodeToString(decode(prefs[libraryKey]).transform())
            }
        }
    }

    suspend fun favorite(track: Track) = update {
        val others = favorites.filterNot { it.id == track.id }
        copy(favorites = if (others.size == favorites.size) listOf(track) + others else others)
    }

    internal val events = ListeningHistory(context)

    internal suspend fun removeHistory(event: PlayEvent?) {
        val last = events.remove(event, library.first().history)
        update {
            when {
                event == null -> copy(history = emptyList(), playCounts = emptyMap())
                last -> copy(history = history.filterNot { it.id == event.track.id }, playCounts = playCounts - event.track.id)
                else -> copy(playCounts = playCounts + (event.track.id to ((playCounts[event.track.id] ?: 2) - 1).coerceAtLeast(1)))
            }
        }
    }

    suspend fun played(track: Track) {
        events.record(track, library.first().history)
        update {
            val recent = (listOf(track) + history.filterNot { it.id == track.id }).take(100)
            val previous = playCounts[track.id] ?: if (history.any { it.id == track.id }) 1 else 0
            val counts = recent.associate { it.id to (playCounts[it.id] ?: 1) } + (track.id to previous + 1)
            copy(history = recent, playCounts = counts)
        }
    }

    suspend fun searched(query: String) = update {
        copy(searches = (listOf(query) + searches.filterNot { it.equals(query, true) }).take(15))
    }

    suspend fun clearSearches() = update { copy(searches = emptyList()) }

    suspend fun playlist(name: String, track: Track? = null) = update {
        val songs = playlists[name].orEmpty() + listOfNotNull(track)
        copy(playlists = playlists + (name to songs.distinctBy { it.id }))
    }

    suspend fun removeFromPlaylist(name: String, id: String) = update {
        val songs = playlists[name] ?: return@update this
        copy(playlists = playlists + (name to songs.filterNot { it.id == id }))
    }

    suspend fun deletePlaylist(name: String) = update { copy(playlists = playlists - name) }

    suspend fun downloaded(track: Track) = update {
        copy(downloads = listOf(track) + downloads.filterNot { it.id == track.id })
    }

    suspend fun removeDownload(id: String) = update {
        copy(downloads = downloads.filterNot { it.id == id })
    }

    internal fun lyricChoice(id: String) = data.map { it[longPreferencesKey("lyrics_choice_$id")] ?: 0L }
        .distinctUntilChanged()

    internal suspend fun chooseLyrics(id: String, choice: Long) {
        val key = longPreferencesKey("lyrics_choice_$id")
        store.edit { if (choice > 0) it[key] = choice else it.remove(key) }
    }

    internal suspend fun calibration(id: String, revision: String) =
        (data.first()[intPreferencesKey("lyrics_ms_${id}_$revision")] ?: 0).coerceIn(-10000, 10000)

    internal suspend fun calibrate(id: String, revision: String, ms: Int) {
        val key = intPreferencesKey("lyrics_ms_${id}_$revision")
        store.edit { if (ms == 0) it.remove(key) else it[key] = ms.coerceIn(-10000, 10000) }
    }

    internal suspend fun saveMix(name: String, tracks: List<Track>): String {
        val songs = tracks.distinctBy { it.id }
        var title = name
        update {
            var suffix = 2
            while (title in playlists) {
                if (playlists[title]?.map { it.id } == songs.map { it.id }) return@update this
                title = "$name (${suffix++})"
            }
            copy(playlists = playlists + (title to songs))
        }
        return title
    }

    suspend fun quality(value: AudioQuality) { store.edit { it[bitrateKey] = value.kbps } }
    suspend fun autoplay(enabled: Boolean) { store.edit { it[autoplayKey] = enabled } }
    internal val appearance = data.map(AppearanceKeys::read).distinctUntilChanged()

    internal suspend fun updateAppearance(change: Appearance.() -> Appearance) {
        store.edit { AppearanceKeys.write(it, AppearanceKeys.read(it).change()) }
    }

    suspend fun sleepUntil(deadline: Long) { store.edit { it[sleepKey] = deadline } }
}
