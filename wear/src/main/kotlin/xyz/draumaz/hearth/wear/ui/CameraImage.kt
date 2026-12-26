package xyz.draumaz.hearth.wear.ui

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.draumaz.hearth.wear.data.CachedCameraFrame

@Composable
internal fun rememberCameraImage(frame: CachedCameraFrame?): ImageBitmap? = key(frame?.meta?.entityId) {
    val bytes = frame?.jpegBytes
    val image by produceState<ImageBitmap?>(null, bytes) {
        value = bytes?.let {
            withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
        }
    }
    image
}
