package xyz.draumaz.hearth.watch

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import xyz.draumaz.hearth.HearthApp
import xyz.draumaz.hearth.ha.ConnectionState
import xyz.draumaz.hearth.ha.KeepAlive
import xyz.draumaz.hearth.ha.quickAction
import xyz.draumaz.hearth.ha.setLevel
import xyz.draumaz.hearth.shared.CameraFrameMeta
import xyz.draumaz.hearth.shared.CameraFrameRequest
import xyz.draumaz.hearth.shared.DataLayerPaths
import xyz.draumaz.hearth.shared.EntityActionRequest
import xyz.draumaz.hearth.shared.EntityStatesSnapshot
import xyz.draumaz.hearth.shared.LevelRequest
import xyz.draumaz.hearth.shared.WatchConfig
import xyz.draumaz.hearth.shared.WatchJson

/**
 * The phone's half of Hearth on the watch. The watch has no network access of its own: it asks
 * the phone over the Wearable Data Layer, and the phone answers from its own Home Assistant
 * session, so a server reachable only through the phone's VPN (Tailscale and the like) works
 * on the wrist too.
 *
 * - Its config (which buttons, which camera) follows the phone's settings, pushed as it changes.
 * - A watch request opens the session (as the Quick Settings panel does) for a short window,
 *   during which every change to the watch's entities is pushed as it happens; the tile stays
 *   live while it's being looked at, then the phone lets go.
 * - Taps go through the same optimistic `call()` as the app, so the phone shows them too.
 */
