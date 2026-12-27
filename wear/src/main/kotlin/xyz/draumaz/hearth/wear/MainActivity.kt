package xyz.draumaz.hearth.wear

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.MaterialTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.draumaz.hearth.shared.LevelRequest
import xyz.draumaz.hearth.wear.data.WearLocalStore
import xyz.draumaz.hearth.wear.relay.PhoneRelayClient
import xyz.draumaz.hearth.wear.ui.CameraLiveActivity
import xyz.draumaz.hearth.wear.ui.WearHaptics
import xyz.draumaz.hearth.wear.ui.WearHome
import xyz.draumaz.hearth.wear.ui.actionFor
import xyz.draumaz.hearth.wear.ui.canRun

class MainActivity : ComponentActivity() {
    private val relay by lazy { PhoneRelayClient(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                HomeRoute(relay) { startActivity(Intent(this, CameraLiveActivity::class.java)) }
            }
        }
    }
}

@Composable
private fun HomeRoute(relay: PhoneRelayClient, onOpenCamera: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val config by WearLocalStore.configFlow.collectAsStateWithLifecycle()
    val snapshot by WearLocalStore.statesFlow.collectAsStateWithLifecycle()
    var phoneReachable by remember { mutableStateOf<Boolean?>(null) }
    var confirmedAfter by remember { mutableLongStateOf(Long.MAX_VALUE) }
    var refreshing by remember { mutableStateOf(false) }

    suspend fun refresh(syncConfig: Boolean) {
        if (refreshing) return
        refreshing = true
        try {
            if (syncConfig || phoneReachable == false) relay.pingPhone()
            phoneReachable = relay.requestRefreshStates()
            if (phoneReachable == true) {
                val current = WearLocalStore.configFlow.value
                val camera = current.cameraEntityId
                if (current.isHaConfigured && camera != null) {
                    relay.requestCameraFrame(camera, current.cameraQuality.maxWidthPx, current.cameraQuality.jpegQuality, false)
                }
            }
        } finally {
            refreshing = false
        }
    }

    LaunchedEffect(lifecycle, relay) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            confirmedAfter = Long.MAX_VALUE
            withContext(Dispatchers.IO) {
                WearLocalStore.ensureLoaded(context)
                relay.hydrateFromDataClient(includeCamera = false)
            }
            confirmedAfter = WearLocalStore.statesFlow.value.updatedAtEpochMs
            var first = true
            while (isActive) {
                // Renew the phone's 45-second live window only while looking at Home.
                refresh(syncConfig = first)
                first = false
                delay(35_000)
            }
        }
    }

    // Keep the sender alive across dialog dismissal so the last detent reaches the phone.
    val levels = remember { mutableMapOf<String, Int>() }
    val updates = remember { Channel<Unit>(Channel.CONFLATED) }
    LaunchedEffect(relay) {
        for (signal in updates) {
            val batch = levels.toMap()
            levels.clear()
            for ((id, percent) in batch) {
                if (!relay.sendLevel(LevelRequest(id, percent))) {
                    phoneReachable = false
                    levels.clear()
                    break
                }
            }
            delay(150)
        }
    }

    WearHome(
        config, snapshot, phoneReachable, refreshing,
        locksReady = snapshot.updatedAtEpochMs > confirmedAfter && snapshot.error == null,
        onOpenCamera = onOpenCamera,
        onRefresh = {
            WearHaptics.playToggle(context, turningOn = true, isMomentary = true)
            scope.launch { refresh(syncConfig = true) }
        },
        onLevel = { id, percent ->
            levels[id] = percent
            updates.trySend(Unit)
        },
        onTap = tap@{ entity, state ->
            if (!entity.canRun(state)) return@tap
            WearHaptics.playToggle(context, state?.isOn != true, entity.isMomentary)
            val predict = !entity.isMomentary && entity.domain != "lock"
            if (predict) WearLocalStore.applyOptimisticToggle(context, entity.entityId)
            scope.launch {
                val sent = relay.sendEntityAction(entity.actionFor(state))
                phoneReachable = sent
                if (!sent && predict) WearLocalStore.revertOptimisticToggle(context, "Phone unreachable")
            }
        },
    )
}
