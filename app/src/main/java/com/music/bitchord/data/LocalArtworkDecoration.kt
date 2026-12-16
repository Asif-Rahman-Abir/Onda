package com.music.bitchord.data

import android.net.Uri
import com.music.bitchord.data.model.Song
import java.io.File
import java.util.Locale

/**
 * Pure sidecar cover matching and `localcover:` source-chain decoration rules
 * for local songs and folders.
 */
internal object LocalArtworkDecoration {
    val coverBaseNames = listOf("cover", "folder", "front", "albumart", "album", "artwork")
    val coverExtensions = setOf("jpg", "jpeg", "png", "webp")
    private val discouragedArtworkNames = listOf(
        "back", "rear", "booklet", "inside", "disc", "disk", "cd", "logo", "artist", "banner",
    )

    fun isCoverFileName(name: String): Boolean {
        val dot = name.lastIndexOf('.')
        if (dot <= 0) return false
        val ext = name.substring(dot + 1).lowercase(Locale.ROOT)
        return ext in coverExtensions
    }

    fun coverSortOrder(name: String): Int {
        val base = name.substringBeforeLast('.').lowercase(Locale.ROOT)
        val preferred = coverBaseNames.indexOf(base)
        if (preferred >= 0) return preferred
        return if (discouragedArtworkNames.any { token -> base.contains(token) }) 1_000 else 100
    }

    fun artworkRevisionToken(
        modifiedMs: Long,
        sizeBytes: Long,
        sidecars: List<LocalArtwork.SidecarCover>,
    ): String = localArtworkRevisionToken(modifiedMs, sizeBytes, sidecars.map { it.signature })

    fun decorate(
        songs: List<Song>,
        prediscoveredCovers: Map<String, List<LocalArtwork.SidecarCover>> = emptyMap(),
    ): List<Song> {
        val directories = songs.groupBy { it.localPath?.let { path -> File(path).parentFile?.path } }
        val covers: Map<String?, List<LocalArtwork.SidecarCover>> = directories.mapValues { (dirPath, tracks) ->
            // Suppress a shared folder cover when a directory mixes multiple distinct albums
            // or holds multiple untagged loose files, while allowing compilation albums whose
            // tracks share one album name across differing guest artists to keep cover.jpg.
            val distinctAlbums = tracks.mapNotNull {
                it.albumName?.trim()?.lowercase(Locale.ROOT)?.takeIf(String::isNotEmpty)
            }.distinct()
            val mixedLooseUntagged = tracks.size > 1 && tracks.any { it.albumName.isNullOrBlank() }
            if (dirPath == null || distinctAlbums.size > 1 || mixedLooseUntagged) {
                emptyList()
            } else {
                prediscoveredCovers[dirPath] ?: scanDirectoryCovers(File(dirPath))
            }
        }
        return songs.map { song ->
            decorateOne(song, covers[song.localPath?.let { File(it).parentFile?.path }].orEmpty())
        }
    }

    fun decorateOne(
        song: Song,
        sidecars: List<LocalArtwork.SidecarCover>,
        mediaRevision: LocalArtwork.FileRevisionToken? = null,
    ): Song {
        val media = song.localUri ?: return song
        val embedded = if (song.localPath != null) "embedded:$media|path:${song.localPath}" else "embedded:$media"
        val preferredSidecars = sidecars.filter { coverSortOrder(it.signature.substringBefore(':')) < 100 }
        val otherSidecars = sidecars - preferredSidecars.toSet()
        val preferredSources = preferredSidecars.map { it.source }
        val otherSources = otherSidecars.map { it.source }
        val mediaStoreThumb = if (media.startsWith("content://media/")) "mediastore:$media" else null
        val fallback = song.thumbnailUrl?.takeUnless { it.startsWith(LocalArtwork.PREFIX) }
        val localFile = song.localPath?.let(::File)
        val revision = mediaRevision?.let {
            artworkRevisionToken(it.modifiedMs, it.sizeBytes, sidecars)
        } ?: artworkRevisionToken(
            modifiedMs = localFile?.let { runCatching { it.lastModified() }.getOrDefault(0L) }
                ?.takeIf { it > 0L }
                ?: (song.localDateModifiedSeconds ?: 0L) * 1_000L,
            sizeBytes = localFile?.let { runCatching { it.length() }.getOrDefault(0L) } ?: 0L,
            sidecars = sidecars,
        )
        fun url(vararg sources: String?) = LocalArtwork.PREFIX +
            (listOf(revision) + sources.filterNotNull()).joinToString("|") { Uri.encode(it) }
        return song.copy(
            // A row and Now Playing belong to one exact file, so its embedded
            // sleeve wins. Album/folder tiles prefer an explicitly named shared
            // cover, then the representative track's embedded sleeve. Arbitrary
            // directory images, MediaStore thumbnails, and legacy fallbacks finish the chain.
            thumbnailUrl = url(
                embedded,
                *preferredSources.toTypedArray(),
                *otherSources.toTypedArray(),
                mediaStoreThumb,
                fallback,
            ),
            localAlbumArtwork = url(
                *preferredSources.toTypedArray(),
                embedded,
                *otherSources.toTypedArray(),
                mediaStoreThumb,
                fallback,
            ),
        )
    }

    fun scanDirectoryCovers(directory: File): List<LocalArtwork.SidecarCover> = runCatching {
        if (!directory.isDirectory || !directory.canRead()) return emptyList()
        directory.listFiles()?.filter {
            it.isFile && isCoverFileName(it.name)
        }?.sortedWith(
            compareBy<File> { coverSortOrder(it.name) }
                .thenByDescending { it.length() }
                .thenBy { it.name.lowercase(Locale.ROOT) },
        )?.map { file ->
            LocalArtwork.SidecarCover(
                source = "file:${file.path}",
                signature = "${file.name}:${file.lastModified()}:${file.length()}",
            )
        }.orEmpty()
    }.getOrDefault(emptyList())

    fun decorateSingle(song: Song): Song {
        val folder = song.localPath?.let { File(it).parentFile }
        val covers = folder?.let(::scanDirectoryCovers).orEmpty()
            .filter { coverSortOrder(it.signature.substringBefore(':')) < 100 }
        return decorateOne(song, covers)
    }

    fun albumCover(tracks: List<Song>): String? =
        tracks.firstNotNullOfOrNull {
            it.localAlbumArtwork?.takeIf { u -> u.startsWith(LocalArtwork.PREFIX) || u.startsWith("file://") }
        } ?: tracks.firstNotNullOfOrNull { it.thumbnailUrl }

    fun promoteEmbeddedCover(url: String): String {
        if (!url.startsWith(LocalArtwork.PREFIX)) return url
        val parts = url.removePrefix(LocalArtwork.PREFIX).split('|')
        if (parts.size < 3) return url
        val embeddedIdx = parts.indexOfFirst { it.startsWith("embedded%3A") || it.startsWith("embedded:") }
        if (embeddedIdx <= 1) return url
        val reordered = ArrayList<String>(parts.size)
        reordered.add(parts[0]) // revision token
        reordered.add(parts[embeddedIdx])
        for (i in 1 until parts.size) {
            if (i != embeddedIdx) reordered.add(parts[i])
        }
        return LocalArtwork.PREFIX + reordered.joinToString("|")
    }
}
