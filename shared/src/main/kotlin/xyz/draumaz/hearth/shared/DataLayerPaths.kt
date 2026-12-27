package xyz.draumaz.hearth.shared

/**
 * Wearable Data Layer paths, keys, and capability identifiers shared between
 * the phone relay (`:app`) and the Wear OS client (`:wear`).
 */
object DataLayerPaths {
    // Capability names advertised in res/values/wear.xml
    const val CAPABILITY_PHONE_RELAY = "hearth_phone_relay"
    const val CAPABILITY_WATCH_CLIENT = "hearth_watch_client"

    // DataClient paths (phone -> watch persistent synced state)
    const val DATA_CONFIG = "/hearth/v1/config"
    const val DATA_ENTITY_STATES = "/hearth/v1/entity_states"
    const val DATA_CAMERA_FRAME = "/hearth/v1/camera_frame"

    // DataMap keys
    const val KEY_JSON = "json"
    const val KEY_UPDATED_AT = "updated_at"
    const val KEY_CAMERA_ASSET = "camera_jpeg"
    const val KEY_CAMERA_META = "camera_meta_json"

    // MessageClient paths (watch -> phone RPC commands)
    const val CMD_REFRESH_STATES = "/hearth/v1/cmd/refresh_states"
    // Separate from entity_action so older phones never interpret a level as a toggle.
    const val CMD_SET_LEVEL = "/hearth/v1/cmd/set_level"
    // An older relay must never interpret a lock request as a live-state toggle.
    const val CMD_LOCK_ACTION = "/hearth/v1/cmd/lock_action"
    const val CMD_ENTITY_ACTION = "/hearth/v1/cmd/entity_action"
    const val CMD_REQUEST_CAMERA_FRAME = "/hearth/v1/cmd/request_camera_frame"
    const val CMD_PING = "/hearth/v1/cmd/ping"

    // MessageClient paths (phone -> watch low-latency responses)
    const val RESP_CAMERA_FRAME_BYTES = "/hearth/v1/resp/camera_frame_bytes"
    const val RESP_CAMERA_ERROR = "/hearth/v1/resp/camera_error"
    const val RESP_PONG = "/hearth/v1/resp/pong"

    /**
     * Maximum JPEG size (bytes) eligible for direct MessageClient fast-path delivery.
     * Larger frames still sync reliably via DataClient Asset.
     */
    const val MAX_DIRECT_MESSAGE_FRAME_BYTES = 85 * 1024
}
