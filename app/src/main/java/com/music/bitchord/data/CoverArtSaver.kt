package com.music.bitchord.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.graphics.drawable.toBitmap
import coil3.ImageLoader
import coil3.asDrawable
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Size
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Saves a song's cover art to the device gallery under Pictures/ReChord.
 */
object CoverArtSaver {
    private const val MAX_ART_PX = 1600
    private const val MIME_PNG = "image/png"

    suspend fun save(context: Context, song: Song): Boolean = withContext(Dispatchers.IO) {
        val data: Any = song.artworkAt(MAX_ART_PX)?.takeIf { it.isNotBlank() }
            ?: song.thumbnailUrl?.takeIf { it.isNotBlank() }
            ?: song.localUri?.takeIf { it.isNotBlank() }
            ?: return@withContext false

        runCatching {
            val loader = ImageLoader(context)
            val request = ImageRequest.Builder(context)
                .data(data)
                .size(Size.ORIGINAL)
                .allowHardware(false)
                .build()
            val result = loader.execute(request)
            val drawable = result.image?.asDrawable(context.resources) ?: return@withContext false
            val bitmap = drawable.toBitmap()

            val safeTitle = song.title
                .ifBlank { "cover" }
                .replace(Regex("[^a-zA-Z0-9._-]+"), "-")
                .trim('-')
                .take(48)
                .lowercase(Locale.ROOT)
                .ifBlank { "cover" }
            val fileName = "rechord-$safeTitle-${System.currentTimeMillis()}.png"

            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, MIME_PNG)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/ReChord",
                    )
                }
            }
            val uri = context.contentResolver
                .insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext false

            context.contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            } ?: return@withContext false
            true
        }.getOrDefault(false)
    }
}
