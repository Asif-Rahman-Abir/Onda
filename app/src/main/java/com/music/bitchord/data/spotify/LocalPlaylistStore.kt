package com.music.bitchord.data.spotify

import android.content.Context
import android.content.SharedPreferences
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class LocalPlaylist(
    val id: String,
    val title: String,
    val songs: List<Song>,
) {
    val browseId: String get() = "local:playlist:$id"
}

object LocalPlaylistStore {
    private const val PREF_NAME = "bitchord_local_playlists"
    private const val KEY_PLAYLISTS = "playlists_json"

    private var prefs: SharedPreferences? = null
    private val lock = Any()
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var initStarted = false
    private var loadedFromDisk = false
    private var loadGeneration = 0L
    private var persistJob: Job? = null
    private var synchronousPersistForTests = false
    private val pendingMutations = ArrayList<(List<LocalPlaylist>) -> List<LocalPlaylist>>()
    private const val MAX_PENDING_PRELOAD_MUTATIONS = 256

    private val _playlists = MutableStateFlow<List<LocalPlaylist>>(emptyList())
    val playlists = _playlists.asStateFlow()

    const val LOCAL_IMPORTED_PREFIX = "local:playlist:sp_local_"

    fun init(context: Context) {
        val appContext = context.applicationContext
        val gen: Long
        synchronized(lock) {
            if (initStarted) return
            initStarted = true
            synchronousPersistForTests = false
            gen = ++loadGeneration
        }
        io.launch {
            val store = appContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            val diskList = parsePlaylists(store.getString(KEY_PLAYLISTS, null))
            val baseline: List<LocalPlaylist>
            val hadPending: Boolean
            synchronized(lock) {
                if (loadGeneration != gen) return@launch
                prefs = store
                var merged = diskList
                hadPending = pendingMutations.isNotEmpty()
                for (op in pendingMutations) merged = op(merged)
                pendingMutations.clear()
                loadedFromDisk = true
                _playlists.value = merged
                baseline = merged
            }
            if (hadPending) writeToPrefs(store, baseline)
            val collector = io.launch {
                playlists.filter { it !== baseline }.conflate().collect { writeToPrefs(store, it) }
            }
            synchronized(lock) {
                if (loadGeneration == gen) {
                    persistJob?.cancel()
                    persistJob = collector
                } else {
                    collector.cancel()
                }
            }
        }
    }

    internal fun initForTesting(
        testPrefs: SharedPreferences,
        asyncLoad: Boolean = false,
        diskLoader: (() -> List<LocalPlaylist>)? = null,
    ): Job? {
        val gen: Long
        synchronized(lock) {
            persistJob?.cancel()
            persistJob = null
            initStarted = true
            pendingMutations.clear()
            gen = ++loadGeneration
            if (!asyncLoad) {
                synchronousPersistForTests = true
                prefs = testPrefs
                loadedFromDisk = true
                _playlists.value = diskLoader?.invoke() ?: parsePlaylists(testPrefs.getString(KEY_PLAYLISTS, null))
                return null
            }
            synchronousPersistForTests = false
            prefs = null
            loadedFromDisk = false
            _playlists.value = emptyList()
        }
        return io.launch {
            val diskList = diskLoader?.invoke() ?: parsePlaylists(testPrefs.getString(KEY_PLAYLISTS, null))
            val baseline: List<LocalPlaylist>
            val hadPending: Boolean
            synchronized(lock) {
                if (loadGeneration != gen) return@launch
                prefs = testPrefs
                var merged = diskList
                hadPending = pendingMutations.isNotEmpty()
                for (op in pendingMutations) merged = op(merged)
                pendingMutations.clear()
                loadedFromDisk = true
                _playlists.value = merged
                baseline = merged
            }
            if (hadPending) writeToPrefs(testPrefs, baseline)
        }
    }

    fun isImportedPlaylist(browseId: String): Boolean =
        browseId.startsWith(LOCAL_IMPORTED_PREFIX) || getPlaylist(browseId) != null

