package xyz.draumaz.hearth.data

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Immutable
data class Settings(
    /** Entities on the home page, in order. Null until first chosen, so defaults can be picked. */
    val pinned: List<String>? = null,
    /** Cameras in the home page's hero, in order. Null means every camera. */
    val cameras: List<String>? = null,
    val cameraRefreshSec: Int = 3,
    /** Idle spinning and morphing of active tiles. Off holds everything still between touches. */
    val ambientMotion: Boolean = true,
    /** The sun's path drawn in Home's empty space (needs `sun.sun`). Off unless chosen. */
    val sunArc: Boolean = false,
    val devicesByType: Boolean = true,
    val dynamicColor: Boolean = true,
    /** Display names the user gave cameras ("Apartment" for "Tapo C200 SD Stream (Direct)"). */
    val cameraNames: Map<String, String> = emptyMap(),
    /** The watch's controls tile, in order (at most 6). Null: the first controllable favourites. */
    val watchEntities: List<String>? = null,
    /** The watch's camera tile. Null: the first camera on Home. */
    val watchCamera: String? = null,
    val watchCameraRefreshSec: Int = 5,
    /** A [xyz.draumaz.hearth.shared.CameraQualityPreset] name. */
    val watchCameraQuality: String = "BALANCED",
    /** Quick Settings tile slot (1-based) → the entity it controls or previews. Unlisted slots are unset. */
    val qsTiles: Map<Int, String> = emptyMap(),
    /** The home screen controls widget, in order (at most 6). Null: the first controllable favourites. */
    val widgetEntities: List<String>? = null,
    /** The home screen camera widget. Null: the first camera on Home. */
    val widgetCamera: String? = null,
    /** Devices sections the user folded away, as "type:<label>" or "room:<name>". All open by default. */
    val collapsedSections: Set<String> = emptySet(),
    /** Favourites the user resized on Home, by entity id. Unlisted ones are [TileSpan.Default]. */
    val tileSpans: Map<String, TileSpan> = emptyMap(),
    val expandedSpans: Map<String, TileSpan> = emptyMap(),
    val expandedOrder: List<String> = emptyList(),
    /** Custom icon glyphs chosen for entities, by entity id → glyph key. Unlisted ones use the default icon. */
    val entityIcons: Map<String, String> = emptyMap(),
)

/**
 * A favourite's size on Home, in cells: [w] of a grid twice as fine as the tiles' usual columns
 * (so the default, 2, is one ordinary column), [h] in rows of the ordinary tile height.
 */
@Immutable
data class TileSpan(val w: Int, val h: Int) {
    companion object {
        val Default = TileSpan(2, 1)
        const val MaxHeight = 4
    }
}

private val Context.dataStore by preferencesDataStore("hearth_settings")

class SettingsStore(context: Context) {
    private val store = context.applicationContext.dataStore

