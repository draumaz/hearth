package xyz.draumaz.hearth.ui.home

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import xyz.draumaz.hearth.ui.HearthViewModel
import java.io.IOException

internal enum class FeedMode { Still, Live, Refreshing }
internal data class CameraFrame<T>(val image: T?, val mode: FeedMode)

internal fun HearthViewModel.cameraFeed(id: String, width: Int, initialStill: Boolean): Flow<CameraFrame<ImageBitmap>> =
    cameraFeed(cameraStream(id, width), initialStill) { cameraSnapshot(id, width) }

// Show a first still while the stream connects. Some proxies end normally after one
// image, others reject streaming entirely. Both should keep refreshing the preview.
internal fun <T> cameraFeed(stream: Flow<T>, initialStill: Boolean, snapshot: suspend () -> T?): Flow<CameraFrame<T>> = flow {
    if (initialStill) snapshot()?.let { emit(CameraFrame(it, FeedMode.Still)) }
    stream.catch { if (it !is IOException) throw it }
        .collect { emit(CameraFrame(it, FeedMode.Live)) }
    while (true) {
        emit(CameraFrame(snapshot(), FeedMode.Refreshing))
        delay(1000)
    }
}
