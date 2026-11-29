package xyz.draumaz.hearth

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.draumaz.hearth.ui.HearthRoot
import xyz.draumaz.hearth.ui.HearthViewModel
import xyz.draumaz.hearth.ui.theme.HearthTheme

class MainActivity : ComponentActivity() {
    private val vm: HearthViewModel by viewModels { HearthViewModel.factory(application as HearthApp) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        setContent {
            val settings = vm.settings.collectAsStateWithLifecycle().value
            HearthTheme(dynamicColor = settings?.dynamicColor ?: true) {
                HearthRoot(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** A device control long-pressed in Quick Settings opens on that entity. */
    private fun handle(intent: Intent?) {
        intent?.getStringExtra(EXTRA_ENTITY)?.let(vm::requestOpen)
    }

    companion object {
        const val EXTRA_ENTITY = "xyz.draumaz.hearth.ENTITY"
    }
}
