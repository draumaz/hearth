package xyz.draumaz.hearth.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import xyz.draumaz.hearth.shared.EntityStatesSnapshot
import xyz.draumaz.hearth.shared.HaEntityState

class StateSyncTest {
    private val old = EntityStatesSnapshot(listOf(HaEntityState("lock.front", "unlocked")), 1)
    private val fresh = EntityStatesSnapshot(listOf(HaEntityState("lock.front", "locked")), 2)

    @Test fun delayedOrRepeatedRepliesCannotReplaceNewerState() {
        assertNull(fresh.mergePhoneSnapshot(old) { error("consumed pending action") })
        assertNull(fresh.mergePhoneSnapshot(fresh) { error("consumed pending action") })
        assertEquals(fresh, old.mergePhoneSnapshot(fresh) { old })
    }

    @Test fun errorOnlyReplyRollsBackAndKeepsItsVersion() {
        val failure = EntityStatesSnapshot(updatedAtEpochMs = 3, error = "offline")
        val restored = fresh.mergePhoneSnapshot(failure) { old }
        assertEquals(failure.copy(states = old.states), restored)
        assertNull(restored!!.mergePhoneSnapshot(fresh) { null })
    }
}
