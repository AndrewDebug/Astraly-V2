package com.andrewdebug.astraly.playback

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.andrewdebug.astraly.data.MusicCatalog
import com.andrewdebug.astraly.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.sessionData by preferencesDataStore("playback_session")
private val key = stringPreferencesKey("queue")
private val json = Json { ignoreUnknownKeys = true }

// Only catalog metadata and stable IDs. Stream attempts and signed URLs stay in memory.
@Serializable
internal data class SessionSnapshot(
    val queue: List<Track>, val index: Int, val position: Long, val repeat: Int, val shuffle: Boolean,
    val order: List<Int>, val listenId: String? = null
) {
    fun valid() = index in queue.indices && position >= 0 && repeat in 0..2 &&
        queue.all { MusicCatalog.videoId.matches(it.id) || com.andrewdebug.astraly.data.tidalId.matches(it.id) } &&
        (!shuffle || order.sorted() == queue.indices.toList())
}

internal suspend fun Context.readSession() = withContext(Dispatchers.IO) {
    sessionData.data.first()[key]?.let { json.decodeFromString<SessionSnapshot>(it) }?.takeIf { it.valid() }
}

internal suspend fun Context.writeSession(value: SessionSnapshot?) = withContext(Dispatchers.IO) {
    sessionData.edit {
        if (value == null) it.remove(key) else it[key] = json.encodeToString(value)
    }
}
