package com.music.bitchord.data

import android.content.Context
import com.music.bitchord.data.model.Song
import com.music.bitchord.download.Downloads
import java.io.File

/**
 * Single write/delete coordinator across Local Music stores and caches.
 *
 * Routes permanent deletions and hide actions from both Local Music (`LocalFileOps`) and
 * Downloads (`Downloads`) through one fan-out owner so `LocalLibraryIndex`, `LocalGroups`
 * caches, `OfflinePlaylists` (including Liked), `LocalArtwork`, and `Downloads` never drift.
 */
internal object LocalLibraryCoordinator {

    /**
     * Propagates permanent deletion of [deleted] local audio tracks across every local store.
     *
     * When [notifyDownloads] is `true`, also notifies [Downloads] so deleting a downloaded file
     * from Local Music immediately clears its saved download copy without waiting for a rescan.
     */
    suspend fun onLocalSongsDeleted(
        context: Context,
        deleted: Collection<Song>,
        notifyDownloads: Boolean = true,
    ) {
        if (deleted.isEmpty()) return
        val appContext = context.applicationContext

        LocalLibraryIndex.removeSongs(appContext, deleted)
        OfflinePlaylists.removeSongsEverywhere(deleted)

        val coverUrls = deleted.mapNotNull { it.thumbnailUrl?.takeIf(String::isNotBlank) }
        if (coverUrls.isNotEmpty()) {
            LocalArtwork.invalidateCoversFor(appContext, coverUrls)
        }

        if (notifyDownloads) {
            val candidateUris = expandUriKeys(deleted)
            if (candidateUris.isNotEmpty()) {
                Downloads.forgetDeletedLocalUris(candidateUris)
            }
        }
    }

    /**
     * Propagates permanent deletion of downloaded file URIs from [Downloads] into Local Music
     * (`LocalLibraryIndex`, `LocalGroups` caches, `OfflinePlaylists`, and `LocalArtwork`).
     */
    suspend fun onDownloadsDeleted(context: Context, deletedUris: Collection<String>) {
        if (deletedUris.isEmpty()) return
        val appContext = context.applicationContext
        val expanded = expandRawUriKeys(deletedUris)
        if (expanded.isEmpty()) return

        val removedCovers = LocalLibraryIndex.removeSongsByUris(appContext, expanded)
        OfflinePlaylists.removeUrisEverywhere(expanded)
        if (removedCovers.isNotEmpty()) {
            LocalArtwork.invalidateCoversFor(appContext, removedCovers)
        }
    }

    /**
     * Hides [songs] from Local Music without deleting audio files or stripping reversible
     * playlist entries, while immediately clearing `LocalGroups` caches so albums/artists/folders
     * reflect the change without waiting for a rescan.
     */
    fun onLocalSongsHidden(songs: Collection<Song>) {
        if (songs.isEmpty()) return
        LocalLibraryIndex.hideSongs(songs)
    }

    private fun expandUriKeys(songs: Collection<Song>): Set<String> {
        val out = HashSet<String>(songs.size * 2)
        for (song in songs) {
            song.localUri?.takeIf(String::isNotBlank)?.let { uri ->
                out.add(uri)
                addNormalizedFileVariants(uri, out)
            }
            song.localPath?.takeIf(String::isNotBlank)?.let { path ->
                out.add(path)
                out.add("file://$path")
                runCatching { File(path).canonicalPath }.getOrNull()?.let { canonical ->
                    out.add(canonical)
                    out.add("file://$canonical")
                }
            }
        }
        return out
    }

    private fun expandRawUriKeys(uris: Collection<String>): Set<String> {
        val out = HashSet<String>(uris.size * 2)
        for (raw in uris) {
            if (raw.isBlank()) continue
            out.add(raw)
            addNormalizedFileVariants(raw, out)
        }
        return out
    }

    private fun addNormalizedFileVariants(uri: String, out: MutableSet<String>) {
        if (uri.startsWith("file://")) {
            val path = uri.removePrefix("file://")
            if (path.isNotBlank()) {
                out.add(path)
                runCatching { File(path).canonicalPath }.getOrNull()?.let { canonical ->
                    out.add(canonical)
                    out.add("file://$canonical")
                }
            }
        }
    }
}
