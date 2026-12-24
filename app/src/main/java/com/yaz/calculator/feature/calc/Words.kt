package com.yaz.calculator.feature.calc

import android.icu.text.MessageFormat
import com.yaz.calculator.engine.Sym
import java.math.BigDecimal
import java.util.Locale

/**
 * A result in words, in the phone's language (Calzy), by ICU's spellout rules
 * (through MessageFormat's "spellout" argument: RuleBasedNumberFormat is not public on Android);
 * null when it has none: not a plain number, or so large that ICU writes digits.
 */
internal fun inWords(result: String, locale: Locale = Locale.getDefault()): String? {
    val value = result.removeSuffix("…").replace(Sym.MINUS, '-').toBigDecimalOrNull() ?: return null
    if (value.abs() >= WORDS_LIMIT) return null
    return runCatching { MessageFormat("{0,spellout}", locale).format(arrayOf(value)) }.getOrNull()
}

private val WORDS_LIMIT = BigDecimal("1E15")

/**
 * What TalkBack says for a sign, a function or a constant of the app's form, in ExactCalculator's own words
 * (its desc_* strings); null for what reads well as it is.
 */
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_ExactCalculator/lineage-24.0/src/com/android/calculator2/KeyMaps.java#toDescriptiveString
internal fun toDescriptiveString(id: String): String? {
    val desc_lparen = "left parenthesis"
    return when (id) {
        "${Sym.FACT}" -> "factorial"
        "sin(" -> "sine $desc_lparen"
        "cos(" -> "cosine $desc_lparen"
        "tan(" -> "tangent $desc_lparen"
        "sin⁻¹(" -> "inverse sine $desc_lparen"
        "cos⁻¹(" -> "inverse cosine $desc_lparen"
        "tan⁻¹(" -> "inverse tangent $desc_lparen"
        "ln(" -> "natural logarithm $desc_lparen"
        "log(" -> "logarithm $desc_lparen"
        "exp(" -> "exponential function $desc_lparen"
        "${Sym.OPEN}" -> desc_lparen
        "${Sym.CLOSE}" -> "right parenthesis"
        "${Sym.POWER}" -> "power"
        // The signs its keys name, which its formula leaves to the reader.
        "${Sym.PLUS}" -> "plus"
        "${Sym.MINUS}" -> "minus"
        "${Sym.TIMES}" -> "multiply"
        "${Sym.DIVIDE}" -> "divide"
        "${Sym.PERCENT}" -> "percent"
        "${Sym.SQUARE}" -> "squared"
        "${Sym.SQRT}" -> "square root"
        "${Sym.PI}" -> "pi"
        "${Sym.E}" -> "Euler's number"
        else -> null
    }
}

/** An expression or a result, as the user reads it, said in words. */
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_ExactCalculator/lineage-24.0/src/com/android/calculator2/CalculatorExpr.java#toSpannableStringBuilder
// not ported: TtsSpan (platform: a description is plain text)
internal fun toSpannableStringBuilder(mExpr: String): String {
    val ssb = StringBuilder()
    var i = 0
    while (i < mExpr.length) {
        val t = Sym.FUNCTIONS.firstOrNull { mExpr.startsWith(it, i) } ?: mExpr[i].toString()
        val desc = toDescriptiveString(t)
        if (desc != null) ssb.append(' ').append(desc).append(' ') else ssb.append(t)
        i += t.length
    }
    return ssb.toString().replace(Regex(" +"), " ").trim()
}
