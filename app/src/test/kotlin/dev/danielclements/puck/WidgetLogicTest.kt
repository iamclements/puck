package dev.danielclements.puck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLogicTest {

    // ---- models
    @Test fun friendlyModelNames() {
        assertEquals("Apple TV 4K", AppleTvModels.friendly("AppleTV6,2"))
        assertEquals("Apple TV HD", AppleTvModels.friendly("AppleTV5,3"))
        assertEquals("Apple TV", AppleTvModels.friendly("AppleTV99,1")) // unknown future model
        assertEquals("Apple TV", AppleTvModels.friendly(null))
    }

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