@OptIn(FlowPreview::class)
class WatchBridge(private val app: HearthApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val link by lazy { WatchLink(app) }
    private val ha get() = app.ha

    private var lastConfig: WatchConfig? = null
    private val configLock = Mutex()
    private val stateLock = Mutex()
    private var lastSnapshotMs = 0L

    private var release: (() -> Unit)? = null
    private var windowJob: Job? = null
    private val windowLock = Mutex()

    // Preserve arrival order even when the first command has to reconnect to HA.
    private val pendingLevels = mutableMapOf<String, LevelRequest>()
    private val levelUpdates = Channel<Unit>(Channel.CONFLATED)

    /** Starts following the phone's settings for the watch's config. Called once, at app start. */
    fun start() {
        scope.launch {
            for (signal in levelUpdates) {
                val batch = synchronized(pendingLevels) {
                    pendingLevels.values.toList().also { pendingLevels.clear() }
                }
                for (request in batch) {
                    try {
                        adjustLevel(request)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Level adjustment failed", e)
                    }
                }
            }
        }
        scope.launch {
            combine(ha.credentials, app.settings.settings, ha.entities) { creds, settings, entities ->
                watchConfigOf(creds != null, settings, entities)
            }
                .distinctUntilChanged()
                .debounce(400)
                .collect { pushConfig(it) }
        }
    }

    fun onMessage(path: String, data: ByteArray, sourceNodeId: String) {
        if (path == DataLayerPaths.CMD_SET_LEVEL) {
            val request = runCatching { WatchJson.decodeFromString<LevelRequest>(data.decodeToString()) }
                .getOrNull() ?: return
            if (request.percent !in 0..100) return
            synchronized(pendingLevels) { pendingLevels[request.entityId] = request }
            levelUpdates.trySend(Unit)
            return
        }
        scope.launch {
            try {
                when (path) {
                    DataLayerPaths.CMD_PING -> {
                        link.sendPong(sourceNodeId)
                        currentConfig()?.let { pushConfig(it, force = true) }
                    }
                    DataLayerPaths.CMD_REFRESH_STATES -> KeepAlive.during(app) {
                        if (goLive()) pushStates() else pushStates(error = notReady())
                    }
                    DataLayerPaths.CMD_ENTITY_ACTION, DataLayerPaths.CMD_LOCK_ACTION ->
                        KeepAlive.during(app) { act(data.decodeToString(), path == DataLayerPaths.CMD_LOCK_ACTION) }
                    DataLayerPaths.CMD_REQUEST_CAMERA_FRAME -> frame(data.toString(Charsets.UTF_8), sourceNodeId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "Watch request $path failed", e)
            }
        }
    }

    private suspend fun currentConfig(): WatchConfig? {
        val settings = app.settings.settings.first()
        return watchConfigOf(ha.credentials.value != null, settings, ha.entities.value)
    }

    private suspend fun pushConfig(config: WatchConfig, force: Boolean = false) = configLock.withLock {
        if (!force && config == lastConfig) return@withLock
        link.pushConfig(config.copy(updatedAtEpochMs = System.currentTimeMillis()))
            .onSuccess { lastConfig = config }
            .onFailure { Log.w(TAG, "Config push failed", it) }
    }

    /**
     * Opens (or extends) a live window: holds the Home Assistant session and pushes the watch's
     * states whenever they change, until [LiveWindowMs] passes without another request. Returns
     * whether the session is connected (waiting briefly for it if it was closed).
     */
    private suspend fun goLive(): Boolean {
        if (ha.credentials.value == null) return false
        windowLock.withLock {
            if (release == null) release = ha.hold()
            windowJob?.cancel()
            windowJob = scope.launch {
                val follow = launch {
                    combine(ha.entities, ha.connection, app.settings.settings) { entities, connection, settings ->
                        if (connection !is ConnectionState.Connected) null
                        else watchEntityIds(settings).map { entities[it] }
                    }
                        .distinctUntilChanged()
                        .debounce(120)
                        .collect { if (it != null) pushStates() }
                }
                delay(LiveWindowMs)
                follow.cancel()
                windowLock.withLock {
                    release?.invoke()
                    release = null
                }
            }
        }
        return ha.awaitConnected(ConnectTimeoutMs)
    }

    private fun notReady(): String = when {
        ha.credentials.value == null -> "Sign in to Hearth on your phone"
        else -> (ha.connection.value as? ConnectionState.Failed)?.message ?: "Couldn't reach Home Assistant"
    }

    // Refresh replies and live changes share one ordered stream. Never stamp the
    // previous session's cached states as fresh while reconnecting.
    private suspend fun pushStates(error: String? = null): Unit = stateLock.withLock {
        val ids = watchEntityIds(app.settings.settings.first())
        val connected = ha.connection.value is ConnectionState.Connected
        if (!connected && error == null) return@withLock
        val entities = ha.entities.value
        lastSnapshotMs = maxOf(System.currentTimeMillis(), lastSnapshotMs + 1)
        val snapshot = EntityStatesSnapshot(
            // With no session, an error-only snapshot: the watch keeps what it had and says why.
            states = if (!connected) emptyList()
            else ids.mapNotNull { id ->
                entities[id]?.watchState()
            },
            updatedAtEpochMs = lastSnapshotMs,
            error = error,
        )
        link.pushEntityStates(snapshot).onFailure { Log.w(TAG, "State push failed", it) }
    }

    private suspend fun adjustLevel(request: LevelRequest) {
        val id = request.entityId
        if (!goLive()) return pushStates(error = notReady())
        if (id !in watchEntityIds(app.settings.settings.first()) || ha.entities.value[id]?.watchLevel() == null) {
            return pushStates(error = "Control unavailable")
        }
        ha.setLevel(id, request.percent, predict = true).exceptionOrNull()?.let {
            pushStates(error = it.message ?: "Couldn’t change level")
        }
    }

    private suspend fun act(json: String, lockAction: Boolean) {
        val request = runCatching { WatchJson.decodeFromString<EntityActionRequest>(json) }.getOrNull() ?: return
        if (!goLive()) {
            pushStates(error = notReady())
            return
        }
        val id = request.entityId
        if (id !in watchEntityIds(app.settings.settings.first())) return pushStates("Control unavailable")
        if (id.startsWith("lock.") || lockAction) {
            // Legacy taps did not capture what the user saw. Refresh without moving the door.
            val service = if (lockAction) request.lockService(ha.entities.value[id]) else null
            if (service == null) return pushStates()
            val result = ha.call("lock", service, listOf(id))
            pushStates(if (result.isFailure) result.exceptionOrNull()?.message ?: "Lock request failed" else null)
            return
        }
        val result = ha.quickAction(id, request.currentState)
        // Success shows up through the live window; a failure is reported with the real states.
        result.exceptionOrNull()?.let { pushStates(error = it.message ?: "Home Assistant refused that") }
    }

    private suspend fun frame(json: String, sourceNodeId: String) {
        val request = runCatching { json.takeIf { it.isNotBlank() }?.let { WatchJson.decodeFromString<CameraFrameRequest>(it) } }.getOrNull()
        val config = currentConfig()
        val entityId = request?.entityId?.takeIf { it.isNotBlank() } ?: config?.cameraEntityId
        val maxWidth = request?.maxWidthPx ?: config?.cameraQuality?.maxWidthPx ?: 400
        val quality = request?.jpegQuality ?: config?.cameraQuality?.jpegQuality ?: 72
        val fast = request?.preferFastMessage ?: false
        fun failed(message: String) = CameraFrameMeta(entityId.orEmpty(), System.currentTimeMillis(), error = message)

        if (ha.credentials.value == null || entityId.isNullOrBlank()) {
            link.pushCameraFrame(null, failed(if (ha.credentials.value == null) "Sign in on your phone" else "No camera picked"), sourceNodeId, fast)
            return
        }
        // Server-scaled to twice the target, so the phone's downscale has little left to do.
        ha.cameraBytes(entityId, maxWidth * 2).fold(
            onSuccess = { raw ->
                val processed = runCatching { WatchFrames.processForWatch(raw, maxWidth, quality) }.getOrElse {
                    link.pushCameraFrame(null, failed("Couldn't read the camera's picture"), sourceNodeId, fast)
                    return
                }
                val meta = CameraFrameMeta(
                    entityId = entityId,
                    timestampEpochMs = System.currentTimeMillis(),
                    width = processed.width,
                    height = processed.height,
                    sizeBytes = processed.jpegBytes.size,
                )
                link.pushCameraFrame(processed.jpegBytes, meta, sourceNodeId, fast)
            },
            onFailure = { link.pushCameraFrame(null, failed(it.message ?: "Camera unreachable"), sourceNodeId, fast) },
        )
    }

    private companion object {
        const val TAG = "WatchBridge"
        /** How long a watch request keeps the session open and the tile live. */
        const val LiveWindowMs = 45_000L
        const val ConnectTimeoutMs = 12_000L
    }
}
