package com.yaz.calculator.feature.calc

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.text.TextRange
import com.yaz.calculator.engine.Sym

/** What a key press did, for its feel under the finger. */
enum class Feel { TICK, DONE, REJECT }

/**
 * Typing an expression with keys, where the cursor is, as Google's and
 * Apple's calculators do: a second operator replaces the first (except a
 * minus for a negative number), one point per number, one key for both
 * parentheses, a function deleted whole. Used by the calculator and the
 * converter alike.
 */
class Typing(val text: TextFieldState) {

    fun digit(d: Char): Feel {
        add(d.toString())
        return Feel.TICK
    }

    /** A constant piece: after a stored value, and before one, the multiplication is written. */
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_ExactCalculator/lineage-24.0/src/com/android/calculator2/CalculatorExpr.java#add
    // not ported: binary (in app/src/main/java/com/yaz/calculator/feature/calc/Typing.kt#operator)
    private fun add(id: String) {
        val lastTok = before().lastOrNull()
        val nextTok = text.text.getOrNull(text.selection.max)
        val opMul = if (lastTok != null && Sym.isRef(lastTok)) Sym.TIMES.toString() else ""
        val after = if (nextTok != null && Sym.isRef(nextTok)) Sym.TIMES.toString() else ""
        insert(opMul + id + after, back = after.length)
    }

    /** Whether what is before the cursor ends with a number or a stored value. */
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_ExactCalculator/lineage-24.0/src/com/android/calculator2/CalculatorExpr.java#hasTrailingConstant
    // not ported: const_pi, const_e (platform: implicit multiplication reads)
    private fun hasTrailingConstant(): Boolean {
        val t = before().lastOrNull() ?: return false
        return t.isDigit() || t == Sym.POINT || Sym.isRef(t)
    }

    /** A value taken from the history or the memory. */
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_ExactCalculator/lineage-24.0/src/com/android/calculator2/CalculatorExpr.java#append
    fun append(expr2: String): Feel {
        val s = before()
        val s2 = text.text.substring(text.selection.max)
        // A negative result is one value among others: in parentheses.
        // In an empty field too, so that x² squares it: (−3)² is 9.
        val first = if (expr2.startsWith(Sym.MINUS)) "${Sym.OPEN}$expr2${Sym.CLOSE}" else expr2
        // Two constants side by side would read as one number: an explicit multiplication.
        val opMul = if (hasTrailingConstant()) Sym.TIMES.toString() else ""
        val last = s2.firstOrNull()
        val after = if (last != null && (last.isDigit() || Sym.isRef(last))) Sym.TIMES.toString() else ""
        insert(opMul + first + after, back = after.length)
        return Feel.TICK
    }

    fun point(): Feel {
        val before = before()
        var i = before.length
        while (i > 0 && before[i - 1].isDigit()) i--
        if (i > 0 && (before[i - 1] == Sym.POINT || before[i - 1] == Sym.EXP)) return Feel.REJECT
        add(if (before.isEmpty() || !before.last().isDigit()) "0." else ".")
        return Feel.TICK
    }

    fun operator(op: Char): Feel {
        if (!text.selection.collapsed) { insert(op.toString()); return Feel.TICK }
        val before = before()
        if (op != Sym.MINUS) {
            // As CalculatorExpr.add: nothing but a minus after a prefix, the trailing operators replaced.
            val kept = before.dropLastWhile { it in Sym.BINARY }
            if (kept.isEmpty() || kept.last() == Sym.OPEN || kept.last() == Sym.SQRT || kept.last() == Sym.ARG ||
                Sym.FUNCTIONS.any { kept.endsWith(it) }
            ) return Feel.REJECT
            replaceBefore(before.length - kept.length, op.toString())
            return Feel.TICK
        }
        val last = before.lastOrNull()
        val afterStrong = before.length >= 2 && before[before.length - 2] in STRONG
        when {
            last == null || last !in Sym.BINARY || last in STRONG -> insert(op.toString())
            last == Sym.MINUS && afterStrong -> replaceBefore(2, op.toString())
            else -> replaceBefore(1, op.toString())
        }
        return Feel.TICK
    }

    /** ! % ² and ): only after a value. */
    fun suffix(c: Char): Feel {
        val before = before()
        if (before.isEmpty() || !endsValue(before.last())) return Feel.REJECT
        if (c == Sym.CLOSE && opened(before) <= 0) return Feel.REJECT
        insert(c.toString())
        return Feel.TICK
    }

    /** Whether the parenthesis key closes one here (a value ends inside an open one). */
    fun closes(): Boolean {
        val before = before()
        return opened(before) > 0 && before.isNotEmpty() && endsValue(before.last())
    }

    fun parenthesis(): Feel {
        insert(if (closes()) Sym.CLOSE.toString() else Sym.OPEN.toString())
        return Feel.TICK
    }

    fun piece(piece: String): Feel {
        // 10^ after a number or a stored value multiplies it.
        val times = if (piece.firstOrNull()?.isDigit() == true && hasTrailingConstant()) Sym.TIMES.toString() else ""
        insert(times + piece)
        return Feel.TICK
    }

    fun backspace(): Feel {
        val selection = text.selection
        if (!selection.collapsed) {
            text.edit { replace(selection.min, selection.max, "") }
            return Feel.TICK
        }
        val before = before()
        if (before.isEmpty()) return Feel.REJECT
        val cut = Sym.FUNCTIONS.firstOrNull { before.endsWith(it) }?.length ?: 1
        text.edit { replace(selection.min - cut, selection.min, "") }
        return Feel.TICK
    }

    fun clear() = text.setTextAndPlaceCursorAtEnd("")

    fun insert(piece: String, back: Int = 0) {
        if (text.text.length + piece.length > MAX_LENGTH) return
        val at = text.selection
        text.edit {
            replace(at.min, at.max, piece)
            selection = TextRange(at.min + piece.length - back)
        }
    }

    private fun replaceBefore(count: Int, piece: String) {
        val at = text.selection.min
        text.edit {
            replace(at - count, at, piece)
            selection = TextRange(at - count + piece.length)
        }
    }

    private fun before(): String = text.text.substring(0, text.selection.min)

    private fun opened(before: String) =
        before.count { it == Sym.OPEN } - before.count { it == Sym.CLOSE }

    companion object {
        private val STRONG = setOf(Sym.TIMES, Sym.DIVIDE, Sym.POWER)
        const val MAX_LENGTH = 1_000

        fun endsValue(c: Char) = c.isDigit() || c == Sym.CLOSE || c == Sym.PI || c == Sym.E || c == 'x' ||
            c == Sym.FACT || c == Sym.PERCENT || c == Sym.SQUARE || Sym.isRef(c)
    }
}
