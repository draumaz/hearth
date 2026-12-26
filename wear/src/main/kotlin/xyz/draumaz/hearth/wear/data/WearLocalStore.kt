package xyz.draumaz.hearth.wear.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import xyz.draumaz.hearth.shared.CameraFrameMeta
import xyz.draumaz.hearth.shared.EntityStatesSnapshot
import xyz.draumaz.hearth.shared.HaEntityState
import xyz.draumaz.hearth.shared.WatchJson
import xyz.draumaz.hearth.shared.WatchConfig
import java.io.File

data class CachedCameraFrame(
    val meta: CameraFrameMeta,
    val jpegBytes: ByteArray?,
)

/**
 * Process-wide local cache on the watch backed by SharedPreferences and app-private files.
 * Tiles read synchronously from here for instant rendering while fresh updates arrive via the phone.
 */
object WearLocalStore {

    private const val PREFS_NAME = "hearth_wear_cache"
    private const val KEY_CONFIG = "watch_config_json"
    private const val KEY_STATES = "entity_states_json"
    private const val KEY_CAMERA_META = "camera_meta_json"
    private const val CAMERA_FILE_NAME = "camera_latest.jpg"

    private val _configFlow = MutableStateFlow(WatchConfig())
    val configFlow: StateFlow<WatchConfig> = _configFlow.asStateFlow()

    private val _statesFlow = MutableStateFlow(EntityStatesSnapshot())
    val statesFlow: StateFlow<EntityStatesSnapshot> = _statesFlow.asStateFlow()

    private val _cameraFlow = MutableStateFlow<CachedCameraFrame?>(null)
    val cameraFlow: StateFlow<CachedCameraFrame?> = _cameraFlow.asStateFlow()

    @Volatile
    private var initialized = false

    @Volatile
    private var lastOptimisticToggleEpochMs: Long = 0L

    /** Confirmed states from before the in-flight optimistic toggle(s), for rollback. */
    private var preToggleSnapshot: EntityStatesSnapshot? = null

    private const val PENDING_TOGGLE_WINDOW_MS = 30_000L

    fun wasRecentlyToggled(withinMs: Long = 1_500L): Boolean =
        (System.currentTimeMillis() - lastOptimisticToggleEpochMs) < withinMs

    @Volatile
    private var lastStateRefreshRequestEpochMs: Long = 0L

    /** Returns true (and records the time) if no state refresh was requested within [minIntervalMs]. */
    fun tryClaimStateRefresh(minIntervalMs: Long): Boolean = synchronized(this) {
        val now = System.currentTimeMillis()
        if (now - lastStateRefreshRequestEpochMs < minIntervalMs) return false
        lastStateRefreshRequestEpochMs = now
        true
    }

    fun markOptimisticToggle() {
        lastOptimisticToggleEpochMs = System.currentTimeMillis()
    }

