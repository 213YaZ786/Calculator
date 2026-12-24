package com.yaz.calculator.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class StatsTest {

    @Test
    fun oneVar() {
        val d = listOf(2.0, 4.0, 4.0, 4.0, 5.0, 5.0, 7.0, 9.0)
        val s = Stats.oneVar(d, null, french = false)!!
        assertEquals(5.0, s.mean, 1e-12)
        assertEquals(2.0, s.sigma, 1e-12)
        assertEquals(4.5, s.median, 1e-12)
        assertEquals(4.0, s.q1, 1e-12)
        assertEquals(6.0, s.q3, 1e-12)
        // The French definition: Q3 is a value of the series.
        val f = Stats.oneVar(d, null, french = true)!!
        assertEquals(4.0, f.q1, 1e-12)
        assertEquals(5.0, f.q3, 1e-12)
        // Counts in L2.
        val c = Stats.oneVar(listOf(1.0, 2.0), listOf(3.0, 1.0), french = false)!!
        assertEquals(4.0, c.n, 0.0)
        assertEquals(1.25, c.mean, 1e-12)
    }

    // The same data by counts and written out, as Hipparchus compares its weighted variance with the plain one.
    // https://raw.githubusercontent.com/Hipparchus-Math/hipparchus/main/hipparchus-stat/src/test/java/org/hipparchus/stat/descriptive/moment/VarianceTest.java#testWeightedVariance
    @Test
    fun countsAreTheDataWrittenOut() {
        val random = java.util.Random(213)
        repeat(2_000) { round ->
            val values = List(1 + random.nextInt(7)) { random.nextInt(41) / 4.0 - 5 }
            val counts = List(values.size) { random.nextInt(6).toDouble() }
            val data = values.zip(counts).flatMap { (v, c) -> List(c.toInt()) { v } }
            listOf(true, false).forEach { french ->
                val byCounts = Stats.oneVar(values, counts, french)
                val name = "round $round, $values by $counts"
                if (data.isEmpty()) assertEquals(name, null, byCounts)
                else {
                    val expected = writtenOut(data.sorted(), french)
                    same(name, expected, byCounts!!)
                    same(name, expected, Stats.oneVar(data, null, french)!!)
                }
            }
        }
    }

    // The statistics as they were worked out on the whole list, each value as many times as its count.
    // https://raw.githubusercontent.com/213YaZ786/Calculator/main/app/src/main/java/com/yaz/calculator/engine/Stats.kt#oneVar
    private fun writtenOut(data: List<Double>, french: Boolean): OneVar {
        fun median(sorted: List<Double>): Double {
            val m = sorted.size / 2
            return if (sorted.size % 2 == 1) sorted[m] else (sorted[m - 1] + sorted[m]) / 2
        }
        val n = data.size.toDouble()
        val mean = data.sum() / n
        val squares = data.sumOf { (it - mean) * (it - mean) }
        val half = data.size / 2
        val lower = data.subList(0, half)
        val upper = data.subList(if (data.size % 2 == 0) half else half + 1, data.size)
        val (q1, q3) = if (french) data[Math.ceil(n / 4).toInt() - 1] to data[Math.ceil(3 * n / 4).toInt() - 1]
        else (if (lower.isEmpty()) data.first() else median(lower)) to (if (upper.isEmpty()) data.last() else median(upper))
        return OneVar(
            n, mean, data.sum(), data.sumOf { it * it }, Math.sqrt(squares / n), if (data.size > 1) Math.sqrt(squares / (n - 1)) else Double.NaN,
            data.first(), q1, median(data), q3, data.last()
        )
    }

    private fun same(name: String, expected: OneVar, found: OneVar) {
        fun all(s: OneVar) = listOf(s.n, s.mean, s.sum, s.sumSquares, s.sigma, s.s, s.min, s.q1, s.median, s.q3, s.max)
        all(expected).zip(all(found)).forEachIndexed { i, (e, f) -> assertEquals("$name, $i", e, f, 1e-9) }
    }

    @Test
    fun aCountHasNoSizeThatMatters() {
        val values = listOf(3.0, 1.0, 2.0)
        for (count in listOf(5_000_000.0, 1e15)) listOf(true, false).forEach { french ->
            val s = Stats.oneVar(values, List(3) { count }, french)!!
            assertEquals(3 * count, s.n, 0.0)
            assertEquals(6 * count, s.sum, 0.0)
            assertEquals(14 * count, s.sumSquares, 0.0)
            assertEquals(2.0, s.mean, 0.0)
            assertEquals(Math.sqrt(2.0 / 3), s.sigma, 1e-12)
            assertEquals(Math.sqrt(2 * count / (3 * count - 1)), s.s, 1e-12)
            assertEquals(listOf(1.0, 1.0, 2.0, 3.0, 3.0), listOf(s.min, s.q1, s.median, s.q3, s.max))
        }
        // Past 2^53 a total is no longer exact: no result.
        val exact = 9_007_199_254_740_992.0
        assertEquals(exact, Stats.oneVar(listOf(1.0), listOf(exact), true)!!.n, 0.0)
        assertEquals(null, Stats.oneVar(listOf(1.0, 2.0), listOf(exact, 1.0), true))
        assertEquals(null, Stats.oneVar(listOf(1.0), listOf(1e300), true))
        assertEquals(null, Stats.oneVar(listOf(1.0), listOf(Double.POSITIVE_INFINITY), true))
        // A value counted 0 times is not there.
        assertEquals(2.0, Stats.oneVar(listOf(-9.0, 2.0, 9.0), listOf(0.0, 3.0, 0.0), false)!!.min, 0.0)
        assertEquals(2.0, Stats.oneVar(listOf(-9.0, 2.0, 9.0), listOf(0.0, 3.0, 0.0), false)!!.max, 0.0)
    }

    @Test
    fun regressions() {
        val xs = listOf(1.0, 2.0, 3.0, 4.0)
        val lin = Stats.regression(RegKind.LIN, xs, listOf(3.0, 5.0, 7.0, 9.0))!!
        assertEquals(2.0, lin.coefficients[0], 1e-12)
        assertEquals(1.0, lin.coefficients[1], 1e-12)
        assertEquals(1.0, lin.r!!, 1e-12)
        val quad = Stats.regression(RegKind.QUAD, xs, listOf(1.0, 4.0, 9.0, 16.0))!!
        assertEquals(1.0, quad.coefficients[0], 1e-9)
        val e = Stats.regression(RegKind.EXP, xs, listOf(2.0, 4.0, 8.0, 16.0))!!
        assertEquals(1.0, e.coefficients[0], 1e-9)
        assertEquals(2.0, e.coefficients[1], 1e-9)
        // The equation goes to Y= and draws.
        val curve = Curve.of(e.equation, false)
        assertNotNull(curve)
        assertEquals(32.0, curve!!(5.0), 1e-6)
        assertEquals(11.0, Curve.of(lin.equation, false)!!(5.0), 1e-9)
    }
}
