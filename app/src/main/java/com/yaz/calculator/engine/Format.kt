package com.yaz.calculator.engine

import com.hp.creals.Msd
import java.text.DecimalFormatSymbols
import java.util.Currency
import java.util.Locale
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max

/**
 * A value written out: [text] in the app's own form (− sign, . point, E
 * power of ten), [exact] when every digit is there, [more] when further
 * digits exist and can be asked for.
 */
data class Written(val text: String, val exact: Boolean, val more: Boolean)

/**
 * Writes exact values in a given number of characters, as ExactCalculator
 * does: digits are cut, never rounded up, so 2/3 reads 0.666…; a number too
 * long or too small for its room takes a power of ten.
 */
object Format {
    /** An amount of money as it is written: rounded to the cents its currency uses. */
    fun money(value: UnifiedReal, code: String, room: Int): Written? {
        val digits = runCatching { Currency.getInstance(code).defaultFractionDigits }.getOrDefault(2).let { if (it < 0) 4 else it }
        val half = UnifiedReal(5).divide(UnifiedReal.TEN.pow(UnifiedReal((digits + 1).toLong())))
        val rounded = if (value.signum(-200) < 0) value.subtract(half) else value.add(half)
        val text = rounded.toStringTruncated(digits).let { if (digits == 0) it.trimEnd('.') else it }.replace('-', Sym.MINUS)
        return if (text.length <= room) Written(text, exact = true, more = false) else null
    }


    /** How far below one a value is still told from zero: about a thousand decimal places. */
    private const val ZERO_BITS = 3400
    private val LOG10_2 = log10(2.0)

    /**
     * [value] in at most [room] characters. [extra] adds that many further
     * digits, beyond the room, for a result the user unfolds.
     */
    fun write(value: UnifiedReal, room: Int, extra: Int = 0): Written {
        val width = max(room, 6)
        if (value.definitelyZero()) return Written("0", exact = true, more = false)
        val m = Msd.of(value.crValue(), -ZERO_BITS)
        if (m == Int.MIN_VALUE) return Written("0", exact = false, more = true)
        val k = decimalExponent(value, m)
        val sign = if (value.crValue().get_appr(m - 4).signum() < 0) 1 else 0
        val integerDigits = if (k >= 0) k + 1 else 1
        // Plain: the integer part fits, and a small number keeps at least four digits that count.
        val plainFraction = width - sign - integerDigits - 1
        val plain = k < width - sign && (k >= 0 || plainFraction + k + 1 >= 4) && k >= -6
        if (plain) {
            val needed = value.digitsRequired()
            if (needed <= plainFraction + extra) {
                return Written(trim(value.toStringTruncated(needed)), exact = true, more = false)
            }
            val fraction = max(plainFraction, 0) + extra
            return Written(minus(value.toStringTruncated(fraction).let { if (fraction == 0) it.trimEnd('.') else it }), exact = false, more = true)
        }
        // A power of ten: d.ddd…E±k.
        val mantissa = value.divide(UnifiedReal.TEN.pow(UnifiedReal(k.toLong())))
        val suffix = "E" + if (k < 0) "${Sym.MINUS}${-k}" else "$k"
        val digits = max(width - sign - suffix.length - 2, 1) + extra
        val needed = mantissa.digitsRequired()
        return if (needed <= digits) {
            Written(trim(mantissa.toStringTruncated(needed)) + suffix, exact = true, more = false)
        } else {
            Written(minus(mantissa.toStringTruncated(digits)) + suffix, exact = false, more = true)
        }
    }

    /** The power of ten of [value]'s first digit, from its first bit [m], checked on the digits themselves. */
    private fun decimalExponent(value: UnifiedReal, m: Int): Int {
        var k = floor((m - 1) * LOG10_2).toInt()
        repeat(4) {
            val scaled = value.divide(UnifiedReal.TEN.pow(UnifiedReal(k.toLong())))
            val whole = scaled.toStringTruncated(2).trimStart('-').substringBefore('.')
            when {
                whole.length >= 2 -> k++
                whole == "0" -> k--
                else -> return k
            }
        }
        return k
    }

    /** An exact value without the zeros it does not need. */
    private fun trim(text: String): String {
        var t = text
        if (t.contains('.')) t = t.trimEnd('0').trimEnd('.')
        return minus(t)
    }

    private fun minus(text: String) = text.replace('-', Sym.MINUS)
}

/**
 * How the user's language writes numbers: its decimal mark and its digit
 * grouping. Only the screen uses it; the app keeps one form.
 */
