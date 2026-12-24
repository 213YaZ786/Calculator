package com.yaz.calculator.processtext

import com.yaz.calculator.feature.calc.invisible

/** Most characters read from another app. */
internal const val MAX_CHARS = 4_000

/** Incoming text cut at [MAX_CHARS]; [clipped] tells the text was longer. */
internal data class Incoming(val text: String, val clipped: Boolean)

/**
 * Text from an intent, cut at [MAX_CHARS] without splitting a surrogate pair, then without the characters that are not
 * seen, as a paste in the calculator; null when empty or blank. The text is kept in memory only.
 */
// https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/main/java/com/yaz/language/translate/aidl/TranslateGuards.kt#clip
internal fun clip(text: CharSequence?): Incoming? {
    if (text == null) return null
    val clipped = text.length > MAX_CHARS
    var end = minOf(text.length, MAX_CHARS)
    if (clipped && Character.isHighSurrogate(text[end - 1])) end--
    val seen = text.subSequence(0, end).filterNot(::invisible).toString()
    return if (seen.isBlank()) null else Incoming(seen, clipped)
}
