package dev.danielclements.puck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckTest {

    private fun available(version: String, tag: String) =
        UpdateStatus.Available(version, "https://github.com/iamclements/puck/releases/tag/$tag")

    // ---- Puck

    @Test fun aNewerReleaseIsOffered() =
        assertEquals(available("1.6.0", "v1.6.0"), UpdateCheck.release("v1.6.0", "1.5.0"))

    @Test fun versionsCompareAsNumbersNotText() {
        assertEquals(available("1.10.0", "v1.10.0"), UpdateCheck.release("v1.10.0", "1.9.9"))
        assertEquals(UpdateStatus.UpToDate, UpdateCheck.release("v1.9.9", "1.10.0"))
    }

    @Test fun theSameOrAnOlderReleaseIsUpToDate() {
        assertEquals(UpdateStatus.UpToDate, UpdateCheck.release("v1.5.0", "1.5.0"))
        // A build ahead of the latest release, such as one made before tagging.
        assertEquals(UpdateStatus.UpToDate, UpdateCheck.release("v1.5.0", "1.6.0"))
    }

    @Test fun anUnexpectedTagIsAFailureNotAnAnswer() {
        assertEquals(UpdateStatus.Failed, UpdateCheck.release("dev-60", "1.5.0"))
        assertEquals(UpdateStatus.Failed, UpdateCheck.release("v1.6.0/../../evil", "1.5.0"))
        assertEquals(UpdateStatus.Failed, UpdateCheck.release("v99999999999.0.0", "1.5.0"))
    }

    // ---- Puck Dev

    private val tags = listOf("dev-9", "v1.5.0", "dev-60", "dev-58", "dev-60-extra")

    @Test fun theHighestDevBuildIsOffered() =
        assertEquals(available("Dev build 60", "dev-60"), UpdateCheck.dev(tags, 58))

    @Test fun theLatestDevBuildIsUpToDate() =
        assertEquals(UpdateStatus.UpToDate, UpdateCheck.dev(tags, 60))

    @Test fun noDevBuildsAtAllIsAFailure() =
        assertEquals(UpdateStatus.Failed, UpdateCheck.dev(listOf("v1.5.0"), 58))

    // ---- who is offered the check

    @Test fun storeInstallsAreLeftToTheStore() {
        assertFalse(UpdateCheck.isOfferedFor("com.android.vending"))
        assertFalse(UpdateCheck.isOfferedFor("org.fdroid.fdroid"))
        assertFalse(UpdateCheck.isOfferedFor("org.fdroid.basic"))
        assertFalse(UpdateCheck.isOfferedFor("org.fdroid.classic"))
        assertFalse(UpdateCheck.isOfferedFor("com.machiav3lli.fdroid"))
        assertFalse(UpdateCheck.isOfferedFor("com.looker.droidify"))
        assertFalse(UpdateCheck.isOfferedFor("com.aurora.adroid"))
        assertFalse(UpdateCheck.isOfferedFor("dev.imranr.obtainium"))
        assertFalse(UpdateCheck.isOfferedFor("dev.imranr.obtainium.fdroid"))
        assertTrue(UpdateCheck.isOfferedFor("com.android.chrome"))
        assertTrue(UpdateCheck.isOfferedFor(null)) // adb, or unknown
    }
}
