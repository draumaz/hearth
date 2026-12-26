package xyz.draumaz.hearth.watch

import xyz.draumaz.hearth.data.Settings
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.shared.CameraQualityPreset
import xyz.draumaz.hearth.shared.HaEntityConfig
import xyz.draumaz.hearth.shared.WatchConfig
import xyz.draumaz.hearth.ui.components.EntityGlyphs
import xyz.draumaz.hearth.ui.components.defaultIcon
import xyz.draumaz.hearth.ui.nicknamed
import java.time.OffsetDateTime

/** The controls tile shows at most this many buttons. */
const val WatchTileMax = 6

/** Entities the watch's controls tile can drive with a tap. */
fun watchable(entityId: String): Boolean = entityId.substringBefore('.') in HaEntityConfig.CONTROLLABLE_DOMAINS

/**
 * The watch's buttons: the user's own pick, or else the first controllable favourites, so a
 * freshly paired watch shows something useful without any setup.
 */
fun watchEntityIds(settings: Settings?): List<String> =
    settings?.watchEntities
        ?: settings?.pinned.orEmpty().filter(::watchable).take(WatchTileMax)

/** The watch's camera: the user's pick, or else the first camera on Home. */
fun watchCameraId(settings: Settings?, entities: Map<String, EntityState>): String? =
    settings?.watchCamera?.takeIf { it in entities || entities.isEmpty() }
        ?: settings?.cameras?.firstOrNull { it in entities }
        ?: entities.values.filter { it.domain == "camera" }.minByOrNull { it.name }?.entityId

/** Everything the watch needs to draw its tiles, from the phone's settings and live states. */
fun watchConfigOf(signedIn: Boolean, settings: Settings?, entities: Map<String, EntityState>): WatchConfig {
    val camera = watchCameraId(settings, entities)
    return WatchConfig(
        isHaConfigured = signedIn,
        selectedEntities = watchEntityIds(settings).map { id ->
            val entity = entities[id]
            // Leave automatic locks stateful so an optimistic tap changes the glyph immediately.
            val glyph = settings?.entityIcons?.get(id) ?: entity?.takeUnless { it.domain == "lock" }?.let {
                val icon = it.defaultIcon()
                EntityGlyphs.firstOrNull { glyph -> glyph.icon === icon }?.key
            }
            HaEntityConfig(id, entity?.name ?: id, glyph = glyph)
        },
        cameraEntityId = camera,
        cameraName = camera?.let { id -> entities[id]?.nicknamed(settings)?.name } ?: "",
        cameraRefreshIntervalSec = settings?.watchCameraRefreshSec ?: 5,
        cameraQuality = runCatching { CameraQualityPreset.valueOf(settings?.watchCameraQuality ?: "") }
            .getOrDefault(CameraQualityPreset.BALANCED),
    )
}

/** Home Assistant's timestamp as epoch milliseconds, 0 if it won't parse. */
internal fun epochMs(iso: String): Long =
    runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrDefault(0L)