    val settings: Flow<Settings> = store.data.map { p ->
        Settings(
            pinned = p[PINNED]?.split(SEP)?.filter { it.isNotBlank() },
            cameras = p[CAMERAS]?.split(SEP)?.filter { it.isNotBlank() },
            cameraRefreshSec = p[CAMERA_REFRESH] ?: 3,
            ambientMotion = p[AMBIENT] ?: true,
            sunArc = p[SUN_ARC] ?: false,
            devicesByType = p[DEVICES_BY_TYPE] ?: true,
            dynamicColor = p[DYNAMIC] ?: true,
            cameraNames = p[CAMERA_NAMES].orEmpty().lineSequence().mapNotNull { line ->
                line.split(TAB, limit = 2).takeIf { it.size == 2 && it[1].isNotBlank() }?.let { it[0] to it[1] }
            }.toMap(),
            watchEntities = p[WATCH_ENTITIES]?.split(SEP)?.filter { it.isNotBlank() },
            watchCamera = p[WATCH_CAMERA],
            watchCameraRefreshSec = p[WATCH_REFRESH] ?: 5,
            watchCameraQuality = p[WATCH_QUALITY] ?: "BALANCED",
            qsTiles = p[QS_TILES].orEmpty().lineSequence().mapNotNull { line ->
                line.split(TAB, limit = 2).takeIf { it.size == 2 && it[1].isNotBlank() }
                    ?.let { (slot, id) -> slot.toIntOrNull()?.let { it to id } }
            }.toMap(),
            widgetEntities = p[WIDGET_ENTITIES]?.split(SEP)?.filter { it.isNotBlank() },
            widgetCamera = p[WIDGET_CAMERA],
            collapsedSections = p[COLLAPSED].orEmpty(),
            tileSpans = parseSpans(p[TILE_SPANS]),
            expandedSpans = parseSpans(p[EXPANDED_SPANS]),
            expandedOrder = p[EXPANDED_ORDER].orEmpty().lines().filter(String::isNotBlank),
            entityIcons = p[ENTITY_ICONS].orEmpty().lineSequence().mapNotNull { line ->
                line.split(TAB, limit = 2).takeIf { it.size == 2 && it[1].isNotBlank() }?.let { it[0] to it[1] }
            }.toMap(),
        )
    }.distinctUntilChanged()

    private fun parseSpans(raw: String?) = raw.orEmpty().lineSequence().mapNotNull { line ->
        val (id, size) = line.split(TAB, limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
        val (w, h) = size.split(",").mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 } ?: return@mapNotNull null
        id to TileSpan(w.coerceAtLeast(1), h.coerceIn(1, TileSpan.MaxHeight))
    }.toMap()

    suspend fun setExpandedOrder(ids: List<String>) = store.edit { it[EXPANDED_ORDER] = ids.joinToString(SEP) }

