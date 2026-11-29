package dev.danielclements.puck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLogicTest {

    // ---- Rooms availability
    @Test fun roomsHiddenUntilASecondTv() {
        assertFalse(WidgetAvailability.roomsOffered(pairedTvs = 0, placedInstances = 0))
        assertFalse(WidgetAvailability.roomsOffered(pairedTvs = 1, placedInstances = 0))
        assertTrue(WidgetAvailability.roomsOffered(pairedTvs = 2, placedInstances = 0))
    }

    @Test fun roomsNeverDisabledWhileAnInstanceExists() {
        // Disabling the receiver would break the placed widget.
        assertTrue(WidgetAvailability.roomsOffered(pairedTvs = 1, placedInstances = 1))
        assertTrue(WidgetAvailability.roomsOffered(pairedTvs = 0, placedInstances = 2))
    }
}
