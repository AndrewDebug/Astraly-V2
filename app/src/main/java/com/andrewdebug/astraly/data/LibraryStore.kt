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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.store by preferencesDataStore("astraly")

@kotlinx.serialization.Serializable
internal data class NostalgiaSettings(
    val favorites: Set<String> = emptySet(), val recent: List<String> = emptyList(),
    val device: String = "sleeve", val scene: Int = -1, val tint: Int = 0, val light: Int = -1
) {
    fun visit(id:String) = copy(recent=(listOf(id)+recent.filterNot { it==id }).take(12))
    fun forget(id:String) = copy(recent=recent-id, favorites=favorites-id)
}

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

    private val nostalgiaKey = stringPreferencesKey("nostalgia_room_devices_v1")
    private fun nostalgiaSettings(value:String?) = try {
        if(value==null) NostalgiaSettings() else json.decodeFromString<NostalgiaSettings>(value)
    } catch(_: IllegalArgumentException) { NostalgiaSettings() }

    internal val nostalgia = data.map { it[nostalgiaKey] }.distinctUntilChanged().map(::nostalgiaSettings)
    internal suspend fun editNostalgia(change: NostalgiaSettings.()->NostalgiaSettings) {
        store.edit { it[nostalgiaKey]=json.encodeToString(nostalgiaSettings(it[nostalgiaKey]).change()) }
    }

    private val interfaceKey = stringPreferencesKey("eclipse_interface")
    private val startingKey = booleanPreferencesKey("eclipse_starting")

    // A process lost before the first successful frames must not loop into a broken layout.
    internal suspend fun beginInterface(selection: String? = null, previewOnly: Boolean = false): String {
        val prefs = store.edit {
            val id = selection ?: if (it[startingKey] == true) "nebula" else it[interfaceKey] ?: "nebula"
            if(selection=="nebula") it[nostalgiaKey]=json.encodeToString(nostalgiaSettings(it[nostalgiaKey]).visit(id))
            if (id == "nebula") {
                it.remove(interfaceKey)
                it.remove(startingKey)
            } else {
                it[interfaceKey] = id
                if (previewOnly) it.remove(startingKey) else it[startingKey] = true
            }
        }
        return prefs[interfaceKey] ?: "nebula"
    }

    internal suspend fun confirmInterface(id: String) {
        store.edit {
            if(it[interfaceKey] == id && it[startingKey] == true) {
                it.remove(startingKey)
                // Installed interfaces have a fresh activation suffix on each update.
                val stable=if(id.startsWith("pack:")) "pack:"+id.substringAfter(':').substringBefore(':') else id
                it[nostalgiaKey]=json.encodeToString(nostalgiaSettings(it[nostalgiaKey]).visit(stable))
            }
        }
    }

    private val studioKey = stringPreferencesKey("eclipse_studio_v1")
    private fun studioShelves(raw: String?): Map<String, StudioShelf> = raw?.let {
        runCatching { json.decodeFromString<Map<String, StudioShelf>>(it).mapValues { entry -> entry.value.bounded() } }
            .getOrNull()
    }.orEmpty()

    internal val studio = data.map { it[studioKey] }.distinctUntilChanged()
        .map(::studioShelves).flowOn(Dispatchers.Default)

    internal suspend fun saveStudio(id: String, shelf: StudioShelf) {
        store.edit { prefs ->
            val shelves = studioShelves(prefs[studioKey])
            prefs[studioKey] = json.encodeToString(shelves + (id to shelf.bounded()))
        }
    }

    private val previousEffects = stringPreferencesKey("echo_audio")
    private val effectsKey = stringPreferencesKey("echo_native_audio")
    private val introKey = intPreferencesKey("welcome_version")
    private val legacyUpgradeKey = booleanPreferencesKey("welcome_upgrade_v6")
    private val upgradeKey = booleanPreferencesKey("welcome_upgrade_starlight")
    private fun effects(raw: String?) = raw?.let {
        runCatching { json.decodeFromString<EchoSettings>(it).safe() }.getOrNull()
    } ?: EchoSettings()

    // Keep the old curve and duration, but require consent for the new native processing.
    private fun nativeAudio(raw: String?, previous: String?) = if (raw != null) effects(raw)
        else effects(previous).copy(equalizer = false, gapless = false, normalize = false, crossfade = false)

    private val labKey = stringPreferencesKey("echo_visualizer")
    private val compatibilityKey = booleanPreferencesKey("echo_compatibility")
    private fun lab(raw: String?) = raw?.let {
        runCatching { json.decodeFromString<AudioLabSettings>(it).safe() }.getOrNull()
    } ?: AudioLabSettings()

    internal val visualizer = data.map { it[labKey] }.distinctUntilChanged().map(::lab)
    internal suspend fun editVisualizer(change: AudioLabSettings.() -> AudioLabSettings) {
        store.edit { it[labKey] = json.encodeToString(lab(it[labKey]).change().safe()) }
    }

    internal val compatibility = data.map { it[compatibilityKey] == true }.distinctUntilChanged()
    internal suspend fun compatibility(enabled: Boolean) {
        store.edit { it[compatibilityKey] = enabled }
    }

    private val soundsKey = stringPreferencesKey("echo_sound_library")
    private fun sounds(raw: String?) = raw?.let {
        runCatching { json.decodeFromString<SoundLibrary>(it) }.getOrNull()
    } ?: SoundLibrary()

    internal val soundLibrary = data.map { it[soundsKey] }.distinctUntilChanged()
        .map(::sounds).flowOn(Dispatchers.Default)
    internal val route = MutableStateFlow<SoundRoute?>(null)
    private val manual = data.map { it[effectsKey] to it[previousEffects] }.distinctUntilChanged()
        .map { (raw, previous) -> nativeAudio(raw, previous) }
    internal val audio = combine(manual, soundLibrary, route) { base, library, output ->
        library.active(output)?.audio?.safe() ?: base
    }.distinctUntilChanged()

    internal suspend fun editSounds(change: SoundLibrary.() -> SoundLibrary) {
        store.edit { it[soundsKey] = json.encodeToString(sounds(it[soundsKey]).change()) }
    }

    internal suspend fun updateAudio(change: EchoSettings.() -> EchoSettings) {
        store.edit { prefs ->
            val output = route.value
            val library = if (output != null) sounds(prefs[soundsKey]) else null
            val profile = library?.active(output)
            if (profile != null) {
                val updated = profile.copy(audio = profile.audio.safe().change().safe())
                prefs[soundsKey] = json.encodeToString(library.copy(
                    profiles = library.profiles.map { if (it.id == profile.id) updated else it }))
            } else {
                prefs[effectsKey] = json.encodeToString(nativeAudio(prefs[effectsKey], prefs[previousEffects]).change().safe())
            }
        }
    }

    internal suspend fun choosePreset(preset: SoundPreset) {
        updateAudio { select(preset) }
        editSounds { remember(preset.id) }
    }

    internal suspend fun manualAudio(value: EchoSettings) {
        store.edit {
            it[effectsKey] = json.encodeToString(value.safe())
            it[soundsKey] = json.encodeToString(sounds(it[soundsKey]).copy(automatic = false))
        }
    }

    // Persist the initial classification even if setup is interrupted after changing preferences.
    internal suspend fun welcome(context: Context): Welcome = withContext(Dispatchers.IO) {
        val prefs = store.data.first()
        val completed = prefs[introKey]
        if (completed != null) return@withContext welcomeStage(completed, false)
        val existing = prefs[upgradeKey] ?: run {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            // Even a false v6 marker means that Nostalgia ran on this device.
            val prior = info.firstInstallTime < info.lastUpdateTime || prefs[legacyUpgradeKey] != null ||
                prefs[libraryKey] != null || prefs[previousEffects] != null
            store.edit { it[upgradeKey] = prior }
            prior
        }
        welcomeStage(completed, existing)
    }
    internal suspend fun completeWelcome(firstLaunch: Boolean) {
        store.edit {
            it[introKey] = WELCOME_VERSION
            // Arm crash recovery only when the selected interface is actually mounted.
            if (firstLaunch && it[interfaceKey] != null) it[startingKey] = true
        }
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
    private val statisticsKey = booleanPreferencesKey("record_statistics")
    internal val statisticsEnabled = store.data.map { it[statisticsKey] ?: true }
        .catch { if (it is IOException) emit(false) else throw it }.distinctUntilChanged()
    internal suspend fun recordStatistics(enabled: Boolean) { store.edit { it[statisticsKey] = enabled } }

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

    suspend fun playlist(name: String, track: Track? = null) = addSongs(name, listOfNotNull(track))

    private fun Library.withSongs(name: String, songs: List<Track>, info: PlaylistInfo = playlistInfo[name] ?: PlaylistInfo()): Library {
        val old = playlists[name].orEmpty().mapTo(hashSetOf()) { it.id }
        val unique = songs.distinctBy { it.id }
        val retained = unique.mapTo(hashSetOf()) { it.id }
        val dates = info.added.filterKeys { it in retained }.toMutableMap()
        val now = System.currentTimeMillis()
        unique.forEach { if (it.id !in old) dates[it.id] = now }
        return copy(playlists = playlists + (name to unique), playlistInfo = playlistInfo + (name to info.copy(added = dates)))
    }

    internal suspend fun addSongs(name: String, tracks: List<Track>) = update {
        withSongs(name, playlists[name].orEmpty() + tracks)
    }

    suspend fun removeFromPlaylist(name: String, id: String) = removeSongs(name, setOf(id))

    internal suspend fun removeSongs(name: String, ids: Set<String>) = update {
        val songs = playlists[name] ?: return@update this
        withSongs(name, songs.filterNot { it.id in ids })
    }

    internal suspend fun reorder(name: String, ids: List<String>) = update {
        val songs = playlists[name]?.associateBy { it.id } ?: return@update this
        if (ids.size != songs.size || ids.toSet() != songs.keys) return@update this
        copy(playlists = playlists + (name to ids.map(songs::getValue)))
    }

    internal suspend fun editPlaylist(old: String?, name: String, description: String, image: String?): Boolean {
        var saved = false
        update {
            if (name.isBlank() || (old != name && name in playlists) || (old != null && old !in playlists)) return@update this
            val info = (playlistInfo[old] ?: PlaylistInfo()).copy(description = description, image = image)
            val songs = playlists[old].orEmpty()
            saved = true
            copy(playlists = if (old == null) playlists + (name to songs) else
                playlists.mapKeys { if (it.key == old) name else it.key },
                playlistInfo = (if (old == null) playlistInfo else playlistInfo - old) + (name to info))
        }
        return saved
    }

    internal suspend fun pinPlaylist(name: String) = update {
        if (name !in playlists) return@update this
        val info = playlistInfo[name] ?: PlaylistInfo()
        copy(playlistInfo = playlistInfo + (name to info.copy(pinned = !info.pinned)))
    }

    // Burn, edit or duplicate as an ordinary playlist plus print metadata.
    internal suspend fun burnDisc(old: String?, expected: DiscPrint?, title: String, note: String,
        image: String?, label: DiscPrint, songs: List<Track>): Boolean {
        var written = false
        update {
            if (title.isBlank() || songs.isEmpty() || (old != title && title in playlists) ||
                (old != null && (expected == null || !playlists.containsKey(old) ||
                    playlistInfo[old]?.disc?.id != expected.id))) return@update this
            val base = if (old == null || old == title) this else copy(
                playlists = playlists.mapKeys { if (it.key == old) title else it.key }, playlistInfo = playlistInfo - old)
            val info = (playlistInfo[old] ?: PlaylistInfo()).copy(description = note, image = image, disc = label)
            written = true
            base.withSongs(title, songs, info)
        }
        return written
    }

    internal suspend fun detachDisc(title: String, id: String) = update {
        val info = playlistInfo[title] ?: return@update this
        if (info.disc?.id != id) return@update this
        copy(playlistInfo = playlistInfo + (title to info.copy(disc = null)))
    }

    internal suspend fun duplicatePlaylist(name: String) = update {
        val tracks = playlists[name] ?: return@update this
        var title = "$name (cópia)"
        var n = 2
        while (title in playlists) title = "$name (cópia ${n++})"
        withSongs(title, tracks, (playlistInfo[name] ?: PlaylistInfo()).copy(pinned = false, added = emptyMap(),
            disc = playlistInfo[name]?.disc?.copy(id = java.util.UUID.randomUUID().toString(), created = System.currentTimeMillis())))
    }

    suspend fun deletePlaylist(name: String) = update {
        copy(playlists = playlists - name, playlistInfo = playlistInfo - name)
    }

    suspend fun downloaded(track: Track) = update {
        copy(downloads = listOf(track) + downloads.filterNot { it.id == track.id })
    }

    suspend fun removeDownload(id: String) = update {
        copy(downloads = downloads.filterNot { it.id == id })
    }

    private val sourcesKey = stringPreferencesKey("lyric_sources")
    internal val sources = data.map { prefs ->
        val saved = prefs[sourcesKey]?.split(',') ?: return@map LyricSources()
        val order = saved.mapNotNull { name -> LyricSource.entries.find { it.name == name.removePrefix("-") } }
        LyricSources((order + LyricSource.entries).distinct(),
            order.filterTo(mutableSetOf()) { it.name in saved })
    }.distinctUntilChanged()

    internal suspend fun setSources(value: LyricSources) {
        store.edit { prefs -> prefs[sourcesKey] = value.order.joinToString(",") {
            if (it in value.enabled) it.name else "-" + it.name
        } }
    }

    internal fun lyricChoice(id: String) = data.map { it[longPreferencesKey("lyrics_choice_$id")] ?: 0L }
        .distinctUntilChanged()

    internal suspend fun chooseLyrics(id: String, choice: Long) {
        val key = longPreferencesKey("lyrics_choice_$id")
        store.edit { if (choice != 0L) it[key] = choice else it.remove(key) }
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
            withSongs(title, songs)
        }
        return title
    }

    suspend fun quality(value: AudioQuality) { store.edit { it[bitrateKey] = value.kbps } }
    suspend fun autoplay(enabled: Boolean) { store.edit { it[autoplayKey] = enabled } }
    internal val appearance = data.map(AppearanceKeys::read).distinctUntilChanged()

    internal suspend fun updateAppearance(change: Appearance.() -> Appearance) {
        store.edit { prefs ->
            val before = AppearanceKeys.read(prefs)
            val after = before.change()
            AppearanceKeys.write(prefs, after)
            // The existing Appearance editor remains authoritative for global
            // palette/glass changes. Never overwrite saved recipes.
            val raw = prefs[studioKey] ?: return@edit
            val shelves = studioShelves(raw)
            val nebula = shelves["nebula"] ?: return@edit
            val look = nebula.design
            val updated = look.copy(
                glass = if (before.glass != after.glass) null else look.glass,
                accent = if (before.palette != after.palette || before.custom != after.custom) null else look.accent
            )
            if (updated != look) prefs[studioKey] = json.encodeToString(
                shelves + ("nebula" to nebula.copy(design = updated)))
        }
    }

    suspend fun sleepUntil(deadline: Long) { store.edit { it[sleepKey] = deadline } }
}
