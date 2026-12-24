package com.yaz.calculator.feature.calc

import android.app.Application
import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.calculator.data.PlainAead
import com.yaz.calculator.data.history.Entry
import com.yaz.calculator.di.ledgerDataStore
import com.yaz.calculator.data.history.Ledger
import com.yaz.calculator.data.history.Stored
import com.yaz.calculator.data.settings.SettingsStore
import com.yaz.calculator.engine.CalcError
import com.yaz.calculator.engine.NumberStyle
import com.yaz.calculator.engine.Sym
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun anyKeyStopsTheWorkOfEquals() {
        keys("1+2")
        vm.equals()
        // Pressed again while it runs: nothing.
        assertEquals(Feel.REJECT, vm.equals())
        vm.digit('9')
        rest()
        assertEquals("1+29", shown())
        assertEquals(false, vm.evaluated)
        assertEquals(0, ledger.data.value.entries.size)
    }

    @Test
    fun acAndAPasteStopItToo() {
        keys("1+2")
        vm.equals()
        vm.clear()
        rest()
        assertEquals("", shown())
        keys("1+2")
        vm.equals()
        keyboard("7")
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
}
