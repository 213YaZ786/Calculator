package com.yaz.calculator.screenshot

import com.yaz.calculator.core.update.UpdateMode
import com.yaz.calculator.data.advanced.AdvancedData
import com.yaz.calculator.data.advanced.Function
import com.yaz.calculator.data.advanced.UserProgram
import com.yaz.calculator.data.history.Entry
import com.yaz.calculator.data.history.LedgerData
import com.yaz.calculator.data.history.Stored
import com.yaz.calculator.data.settings.Settings
import com.yaz.calculator.data.sheets.Sheet

/**
 * The fixed data every picture draws, with the edge cases of its lists: a very long name, an Arabic one, one without
 * a name, a word of 40 letters; history lines of several days, a very long one, a fraction, a stored value.
 * https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/People.kt#People
 */
// not ported: company, rawNumber, restOfAlphabet, alphabet, phone, longDetails, arabicDetails, longWordDetails, labels, labelled, twice, trash, days, private, cards (platform: contacts only)
internal object Seeds {

    private const val DAY = 24L * 3600 * 1000

    private fun sheet(id: String, text: String, daysAgo: Long = 200) = Sheet(id = id, text = text, updated = FIXED_NOW - daysAgo * DAY)

    val longName = sheet("1", "# The yearly budget of the neighbourhood association and its summer festival\nHall = 1200\nMusic = 640\nTotal", daysAgo = 2)
    val arabic = sheet("2", "# ميزانية البيت\nالإيجار = 800\nالأكل = 320", daysAgo = 5)
    val noName = sheet("3", "7 * 6", daysAgo = 9)

    /** A single word of 40 letters, no space. */
    val longWord = sheet("13", "# Wolfeschlegelsteinhausenbergerdorffvoral\n12 * 7", daysAgo = 3)

    val others = listOf(
        sheet("6", "# Rent and food\nRent = 800\nFood: 320.50\nTotal", daysAgo = 1),
        sheet("7", "# Road trip\n300 km in mi\n45 L in gal"),
        sheet("8", "# Parabola\ny = x^2 - 3\n3 / 4")
    )

    /** Every sheet, the last changed first. */
    val everyone = (listOf(longName, arabic, noName, longWord) + others).sortedByDescending { it.updated }

    private val history = LedgerData(
        entries = listOf(
            Entry("1500×12", "18000", "18000", true, FIXED_NOW - 9 * DAY),
            Entry("3÷4", "0.75", "0.75", true, FIXED_NOW - DAY - 7_200_000L),
            Entry("123456789×987654321+123456789×987654321+55555", "243865262222374793", "243865262222374793", true, FIXED_NOW - DAY),
            Entry("1÷3", "\uE000", "0.3333333333…", true, FIXED_NOW - 3_600_000L),
            Entry("12×12", "144", "144", true, FIXED_NOW - 60_000L)
        ),
        stored = mapOf(0xE000 to Stored("1÷3", true))
    )

    private val advanced = AdvancedData(
        functions = listOf(Function("x^2−3"), Function("2×x+1")) + List(AdvancedData.FUNCTIONS - 2) { Function() },
        l1 = listOf("1", "2", "3", "4", "5"),
        l2 = listOf("2.1", "3.9", "6.2", "7.8", "10.1"),
        userPrograms = listOf(UserProgram("SQUARES", "For(I,1,5)\nDisp I^2\nEnd"))
    )

    /** The guide closed and no update asked of the network. */
    val settings = Settings(updates = UpdateMode.OFF, welcomeSeen = true)

    val used = Seed(settings, history, everyone, advanced)

    /** Nothing kept yet: the history and Sheets empty. */
    val quiet = Seed(settings = settings)
}
