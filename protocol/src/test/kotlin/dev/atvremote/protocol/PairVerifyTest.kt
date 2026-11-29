package dev.atvremote.protocol

import dev.atvremote.protocol.crypto.ChaChaCipher
import dev.atvremote.protocol.crypto.Crypto
import dev.atvremote.protocol.hap.Credentials
import dev.atvremote.protocol.hap.HapError
import dev.atvremote.protocol.hap.HapException
import dev.atvremote.protocol.hap.HapIdentityException
import dev.atvremote.protocol.hap.PairVerifySession
import dev.atvremote.protocol.hap.Tlv8
import dev.atvremote.protocol.hap.TlvValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

/**
 * The app decides what to do with a saved pairing from the kind of failure, so
 * "this is not my TV" has to stay distinct from "my TV rejected me".
 */
class PairVerifyTest {

    private val pairedSeed = Crypto.randomBytes(32)
    private val credentials = Credentials(
        ltpk = Crypto.ed25519PublicKey(pairedSeed),
        ltsk = Crypto.randomBytes(32),
        atvId = "paired-tv".toByteArray(),
        clientId = "phone".toByteArray(),
    )

    /** A device's M2, signed with [seed] and naming itself [identifier]. */
    private fun m2(session: PairVerifySession, identifier: String, seed: ByteArray): Map<Int, ByteArray> {
        val serverSeed = Crypto.randomBytes(32)
        val serverPublic = Crypto.x25519PublicKey(serverSeed)
        val key = Crypto.hkdf(
            "Pair-Verify-Encrypt-Salt", "Pair-Verify-Encrypt-Info",
            Crypto.x25519SharedSecret(serverSeed, session.publicKey),
        )
        val id = identifier.toByteArray()
        val inner = Tlv8.write(
            linkedMapOf(
                TlvValue.IDENTIFIER to id,
                TlvValue.SIGNATURE to Crypto.ed25519Sign(seed, serverPublic + id + session.publicKey),
            ),
        )
        return mapOf(
            TlvValue.PUBLIC_KEY to serverPublic,
            TlvValue.ENCRYPTED_DATA to ChaChaCipher.pairing(key).encrypt(inner, nonce = "PV-Msg02".toByteArray()),
        )
    }

    @Test fun `the paired tv is accepted`() {
        val session = PairVerifySession(credentials)
        session.finishRequest(m2(session, "paired-tv", pairedSeed))
    }

    @Test fun `another tv at the same address is an identity failure`() {
        val session = PairVerifySession(credentials)
        assertFailsWith<HapIdentityException> {
            session.finishRequest(m2(session, "bedroom-tv", Crypto.randomBytes(32)))
        }
    }

    @Test fun `borrowing the tv's name without its key is an identity failure`() {
        val session = PairVerifySession(credentials)
        assertFailsWith<HapIdentityException> {
            session.finishRequest(m2(session, "paired-tv", Crypto.randomBytes(32)))
        }
    }

    @Test fun `being rejected is not an identity failure`() {
        val failure = assertFailsWith<HapException> {
            PairVerifySession(credentials).finishRequest(mapOf(TlvValue.ERROR to byteArrayOf(0x02)))
        }
        assertEquals(HapError.AUTHENTICATION, failure.error)
        assertFalse(failure is HapIdentityException)
    }
}
