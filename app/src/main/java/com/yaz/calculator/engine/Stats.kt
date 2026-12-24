package com.yaz.calculator.engine

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt
import org.hipparchus.linear.MatrixUtils
import org.hipparchus.linear.QRDecomposition

/** 1-Var Stats, as the TI's STAT CALC menu gives them. */
data class OneVar(
    val n: Double, val mean: Double, val sum: Double, val sumSquares: Double,
    val sigma: Double, val s: Double, val min: Double, val q1: Double, val median: Double, val q3: Double, val max: Double
)

enum class RegKind { LIN, QUAD, EXP, LN, PWR }

/**
 * A regression: its coefficients, how well it fits ([r] for the linear
 * ones, [r2] always) and its equation in the app's form, ready for Y=.
 */
data class Regression(val kind: RegKind, val coefficients: List<Double>, val r: Double?, val r2: Double, val equation: String, val shown: String)

object Stats {

    /**
     * [values] with their [counts] (1 each when null). Quartiles as the French
     * lycée defines them when [french] (Q1: the smallest value with at least a
     * quarter of the data at or below it), else as the TI does (medians of the
     * halves, the middle value left out). Worked out on the counts, whatever
     * their size; none when they add up past 2^53, where a Double skips numbers.
     */
    fun oneVar(values: List<Double>, counts: List<Double>?, french: Boolean): OneVar? {
        if (values.isEmpty()) return null
        val w = counts ?: List(values.size) { 1.0 }
        if (w.size != values.size || w.any { it < 0 || it != Math.rint(it) || it > MAX_EXACT }) return null
        // A value counted 0 times is not in the data.
        val data = values.zip(w).filter { (_, c) -> c > 0 }.sortedBy { (v, _) -> v }
        if (data.isEmpty()) return null
        val sorted = data.map { it.first }
        val weights = data.map { it.second }
        val cumFreq = getCumFreq(weights) ?: return null
        val size = cumFreq.last()
        val n = size.toDouble()
        val sum = data.sumOf { (v, c) -> c * v }
        val sumSq = data.sumOf { (v, c) -> c * (v * v) }
        val mean = sum / n
        val variance = evaluate(sorted, weights, mean, isBiasCorrected = false).coerceAtLeast(0.0)
        val s = if (size > 1) sqrt(evaluate(sorted, weights, mean, isBiasCorrected = true).coerceAtLeast(0.0)) else Double.NaN
        // The value of a rank, from 1: the first one whose running total reaches it.
        fun at(rank: Long) = sorted[cumFreq.indexOfFirst { it >= rank }]
        // The median of [count] ranks after the first [before].
        fun median(before: Long, count: Long): Double {
            val m = before + count / 2
            return if (count % 2 == 1L) at(m + 1) else (at(m) + at(m + 1)) / 2
        }
        val (q1, q3) = if (french) {
            at((size + 3) / 4) to at((3 * size + 3) / 4)
        } else {
            val half = size / 2
            if (half == 0L) sorted.first() to sorted.last() else median(0, half) to median(size - half, half)
        }
        return OneVar(n, mean, sum, sumSq, sqrt(variance), s, sorted.first(), q1, median(0, size), q3, sorted.last())
    }

    /** The largest whole number a Double holds with every one below it: 2^53. */
    private const val MAX_EXACT = 9_007_199_254_740_992L

    /** The running total of [weights], one for each value in order; null past [MAX_EXACT]. */
    // https://raw.githubusercontent.com/Hipparchus-Math/hipparchus/main/hipparchus-stat/src/main/java/org/hipparchus/stat/Frequency.java#getCumFreq
    private fun getCumFreq(weights: List<Double>): List<Long>? {
        var sumFreq = 0L
        return weights.map { count ->
            sumFreq += count.toLong()
            if (sumFreq > MAX_EXACT) return null
            sumFreq
        }
    }

    /** The variance of [values] by their [weights] around [mean], over the whole weight, or one less when [isBiasCorrected]. */
    // https://raw.githubusercontent.com/Hipparchus-Math/hipparchus/main/hipparchus-stat/src/main/java/org/hipparchus/stat/descriptive/moment/Variance.java#evaluate
    private fun evaluate(values: List<Double>, weights: List<Double>, mean: Double, isBiasCorrected: Boolean): Double {
        if (values.size == 1) return 0.0
        var accum = 0.0
        var accum2 = 0.0
        for (i in values.indices) {
            val dev = values[i] - mean
            accum += weights[i] * (dev * dev)
            accum2 += weights[i] * dev
        }
        val sumWts = weights.sum()
        return if (isBiasCorrected) (accum - (accum2 * accum2 / sumWts)) / (sumWts - 1.0) else (accum - (accum2 * accum2 / sumWts)) / sumWts
    }