    suspend fun setPinned(ids: List<String>) = store.edit { it[PINNED] = ids.joinToString(SEP) }
    suspend fun setCameras(ids: List<String>?) = store.edit {
        if (ids == null) it.remove(CAMERAS) else it[CAMERAS] = ids.joinToString(SEP)
    }
    /** A blank [name] clears the nickname, going back to Home Assistant's name. */
    suspend fun setCameraName(id: String, name: String?) = store.edit { p ->
        val names = p[CAMERA_NAMES].orEmpty().lineSequence()
            .filter { it.isNotBlank() && it.substringBefore(TAB) != id }
            .toMutableList()
        val clean = name?.replace(Regex("[\\t\\n\\r]+"), " ")?.trim()
        if (!clean.isNullOrEmpty()) names += "$id$TAB$clean"
        if (names.isEmpty()) p.remove(CAMERA_NAMES) else p[CAMERA_NAMES] = names.joinToString(SEP)
    }
    suspend fun setWatchEntities(ids: List<String>?) = store.edit {
        if (ids == null) it.remove(WATCH_ENTITIES) else it[WATCH_ENTITIES] = ids.joinToString(SEP)
    }
    suspend fun setWatchCamera(id: String?) = store.edit {
        if (id == null) it.remove(WATCH_CAMERA) else it[WATCH_CAMERA] = id
    }
    /** A null [id] leaves Quick Settings tile [slot] unset. */
    suspend fun setQsTile(slot: Int, id: String?) = store.edit { p ->
        val lines = p[QS_TILES].orEmpty().lineSequence()
            .filter { it.isNotBlank() && it.substringBefore(TAB) != slot.toString() }
            .toMutableList()
        if (id != null) lines += "$slot$TAB$id"
        if (lines.isEmpty()) p.remove(QS_TILES) else p[QS_TILES] = lines.joinToString(SEP)
    }
    suspend fun setWidgetEntities(ids: List<String>?) = store.edit {
        if (ids == null) it.remove(WIDGET_ENTITIES) else it[WIDGET_ENTITIES] = ids.joinToString(SEP)
    }
    suspend fun setWidgetCamera(id: String?) = store.edit {
        if (id == null) it.remove(WIDGET_CAMERA) else it[WIDGET_CAMERA] = id
    }
    suspend fun setWatchCameraRefresh(sec: Int) = store.edit { it[WATCH_REFRESH] = sec }
    suspend fun setWatchCameraQuality(preset: String) = store.edit { it[WATCH_QUALITY] = preset }
    suspend fun setCameraRefresh(sec: Int) = store.edit { it[CAMERA_REFRESH] = sec }
    suspend fun setAmbientMotion(on: Boolean) = store.edit { it[AMBIENT] = on }
    suspend fun setSunArc(on: Boolean) = store.edit { it[SUN_ARC] = on }
    suspend fun setDevicesByType(on: Boolean) = store.edit { it[DEVICES_BY_TYPE] = on }
    /** [span] null (or the default on a phone) forgets the tile's size. */
    suspend fun setTileSpan(id: String, span: TileSpan?, expanded: Boolean) = store.edit { p ->
        val key = if (expanded) EXPANDED_SPANS else TILE_SPANS
        val lines = p[key].orEmpty().lineSequence()
            .filter { it.isNotBlank() && it.substringBefore(TAB) != id }
            .toMutableList()
        if (span != null && (expanded || span != TileSpan.Default)) lines += "$id$TAB${span.w},${span.h}"
        if (lines.isEmpty()) p.remove(key) else p[key] = lines.joinToString(SEP)
    }
    /** A null or blank [glyph] clears the custom icon, returning to the entity's default. */
    suspend fun setEntityIcon(id: String, glyph: String?) = store.edit { p ->
        val lines = p[ENTITY_ICONS].orEmpty().lineSequence()
            .filter { it.isNotBlank() && it.substringBefore(TAB) != id }
            .toMutableList()
        val clean = glyph?.trim()
        if (!clean.isNullOrEmpty()) lines += "$id$TAB$clean"
        if (lines.isEmpty()) p.remove(ENTITY_ICONS) else p[ENTITY_ICONS] = lines.joinToString(SEP)
    }
    suspend fun setSectionCollapsed(key: String, collapsed: Boolean) = store.edit {
        val now = it[COLLAPSED].orEmpty()
        it[COLLAPSED] = if (collapsed) now + key else now - key
    }
    suspend fun setDynamicColor(on: Boolean) = store.edit { it[DYNAMIC] = on }
    suspend fun clear() = store.edit { it.clear() }

    private companion object {
        const val SEP = "\n"
        const val TAB = "\t"
        val PINNED = stringPreferencesKey("pinned")
        val CAMERAS = stringPreferencesKey("cameras")
        val CAMERA_REFRESH = intPreferencesKey("camera_refresh_sec")
        val AMBIENT = booleanPreferencesKey("ambient_motion")
        val SUN_ARC = booleanPreferencesKey("sun_arc")
        val DEVICES_BY_TYPE = booleanPreferencesKey("devices_by_type")
        val DYNAMIC = booleanPreferencesKey("dynamic_color")
        val CAMERA_NAMES = stringPreferencesKey("camera_names")
        val WATCH_ENTITIES = stringPreferencesKey("watch_entities")
        val WATCH_CAMERA = stringPreferencesKey("watch_camera")
        val WATCH_REFRESH = intPreferencesKey("watch_camera_refresh_sec")
        val WATCH_QUALITY = stringPreferencesKey("watch_camera_quality")
        val QS_TILES = stringPreferencesKey("qs_tiles")
        val WIDGET_ENTITIES = stringPreferencesKey("widget_entities")
        val WIDGET_CAMERA = stringPreferencesKey("widget_camera")
        val COLLAPSED = stringSetPreferencesKey("collapsed_sections")
        val EXPANDED_ORDER = stringPreferencesKey("expanded_order")
        val EXPANDED_SPANS = stringPreferencesKey("expanded_spans")
        val TILE_SPANS = stringPreferencesKey("tile_spans")
        val ENTITY_ICONS = stringPreferencesKey("entity_icons")
    }
}