class NumberStyle(
    val point: Char,
    /** The grouping shown, null when the user turned it off. */
    val group: Char?,
    /** The language's grouping mark, read in what is pasted even when not shown. */
    private val localGroup: Char
) {

    /** Where a grouping mark goes in [text]: before each of these indices, from the left. */
    fun groupsIn(text: CharSequence): List<Int> {
        if (group == null) return emptyList()
        val at = ArrayList<Int>()
        var i = 0
        while (i < text.length) {
            if (!text[i].isDigit()) { i++; continue }
            var j = i
            while (j < text.length && text[j].isDigit()) j++
            val before = if (i > 0) text[i - 1] else ' '
            val exponent = before == Sym.EXP || before == Sym.MINUS && i > 1 && text[i - 2] == Sym.EXP
            if (before != Sym.POINT && !exponent && j - i > 3) {
                var k = j - 3
                while (k > i) { at += k; k -= 3 }
            }
            i = j
        }
        at.sort()
        return at
    }

    /** [text] as the user reads it. */
    fun show(text: CharSequence): String {
        val groups = groupsIn(text)
        val out = StringBuilder(text.length + groups.size)
        var g = 0
        for ((i, c) in text.withIndex()) {
            while (g < groups.size && groups[g] == i) { out.append(group); g++ }
            out.append(
                when (c) {
                    Sym.POINT -> point
                    Sym.ARG -> if (point == ',') ';' else ','
                    else -> c
                }
            )
        }
        return out.toString()
    }

    /** What someone typed or pasted in their own way, in the app's form: 1 234,5 is 1234.5 here. */
    fun read(text: CharSequence): String {
        val out = StringBuilder(text.length)
        // A grouping mark is dropped only where it cuts a whole group, 3 by 3 or as in 12,34,567.
        val groupingOffsets = HashSet<Int>()
        var segment = 0
        while (segment < text.length) {
            if (!text[segment].isDigit()) {
                segment++
                continue
            }
            (match(text, segment, grouping2 = 3) ?: match(text, segment, grouping2 = 2))?.let { groupingOffsets += it }
            // The whole number is judged once, whatever the answer.
            while (segment < text.length && (text[segment].isDigit() ||
                    (text[segment] == point || groupingUniSet(text[segment]) != null) && text.getOrNull(segment + 1)?.isDigit() == true)
            ) segment++
        }
        for ((i, c) in text.withIndex()) {
            when {
                c == point -> out.append(Sym.POINT)
                i in groupingOffsets -> Unit
                c == ';' -> out.append(Sym.ARG)
                c == '.' || c == ',' || c == '٫' -> out.append(Sym.POINT)
                c == '-' || c == '–' -> out.append(Sym.MINUS)
                c == '*' || c == '·' || c == '⋅' -> out.append(Sym.TIMES)
                c == '/' || c == '∕' -> out.append(Sym.DIVIDE)
                c == '\u00A0' || c == '\u202F' -> out.append(' ')
                else -> out.append(c)
            }
        }
        return out.toString()
    }

    /** ICU's strict parse of the number at [initialOffset]: where its grouping marks are, null when refused. */
    // https://raw.githubusercontent.com/unicode-org/icu/main/icu4j/main/core/src/main/java/com/ibm/icu/impl/number/parse/DecimalMatcher.java#match
    private fun match(segment: CharSequence, initialOffset: Int, grouping2: Int): List<Int>? {
        val groupingOffsets = ArrayList<Int>()
        var offset = initialOffset
        var actualGroupingString: Char? = null
        var actualDecimalString: Char? = null
        var currGroupOffset = initialOffset
        var currGroupSepType = 0
        var currGroupCount = 0
        var prevGroupSepType = -1
        var prevGroupCount = -1
        while (offset < segment.length) {
            val cp = segment[offset]
            if (cp.isDigit()) {
                offset++
                currGroupCount++
                continue
            }
            val isDecimal = actualDecimalString == null && cp == point
            val groupingString = groupingUniSet(cp)
            val isGrouping = groupingString != null &&
                (groupingString == actualGroupingString || actualGroupingString == null && actualDecimalString == null)
            if (!isDecimal && !isGrouping) break
            // Fraction grouping.
            if (currGroupSepType == 2 && isGrouping) break
            val prevValidSecondary = validateGroup(prevGroupSepType, prevGroupCount, false, grouping2)
            val currValidPrimary = validateGroup(currGroupSepType, currGroupCount, true, grouping2)
            if (!prevValidSecondary || (isDecimal && !currValidPrimary)) {
                if (isGrouping && currGroupCount == 0) break
                return null
            } else if (currGroupCount == 0 && currGroupSepType == 1) {
                break
            }
            prevGroupCount = currGroupCount
            prevGroupSepType = if (isDecimal) -1 else currGroupSepType
            if (currGroupCount != 0) currGroupOffset = offset
            currGroupSepType = if (isGrouping) 1 else 2
            currGroupCount = 0
            if (isGrouping) {
                actualGroupingString = groupingString
                groupingOffsets += offset
            } else {
                actualDecimalString = cp
            }
            offset++
        }
        // A trailing grouping separator is backed up over.
        if (currGroupSepType != 2 && currGroupCount == 0) {
            groupingOffsets.remove(currGroupOffset)
            currGroupSepType = prevGroupSepType
            currGroupCount = prevGroupCount
            prevGroupSepType = 0
            prevGroupCount = 1
        }
        val prevValidSecondary = validateGroup(prevGroupSepType, prevGroupCount, false, grouping2)
        val currValidPrimary = validateGroup(currGroupSepType, currGroupCount, true, grouping2)
        if (currGroupSepType != 2 && (!prevValidSecondary || !currValidPrimary)) return null
        return groupingOffsets
    }

    // https://raw.githubusercontent.com/unicode-org/icu/main/icu4j/main/core/src/main/java/com/ibm/icu/impl/number/parse/DecimalMatcher.java#validateGroup
    private fun validateGroup(sepType: Int, count: Int, isPrimary: Boolean, grouping2: Int): Boolean {
        val grouping1 = 3
        return when (sepType) {
            // No such group.
            -1 -> true
            // First group.
            0 -> isPrimary || count != 0 && count <= grouping2
            // Middle group.
            1 -> if (isPrimary) count == grouping1 else count == grouping2
            // After the decimal separator.
            else -> true
        }
    }

    /** The separator [cp] stands for: any space as one, either apostrophe as one. */
    private fun groupingUniSet(cp: Char): Char? = when (cp) {
        point -> null
        ' ', '\u00A0', '\u202F' -> ' '
        '\'', '’' -> '\''
        localGroup -> cp
        else -> null
    }

    companion object {
        fun of(locale: Locale, grouping: Boolean): NumberStyle {
            val symbols = DecimalFormatSymbols.getInstance(locale)
            return NumberStyle(symbols.decimalSeparator, if (grouping) symbols.groupingSeparator else null, symbols.groupingSeparator)
        }
    }
}
