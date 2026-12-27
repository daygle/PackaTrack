package com.packatrack.data.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Log
import androidx.annotation.RequiresApi
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Makes the Android Keystore confirm an App Lock unlock, instead of trusting the prompt's callback.
 *
 * The key can only be used after the user passes a biometric or device credential check, and only
 * once per check. [begin] starts an operation with it, the prompt authorizes that operation, and
 * [isConfirmed] completes it, which the Keystore refuses if nobody authenticated.
 *
 * This key does not encrypt anything: parcels have to stay readable for background updates while
 * the app is locked. App Lock is still a UI gate.
 */
object AppLockKey {
    private const val TAG = "AppLockKey"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "packatrack_app_lock_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    /**
     * Starts an operation for the unlock prompt to authorize.
     *
     * Null when the prompt has to be shown without one: below API 30, where a prompt that also
     * accepts the device credential cannot carry one, and when the Keystore cannot provide a key.
     * A broken Keystore must not lock the user out of their own tracking history.
     */
    fun begin(): Cipher? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return try {
            try {
                newCipher()
            } catch (_: KeyPermanentlyInvalidatedException) {
                // The screen lock was removed and set up again since the key was made.
                deleteKey()
                newCipher()
            }
        } catch (e: GeneralSecurityException) {
            Log.w(TAG, "App Lock key unavailable", e)
            null
        } catch (e: ProviderException) {
            Log.w(TAG, "App Lock key unavailable", e)
            null
        }
    }

    /**
     * True if the user really authenticated. [started] is what [begin] returned for this prompt and
     * [returned] is what came back with the prompt's result.
     */
    fun isConfirmed(started: Cipher?, returned: Cipher?): Boolean {
        if (started == null) return true
        if (returned == null) return false
        return try {
            returned.doFinal(ByteArray(16))
            true
        } catch (e: GeneralSecurityException) {
            Log.w(TAG, "Unlock was not confirmed by the Keystore", e)
            false
        } catch (e: ProviderException) {
            Log.w(TAG, "Unlock was not confirmed by the Keystore", e)
            false
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun newCipher(): Cipher =
        Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, secretKey()) }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun secretKey(): SecretKey {
        (keyStore().getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(true)
                // Timeout 0: every use needs its own authentication. The types match
                // AppLockAuthenticators.allowed on these API levels.
                .setUserAuthenticationParameters(
                    0,
                    KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
                )
                .build(),
        )
        return generator.generateKey()
    }

    private fun deleteKey() = keyStore().deleteEntry(ALIAS)

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
}
