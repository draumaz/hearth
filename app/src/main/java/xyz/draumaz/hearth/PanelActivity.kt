package xyz.draumaz.hearth

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.draumaz.hearth.ui.HearthRoot
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.theme.HearthTheme

/**
 * Hearth itself, embedded in the Quick Settings "Home" panel (Android 14+). Named by the
 * controls service's `META_DATA_PANEL_ACTIVITY`, so the system shows the real app there instead
 * of building generic tiles from the device controls. Its own task and view model, but the same
 * repository (and WebSocket session) as the app, so it opens already live.
 */
class PanelActivity : ComponentActivity() {
    private val vm: HearthViewModel by viewModels { HearthViewModel.factory(application as HearthApp) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val settings = vm.settings.collectAsStateWithLifecycle().value
            HearthTheme(dynamicColor = settings?.dynamicColor ?: true) {
                HearthRoot(vm, panel = true)
            }
        }
    }
}
