package dev.danielclements.puck

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decodes off the main thread; null for bytes that are not an image. */
suspend fun decodeArtwork(bytes: ByteArray): Bitmap? = withContext(Dispatchers.Default) {
    runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
}

/** Now-playing artwork, decoded again only when the image itself changes. */
@Composable
fun rememberArtwork(bytes: ByteArray?): Bitmap? {
    // Keyed on the content: each update carries a new array, and two different
    // images can be the same size.
    val key = remember(bytes) { bytes?.contentHashCode() }
    val bitmap by produceState<Bitmap?>(initialValue = null, key) {
        value = bytes?.let { decodeArtwork(it) }
    }
    return bitmap
}
