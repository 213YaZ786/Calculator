package com.yaz.calculator.engine

import com.hp.creals.CR
import java.time.DateTimeException
import kotlinx.coroutines.CancellationException

/** A line's value in a sheet, what it counts (a unit, a currency) and whether it is a total of the lines above it. */
data class LineValue(
    val value: UnifiedReal,
    val total: Boolean,
    val measure: Measure? = null,
    val moment: Moment? = null,
    /** "y = x² − 3": the curve to draw, and the line as written for its legend. */
    val curve: Curve? = null,
    val legend: String? = null,
    /** An egg: "Euler" for e^(iπ) + 1, "Mandelbrot" for z² + c. */
    val egg: String? = null
)

/**
 * A sheet: lines of words and numbers, each worked out on its own, as in a
 * notebook. "rent = 800" names a value for the lines below; "Food: 320.50"
 * keeps its label; words around a number are left out; "total" adds up the
 * lines since the last empty line or # heading; "ans" is the line above.
 * Units and currencies go along (UnitCalc): "12 km + 300 m in mi", "rent × 12".
 */
class SheetEval(
    private val style: NumberStyle,
    rates: Map<String, String>? = null,
    private val dates: DateCalc = DateCalc()
) {

    private val units = UnitCalc(rates)

    /** Set by [evaluate] when a line converts currencies and no rates are kept yet. */
    var needsRates = false
        private set

    /** One value per line of [text], null where a line has none. Runs on the caller's thread. */
    fun evaluate(text: String, degrees: Boolean): List<LineValue?> {
        val variables = HashMap<String, UnifiedReal>()
        val calc = Calc(variable = { name ->
            variables[name.lowercase()] ?: when (name.lowercase()) {
                "pi" -> UnifiedReal.PI
                else -> null
            }
        })
        val measured = HashMap<String, Quantity>()
        val out = ArrayList<LineValue?>()
        var group = ArrayList<Quantity>()
        var previous: Quantity? = null
        needsRates = false
        for (raw in text.split('\n')) {
            if (Thread.interrupted()) throw com.hp.creals.CR.AbortedException()
            val line = raw.substringBefore("//").trim()
            if (line.isEmpty() || line.startsWith("#")) {
                group = ArrayList()
                out += null
                continue
            }
            var body = line.removeSuffix("=").trim()
            var name: String? = null
            ASSIGNMENT.matchEntire(body)?.let { m ->
                name = m.groupValues[1]
                body = m.groupValues[2].trim()
            } ?: LABEL.matchEntire(body)?.let { m ->
                val label = m.groupValues[1].trim()
                body = if (label.lowercase() in TOTAL && m.groupValues[2].isBlank()) label else m.groupValues[2].trim()
            }
            // Euler's identity and the Mandelbrot set's recurrence (the maths expertes programme).
            val compact = line.removeSuffix("=").replace(" ", "").replace("**", "^").replace("−", "-").replace("·", "").replace("*", "").lowercase()
            if (compact in EULER) { out += LineValue(UnifiedReal.ZERO, total = false, egg = "Euler"); continue }
            if (compact in MANDELBROT) { out += LineValue(UnifiedReal.ZERO, total = false, egg = "Mandelbrot"); continue }
            // y = x² − 3, f(x) = 2x + 1: a curve to draw (Apple Math Notes), when x is not a name above.
            val plotted = FUNCTION_LINE.matchEntire(line.removeSuffix("=").trim())?.groupValues?.get(1)
                ?: body.takeIf { name?.lowercase() == "y" }
            if (plotted != null && "x" !in variables && "x" !in measured) {
                val curve = Curve.of(prepare(plotted), degrees) { n -> variables[n.lowercase()]?.let { runCatching { it.crValue().toDouble() }.getOrNull() } }
                if (curve != null) {
                    out += LineValue(UnifiedReal.ZERO, total = false, curve = curve, legend = line.removeSuffix("=").trim())
                    continue
                }
            }
            // The great question of life, the universe and everything (Google Search's egg).
            if (asksTheQuestion(body)) {
                out += LineValue(UnifiedReal(42), total = false)
                continue
            }
            // Dates and the clock: "today + 90 days", "14:30 + 2h45".
            dates.evaluate(body)?.let { moment ->
                out += LineValue(UnifiedReal.ZERO, total = false, moment = moment)
                continue
            }
            val word = body.lowercase()
            val value: Quantity? = when {
                word in TOTAL -> valueOrNull { units.sum(group) }?.let(::settle)
                word in PREVIOUS -> previous
                else -> {
                    variables.remove("ans")
                    measured.remove("ans")
                    previous?.let { p -> if (p.measure != null) measured["ans"] = p else variables["ans"] = p.value }
                    if (previous == null) variables["ans"] = UnifiedReal.ZERO
                    worth(calc, body, degrees) { measured[it.lowercase()] }
                }
            }
            val total = word in TOTAL
            if (value != null) {
                name?.let {
                    val key = it.lowercase()
                    if (value.measure != null) { measured[key] = value; variables.remove(key) } else { variables[key] = value.value; measured.remove(key) }
                }
                if (!total) group += value
                previous = value
            }
            out += value?.let { LineValue(it.value, total, it.measure) }
        }
        return out
    }

    private fun settle(result: UnitCalc.Result): Quantity? = when (result) {
        is UnitCalc.Result.Value -> result.quantity
        UnitCalc.Result.NeedsRates -> { needsRates = true; null }
        else -> null
    }

    /** The value of [body]: with its units and currencies, else as written, else without the words around its numbers. */
    private fun worth(calc: Calc, body: String, degrees: Boolean, named: (String) -> Quantity?): Quantity? {
        val read = prepare(body)
        val withUnits = valueOrNull {
            units.evaluate(read, { expression, holders -> evaluateLoosely(calc, expression, degrees, holders) }, named)
        } ?: UnitCalc.Result.Invalid
        if (withUnits !is UnitCalc.Result.Plain) return settle(withUnits)
        return valueOrNull { Quantity(evaluateLoosely(calc, CURRENCY.replace(read, ""), degrees) { null }, null) }
    }

    /**
     * One line's [work], null when it fails by an error compute() names: the other lines keep their results. The time
     * limit (CR.AbortedException) and the coroutine's own cancellation go up, and stop them all.
     */
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_ExactCalculator/lineage-24.0/src/com/android/calculator2/Evaluator.java#doInBackground
    private fun <T> valueOrNull(work: () -> T): T? = try {
        work()
    } catch (_: CalcException) {
        null
    } catch (_: ArithmeticException) {
        // A division by zero is one of these.
        null
    } catch (_: CR.PrecisionOverflowException) {
        null
    } catch (e: CancellationException) {
        throw e
    } catch (_: IllegalStateException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: DateTimeException) {
        null
    } catch (_: IndexOutOfBoundsException) {
        null
    } catch (_: StackOverflowError) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    /** [math] as written, then, if it does not read, without the words around its numbers ("Bread 2.40"). */
    private fun evaluateLoosely(calc: Calc, math: String, degrees: Boolean, holders: (String) -> UnifiedReal?): UnifiedReal {
        val withHolders = Calc(variable = { name -> holders(name) ?: calc.variableOf(name) })
        try {
            return withHolders.evaluate(math, degrees)
        } catch (e: CalcException) {
            if (e.error != CalcError.SYNTAX) throw e
        }
        val bare = WORD.replace(math) { m ->
            val w = m.value
            if (FUNCTION_WORDS.contains(w.lowercase()) || w.startsWith(UnitCalc.HOLDER) || calc.variableOf(w) != null) w else " "
        }.trim()
        if (bare.none { it.isDigit() } && !bare.contains(UnitCalc.HOLDER) || SIDE_BY_SIDE.containsMatchIn(bare)) throw CalcException(CalcError.SYNTAX)
        return withHolders.evaluate(bare, degrees)
    }

    /** What a person types, in the app's form: 3 x 4, 2*3, 7/2, sqrt, asin; currency signs kept for UnitCalc. */
    private fun prepare(text: String): String {
        var t = style.read(text)
        t = TIMES_X.replace(t, Sym.TIMES.toString())
        for ((from, to) in NAMES) t = t.replace(Regex("\\b$from\\s*\\(", RegexOption.IGNORE_CASE), to)
        return t
    }

    /** What a person types, in the app's form, currency signs left out. */
    internal fun normalise(text: String): String = CURRENCY.replace(prepare(text), "")

    /** Life, the universe and everything, in the major languages. */
    private fun asksTheQuestion(line: String): Boolean {
        val l = line.lowercase()
        return LIFE.any { it in l } && UNIVERSE.any { it in l } && EVERYTHING.any { it in l }
    }

    companion object {
        private val LIFE = listOf("life", "vie", "vida", "leben", "vita", "leven")
        private val UNIVERSE = listOf("univers", "universo", "universum")
        private val EVERYTHING = listOf("everything", "reste", "tout", "todo", "rest", "alles", "tutto", "tudo")
        private val EULER = setOf("e^(iπ)+1", "e^(πi)+1", "exp(iπ)+1", "e^(ipi)+1", "e^(pii)+1", "exp(ipi)+1")
        private val MANDELBROT = setOf("z²+c", "z^2+c", "zₙ₊₁=zₙ²+c", "z=z²+c", "z=z^2+c", "f(z)=z²+c", "f(z)=z^2+c")
        private val FUNCTION_LINE = Regex("^\\p{L}\\s*\\(\\s*x\\s*\\)\\s*=\\s*(.+)$")
        private val ASSIGNMENT = Regex("^([\\p{L}_][\\p{L}\\p{N}_]*)\\s*=\\s*(.+)$")
        private val LABEL = Regex("^([^:=]*\\p{L}[^:=]*):\\s*(.*)$")
        private val WORD = Regex("[\\p{L}_][\\p{L}\\p{N}_]*")
        private val SIDE_BY_SIDE = Regex("[\\d.)]\\s+[\\d.(]")
        private val CURRENCY = Regex("\\p{Sc}")
        private val TIMES_X = Regex("(?<=[\\d)])\\s*[xX]\\s*(?=[\\d(.])")
        private val NAMES = listOf(
            "arcsin" to "sin⁻¹(", "arccos" to "cos⁻¹(", "arctan" to "tan⁻¹(",
            "asin" to "sin⁻¹(", "acos" to "cos⁻¹(", "atan" to "tan⁻¹(",
            "sqrt" to "√(", "sin" to "sin(", "cos" to "cos(", "tan" to "tan(",
            "ln" to "ln(", "log" to "log(", "exp" to "exp("
        )
        private val FUNCTION_WORDS = setOf("sin", "cos", "tan", "ln", "log", "exp", "e", "pi", "ans")

        /** "Total" as the major languages write it. */
        val TOTAL = setOf(
            "total", "sum", "subtotal", "somme", "sous-total", "suma", "summe", "gesamt",
            "totale", "somma", "soma", "totaal", "som", "toplam", "итого", "сумма", "المجموع", "合计", "合計"
        )
        private val PREVIOUS = setOf("ans", "prev")
    }
}
