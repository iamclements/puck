package dev.danielclements.puck

import org.junit.Assert.assertEquals
import org.junit.Test

class AppleTvModelsTest {

    @Test fun knownModelsHaveTheirOwnNames() {
        assertEquals("Apple TV (1st gen)", AppleTvModels.friendly("AppleTV1,1"))
        assertEquals("Apple TV (2nd gen)", AppleTvModels.friendly("AppleTV2,1"))
        assertEquals("Apple TV (3rd gen)", AppleTvModels.friendly("AppleTV3,1"))
        assertEquals("Apple TV (3rd gen)", AppleTvModels.friendly("AppleTV3,2"))
        assertEquals("Apple TV HD", AppleTvModels.friendly("AppleTV5,3"))
        assertEquals("Apple TV 4K (1st gen)", AppleTvModels.friendly("AppleTV6,2"))
        assertEquals("Apple TV 4K (2nd gen)", AppleTvModels.friendly("AppleTV11,1"))
        assertEquals("Apple TV 4K (3rd gen)", AppleTvModels.friendly("AppleTV14,1"))
        assertEquals("Apple TV 4K (4th gen)", AppleTvModels.friendly("AppleTV18,1"))
    }

    @Test fun anUnknownOrMissingAppleTvModelIsJustAppleTv() {
        assertEquals("Apple TV", AppleTvModels.friendly("AppleTV99,1"))
        assertEquals("Apple TV", AppleTvModels.friendly(null))
    }

    @Test fun theSettingChoosesBetweenTheNameAndTheCode() {
        assertEquals("Apple TV 4K (3rd gen)", AppleTvModels.label("AppleTV14,1", friendlyNames = true))
        assertEquals("AppleTV14,1", AppleTvModels.label("AppleTV14,1", friendlyNames = false))
        assertEquals("Apple TV", AppleTvModels.label(null, friendlyNames = false))
    }

    @Test fun otherDevicesAreNotCalledAppleTvs() {
        assertEquals("AudioAccessory5,1", AppleTvModels.friendly("AudioAccessory5,1"))
        assertEquals("MacBookPro18,3", AppleTvModels.friendly("MacBookPro18,3"))
    }
}
