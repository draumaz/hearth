package xyz.draumaz.hearth.wear.relay

import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import xyz.draumaz.hearth.shared.CameraFrameMeta
import xyz.draumaz.hearth.shared.CameraFrameRequest
import xyz.draumaz.hearth.shared.DataLayerPaths
import xyz.draumaz.hearth.shared.EntityActionRequest
import xyz.draumaz.hearth.shared.EntityStatesSnapshot
import xyz.draumaz.hearth.shared.LevelRequest
import xyz.draumaz.hearth.shared.WatchJson
import xyz.draumaz.hearth.shared.WatchConfig
import xyz.draumaz.hearth.wear.data.WearLocalStore

/**
 * Watch-side Wearable Data Layer client. All Home Assistant interactions are
 * sent as messages to the paired phone, never directly over the watch's network.
 */
class PhoneRelayClient(context: Context) {

    private val appContext = context.applicationContext
    private val capabilityClient by lazy { Wearable.getCapabilityClient(appContext) }
    private val nodeClient by lazy { Wearable.getNodeClient(appContext) }
    private val messageClient by lazy { Wearable.getMessageClient(appContext) }
    private val dataClient by lazy { Wearable.getDataClient(appContext) }

    suspend fun findPhoneNodeId(): String? {
        return relayResult {
            val capInfo = capabilityClient
                .getCapability(DataLayerPaths.CAPABILITY_PHONE_RELAY, CapabilityClient.FILTER_REACHABLE)
                .await()
            val best = capInfo.nodes.firstOrNull { it.isNearby } ?: capInfo.nodes.firstOrNull()
            if (best != null) return@relayResult best.id

            val fallback = nodeClient.connectedNodes.await()
            (fallback.firstOrNull { it.isNearby } ?: fallback.firstOrNull())?.id
        }.getOrElse { e ->
            Log.w(TAG, "Failed to locate phone node", e)
            null
        }
    }

    suspend fun isPhoneReachable(): Boolean = findPhoneNodeId() != null

    /**
     * Pulls any already-synced DataItems from Google Play Services DataClient
     * (useful on first launch or after reboot).
     */
    suspend fun hydrateFromDataClient(includeCamera: Boolean = true) {
        relayResult {
            val buffer = dataClient.getDataItems("wear://*${DataLayerPaths.DATA_CONFIG}".toUri()).await()
            buffer.use { items ->
                for (item in items) {
                    val json = DataMapItem.fromDataItem(item).dataMap.getString(DataLayerPaths.KEY_JSON)
                    if (json != null) {
                        val cfg = WatchJson.decodeFromString<WatchConfig>(json)
                        WearLocalStore.saveConfig(appContext, cfg)
                    }
                }
            }
        }
        relayResult {
            val buffer = dataClient.getDataItems("wear://*${DataLayerPaths.DATA_ENTITY_STATES}".toUri()).await()
            buffer.use { items ->
                for (item in items) {
                    val json = DataMapItem.fromDataItem(item).dataMap.getString(DataLayerPaths.KEY_JSON)
                    if (json != null) {
                        val snap = WatchJson.decodeFromString<EntityStatesSnapshot>(json)
                        WearLocalStore.saveStatesIfNewer(appContext, snap)
                    }
                }
            }
        }
        // Controls must not wait behind a Bluetooth camera asset download.
        if (!includeCamera) return
        relayResult {
            val buffer = dataClient.getDataItems("wear://*${DataLayerPaths.DATA_CAMERA_FRAME}".toUri()).await()
            buffer.use { items ->
                for (item in items) {
                    val dataMap = DataMapItem.fromDataItem(item).dataMap
                    val metaJson = dataMap.getString(DataLayerPaths.KEY_CAMERA_META) ?: continue
                    val meta = WatchJson.decodeFromString<CameraFrameMeta>(metaJson)
                    // A fast-path MessageClient frame may already be newer than the synced item.
                    val cachedTs = WearLocalStore.readCameraMeta(appContext)?.timestampEpochMs ?: 0L
                    if (meta.timestampEpochMs < cachedTs) continue
                    val asset = dataMap.getAsset(DataLayerPaths.KEY_CAMERA_ASSET)
                    val bytes = asset?.let {
                        relayResult {
                            dataClient.getFdForAsset(it).await().inputStream.use { stream ->
                                stream.readBytes()
                            }
                        }.getOrNull()
                    }
                    WearLocalStore.saveCameraFrame(appContext, meta, bytes)
                }
            }
        }
    }

    suspend fun pingPhone(): Boolean = sendCommand(DataLayerPaths.CMD_PING, ByteArray(0))

    suspend fun requestRefreshStates(): Boolean =
        sendCommand(DataLayerPaths.CMD_REFRESH_STATES, ByteArray(0))

    suspend fun sendLevel(request: LevelRequest): Boolean =
        sendCommand(DataLayerPaths.CMD_SET_LEVEL, WatchJson.encodeToString(request).toByteArray())

    suspend fun sendEntityAction(request: EntityActionRequest): Boolean {
        val bytes = WatchJson.encodeToString(request).toByteArray(Charsets.UTF_8)
        val path = if (request.entityId.startsWith("lock.")) DataLayerPaths.CMD_LOCK_ACTION
            else DataLayerPaths.CMD_ENTITY_ACTION
        return sendCommand(path, bytes)
    }

    suspend fun requestCameraFrame(
        entityId: String,
        maxWidthPx: Int,
        jpegQuality: Int,
        preferFastMessage: Boolean,
    ): Boolean {
        val req = CameraFrameRequest(
            entityId = entityId,
            maxWidthPx = maxWidthPx,
            jpegQuality = jpegQuality,
            preferFastMessage = preferFastMessage,
        )
        val bytes = WatchJson.encodeToString(req).toByteArray(Charsets.UTF_8)
        return sendCommand(DataLayerPaths.CMD_REQUEST_CAMERA_FRAME, bytes)
    }

    private suspend fun sendCommand(path: String, payload: ByteArray): Boolean {
        val nodeId = findPhoneNodeId() ?: return false
        return relayResult {
            messageClient.sendMessage(nodeId, path, payload).await()
            true
        }.getOrElse { e ->
            Log.w(TAG, "Failed sending $path to phone node $nodeId", e)
            false
        }
    }

    companion object {
        private const val TAG = "PhoneRelayClient"
    }
}

/** A cancelled screen must not continue hydrating or send the next command. */
internal inline fun <T> relayResult(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
