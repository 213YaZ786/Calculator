package com.yaz.calculator.core.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.Log
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts what the app keeps of the user in its own files (a trash, a
 * history, notes): AES-256-GCM with a key made inside Android's Keystore, in the
 * phone's secure chip when it has one, which never leaves it and cannot be
 * used while the phone is locked. On top of Android's own file encryption,
 * so a copy of the files alone reads as noise.
 *
 * Shared across the apps of this base: edit Modules/shared, then run sync.sh.
 */
object Vault {

    private const val ALIAS = "calculator-vault-1"
    private const val IV = 12
    private const val TAG_BITS = 128
    private const val TAG = "Vault"
    private const val MAX_WAIT_TIME_MILLISECONDS_BEFORE_RETRY = 100

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        fun make(strongBox: Boolean): SecretKey {
            val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .setUnlockedDeviceRequired(true)
                .apply { if (strongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) setIsStrongBoxBacked(true) }
                .build()
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
        }
        return try {
            make(strongBox = true)
        } catch (_: StrongBoxUnavailableException) {
            make(strongBox = false)
        } catch (_: Exception) {
            make(strongBox = false)
        }
    }

    /** [plain] sealed, with [label] bound to it: a file moved under another name does not open. */
    fun seal(plain: ByteArray, label: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(label.toByteArray())
        val sealed = cipher.doFinal(plain)
        return cipher.iv + sealed
    }

    /** The plain bytes, or null when they were changed, moved or sealed by another key. */
    fun open(sealed: ByteArray, label: String): ByteArray? = runCatching { decrypt(sealed, label) }.getOrNull()

    /** As [open], but says why: AEADBadTagException when the bytes are wrong, another error when the Keystore did not answer. */
    // https://raw.githubusercontent.com/tink-crypto/tink-java/main/src/main/java/com/google/crypto/tink/integration/android/AndroidKeystoreAesGcm.java#decrypt
    fun decrypt(ciphertext: ByteArray, associatedData: String): ByteArray =
        try {
            keystoreDecrypt(ciphertext, associatedData)
        } catch (ex: BadPaddingException) {
            // The ciphertext is invalid: no point in retrying.
            throw ex
        } catch (ex: Exception) {
            if (ex !is ProviderException && ex !is GeneralSecurityException) throw ex
            Log.w(TAG, "encountered a potentially transient KeyStore error, will wait and retry", ex)
            sleepRandomAmount()
            keystoreDecrypt(ciphertext, associatedData)
        }

    private fun keystoreDecrypt(ciphertext: ByteArray, associatedData: String): ByteArray {
        if (ciphertext.size < IV + TAG_BITS / 8) throw AEADBadTagException("ciphertext too short")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, ciphertext, 0, IV))
        cipher.updateAAD(associatedData.toByteArray())
        return cipher.doFinal(ciphertext, IV, ciphertext.size - IV)
    }

    // https://raw.githubusercontent.com/tink-crypto/tink-java/main/src/main/java/com/google/crypto/tink/integration/android/AndroidKeystoreAesGcm.java#sleepRandomAmount
    private fun sleepRandomAmount() {
        val waitTimeMillis = (Math.random() * MAX_WAIT_TIME_MILLISECONDS_BEFORE_RETRY).toInt()
        try {
            Thread.sleep(waitTimeMillis.toLong())
        } catch (_: InterruptedException) {
            // Ignored.
        }
    }
}
