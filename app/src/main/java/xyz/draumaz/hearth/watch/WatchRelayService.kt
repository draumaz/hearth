package xyz.draumaz.hearth.watch

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import xyz.draumaz.hearth.HearthApp

/**
 * Wakes the phone for the watch's requests, even with Hearth closed, and hands them to the
 * process-wide [WatchBridge] (which outlives this short-lived service).
 */
class WatchRelayService : WearableListenerService() {
    override fun onMessageReceived(messageEvent: MessageEvent) {
        (application as HearthApp).watch.onMessage(messageEvent.path, messageEvent.data, messageEvent.sourceNodeId)
    }
}
