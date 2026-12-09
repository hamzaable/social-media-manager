package com.mediamanager.ui

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Small first-frame images of videos, kept in memory so scrolling doesn't decode them again. */
object Thumbnails {
    private val cache = LruCache<String, Bitmap>(80)

    fun cached(path: String): Bitmap? = cache.get(path)

    fun load(file: File): Bitmap? {
        cache.get(file.path)?.let { return it }
        val bmp = runCatching {
            MediaMetadataRetriever().use { r ->
                r.setDataSource(file.path)
                // First frame, scaled down for the list.
                r.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 180, 320)
            }
        }.getOrNull()
        bmp?.let { cache.put(file.path, it) }
        return bmp
    }
}

/** First frame of the video as a small portrait tile; a grey box while it loads or if it can't be read. */
/** Name shown in lists: the title (the file name for folder imports), else the caption's first line. */
fun com.mediamanager.data.db.VideoEntity.label(): String =
    title.ifBlank { caption.lineSequence().firstOrNull()?.takeIf { it.isNotBlank() } ?: "(untitled video)" }

@Composable
fun VideoThumb(file: File, modifier: Modifier = Modifier) {
    val bmp by produceState(Thumbnails.cached(file.path), file.path) {
        if (value == null) value = withContext(Dispatchers.IO) { Thumbnails.load(file) }
    }
    val shape = RoundedCornerShape(6.dp)
    val tile = modifier.size(width = 54.dp, height = 96.dp).clip(shape)
    val image = bmp
    if (image != null) {
        Image(image.asImageBitmap(), contentDescription = null, modifier = tile, contentScale = ContentScale.Crop)
    } else {
        Box(tile.background(MaterialTheme.colorScheme.surfaceVariant))
    }
}
