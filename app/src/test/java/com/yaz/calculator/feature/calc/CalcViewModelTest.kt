package com.yaz.calculator.feature.calc

import android.app.Application
import android.content.ClipData
import android.net.Uri
import android.os.Looper
import kotlinx.coroutines.launch
import androidx.compose.runtime.snapshots.Snapshot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.datastore.core.DataStore
import com.yaz.calculator.data.PlainAead
import com.yaz.calculator.data.history.Entry
import com.yaz.calculator.di.ledgerDataStore
import com.yaz.calculator.data.history.Ledger
import com.yaz.calculator.data.history.LedgerData
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.updateAndGet
import com.yaz.calculator.data.history.Stored
import com.yaz.calculator.data.settings.SettingsStore
import com.yaz.calculator.engine.CalcError
import com.yaz.calculator.engine.NumberStyle
import com.yaz.calculator.engine.Sym
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Points 10 to 12, on the view model. Run by Robolectric as its guide sets it up
 * (https://robolectric.org/getting-started/), the main looper idled by the test.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class CalcViewModelTest {

    private lateinit var ledger: Ledger
    private lateinit var vm: CalcViewModel

    @Before
    fun open() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        ledger = Ledger(ledgerDataStore(context.filesDir, scope, PlainAead()), scope)
        vm = CalcViewModel(ledger, SettingsStore(context))
        await("the ledger is read") { ledger.loaded.value }
    }

    private fun idle() {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun await(what: String, done: () -> Boolean) {
        repeat(1_000) {
            idle()
            if (done()) return
            Thread.sleep(5)
        }
        fail("never: $what")
    }

    /** Time enough for any work left to land. */
    private fun rest() = repeat(60) { idle(); Thread.sleep(5) }

    private fun keys(line: String) {
        for (c in line) when {
            c.isDigit() -> vm.digit(c)
            c == Sym.POINT -> vm.point()
            c in Sym.BINARY -> vm.operator(c)
            c == '(' -> vm.piece("(")
            else -> vm.suffix(c)
        }
    }

    private fun result(line: String): String {
        keys(line)
        vm.equals()
        await("a result for $line") { vm.evaluated }
        return vm.text.text.toString()
    }

    private fun shown() = vm.text.text.toString()

    /** As Display's InputTransformation for a hardware keyboard or a paste. */
    private fun keyboard(put: String) = vm.text.edit {
        replace(selection.min, selection.max, put)
        val inserted = cleanIn(this, NumberStyle.of(Locale.US, true))!!
        vm.cancelIfEvaluating()
        vm.switchToInput(inserted.firstOrNull(), this, inserted)
    }

    @Test
    fun aNegativeResultGoesOnAsOneValue() {
        assertEquals("−3", result("0−3"))
        vm.suffix(Sym.SQUARE)
        assertEquals("(−3)²", shown())
        vm.equals()
        await("9") { vm.evaluated }
        assertEquals("9", shown())
    }

    @Test
    fun aNegativeResultThenPowerFactorialOrPlus() {
        result("0−3")
        vm.operator(Sym.POWER)
        assertEquals("(−3)^", shown())
        vm.clear()
        result("0−3")
        vm.operator(Sym.PLUS)
        assertEquals("−3+", shown())
        vm.clear()
        result("0−3")
        vm.piece("!")
        assertEquals("(−3)!", shown())
    }

    @Test
    fun theKeyboardAfterAResult() {
        result("1+2")
        keyboard("5")
        assertEquals("5", shown())
        vm.clear()
        result("1+2")
        keyboard("+")
        assertEquals("3+", shown())
        vm.clear()
        result("0−3")
        keyboard("²")
        assertEquals("(−3)²", shown())
        vm.clear()
        result("1+2")
        keyboard("(")
        assertEquals("(", shown())
    }

    @Test
    fun backspaceFromTheKeyboardEditsTheResultAndAnEditClearsTheError() {
        result("6×2")
        vm.text.edit {
            replace(length - 1, length, "")
            vm.switchToInput(cleanIn(this, NumberStyle.of(Locale.US, true))!!.firstOrNull(), this, "")
        }
        assertEquals(false, vm.evaluated)
        assertEquals("1", shown())
        vm.clear()
        keys("1÷0")
        vm.equals()
        await("an error") { vm.error != null }
        keyboard("1")
        assertNull(vm.error)
    }

    /**
     * Presses [keys] with every thread of Dispatchers.Default held, so the work of equals cannot have run before the
     * next key. Its tasks held on a barrier are
     * https://raw.githubusercontent.com/Kotlin/kotlinx.coroutines/master/kotlinx-coroutines-core/jvm/test/scheduling/BlockingCoroutineDispatcherTest.kt#testNoCpuStarvation
     */
    private fun beforeAnyWork(keys: () -> Unit) = runBlocking {
        val tasksNum = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val started = CountDownLatch(tasksNum)
        val barrier = CountDownLatch(1)
        val tasks = (1..tasksNum).map { launch(Dispatchers.Default) { started.countDown(); barrier.await() } }
        try {
            assertTrue("every thread is held", started.await(30, TimeUnit.SECONDS))
            keys()
            tasks.forEach { require(it.isActive) }
        } finally {
            barrier.countDown()
            tasks.joinAll()
        }
    }

    @Test
    fun anyKeyStopsTheWorkOfEquals() {
        keys("1+2")
        beforeAnyWork {
            vm.equals()
            // Pressed again while it runs: nothing.
            assertEquals(Feel.REJECT, vm.equals())
            vm.digit('9')
        }
        rest()
        assertEquals("1+29", shown())
        assertEquals(false, vm.evaluated)
        assertEquals(0, ledger.data.value.entries.size)
    }

    @Test
    fun acAndAPasteStopItToo() {
        keys("1+2")
        beforeAnyWork {
            vm.equals()
            vm.clear()
        }
        rest()
        assertEquals("", shown())
        keys("1+2")
        beforeAnyWork {
            vm.equals()
            keyboard("7")
        }
        rest()
        assertEquals("1+27", shown())
        assertEquals(false, vm.evaluated)
    }

    @Test
    fun equalsOnALoneNumberDoesNothing() {
        keys("5")
        assertEquals(Feel.REJECT, vm.equals())
        rest()
        assertEquals(false, vm.evaluated)
        assertEquals(0, ledger.data.value.entries.size)
        vm.clear()
        keys("−")
        vm.equals()
        await("the syntax error") { vm.error == CalcError.SYNTAX }
    }

    @Test
    fun anUnfinishedNameIsASyntaxError() {
        keys("2")
        keyboard("s")
        keyboard("i")
        vm.equals()
        await("the syntax error") { vm.error == CalcError.SYNTAX }
    }

    @Test
    fun aHistoryLineNeverShowsNothingForAStoredValue() {
        val c = ledger.store(Stored("√2", true))
        val entry = Entry("$c+1", "2", "2", true, 0)
        assertEquals("…+1", vm.spelled(entry.expression))
        entry.expression.filter(Sym::isRef).forEach(vm::showLater)
        assertEquals("…+1", vm.spelled(entry.expression))
        await("the stored value") { vm.spelled(entry.expression).startsWith("1.41421") }
    }

    @Test
    fun aValueTooBigToConvertIsRefused() {
        keys("10^100000")
        rest()
        assertNull(vm.live)
        vm.equals()
        await("too large") { vm.error == CalcError.TOO_LARGE }
    }

    /** Now in Android's in-memory store, its file read only once [opened] is completed. */
    // https://raw.githubusercontent.com/android/nowinandroid/main/core/datastore-test/src/main/kotlin/com/google/samples/apps/nowinandroid/core/datastore/test/InMemoryDataStore.kt#InMemoryDataStore
    private class InMemoryDataStore<T>(initialValue: T) : DataStore<T> {
        private val held = MutableStateFlow(initialValue)
        val opened = CompletableDeferred<Unit>()
        override val data = flow { opened.await(); emitAll(held) }
        override suspend fun updateData(
            transform: suspend (it: T) -> T,
        ) = held.updateAndGet { transform(it) }
    }

    // https://raw.githubusercontent.com/android/nowinandroid/main/core/datastore-test/src/main/kotlin/com/google/samples/apps/nowinandroid/core/datastore/test/InMemoryDataStore.kt#InMemoryDataStore
    private fun slow(kept: String): InMemoryDataStore<LedgerData> {
        val data = InMemoryDataStore(LedgerData(expression = kept))
        ledger = Ledger(data, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        vm = CalcViewModel(ledger, SettingsStore(ApplicationProvider.getApplicationContext<Application>()))
        return data
    }

    // https://robolectric.org/getting-started/
    @Test
    fun whatIsTypedBeforeTheLedgerIsReadIsKept() {
        val data = slow("99")
        keys("12")
        data.opened.complete(Unit)
        await("the ledger is read") { ledger.loaded.value }
        rest()
        assertEquals("12", shown())
        assertEquals("12", ledger.data.value.expression)
    }

    // https://robolectric.org/getting-started/
    @Test
    fun theKeptExpressionComesBackInAnEmptyField() {
        slow("99").opened.complete(Unit)
        await("the expression") { shown() == "99" }
    }

    // https://robolectric.org/getting-started/
    @Test
    fun equalsAndStoringWaitForTheLedger() {
        slow("")
        keys("1+2")
        assertEquals(Feel.REJECT, vm.equals())
        assertEquals(Feel.REJECT, vm.memoryStore())
        assertEquals(Feel.REJECT, vm.memoryAdd())
        assertEquals(Feel.REJECT, vm.takeResult(Entry("1+1", "2", "2", true, 0)))
        assertEquals("1+2", shown())
    }

    // https://robolectric.org/getting-started/
    @Test
    fun deleteAfterEqualsGoesBackToTheExpression() {
        result("12+34")
        vm.backspace()
        assertEquals("12+3", shown())
        assertEquals(false, vm.evaluated)
        assertNull(vm.previous)
    }

    private val comma = NumberStyle.of(Locale.GERMANY, true)

    // https://robolectric.org/getting-started/
    private fun copied(entry: Entry? = null): ClipData {
        var clip: ClipData? = null
        CoroutineScope(Dispatchers.Main.immediate).launch { clip = vm.copyContent(comma, entry) }
        await("the clip") { clip != null }
        return clip!!
    }

    // https://robolectric.org/getting-started/
    @Test
    fun aCopyHasNoGroupingMarkAndEveryDigitWhenThatIsExact() {
        result("1234×1000")
        assertEquals("1234000", copied().getItemAt(0).text.toString())
        vm.clear()
        // 2⁻³⁰ ends, past what the line holds: all of it is copied.
        result("1÷2^30")
        assertEquals("0,000000000931322574615478515625", copied().getItemAt(0).text.toString())
    }

    // https://robolectric.org/getting-started/
    @Test
    fun ourOwnCopyIsPastedBackAsTheExactValue() {
        val c = result("1÷3")
        val clip = copied()
        assertEquals(true, clip.getItemAt(0).text.startsWith("0,333"))
        val uri = clip.getItemAt(0).uri
        assertEquals(c, vm.isLastSaved(uri, comma))
        assertNull(vm.isLastSaved(Uri.parse("tag:com.example,2026:1"), comma))
        vm.clear()
        keys("2")
        keyboard(vm.isLastSaved(uri, comma)!!)
        assertEquals("2×$c", shown())
    }

    // https://robolectric.org/getting-started/
    @Test
    fun aHistoryLineIsCopiedAndKeptInTheMemory() {
        assertEquals("1234,5", copied(Entry("2469÷2", "1234.5", "1234.5", true, 0)).getItemAt(0).text.toString())
        assertEquals(Feel.DONE, vm.memoryStore("1234.5", true))
        assertEquals("1234.5", ledger.data.value.stored[vm.memory!!.single().code]!!.source)
    }

    // https://robolectric.org/getting-started/
    @Test
    fun moreTimeIsOfferedOnceUnderACalculationTooLarge() {
        keys("10^100000")
        vm.equals()
        await("too large") { vm.error == CalcError.TOO_LARGE }
        assertEquals(true, vm.offersMoreTime)
        assertEquals(Feel.DONE, vm.setLongTimeout())
        await("the result") { vm.evaluated }
        vm.clear()
        keys("10^300000")
        vm.equals()
        await("too large") { vm.error == CalcError.TOO_LARGE }
        vm.setLongTimeout()
        await("too large again") { vm.error == CalcError.TOO_LARGE && !vm.offersMoreTime }
    }

    // https://robolectric.org/getting-started/
    @Test
    fun noMoreTimeForAnErrorOfDomain() {
        keys("1÷0")
        vm.equals()
        await("an error") { vm.error != null }
        assertEquals(false, vm.offersMoreTime)
    }

    // https://robolectric.org/getting-started/
    @Test
    fun aPasteHoldingInvisibleCharactersIsReadWithoutThem() {
        keyboard("\uFEFF1\u200B2\u200E+\u2066\u202A3\u2060\u2069")
        assertEquals("12+3", shown())
    }
}