    /** The TI's LinReg (ax + b), QuadReg, ExpReg (a·bˣ), LnReg (a + b·ln x), PwrReg (a·xᵇ). */
    fun regression(kind: RegKind, xs: List<Double>, ys: List<Double>): Regression? {
        if (xs.size != ys.size || xs.size < if (kind == RegKind.QUAD) 3 else 2) return null
        return when (kind) {
            RegKind.LIN -> linear(xs, ys)?.let { (a, b, r) ->
                Regression(kind, listOf(a, b), r, r * r, "${num(a)}x${signed(b)}", "y = ${show(a)}x ${plus(b)}")
            }
            RegKind.QUAD -> {
                val m = MatrixUtils.createRealMatrix(xs.size, 3)
                xs.forEachIndexed { i, x -> m.setRow(i, doubleArrayOf(x * x, x, 1.0)) }
                val c = runCatching { QRDecomposition(m).solver.solve(MatrixUtils.createRealVector(ys.toDoubleArray())).toArray() }.getOrNull() ?: return null
                val fit = xs.map { c[0] * it * it + c[1] * it + c[2] }
                Regression(kind, c.toList(), null, r2(ys, fit), "${num(c[0])}x²${signed(c[1])}x${signed(c[2])}", "y = ${show(c[0])}x² ${plus(c[1])}x ${plus(c[2])}")
            }
            RegKind.EXP -> {
                if (ys.any { it <= 0 }) return null
                linear(xs, ys.map(::ln))?.let { (slope, icpt, r) ->
                    val a = exp(icpt); val b = exp(slope)
                    Regression(kind, listOf(a, b), r, r * r, "${num(a)}×${num(b)}^x", "y = ${show(a)} × ${show(b)}ˣ")
                }
            }
            RegKind.LN -> {
                if (xs.any { it <= 0 }) return null
                linear(xs.map(::ln), ys)?.let { (b, a, r) ->
                    Regression(kind, listOf(a, b), r, r * r, "${num(a)}${signed(b)}ln(x)", "y = ${show(a)} ${plus(b)} ln x")
                }
            }
            RegKind.PWR -> {
                if (xs.any { it <= 0 } || ys.any { it <= 0 }) return null
                linear(xs.map(::ln), ys.map(::ln))?.let { (b, icpt, r) ->
                    val a = exp(icpt)
                    Regression(kind, listOf(a, b), r, r * r, "${num(a)}x^${num(b)}", "y = ${show(a)} × x^${show(b)}")
                }
            }
        }
    }

    /** Least squares y = a·x + b, and the correlation coefficient r. */
    private fun linear(xs: List<Double>, ys: List<Double>): Triple<Double, Double, Double>? {
        val n = xs.size.toDouble()
        val mx = xs.average(); val my = ys.average()
        val sxx = xs.sumOf { (it - mx) * (it - mx) }
        val syy = ys.sumOf { (it - my) * (it - my) }
        val sxy = xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) }
        if (sxx == 0.0 || n < 2) return null
        val a = sxy / sxx
        val r = if (syy == 0.0) 1.0 else sxy / sqrt(sxx * syy)
        return Triple(a, my - a * mx, r)
    }

    private fun r2(ys: List<Double>, fit: List<Double>): Double {
        val my = ys.average()
        val tot = ys.sumOf { (it - my) * (it - my) }
        val res = ys.indices.sumOf { (ys[it] - fit[it]) * (ys[it] - fit[it]) }
        return if (tot == 0.0) 1.0 else 1 - res / tot
    }

    /** A coefficient in the app's form for Y= (10 significant digits, − sign). */
    private fun num(v: Double): String =
        if (!v.isFinite() || v != 0.0 && (abs(v) >= 1e15 || abs(v) < 1e-9)) com.yaz.calculator.engine.programs.Solve.show(v) else java.math.BigDecimal(v).round(java.math.MathContext(10)).stripTrailingZeros().toPlainString().replace('-', Sym.MINUS)

    private fun signed(v: Double) = if (v < 0) "${Sym.MINUS}${num(abs(v))}" else "+${num(v)}"

    /** 6 digits; a value that overflowed ("—") or is far from 1 takes a power of ten as the programs write it (Solve.show), never hundreds of digits. */
    fun show(v: Double): String =
        if (!v.isFinite() || v != 0.0 && (abs(v) >= 1e9 || abs(v) < 1e-4)) com.yaz.calculator.engine.programs.Solve.show(v)
        else java.math.BigDecimal(v).round(java.math.MathContext(6)).stripTrailingZeros().toPlainString().replace('-', '−')
    private fun plus(v: Double) = if (v < 0) "− ${show(abs(v))}" else "+ ${show(v)}"
}
