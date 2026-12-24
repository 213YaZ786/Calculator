package com.yaz.calculator.data

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import com.yaz.calculator.core.security.Vault
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.security.ProviderException
import javax.crypto.AEADBadTagException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/** What seals a store's bytes, in the shape of Tink's Aead. */
interface Aead {
    fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray
    fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray
}

/** The phone's Vault: the associated data is the store's label. */
object VaultAead : Aead {
    override fun encrypt(plaintext: ByteArray, associatedData: ByteArray) = Vault.seal(plaintext, associatedData.decodeToString())
    override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray) = Vault.decrypt(ciphertext, associatedData.decodeToString())
}

/**
 * Wrong bytes are a CorruptionException; a Keystore that does not answer is an
 * IOException, so DataStore writes nothing.
 */
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/datastore/datastore-tink/src/commonMain/kotlin/androidx/datastore/tink/AeadSerializer.kt#AeadSerializer
class AeadSerializer<T>(
    private val aead: Aead,
    private val wrappedSerializer: Serializer<T>,
    private val associatedData: ByteArray = byteArrayOf(),
) : Serializer<T> {

    override val defaultValue: T = wrappedSerializer.defaultValue

    override suspend fun readFrom(input: InputStream): T {
        val encrypted = input.readBytes()
        val decrypted =
            if (encrypted.isNotEmpty()) {
                try {
                    aead.decrypt(encrypted, associatedData)
                } catch (e: AEADBadTagException) {
                    throw CorruptionException("Decryption failed", e)
                } catch (e: GeneralSecurityException) {
                    throw IOException("Keystore unavailable", e)
                } catch (e: ProviderException) {
                    throw IOException("Keystore unavailable", e)
                }
            } else {
                encrypted
            }
        return wrappedSerializer.readFrom(ByteArrayInputStream(decrypted))
    }

    override suspend fun writeTo(t: T, output: OutputStream) {
        val byteArrayOutputStream = ByteArrayOutputStream()
        wrappedSerializer.writeTo(t, byteArrayOutputStream)
        val encrypted = try {
            aead.encrypt(byteArrayOutputStream.toByteArray(), associatedData)
        } catch (e: GeneralSecurityException) {
            throw IOException("Keystore unavailable", e)
        } catch (e: ProviderException) {
            throw IOException("Keystore unavailable", e)
        }
        output.write(encrypted)
    }
}

/** A store's content as kotlinx JSON, the format of the files since 0.2.0. */
// https://raw.githubusercontent.com/android/nowinandroid/main/core/datastore/src/main/kotlin/com/google/samples/apps/nowinandroid/core/datastore/UserPreferencesSerializer.kt#UserPreferencesSerializer
class JsonSerializer<T>(private val serializer: KSerializer<T>, override val defaultValue: T) : Serializer<T> {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun readFrom(input: InputStream): T =
        try {
            json.decodeFromString(serializer, input.readBytes().decodeToString())
        } catch (exception: IllegalArgumentException) {
            throw CorruptionException("Cannot read JSON.", exception)
        }

    override suspend fun writeTo(t: T, output: OutputStream) {
        // A value JSON cannot hold (an infinite bound) fails this write only.
        val text = try {
            json.encodeToString(serializer, t)
        } catch (exception: IllegalArgumentException) {
            throw IOException("Cannot write JSON.", exception)
        }
        output.write(text.encodeToByteArray())
    }
}

/** The broken file is copied beside itself before the default takes its place. */
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/datastore/datastore-core/src/commonMain/kotlin/androidx/datastore/core/handlers/ReplaceFileCorruptionHandler.kt#ReplaceFileCorruptionHandler
// not ported: handleCorruption (platform: the library's own handler runs it)
internal fun <T> replaceFileCorruptionHandler(file: File, produceNewData: (CorruptionException) -> T) =
    ReplaceFileCorruptionHandler { ex ->
        keepCorrupt(file)
        produceNewData(ex)
    }

/** name.corrupt, then name.corrupt2 and on: an earlier copy is never written over. */
private fun keepCorrupt(file: File) {
    if (!file.exists()) return
    var copy = File(file.parentFile, "${file.name}.corrupt")
    var number = 2
    while (copy.exists()) copy = File(file.parentFile, "${file.name}.corrupt${number++}")
    FileOutputStream(copy).use { out ->
        file.inputStream().use { it.copyTo(out) }
        out.fd.sync()
    }
}
