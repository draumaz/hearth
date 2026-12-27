package xyz.draumaz.hearth.watch

import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.shared.EntityActionRequest
import xyz.draumaz.hearth.shared.WatchJson

class WatchLockTest {
    private val locked = EntityState("lock.door", "locked", buildJsonObject {}, lastUpdated = "2026-12-01T12:00:00Z")
    private val unlocked = locked.copy(state = "unlocked")

    private fun tap(e: EntityState): EntityActionRequest {
        val shown = e.watchState()
        val tap = EntityActionRequest(shown.entityId, shown.domain, shown.state, shown.lastUpdatedEpochMs)
        return WatchJson.decodeFromString(WatchJson.encodeToString(tap))
    }

    @Test fun staleUnlockedTapCannotUnlockALockedDoor() {
        assertNull(tap(unlocked).lockService(locked))
        assertNull(tap(locked).lockService(unlocked))
        assertEquals("lock", tap(unlocked).lockService(unlocked))
        assertEquals("unlock", tap(locked).lockService(locked))
    }

    @Test fun onlyMatchingConfirmedObservationsCanActuate() {
        val request = tap(locked)
        assertNull(request.lockService(null))
        assertNull(request.lockService(locked.copy(optimistic = true)))
        assertNull(request.lockService(locked.copy(entityId = "lock.other")))
        assertNull(request.lockService(locked.copy(lastUpdated = "2026-12-01T12:00:01Z")))
        assertNull(request.copy(observedLockUpdateMs = null).lockService(locked))
        for (value in listOf("unknown", "unavailable", "locking", "unlocking", "jammed")) {
            val other = locked.copy(state = value)
            assertNull(tap(other).lockService(other))
        }
    }
}
