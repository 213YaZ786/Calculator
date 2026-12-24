package com.yaz.calculator.data

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.calculator.data.history.Ledger
import com.yaz.calculator.data.sheets.Sheet
import com.yaz.calculator.data.sheets.SheetStore
import com.yaz.calculator.di.ledgerDataStore
import com.yaz.calculator.di.sheetsDataStore
import java.io.File
import java.security.ProviderException
import java.time.Duration
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Plain bytes behind their label, in the Vault's place; [busy] as a Keystore that does not answer. */
class PlainAead(var busy: Boolean = false) : Aead {
    override fun encrypt(plaintext: ByteArray, associatedData: ByteArray) = associatedData + plaintext

    override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray {
        if (busy) throw ProviderException("busy")
        if (!ciphertext.decodeToString().startsWith(associatedData.decodeToString())) throw AEADBadTagException()
        return ciphertext.copyOfRange(associatedData.size, ciphertext.size)
    }
}

/**
 * The sealed stores on their files. Run by Robolectric as its guide sets it up
 * (https://robolectric.org/getting-started/), the main looper idled by the test.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class StoresTest {

    private val dir = ApplicationProvider.getApplicationContext<Application>().filesDir
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val file = File(dir, "sheets.bin")

    /** sheets.bin as 0.3.9 wrote it: the JSON of the list, sealed under "sheets". */
    private val old = "sheets" + """[{"id":"a","text":"rent = 500","updated":1}]"""

    private fun store(aead: Aead = PlainAead()) = SheetStore(sheetsDataStore(dir, scope, aead), scope)

    private fun await(what: String, done: () -> Boolean) {
        repeat(1_000) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            if (done()) return
            Thread.sleep(5)
        }
        fail("never: $what")
    }

    /** Time past the debounce, and for any write to land. */
    private fun rest() = repeat(100) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        Thread.sleep(5)
    }

    @Test
    fun aFileOf039Opens() {
        file.writeText(old)
        val store = store()
        await("the sheets are read") { store.loaded.value }
        assertEquals(listOf(Sheet("a", "rent = 500", 1)), store.sheets.value)
        store.write("a", "rent = 600")
        await("the change is written") { "rent = 600" in file.readText() }
        assertTrue(file.readText().startsWith("sheets[{"))
    }

    @Test
    fun aReadThatFailsNeverWritesTheFile() {
        file.writeText(old)
        val aead = PlainAead(busy = true)
        val store = store(aead)
        await("the read is over") { store.loaded.value }
        val sheet = store.create()
        store.write(sheet.id, "1+1")
        rest()
        assertArrayEquals(old.toByteArray(), file.readBytes())
        assertEquals(emptyList<Sheet>(), store.sheets.value)
        assertTrue(store.isError.value)
        // Try again: the same file read once more through the same DataStore, its bytes untouched meanwhile.
        aead.busy = false
        store.refresh()
        await("read again") { store.loaded.value && !store.isError.value }
        assertEquals(listOf(Sheet("a", "rent = 500", 1)), store.sheets.value)
        assertArrayEquals(old.toByteArray(), file.readBytes())
    }

    @Test
    fun aChangeBeforeAFailedReadNeverWritesTheFile() {
        file.writeText(old)
        val store = store(PlainAead(busy = true))
        store.create()
        rest()
        assertArrayEquals(old.toByteArray(), file.readBytes())
    }

    @Test
    fun aBrokenFileIsKeptBesideAndTheStoreStartsEmpty() {
        file.writeText("sheets[{")
        val earlier = File(dir, "sheets.bin.corrupt").apply { writeText("earlier") }
        val store = store()
        await("the read is over") { store.loaded.value }
        assertEquals(emptyList<Sheet>(), store.sheets.value)
        assertEquals("sheets[{", File(dir, "sheets.bin.corrupt2").readText())
        assertEquals("earlier", earlier.readText())
    }

    @Test
    fun anEmptyFileAndAWrongSealAreKeptToo() {
        file.writeText("")
        File(dir, "ledger.bin").writeText("sheets{}")
        val store = store()
        val ledger = Ledger(ledgerDataStore(dir, scope, PlainAead()), scope)
        await("both are read") { store.loaded.value && ledger.loaded.value }
        assertEquals("", File(dir, "sheets.bin.corrupt").readText())
        assertEquals("sheets{}", File(dir, "ledger.bin.corrupt").readText())
    }
}
