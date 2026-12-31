package xyz.draumaz.hearth.ui.onboarding

import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.concurrent.futures.await
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors

@Composable
internal fun TokenScanner(onDismiss: () -> Unit, onError: (String) -> Unit, onScan: (String) -> Unit) {
    // The preview itself contains a credential. Keep it out of screenshots and Recents.
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)) {
        val context = LocalContext.current
        val owner = LocalLifecycleOwner.current
        val view = remember(context) {
            PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
        }
        var front by remember { mutableStateOf(false) }
        var canSwitch by remember { mutableStateOf(false) }
        val report by rememberUpdatedState(onError)
        val scanned by rememberUpdatedState(onScan)
        Surface(shape = RoundedCornerShape(28.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Scan token", style = MaterialTheme.typography.headlineSmall)
                AndroidView(
                    factory = { view },
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                        .height(360.dp).clip(RoundedCornerShape(20.dp)),
                )
                Text("Fit the whole QR code in the frame. Tap to focus.", style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    if (canSwitch) Button(onClick = { front = !front }) { Text("Switch camera") }
                }
            }
        }
        LaunchedEffect(view, owner, front) {
            val worker = Executors.newSingleThreadExecutor()
            val firstFrame = CompletableDeferred<Unit>()
            val result = CompletableDeferred<String>()
            val decoder = TokenDecoder()
            var camera: LifecycleCameraController? = null
            try {
                val controller = LifecycleCameraController(context)
                camera = controller
                controller.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
                // Dense long-lived tokens need more detail than the default analysis frame.
                controller.imageAnalysisResolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(ResolutionStrategy(
                        Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                    )).build()
                controller.setImageAnalysisAnalyzer(worker) { frame ->
                    try {
                        firstFrame.complete(Unit)
                        val y = frame.planes[0]
                        decoder.decode(y.buffer, frame.width, frame.height, y.rowStride)?.let { result.complete(it) }
                    } finally {
                        frame.close()
                    }
                }
                val ready = withTimeoutOrNull(12_000) {
                    controller.initializationFuture.await()
                    val back = controller.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                    val selfie = controller.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                    canSwitch = back && selfie
                    if (!back && !selfie) return@withTimeoutOrNull false
                    controller.cameraSelector = if (!back || (front && selfie)) CameraSelector.DEFAULT_FRONT_CAMERA
                        else CameraSelector.DEFAULT_BACK_CAMERA
                    view.controller = controller
                    controller.bindToLifecycle(owner)
                    firstFrame.await()
                    true
                }
                if (ready == true) scanned(result.await()) else report(CameraUnavailable)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                report(CameraUnavailable)
            } finally {
                camera?.clearImageAnalysisAnalyzer()
                camera?.unbind()
                view.controller = null
                worker.shutdown()
            }
        }
    }
}

private const val CameraUnavailable = "Camera unavailable. Check camera access, close other camera apps, or paste the token."
