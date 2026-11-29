package xyz.draumaz.hearth.data

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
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
    val dynamicColor: Boolean = true,
)

private val Context.dataStore by preferencesDataStore("hearth_settings")

class SettingsStore(context: Context) {
    private val store = context.applicationContext.dataStore

    val settings: Flow<Settings> = store.data.map { p ->
        Settings(
            pinned = p[PINNED]?.split(SEP)?.filter { it.isNotBlank() },
            cameras = p[CAMERAS]?.split(SEP)?.filter { it.isNotBlank() },
            cameraRefreshSec = p[CAMERA_REFRESH] ?: 3,
            ambientMotion = p[AMBIENT] ?: true,
            dynamicColor = p[DYNAMIC] ?: true,
        )
    }.distinctUntilChanged()

    suspend fun setPinned(ids: List<String>) = store.edit { it[PINNED] = ids.joinToString(SEP) }
    suspend fun setCameras(ids: List<String>?) = store.edit {
        if (ids == null) it.remove(CAMERAS) else it[CAMERAS] = ids.joinToString(SEP)
    }
    suspend fun setCameraRefresh(sec: Int) = store.edit { it[CAMERA_REFRESH] = sec }
    suspend fun setAmbientMotion(on: Boolean) = store.edit { it[AMBIENT] = on }
    suspend fun setDynamicColor(on: Boolean) = store.edit { it[DYNAMIC] = on }
    suspend fun clear() = store.edit { it.clear() }

    private companion object {
        const val SEP = "\n"
        val PINNED = stringPreferencesKey("pinned")
        val CAMERAS = stringPreferencesKey("cameras")
        val CAMERA_REFRESH = intPreferencesKey("camera_refresh_sec")
        val AMBIENT = booleanPreferencesKey("ambient_motion")
        val DYNAMIC = booleanPreferencesKey("dynamic_color")
    }
}
