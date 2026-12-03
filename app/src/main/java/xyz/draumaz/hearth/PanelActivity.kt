package xyz.draumaz.hearth

import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.draumaz.hearth.ui.HearthRoot
import xyz.draumaz.hearth.ui.components.ProvideHdr
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.theme.HearthTheme
import xyz.draumaz.hearth.ui.theme.WindowPalette
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember

/**
 * Hearth itself, embedded in the Quick Settings "Home" panel (Android 14+). Named by the
 * controls service's `META_DATA_PANEL_ACTIVITY`, so the system shows the real app there instead
 * of building generic tiles from the device controls. Its own task and view model, but the same
 * repository (and WebSocket session) as the app, so it opens already live.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE) // panel activities exist from Android 14
class PanelActivity : ComponentActivity() {
    private val vm: HearthViewModel by viewModels { HearthViewModel.factory(application as HearthApp) }
    private lateinit var dismiss: OnBackPressedCallback

    override fun onCreate(savedInstanceState: Bundle?) {
        // Before the window exists, so its first frame is already in the right palette.
        WindowPalette.applyTheme(this)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Back at the root closes the whole panel: claim the gesture (so the system doesn't
        // preview a back-to-home animation on our embedded task), then step aside and let the
        // platform's onBackPressed run, which SystemUI intercepts for the panel's root task.
        // Registered first, so the sheet's and the full-screen camera's back handlers win.
        dismiss = onBackPressedDispatcher.addCallback(this) {
            isEnabled = false
            onBackPressedDispatcher.onBackPressed()
            content.postDelayed(vanishLater, VanishAfterMs)
        }
        setContent {
            val settings = vm.settings.collectAsStateWithLifecycle().value
            // Until DataStore answers, the palette the window was opened in.
            val dynamic = settings?.dynamicColor ?: remember { WindowPalette.dynamic(this@PanelActivity) }
            LaunchedEffect(settings?.dynamicColor) {
                settings?.dynamicColor?.let { WindowPalette.update(this@PanelActivity, it) }
            }
            HearthTheme(dynamicColor = dynamic) {
                ProvideHdr(this@PanelActivity) {
                    HearthRoot(vm, panel = true)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        dismiss.isEnabled = true
        content.removeCallbacks(vanishLater)
        content.visibility = View.VISIBLE
    }

    override fun onPause() {
        vanish()
        super.onPause()
    }

    /**
     * SystemUI slides its frame (with us inside) away, and only then sends our task to the back,
     * which the shell plays as the default task-close slide: Hearth would pop back up as a card
     * and slide off over the home screen. Neither the theme nor overrideActivityTransition
     * reaches that animation, but its leash only shows what we draw, so draw nothing.
     */
    private fun vanish() {
        content.visibility = View.INVISIBLE
    }

    private val vanishLater = Runnable { vanish() }
    private val content: View get() = window.decorView

    private companion object {
        /** SystemUI's panel exit runs ~250 ms; by then we're off-screen inside it. */
        const val VanishAfterMs = 230L
    }
}
