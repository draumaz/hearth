package xyz.draumaz.hearth.wear.ui

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import xyz.draumaz.hearth.wear.data.WearLocalStore
import xyz.draumaz.hearth.wear.relay.PhoneRelayClient

/**
 * Fullscreen live security camera viewer on Wear OS.
 * Polls the phone relay at the user's configured refresh interval (e.g. every 2-5s)
 * ONLY while STARTED/visible, immediately stopping when backgrounded to save battery.
 */
class CameraLiveActivity : ComponentActivity() {

    private val relay by lazy { PhoneRelayClient(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            MaterialTheme {
                CameraLiveScreen(
                    lifecycle = lifecycle,
                    relay = relay,
                )
            }
        }
    }
}

@Composable
private fun CameraLiveScreen(
    lifecycle: Lifecycle,
    relay: PhoneRelayClient,
) {
    val context = LocalContext.current
    val config by WearLocalStore.configFlow.collectAsStateWithLifecycle()
    val frame by WearLocalStore.cameraFlow.collectAsStateWithLifecycle()
    val cachedFrame = frame?.takeIf { config.isHaConfigured && it.meta.entityId == config.cameraEntityId }
    var phoneOffline by remember { mutableStateOf(false) }
    var nowTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var manualTrigger by remember { mutableLongStateOf(0L) }

    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                nowTick = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    // Active refresh loop bound to STARTED lifecycle state
    LaunchedEffect(config.isHaConfigured, config.cameraEntityId, config.cameraRefreshIntervalSec, config.cameraQuality, manualTrigger) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            withContext(Dispatchers.IO) {
                WearLocalStore.ensureLoaded(context)
                relay.hydrateFromDataClient()
            }
            val cameraId = config.cameraEntityId
            if (!config.isHaConfigured || cameraId.isNullOrBlank()) return@repeatOnLifecycle

            val intervalMs = config.cameraRefreshIntervalSec.coerceIn(2, 60) * 1000L
            while (isActive) {
                val sent = relay.requestCameraFrame(
                    entityId = cameraId,
                    maxWidthPx = config.cameraQuality.maxWidthPx,
                    jpegQuality = config.cameraQuality.jpegQuality,
                    preferFastMessage = true,
                )
                phoneOffline = !sent
                delay(intervalMs)
            }
        }
    }

    val bitmap = rememberCameraImage(cachedFrame)
    val error = when {
        !config.isHaConfigured -> "Sign in to Hearth on your phone"
        config.cameraEntityId == null -> "Choose a camera on your phone"
        phoneOffline -> "Phone offline"
        else -> cachedFrame?.meta?.error
    }
    val age = cachedFrame?.meta?.timestampEpochMs
    val fresh = age != null && nowTick - age < config.cameraRefreshIntervalSec.coerceIn(2, 60) * 2000L + 3000
    Box(
        Modifier.fillMaxSize().background(Color.Black).clickable(onClickLabel = "Refresh camera") { manualTrigger++ },
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(bitmap, config.cameraName, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text(
                error ?: "Loading camera…", color = Color(0xFFF2E1DA),
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 22.dp),
            )
        }
        CameraBadge(
            config.cameraName.ifBlank { "Camera" }, Color.White,
            Modifier.align(Alignment.TopCenter).padding(top = 18.dp),
        )
        val status = when {
            error != null && bitmap != null -> error
            bitmap == null -> "Tap to refresh"
            fresh -> "Live · ${config.cameraRefreshIntervalSec.coerceIn(2, 60)}s"
            else -> WearLocalStore.formatAge(age ?: 0)
        }
        CameraBadge(
            status,
            if (fresh && error == null && bitmap != null) Color(0xFFB7D1A8) else Color(0xFFFFB590),
            Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
        )
    }
}

@Composable
private fun CameraBadge(text: String, tint: Color, modifier: Modifier) {
    Box(modifier.fillMaxWidth(.56f), contentAlignment = Alignment.Center) {
        Text(
            text, color = tint, fontWeight = FontWeight.SemiBold, fontSize = 11.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.background(Color(0xC919110D), RoundedCornerShape(20.dp))
                .padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
}
