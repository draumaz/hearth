package xyz.draumaz.hearth

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.draumaz.hearth.ui.HearthRoot
import xyz.draumaz.hearth.ui.components.ProvideHdr
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.theme.HearthTheme
import xyz.draumaz.hearth.ui.theme.WindowPalette
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember

class MainActivity : ComponentActivity() {
    private val vm: HearthViewModel by viewModels { HearthViewModel.factory(application as HearthApp) }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Before the window exists, so its first frame is already in the right palette.
        WindowPalette.applyTheme(this)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        setContent {
            val settings = vm.settings.collectAsStateWithLifecycle().value
            // Until DataStore answers, the palette the window was opened in.
            val dynamic = settings?.dynamicColor ?: remember { WindowPalette.dynamic(this@MainActivity) }
            LaunchedEffect(settings?.dynamicColor) {
                settings?.dynamicColor?.let { WindowPalette.update(this@MainActivity, it) }
            }
            HearthTheme(dynamicColor = dynamic) {
                ProvideHdr(this@MainActivity) {
                    HearthRoot(vm)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /**
     * A device control, or an unbound tile tapped in Quick Settings, opens on its entity or
     * picker here. A bound tile's long press goes to [TileDialogActivity] instead, over the app
     * the user was in.
     */
    private fun handle(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(EXTRA_ENTITY)?.let(vm::requestOpen)
        if (intent.hasExtra(EXTRA_TILE_SLOT)) vm.openTile(intent.getIntExtra(EXTRA_TILE_SLOT, 0))
    }

    companion object {
        const val EXTRA_ENTITY = "xyz.draumaz.hearth.ENTITY"
        /** A Quick Settings tile slot to open: its entity's controls, or its picker if unbound. */
        const val EXTRA_TILE_SLOT = "xyz.draumaz.hearth.TILE_SLOT"
    }
}
