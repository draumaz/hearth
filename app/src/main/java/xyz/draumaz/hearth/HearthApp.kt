package xyz.draumaz.hearth

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import xyz.draumaz.hearth.data.CredentialStore
import xyz.draumaz.hearth.data.SettingsStore
import xyz.draumaz.hearth.ha.HaRepository

/** The app's dependency container: hand-built singletons, no DI framework. */
class HearthApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val credentials by lazy { CredentialStore(this) }
    val settings by lazy { SettingsStore(this) }
    val ha by lazy { HaRepository(this, credentials, appScope) }

    override fun onCreate() {
        super.onCreate()
        ha.bindToProcessLifecycle()
    }
}
