package xyz.draumaz.hearth.tiles

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import xyz.draumaz.hearth.HearthApp
import xyz.draumaz.hearth.ha.KeepAlive
import kotlin.coroutines.resume

/**
 * Waits a short while for the user to unlock the phone ([Intent.ACTION_USER_PRESENT], sent as
 * the keyguard goes), then runs an action. Kept alive meanwhile: a cached process would be
 * frozen and get the broadcast only once something woke it.
 */
internal object UnlockWatch {
    private const val WindowMs = 60_000L

    fun arm(app: HearthApp, action: () -> Unit): Job = app.appScope.launch {
        KeepAlive.during(app) {
            val unlocked = withTimeoutOrNull(WindowMs) {
                var receiver: BroadcastReceiver? = null
                try {
                    suspendCancellableCoroutine { cont ->
                        val r = object : BroadcastReceiver() {
                            override fun onReceive(context: Context, intent: Intent) {
                                if (cont.isActive) cont.resume(Unit)
                            }
                        }
                        receiver = r
                        // A system broadcast still reaches a receiver that isn't exported.
                        ContextCompat.registerReceiver(app, r, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_NOT_EXPORTED)
                    }
                } finally {
                    receiver?.let(app::unregisterReceiver)
                }
            } != null
            // Never on a mere broadcast: the keyguard must really be gone.
            if (unlocked && app.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false) action()
        }
    }
}