    fun ensureLoaded(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            _configFlow.value = readConfig(context)
            _statesFlow.value = readStates(context)
            val meta = readCameraMeta(context)
            val bytes = readCameraBytes(context)
            if (meta != null) {
                _cameraFlow.value = CachedCameraFrame(meta, bytes)
            }
            initialized = true
        }
    }

    fun readConfig(context: Context): WatchConfig {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_CONFIG, null) ?: return WatchConfig()
        return runCatching { WatchJson.decodeFromString<WatchConfig>(raw) }.getOrDefault(WatchConfig())
    }

    @Synchronized
    fun saveConfig(context: Context, config: WatchConfig) {
        val previous = readConfig(context)
        if (config.updatedAtEpochMs < previous.updatedAtEpochMs) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val resetCamera = (!config.isHaConfigured && previous.isHaConfigured) || config.cameraEntityId != previous.cameraEntityId
        prefs.edit {
            putString(KEY_CONFIG, WatchJson.encodeToString(config))
            if (resetCamera) remove(KEY_CAMERA_META)
        }
        if (resetCamera) {
            _cameraFlow.value = null
            File(context.applicationContext.filesDir, CAMERA_FILE_NAME).delete()
        }
        _configFlow.value = config
    }

    fun readStates(context: Context): EntityStatesSnapshot {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_STATES, null) ?: return EntityStatesSnapshot()
        return runCatching { WatchJson.decodeFromString<EntityStatesSnapshot>(raw) }
            .getOrDefault(EntityStatesSnapshot())
    }

    fun saveStates(context: Context, snapshot: EntityStatesSnapshot) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putString(KEY_STATES, WatchJson.encodeToString(snapshot)) }
        _statesFlow.value = snapshot
    }

    /**
     * The phone sends error-only snapshots (no states) when Home Assistant is unreachable.
     * Keep the last confirmed states in that case instead of blanking every button, and roll
     * back any pending optimistic toggle, since the action could not have reached HA.
     */
    fun mergeIncoming(context: Context, incoming: EntityStatesSnapshot): EntityStatesSnapshot {
        val base = takePreToggleSnapshot()
        if (incoming.error == null || incoming.states.isNotEmpty()) return incoming
        return (base ?: readStates(context)).copy(
            updatedAtEpochMs = incoming.updatedAtEpochMs,
            error = incoming.error,
        )
    }

    /**
     * Restores the states from before any pending optimistic toggle (e.g. the phone could not
     * be reached to deliver the action). Returns true if anything was rolled back.
     */
    fun revertOptimisticToggle(context: Context, error: String): Boolean {
        val base = takePreToggleSnapshot() ?: return false
        saveStates(context, base.copy(updatedAtEpochMs = System.currentTimeMillis(), error = error))
        // Let the reverted state redraw immediately instead of being treated as an echo of the tap.
        lastOptimisticToggleEpochMs = 0L
        return true
    }

    /** Pops the pre-toggle snapshot if it belongs to a toggle recent enough to still be pending. */
    private fun takePreToggleSnapshot(): EntityStatesSnapshot? = synchronized(this) {
        val base = preToggleSnapshot
        preToggleSnapshot = null
        base?.takeIf { wasRecentlyToggled(withinMs = PENDING_TOGGLE_WINDOW_MS) }
    }

    /**
     * Used when hydrating cached DataClient items so an older snapshot never
     * clobbers a newer state or an in-flight optimistic toggle.
     */
    fun saveStatesIfNewer(context: Context, snapshot: EntityStatesSnapshot) {
        if (wasRecentlyToggled(withinMs = 3_000L)) return
        val current = readStates(context)
        if (snapshot.updatedAtEpochMs > current.updatedAtEpochMs) {
            saveStates(context, mergeIncoming(context, snapshot))
        }
    }

    fun applyOptimisticToggle(context: Context, entityId: String) {
        val current = readStates(context)
        synchronized(this) {
            // Keep the oldest confirmed base across rapid consecutive toggles.
            if (preToggleSnapshot == null || !wasRecentlyToggled(withinMs = PENDING_TOGGLE_WINDOW_MS)) {
                preToggleSnapshot = current
            }
        }
        markOptimisticToggle()
        val now = System.currentTimeMillis()
        val updatedStates = current.states.map { st ->
            if (st.entityId == entityId) {
                val nextState = when (st.domain.lowercase()) {
                    "lock" -> if (st.state.equals("locked", true)) "unlocked" else "locked"
                    "cover" -> if (st.state.equals("open", true) || st.state.equals("opening", true)) {
                        "closed"
                    } else {
                        "open"
                    }
                    "switch", "light", "input_boolean", "fan" -> if (st.isOn) "off" else "on"
                    else -> st.state
                }
                st.copy(state = nextState, lastUpdatedEpochMs = now)
            } else {
                st
            }
        }
        val finalStates = if (updatedStates.any { it.entityId == entityId }) {
            updatedStates
        } else {
            updatedStates + HaEntityState(
                entityId = entityId,
                state = "on",
                lastUpdatedEpochMs = now,
            )
        }
        saveStates(
            context,
            current.copy(
                states = finalStates,
                updatedAtEpochMs = now,
                error = null,
            ),
        )
    }

    fun readCameraMeta(context: Context): CameraFrameMeta? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_CAMERA_META, null) ?: return null
        val config = readConfig(context)
        return runCatching { WatchJson.decodeFromString<CameraFrameMeta>(raw) }.getOrNull()
            ?.takeIf { config.acceptsFrame(it) }
    }

    fun readCameraBytes(context: Context): ByteArray? {
        if (readCameraMeta(context) == null) return null
        val file = File(context.applicationContext.filesDir, CAMERA_FILE_NAME)
        return if (file.exists() && file.length() > 0L) {
            runCatching { file.readBytes() }.getOrNull()
        } else {
            null
        }
    }

    @Synchronized
    fun saveCameraFrame(context: Context, meta: CameraFrameMeta, jpegBytes: ByteArray?) {
        // A slow asset download can finish after a camera switch or a newer frame.
        if (!readConfig(context).acceptsFrame(meta)) return
        if ((readCameraMeta(context)?.timestampEpochMs ?: 0) > meta.timestampEpochMs) return
        if ((jpegBytes == null || jpegBytes.isEmpty()) && meta.error == null) return
        val appCtx = context.applicationContext
        if (jpegBytes != null && jpegBytes.isNotEmpty()) {
            val tmpFile = File(appCtx.filesDir, "$CAMERA_FILE_NAME.tmp")
            val finalFile = File(appCtx.filesDir, CAMERA_FILE_NAME)
            val saved = runCatching {
                tmpFile.writeBytes(jpegBytes)
                tmpFile.renameTo(finalFile)
            }.getOrDefault(false)
            if (!saved) return
        }
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putString(KEY_CAMERA_META, WatchJson.encodeToString(meta)) }
        val effectiveBytes = jpegBytes?.takeIf { it.isNotEmpty() } ?: readCameraBytes(appCtx)
        _cameraFlow.value = CachedCameraFrame(meta, effectiveBytes)
    }

    fun formatAge(epochMs: Long): String {
        if (epochMs <= 0L) return "never"
        val deltaSec = ((System.currentTimeMillis() - epochMs) / 1000L).coerceAtLeast(0L)
        return when {
            deltaSec < 5 -> "just now"
            deltaSec < 60 -> "${deltaSec}s ago"
            deltaSec < 3600 -> "${deltaSec / 60}m ago"
            else -> "${deltaSec / 3600}h ago"
        }
    }
}

internal fun WatchConfig.acceptsFrame(meta: CameraFrameMeta): Boolean =
    isHaConfigured && !cameraEntityId.isNullOrBlank() && cameraEntityId == meta.entityId
