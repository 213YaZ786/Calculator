package com.yaz.calculator.feature.calc

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.text.TextRange
import com.yaz.calculator.engine.Calc
import com.yaz.calculator.engine.NumberStyle
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Points 10, 11 and 12, what needs no screen. JUnit 4 tests as its guide writes them
 * (https://github.com/junit-team/junit4/wiki/Getting-started).
 */
class KeyboardTest {

    private val english = NumberStyle.of(Locale.US, true)
    private val german = NumberStyle.of(Locale.GERMANY, true)
    private val french = NumberStyle.of(Locale.FRANCE, true)

    private fun field(text: String = "") = TextFieldState().apply { setTextAndPlaceCursorAtEnd(text) }

    /** As the field's InputTransformation: [put] typed or pasted at the cursor, then read. */
    private fun TextFieldState.put(put: String, style: NumberStyle = english): String? {
        var out: String? = null
        edit {
            replace(selection.min, selection.max, put)
            out = cleanIn(this, style)
        }
        return out
    }

    private fun TextFieldState.all() = text.toString()

    private fun typed(vararg keys: (Typing) -> Unit): String {
        val t = Typing(TextFieldState())
        keys.forEach { it(t) }
        return t.text.text.toString()
    }

    @Test
    fun aTakenValueNeverJoinsANumber() {
        assertEquals("12×5", typed({ it.digit('1') }, { it.digit('2') }, { it.append("5") }))
        assertEquals("12×(−5)", typed({ it.digit('1') }, { it.digit('2') }, { it.append("−5") }))
        assertEquals("2+(−5)", typed({ it.digit('2') }, { it.operator('+') }, { it.append("−5") }))
        assertEquals("\uE000×5", typed({ it.append("\uE000") }, { it.digit('5') }))
        assertEquals("\uE000×0.", typed({ it.append("\uE000") }, { it.point() }))
        val inside = Typing(field("3"))
        inside.text.edit { selection = TextRange(0) }
        inside.append("5")
        assertEquals("5×3", inside.text.text.toString())
        val before = Typing(field("\uE000"))
        before.text.edit { selection = TextRange(0) }
        before.digit('7')
        assertEquals("7×\uE000", before.text.text.toString())
    }

    @Test
    fun tenToThePowerMultipliesTheNumberBefore() {
        assertEquals("2×10^3", typed({ it.digit('2') }, { it.piece("10^") }, { it.digit('3') }))
    }

    @Test
    fun onlyAMinusAfterAPrefix() {
        assertEquals("√−", typed({ it.piece("√") }, { it.operator('−') }, { it.operator('+') }))
        assertEquals("sin(−", typed({ it.piece("sin(") }, { it.operator('−') }, { it.operator('×') }))
        assertEquals("(", typed({ it.piece("(") }, { it.operator('^') }))
        assertEquals("5+", typed({ it.digit('5') }, { it.operator('×') }, { it.operator('−') }, { it.operator('+') }))
        assertEquals("5−", typed({ it.digit('5') }, { it.operator('^') }, { it.operator('−') }, { it.operator('−') }))
    }

    @Test
    fun onlyWhatIsPutInIsRead() {
        val de = field()
        for (c in "1,5+2") de.put(c.toString(), german)
        assertEquals("1.5+2", de.all())
        val en = field("min(2,5)")
        en.put("+")
        en.put("1")
        assertEquals("min(2,5)+1", en.all())
        assertEquals("1234.5", field().apply { put("1.234,5", german) }.all())
        assertEquals("1234.5", field().apply { put("1\u202F234,5", french) }.all())
        assertEquals("1234.5", field().apply { put("1,234.5") }.all())
        assertEquals("1.5E−12", field().apply { put("1.5E−12") }.all())
        assertEquals("1.5E−12", field().apply { put("1.5E-12") }.all())
        assertEquals("12×34", field("12").apply { put("34") }.all())
    }

    @Test
    fun namesAreRead() {
        assertEquals("sin(π)", field().apply { put("sin(pi)") }.all())
        assertEquals("√(4)+sin⁻¹(1)", field().apply { put("sqrt(4)+asin(1)") }.all())
        assertEquals("cos⁻¹(tan⁻¹(exp(1", field().apply { put("arccos(arctan(exp(1") }.all())
        val typed = field()
        for (c in "sin(") typed.put(c.toString())
        assertEquals("sin(", typed.all())
        val pi = field()
        for (c in "2pi") pi.put(c.toString())
        assertEquals("2π", pi.all())
        val unfinished = field("2+")
        for (c in "si") unfinished.put(c.toString())
        assertEquals("2+si", unfinished.all())
        assertTrue(runCatching { Calc().evaluate(unfinished.all(), true) }.isFailure)
    }

    @Test
    fun aPasteThatMeansNothingIsRefusedWhole() {
        for (paste in listOf("12\$3", "5 apples", "hello", "3=")) {
            val t = field("7+")
            assertNull(paste, t.put(paste))
            assertEquals("7+", t.all())
        }
    }

    @Test
    fun lookingAtAStoredValueDoesNotWorkItOut() {
        var worked = false
        val calc = Calc(ref = { worked = true; null })
        assertTrue(calc.interesting("\uE000+1"))
        assertEquals(false, worked)
    }
}
