package com.yaz.calculator.screenshot

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.calculator.data.rates.Rates
import com.yaz.calculator.data.rates.RatesState
import com.yaz.calculator.data.sheets.Sheet
import com.yaz.calculator.navigation.Asked
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Convert and Sheets, drawn by the app's own root; the network is a proxy nothing answers on.
 * https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/PagesScreenshotTest.kt#PagesScreenshotTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class ConvertSheetsScreenshotTest : ScreenshotBase() {

    private val proxy = listOf("https.proxyHost" to "127.0.0.1", "https.proxyPort" to "9")
    private val kept = proxy.map { it.first to System.getProperty(it.first) }

    @Before
    fun noNetwork() = proxy.forEach { System.setProperty(it.first, it.second) }

    @After
    fun networkBack() = kept.forEach { (name, value) -> if (value == null) System.clearProperty(name) else System.setProperty(name, value) }

    private val currency = Seeds.used.copy(settings = Seeds.settings.copy(convertCategory = "CURRENCY"))

    private val typed: () -> Unit = {
        listOf("1", "2", "5").forEach {
            compose.onNodeWithContentDescription(it).performClick()
            compose.waitForIdle()
        }
        rest()
    }

    private val failed: () -> Unit = {
        compose.waitUntil(30_000) {
            rest()
            GlobalContext.get().get<Rates>().state.value == RatesState.FAILED
        }
    }

    // The unit's pill says its name and symbol, joined with a comma.
    private val unitDialog: () -> Unit = {
        compose.onAllNodes(hasClickAction() and hasText(", ", substring = true)).onFirst().performClick()
        rest()
    }

    private val sheetsTab: () -> Unit = {
        compose.onNodeWithContentDescription("Sheets").performClick()
        rest()
    }

    private val opened: () -> Unit = {
        sheetsTab()
        compose.onAllNodesWithText("Rent and food").onFirst().performClick()
        rest()
    }

    // Convert as it opens, before anything is typed.
    // https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/PagesScreenshotTest.kt#PagesScreenshotTest
    @Test
    fun convertOpenedEdge() = captureEdge("convert_opened", asked = Asked.Convert)

    @Test
    fun convertOpenedNarrowest() = captureNarrowest("convert_opened", asked = Asked.Convert)

    @Test
    fun length() = capture("convert_length", asked = Asked.Convert, tablet = true, interact = typed)

    @Test
    fun lengthEdge() = captureEdge("convert_length", asked = Asked.Convert, interact = typed)

    @Test
    fun lengthShort() = captureShort("convert_length", asked = Asked.Convert, interact = typed)

    @Test
    fun currencyOffline() = capture("convert_currency_offline", seed = currency, asked = Asked.Convert, interact = failed)

    @Test
    fun unitDialog() = capture("convert_units", asked = Asked.Convert, interact = unitDialog, window = true)

    // Two units kept at the top of the list.
    // https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/PagesScreenshotTest.kt#PagesScreenshotTest
    private val keptUnits = Seeds.used.copy(settings = Seeds.settings.copy(convertFavorites = mapOf("LENGTH" to listOf("mi", "cm"))))

    @Test
    fun unitDialogKept() = capture("convert_units_kept", seed = keptUnits, asked = Asked.Convert, interact = unitDialog, window = true)

    // The same on the edge screens.
    // https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/PagesScreenshotTest.kt#PagesScreenshotTest
    @Test
    fun unitDialogKeptEdge() = captureEdge("convert_units_kept", seed = keptUnits, asked = Asked.Convert, interact = unitDialog, window = true)

    @Test
    fun sheetsEmpty() = capture("sheets_empty", seed = Seeds.quiet, tablet = true, interact = sheetsTab)

    @Test
    fun sheetsEmptyEdge() = captureEdge("sheets_empty", seed = Seeds.quiet, interact = sheetsTab)

    @Test
    fun sheetsList() = capture("sheets_list", tablet = true, interact = sheetsTab)

    @Test
    fun sheetsListEdge() = captureEdge("sheets_list", interact = sheetsTab)

    @Test
    fun sheetsListShort() = captureShort("sheets_list", interact = sheetsTab)

    @Test
    fun sheet() = capture("sheet", tablet = true, interact = opened)

    @Test
    fun sheetEdge() = captureEdge("sheet", interact = opened)

    // Results longer than their column: one line each, scrolled sideways.
    // https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/PagesScreenshotTest.kt#PagesScreenshotTest
    @Test
    fun sheetLong() = capture(
        "sheet_long",
        seed = Seeds.quiet.copy(sheets = listOf(Sheet("20", "# Long results\n123456789 * 987654321\n1234567 m in mm\n1234567 / 7\n12 * 7", FIXED_NOW))),
        interact = {
            sheetsTab()
            compose.onAllNodesWithText("Long results").onFirst().performClick()
            rest()
        }
    )
}
