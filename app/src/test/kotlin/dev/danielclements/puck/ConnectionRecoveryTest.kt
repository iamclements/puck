package dev.danielclements.puck

import dev.atvremote.protocol.discovery.AppleTvDevice
import dev.atvremote.protocol.hap.HapError
import dev.atvremote.protocol.hap.HapException
import dev.atvremote.protocol.hap.HapIdentityException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException

class ConnectionRecoveryTest {

    private val saved = AppleTvDevice("Den", "192.168.1.10", 49000, identifier = "den")
    private val moved = saved.copy(address = "192.168.1.20", port = 49500)

    /** Fails with [failure] on the saved address and succeeds anywhere else. */
    private fun run(
        failure: Exception,
        found: AppleTvDevice? = moved,
        tried: MutableList<AppleTvDevice> = mutableListOf(),
    ) = runBlocking {
        withRediscovery(saved, rediscover = { found }) {
            tried += it
            if (it == saved) throw failure
            "connected"
        }
    }

    private fun failureOf(block: () -> Unit): Throwable {
        try {
            block()
        } catch (e: Throwable) {
            return e
        }
        fail("expected a failure")
        throw AssertionError()
    }

    // ---- retrying

    @Test fun aWorkingSavedAddressIsNotRediscovered() = runBlocking {
        val result = withRediscovery(saved, rediscover = { throw AssertionError("scanned") }) { "connected" }
        assertEquals(saved to "connected", result)
    }

    @Test fun aStalePortIsRediscoveredAndRetried() =
        assertEquals(moved to "connected", run(ConnectException("refused")))

    @Test fun anotherDeviceAtTheSavedAddressIsRediscoveredAndRetried() =
        assertEquals(moved to "connected", run(HapIdentityException("someone else")))

    @Test fun aTimeoutIsRetried() = runBlocking {
        val result = withRediscovery(saved, rediscover = { moved }) {
            if (it == saved) withTimeout(1) { kotlinx.coroutines.delay(1_000) }
            "connected"
        }
        assertEquals(moved, result.first)
    }

    @Test fun aRejectionFromTheTvIsFinal() {
        val rejection = HapException("no", HapError.AUTHENTICATION)
        val tried = mutableListOf<AppleTvDevice>()
        assertSame(rejection, failureOf { run(rejection, tried = tried) })
        assertEquals(listOf(saved), tried)
    }

    @Test fun cancellationIsNotRetried() {
        val tried = mutableListOf<AppleTvDevice>()
        failureOf { run(CancellationException("left the screen"), tried = tried) }
        assertEquals(listOf(saved), tried)
    }

    @Test fun theFirstFailureStandsWhenNothingNewIsFound() {
        val refused = ConnectException("refused")
        assertSame(refused, failureOf { run(refused, found = null) })
        assertSame(refused, failureOf { run(refused, found = saved.copy()) })
    }

    // ---- explaining

    @Test fun onlyTheTvRefusingThePairingOffersToPairAgain() {
        assertEquals(ConnectionProblem.PAIRING_REJECTED, ConnectionProblem.whileConnecting(HapException("no", HapError.AUTHENTICATION)))
        assertEquals(ConnectionProblem.WRONG_DEVICE, ConnectionProblem.whileConnecting(HapIdentityException("other")))
        assertEquals(ConnectionProblem.PAIRING_BUSY, ConnectionProblem.whileConnecting(HapException("wait", HapError.BACK_OFF)))
        assertEquals(ConnectionProblem.UNREACHABLE, ConnectionProblem.whileConnecting(IOException("reset")))
    }

    @Test fun authenticationWhilePairingMeansThePin() =
        assertEquals(ConnectionProblem.WRONG_PIN, ConnectionProblem.whilePairing(HapException("no", HapError.AUTHENTICATION)))

    @Test fun silenceAndRefusalAreToldApart() {
        assertEquals(ConnectionProblem.NO_ANSWER, ConnectionProblem.whileConnecting(SocketTimeoutException()))
        assertEquals(ConnectionProblem.UNREACHABLE, ConnectionProblem.whileConnecting(ConnectException()))
        assertEquals(ConnectionProblem.UNKNOWN, ConnectionProblem.whileConnecting(IllegalStateException()))
    }
}