    private fun parsePlaylists(raw: String?): List<LocalPlaylist> {
        if (raw == null) return emptyList()
        return runCatching {
            val list = mutableListOf<LocalPlaylist>()
            val jsonArray = JSONArray(raw)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val id = obj.getString("id")
                val title = obj.getString("title")
                val songsArray = obj.getJSONArray("songs")
                val songs = mutableListOf<Song>()
                for (j in 0 until songsArray.length()) {
                    val sObj = songsArray.getJSONObject(j)
                    val song = Song(
                        videoId = sObj.optString("videoId", ""),
                        title = sObj.optString("title", ""),
                        artist = sObj.optString("artist", ""),
                        thumbnailUrl = sObj.optString("thumbnailUrl", null).takeIf { !it.isNullOrBlank() && it != "null" },
                        durationText = sObj.optString("durationText", null).takeIf { !it.isNullOrBlank() && it != "null" },
                        artistId = sObj.optString("artistId", null).takeIf { !it.isNullOrBlank() && it != "null" },
                        albumId = sObj.optString("albumId", null).takeIf { !it.isNullOrBlank() && it != "null" },
                        albumName = sObj.optString("albumName", null).takeIf { !it.isNullOrBlank() && it != "null" },
                        isVideo = sObj.optBoolean("isVideo", false),
                    )
                    songs.add(song)
                }
                list.add(LocalPlaylist(id, title, songs))
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun mutate(change: (List<LocalPlaylist>) -> List<LocalPlaylist>): List<LocalPlaylist> {
        val updated: List<LocalPlaylist>
        val syncStore: SharedPreferences?
        synchronized(lock) {
            if (!loadedFromDisk && pendingMutations.size < MAX_PENDING_PRELOAD_MUTATIONS) {
                pendingMutations.add(change)
            }
            updated = change(_playlists.value)
            _playlists.value = updated
            syncStore = if (synchronousPersistForTests) prefs else null
        }
        if (syncStore != null) writeToPrefs(syncStore, updated)
        return updated
    }

    private val idSequence = java.util.concurrent.atomic.AtomicInteger(0)

    fun savePlaylist(title: String, songs: List<Song>): LocalPlaylist {
        val id = "sp_local_${System.currentTimeMillis()}_${idSequence.incrementAndGet()}"
        val playlist = LocalPlaylist(id = id, title = title, songs = songs)
        mutate { list -> listOf(playlist) + list.filterNot { it.id == id } }
        return playlist
    }

    fun deletePlaylist(id: String) {
        mutate { list ->
            list.filterNot { it.id == id || it.browseId == id || it.id == id.removePrefix("local:playlist:") }
        }
    }

    fun renamePlaylist(id: String, newTitle: String) {
        val cleanId = id.removePrefix("local:playlist:").removePrefix("VL")
        mutate { list ->
            list.map {
                if (it.id == cleanId || it.id == id || it.browseId == id) {
                    it.copy(title = newTitle)
                } else it
            }
        }
    }

    /**
     * Takes one row of [song] out of the playlist at [browseId]. The first
     * copy, when the playlist holds it twice: rows here carry no per-row id
     * to say which copy was picked, and they play the same either way.
     */
    fun removeSong(browseId: String, song: Song) {
        val cleanId = browseId.removePrefix("local:playlist:").removePrefix("VL")
        mutate { list ->
            list.map { playlist ->
                if (playlist.id != cleanId && playlist.id != browseId && playlist.browseId != browseId) {
                    return@map playlist
                }
                val index = playlist.songs.indexOfFirst { it.videoId == song.videoId }
                if (index < 0) playlist else playlist.copy(songs = playlist.songs.filterIndexed { i, _ -> i != index })
            }
        }
    }

    /**
     * Replaces the song order for an imported local playlist.
     *
     * When [originalSnapshot] is supplied, rejects stale saves if the playlist changed
     * concurrently while the reorder screen was open. Also verifies [reordered] preserves
     * the exact multiset of `videoId`s (including duplicate rows) so no track is ever
     * silently dropped or duplicated.
     */
    fun reorder(id: String, reordered: List<Song>, originalSnapshot: List<Song>? = null): Boolean {
        val cleanId = id.removePrefix("local:playlist:").removePrefix("VL")
        var succeeded = false
        val updated: List<LocalPlaylist>?
        val syncStore: SharedPreferences?
        synchronized(lock) {
            val current = _playlists.value
            val targetIndex = current.indexOfFirst { it.id == cleanId || it.id == id || it.browseId == id }
            if (targetIndex < 0) return false
            val target = current[targetIndex]
            if (originalSnapshot != null) {
                if (target.songs.size != originalSnapshot.size ||
                    target.songs.indices.any { target.songs[it].videoId != originalSnapshot[it].videoId }
                ) {
                    return false
                }
            }
            if (reordered.size != target.songs.size) return false
            if (target.songs.groupingBy { it.videoId }.eachCount() != reordered.groupingBy { it.videoId }.eachCount()) {
                return false
            }
            val next = current.toMutableList().apply {
                this[targetIndex] = target.copy(songs = reordered.toList())
            }
            val reorderedCopy = reordered.toList()
            if (!loadedFromDisk && pendingMutations.size < MAX_PENDING_PRELOAD_MUTATIONS) {
                pendingMutations.add { list ->
                    val idx = list.indexOfFirst { it.id == cleanId || it.id == id || it.browseId == id }
                    if (idx < 0) list else list.toMutableList().apply { this[idx] = list[idx].copy(songs = reorderedCopy) }
                }
            }
            _playlists.value = next
            succeeded = true
            updated = next
            syncStore = if (synchronousPersistForTests) prefs else null
        }
        if (succeeded && syncStore != null && updated != null) writeToPrefs(syncStore, updated)
        return succeeded
    }

    fun getPlaylist(id: String): LocalPlaylist? {
        val cleanId = id.removePrefix("local:playlist:").removePrefix("VL")
        return _playlists.value.firstOrNull { it.id == cleanId || it.id == id || it.browseId == id }
    }

    private fun writeToPrefs(store: SharedPreferences, list: List<LocalPlaylist>) {
        runCatching {
            val jsonArray = JSONArray()
            for (playlist in list) {
                val pObj = JSONObject()
                pObj.put("id", playlist.id)
                pObj.put("title", playlist.title)
                val songsArray = JSONArray()
                for (song in playlist.songs) {
                    val sObj = JSONObject()
                    sObj.put("videoId", song.videoId)
                    sObj.put("title", song.title)
                    sObj.put("artist", song.artist)
                    sObj.put("thumbnailUrl", song.thumbnailUrl)
                    sObj.put("durationText", song.durationText)
                    sObj.put("artistId", song.artistId)
                    sObj.put("albumId", song.albumId)
                    sObj.put("albumName", song.albumName)
                    sObj.put("isVideo", song.isVideo)
                    songsArray.put(sObj)
                }
                pObj.put("songs", songsArray)
                jsonArray.put(pObj)
            }
            store.edit().putString(KEY_PLAYLISTS, jsonArray.toString()).apply()
        }
    }
}
