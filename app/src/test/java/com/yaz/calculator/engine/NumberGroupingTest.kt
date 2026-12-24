package com.yaz.calculator.engine

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The digits grouped as each language groups them, on Android's own ICU (Robolectric), then read back to the same
 * number: 4, 5, 6, 7 and 12 digits, negative, with decimals.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class NumberGroupingTest {

    private val numbers = listOf("1234", "12345", "123456", "1234567", "123456789012")

    // The language's digits, by its own marks: the group sizes alone are told apart here.
    private fun groups(tag: String, vararg expected: String) {
        val style = NumberStyle.of(Locale.forLanguageTag(tag), true)
        val mark = style.group.toString()
        numbers.zip(expected).forEach { (number, written) ->
            val local = written.replace(",", mark)
            assertEquals("$tag $number", local, style.show(number))
            assertEquals("$tag $number negative", "−$local", style.show("−$number"))
            // The decimals are never grouped.
            assertEquals("$tag $number with decimals", "$local${style.point}12345678", style.show("$number.12345678"))
            listOf(number, "−$number", "$number.12345678").forEach { assertEquals("$tag read back", it, style.read(style.show(it))) }
        }
    }

    private val lakh = arrayOf("1,234", "12,345", "1,23,456", "12,34,567", "1,23,45,67,89,012")
    private val thousands = arrayOf("1,234", "12,345", "123,456", "1,234,567", "123,456,789,012")
    private val bareThousand = arrayOf("1234", "12,345", "123,456", "1,234,567", "123,456,789,012")

    @Test
    fun india() {
        groups("en-IN", *lakh)
        groups("hi-IN", *lakh)
    }

    // ICU has no lakh pattern for Urdu, its numbers go by thousands:
    // https://raw.githubusercontent.com/unicode-org/icu/main/icu4c/source/data/locales/ur.txt
    @Test
    fun pakistan() = groups("ur-PK", *thousands)

    @Test
    fun threeByThree() {
        groups("en-US", *thousands)
        groups("fr-FR", *thousands)
        groups("de-DE", *thousands)
    }

    @Test
    fun aThousandStaysBare() {
        groups("es-ES", *bareThousand)
        groups("pt-PT", *bareThousand)
        groups("pl-PL", *bareThousand)
    }

    @Test
    fun switchedOffNothingIsGrouped() {
        val style = NumberStyle.of(Locale.forLanguageTag("en-IN"), false)
        numbers.forEach { assertEquals(it, style.show(it)) }
    }

    @Test
    fun insideAnExpressionAndAPowerOfTen() {
        val style = NumberStyle.of(Locale.forLanguageTag("en-IN"), true)
        assertEquals("1,50,000+12,34,567.5", style.show("150000+1234567.5"))
        assertEquals("1.5E12345", style.show("1.5E12345"))
    }
}
