package dev.danielclements.puck

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Envelope encryption for values held in SharedPreferences, backed by the
 * Android Keystore.
 *
 * Pairing credentials grant complete control of an Apple TV, so they are not
 * stored as plaintext even inside app-private storage. The key material never
 * leaves the Keystore — on devices with a secure element or TEE it is not
 * extractable at all, so a copy of the app's data directory is not enough to
 * recover the credentials.
 *
 * Deliberately hand-rolled rather than using androidx.security:security-crypto,
 * which is deprecated and adds a dependency for what amounts to a few lines of
 * AES-GCM.
 */
object SecureStore {

    private const val TAG = "atv"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "atv-credentials"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LENGTH = 12
    private const val TAG_BITS = 128

    @Synchronized
    private fun secretKey(): SecretKey {
        try {
            val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)
                ?.let { return it.secretKey }
        } catch (e: UnrecoverableKeyException) {
            Log.w(TAG, "keystore entry unrecoverable, regenerating key", e)
            return deleteAndRegenerateKey()
        } catch (e: KeyPermanentlyInvalidatedException) {
            Log.w(TAG, "keystore key permanently invalidated, regenerating key", e)
            return deleteAndRegenerateKey()
        } catch (e: InvalidKeyException) {
            Log.w(TAG, "keystore key invalid, regenerating key", e)
            return deleteAndRegenerateKey()
        } catch (e: KeyStoreException) {
            Log.w(TAG, "keystore read failed, regenerating key", e)
            return deleteAndRegenerateKey()
        } catch (e: ProviderException) {
            Log.w(TAG, "keystore provider error, regenerating key", e)
            return deleteAndRegenerateKey()
        }
        return generateKey()
    }

    @Synchronized
    private fun deleteAndRegenerateKey(): SecretKey {
        runCatching {
            val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(KEY_ALIAS)) {
                keyStore.deleteEntry(KEY_ALIAS)
            }
        }
        return generateKey()
    }

    private fun generateKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                // No user authentication: the remote must reconnect in the
                // background without prompting for a device unlock.
                .setUserAuthenticationRequired(false)
                .build()
        )
        return generator.generateKey()
    }

    /** Encrypt to a self-contained base64 blob of IV + ciphertext. */
    fun encrypt(plaintext: String): String = try {
        encryptWith(secretKey(), plaintext)
    } catch (e: GeneralSecurityException) {
        Log.w(TAG, "encryption failed with existing key, regenerating", e)
        encryptWith(deleteAndRegenerateKey(), plaintext)
    } catch (e: ProviderException) {
        Log.w(TAG, "keystore provider error during encryption, regenerating", e)
        encryptWith(deleteAndRegenerateKey(), plaintext)
    }

    private fun encryptWith(key: SecretKey, plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    /**
     * Decrypt a blob produced by [encrypt], or return null if it is not one —
     * which is how legacy plaintext entries are detected and migrated.
     */
    fun decrypt(blob: String): String? = runCatching {
        val raw = Base64.decode(blob, Base64.NO_WRAP)
        require(raw.size > IV_LENGTH) { "ciphertext too short" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            secretKey(),
            GCMParameterSpec(TAG_BITS, raw, 0, IV_LENGTH),
        )
        String(
            cipher.doFinal(raw, IV_LENGTH, raw.size - IV_LENGTH),
            Charsets.UTF_8,
        )
    }.getOrNull()
}
