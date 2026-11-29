package dev.danielclements.puck

import dev.atvremote.protocol.discovery.AppleTvDevice
import dev.atvremote.protocol.hap.HapError
import dev.atvremote.protocol.hap.HapException
import dev.atvremote.protocol.hap.HapIdentityException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * Runs [attempt] against [device] and, if it fails in a way a newer address or
 * port could fix, once more against whatever [rediscover] finds.
 *
 * An Apple TV changes its Companion port, and a router can hand its address to
 * something else, so what was saved is only a first guess. A handshake the TV
 * itself answered is final: looking for it again would change nothing.
 *
 * @return the device that worked, with the result of [attempt] on it.
 */
suspend fun <T> withRediscovery(
    device: AppleTvDevice,
    rediscover: suspend () -> AppleTvDevice?,
    attempt: suspend (AppleTvDevice) -> T,
): Pair<AppleTvDevice, T> {
    val failure = try {
        return device to attempt(device)
    } catch (e: Exception) {
        // A timeout is worth another try; being cancelled is not.
        if (e is CancellationException && e !is TimeoutCancellationException) throw e
        if (e is HapException && e !is HapIdentityException) throw e
        e
    }
    val fresh = rediscover()
        ?.takeIf { it.address != device.address || it.port != device.port }
        ?: throw failure
    return fresh to attempt(fresh)
}

/**
 * What went wrong talking to an Apple TV, as far as the user needs to know.
 *
 * None of these deletes a saved pairing. Anything on the network can produce a
 * failed handshake, so only the user decides to replace one.
 */
enum class ConnectionProblem {
    /** Whatever answered is not the TV this pairing belongs to. */
    WRONG_DEVICE,

    /** The TV answered and refused the saved pairing: offer to pair again. */
    PAIRING_REJECTED,
    WRONG_PIN,
    PAIRING_BUSY,
    TOO_MANY_TRIES,
    TOO_MANY_REMOTES,
    PAIRING_UNAVAILABLE,
    NO_ANSWER,
    UNREACHABLE,
    UNKNOWN;

    companion object {
        /** A failure while using a saved pairing. */
        fun whileConnecting(e: Throwable): ConnectionProblem = when {
            e is HapIdentityException -> WRONG_DEVICE
            e is HapException -> temporary(e.error) ?: PAIRING_REJECTED
            else -> network(e)
        }

        /** A failure while creating a pairing, where authentication means the PIN. */
        fun whilePairing(e: Throwable): ConnectionProblem = when {
            e is HapException && e.error == HapError.AUTHENTICATION -> WRONG_PIN
            e is HapException -> temporary(e.error) ?: UNKNOWN
            else -> network(e)
        }

        private fun temporary(error: HapError?): ConnectionProblem? = when (error) {
            HapError.BACK_OFF, HapError.BUSY -> PAIRING_BUSY
            HapError.MAX_TRIES -> TOO_MANY_TRIES
            HapError.MAX_PEERS -> TOO_MANY_REMOTES
            HapError.UNAVAILABLE -> PAIRING_UNAVAILABLE
            else -> null
        }

        private fun network(e: Throwable): ConnectionProblem = when (e) {
            is SocketTimeoutException, is TimeoutCancellationException -> NO_ANSWER
            is IOException -> UNREACHABLE
            else -> UNKNOWN
        }
    }
}

/** What to tell the user: what happened, then what to try. */
val ConnectionProblem.messageRes: Int
    get() = when (this) {
        ConnectionProblem.WRONG_DEVICE -> R.string.err_wrong_device
        ConnectionProblem.PAIRING_REJECTED -> R.string.err_pairing_rejected
        ConnectionProblem.WRONG_PIN -> R.string.err_wrong_pin
        ConnectionProblem.PAIRING_BUSY -> R.string.err_pairing_busy
        ConnectionProblem.TOO_MANY_TRIES -> R.string.err_pairing_max_tries
        ConnectionProblem.TOO_MANY_REMOTES -> R.string.err_pairing_max_peers
        ConnectionProblem.PAIRING_UNAVAILABLE -> R.string.err_pairing_unavailable
        ConnectionProblem.NO_ANSWER -> R.string.err_no_answer
        ConnectionProblem.UNREACHABLE -> R.string.err_unreachable
        ConnectionProblem.UNKNOWN -> R.string.err_generic
    }
