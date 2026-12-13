package com.music.bitchord.data.smb

import android.content.Context
import com.music.bitchord.data.FastAudioTagReader
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Persistent disk cache for SMB audio header tags keyed by
 * `smb:<host>/<share>/<path>` and validated by `(size, lastModifiedMs)`.
 *
 * Avoids re-reading SMB file headers on unchanged tracks across reloads and
 * app restarts while staying completely safe when [init] has not been called
 * (e.g. JVM unit tests).
 */
object SmbTagCache {

    private const val CACHE_FILE_NAME = "smb_tag_cache.json"
    private const val MAX_ENTRIES = 20_000

    @Serializable
    internal data class CachedEntry(
        val size: Long,
        val lastModifiedMs: Long,
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val albumArtist: String? = null,
        val durationMs: Long? = null,
        val trackNumber: Int? = null,
        val discNumber: Int? = null,
        val sampleRateHz: Int? = null,
        val bitsPerSample: Int? = null,
        val channels: Int? = null,
        val genre: String? = null,
        val year: Int? = null,
        val replayGainTrackDb: Float? = null,
        val replayGainAlbumDb: Float? = null,
        val replayGainTrackPeak: Float? = null,
        val replayGainAlbumPeak: Float? = null,
    ) {
        fun toFastTags(): FastAudioTagReader.FastTags = FastAudioTagReader.FastTags(
            title = title,
            artist = artist,
            album = album,
            albumArtist = albumArtist,
            durationMs = durationMs,
            trackNumber = trackNumber,
            discNumber = discNumber,
            sampleRateHz = sampleRateHz,
            bitsPerSample = bitsPerSample,
            channels = channels,
            genre = genre,
            year = year,
            replayGainTrackDb = replayGainTrackDb,
            replayGainAlbumDb = replayGainAlbumDb,
            replayGainTrackPeak = replayGainTrackPeak,
            replayGainAlbumPeak = replayGainAlbumPeak,
        )
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    private val lock = Any()
    private val writeLock = Any()
    @Volatile private var cacheFile: File? = null
    private var loaded = false
    private var dirty = false
    private val entries = LinkedHashMap<String, CachedEntry>()

    fun init(context: Context) {
        synchronized(lock) {
            cacheFile = File(context.cacheDir, CACHE_FILE_NAME)
        }
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        val file = cacheFile ?: return
        loaded = true
        if (!file.isFile) return
        val parsed = runCatching {
            json.decodeFromString<Map<String, CachedEntry>>(file.readText())
        }.getOrNull() ?: return
        entries.clear()
        for ((k, v) in parsed) {
            if (entries.size >= MAX_ENTRIES) break
            entries[k] = v
        }
    }

    /**
     * Returns cached [FastAudioTagReader.FastTags] if [id] matches [size] and
     * [lastModifiedMs], or `null` on cache miss.
     */
    fun get(id: String, size: Long, lastModifiedMs: Long): FastAudioTagReader.FastTags? =
        synchronized(lock) {
            ensureLoadedLocked()
            val hit = entries[id] ?: return@synchronized null
            if (hit.size != size || hit.lastModifiedMs != lastModifiedMs) return@synchronized null
            hit.toFastTags()
        }

    fun put(id: String, size: Long, lastModifiedMs: Long, tags: FastAudioTagReader.FastTags?) {
        synchronized(lock) {
            ensureLoadedLocked()
            val entry = CachedEntry(
                size = size,
                lastModifiedMs = lastModifiedMs,
                title = tags?.title,
                artist = tags?.artist,
                album = tags?.album,
                albumArtist = tags?.albumArtist,
                durationMs = tags?.durationMs,
                trackNumber = tags?.trackNumber,
                discNumber = tags?.discNumber,
                sampleRateHz = tags?.sampleRateHz,
                bitsPerSample = tags?.bitsPerSample,
                channels = tags?.channels,
                genre = tags?.genre,
                year = tags?.year,
                replayGainTrackDb = tags?.replayGainTrackDb,
                replayGainAlbumDb = tags?.replayGainAlbumDb,
                replayGainTrackPeak = tags?.replayGainTrackPeak,
                replayGainAlbumPeak = tags?.replayGainAlbumPeak,
            )
            entries.remove(id)
            entries[id] = entry
            while (entries.size > MAX_ENTRIES) {
                val oldest = entries.keys.firstOrNull() ?: break
                entries.remove(oldest)
            }
            dirty = true
        }
    }

    fun saveIfDirty() {
        synchronized(writeLock) {
            val file: File
            val payload: String
            synchronized(lock) {
                if (!dirty) return
                file = cacheFile ?: return
                payload = runCatching { json.encodeToString(entries.toMap()) }.getOrNull() ?: return
                dirty = false
            }
            val written = runCatching {
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(payload)
                if (!tmp.renameTo(file)) {
                    file.writeText(payload)
                    tmp.delete()
                }
            }.isSuccess
            if (!written) {
                synchronized(lock) { dirty = true }
            }
        }
    }
}
