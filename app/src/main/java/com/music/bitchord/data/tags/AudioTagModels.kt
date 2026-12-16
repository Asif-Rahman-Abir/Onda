package com.music.bitchord.data.tags

import android.content.IntentSender
import com.music.bitchord.data.model.Song
import java.io.File

/** Editable metadata fields supported uniformly across all taggable audio formats. */
data class EditableTags(
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val trackNumber: Int?,
    val discNumber: Int?,
    val genre: String,
    val year: String,
)

enum class TagWriteFailureReason {
    PERMISSION_DENIED,
    READ_ONLY_STORAGE,
    UNSUPPORTED_LAYOUT,
    IO_ERROR,
}

sealed class TagSaveResult {
    data class SavedToFile(val updatedSong: Song) : TagSaveResult()
    data class SavedAppOnly(val updatedSong: Song, val reason: TagWriteFailureReason? = null) : TagSaveResult()
    data class NeedsWritePermission(val intentSender: IntentSender) : TagSaveResult()
    data class Error(
        val message: String,
        val reason: TagWriteFailureReason,
        val canOfferAllFilesSettings: Boolean = false,
        val canOfferAppOnlyFallback: Boolean = true,
    ) : TagSaveResult()
}

/**
 * Streaming, pure-Kotlin container tag rewriter.
 *
 * Implementations MUST stream audio payloads with bounded memory (never loading multi-hundred-MB
 * lossless audio into RAM) and return `false` without corrupting [outputFile] if the container
 * layout is unrecognized or exceeds safe format limits.
 */
internal interface AudioTagCodec {
    val name: String
    fun rewrite(inputFile: File, outputFile: File, tags: EditableTags): Boolean
}

internal object TagCodecLimits {
    /** Ceiling for metadata regions read into memory (e.g. FLAC blocks, ID3v2, MP4 moov, Ogg comments). */
    const val MAX_METADATA_BYTES: Int = 24 * 1024 * 1024
    const val COPY_BUFFER_BYTES: Int = 64 * 1024
}
