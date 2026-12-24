package com.yaz.calculator.screenshot

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.calculator.data.rates.Rates
import com.yaz.calculator.data.settings.SettingsStore
import com.yaz.calculator.engine.Category
import com.yaz.calculator.feature.convert.ConvertViewModel
import com.yaz.calculator.navigation.Asked
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The units kept at the top of the converter's lists: their order, their file, and a star that only keeps.
 * https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/SettingsBothWaysTest.kt#SettingsBothWaysTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class ConvertFavoritesTest : ScreenshotBase() {

    private val length = listOf("nm", "um", "mm", "cm", "m", "km", "in", "ft", "yd", "mi", "nmi", "ly")
    private val context get() = compose.activity.applicationContext
    private val rates get() = File(context.filesDir, "rates.json")

    // The network is a proxy nothing answers on.
    private val proxy = listOf("https.proxyHost" to "127.0.0.1", "https.proxyPort" to "9")
    private val before = proxy.map { it.first to System.getProperty(it.first) }

    @Before
    fun noNetwork() {
        proxy.forEach { System.setProperty(it.first, it.second) }
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
    }

    @After
    fun networkBack() = before.forEach { (name, value) -> if (value == null) System.clearProperty(name) else System.setProperty(name, value) }

    private fun kept(vararg favorites: Pair<String, List<String>>, category: String = "LENGTH") =
        Seeds.quiet.copy(settings = Seeds.settings.copy(convertCategory = category, convertFavorites = mapOf(*favorites)))

    private fun store() = GlobalContext.get().get<SettingsStore>()

    // A converter of its own on the stores the app reads.
    private fun converter() = ConvertViewModel(SettingsStore(context), GlobalContext.get().get<Rates>())

    private fun ids() = converter().choices().map { it.id }

    private fun openUnits() {
        compose.onAllNodes(hasClickAction() and hasText(", ", substring = true)).onFirst().performClick()
        rest()
    }

    @Test
    fun withoutAnyTheOrderIsTheUsualOne() {
        show(Seeds.quiet)
        assertEquals(length, ids())
    }

    @Test
    fun keptUnitsComeFirstInTheOrderKept() {
        show(Seeds.quiet)
        val converter = converter()
        converter.favorite("mi")
        converter.favorite("cm")
        val expected = listOf("mi", "cm") + (length - setOf("mi", "cm"))
        assertEquals(expected, converter.choices().map { it.id })
        // Read again from settings.json.
        assertEquals(expected, ids())
        converter.favorite("mi")
        assertEquals(listOf("cm") + (length - "cm"), ids())
        converter.favorite("cm")
        assertEquals(length, ids())
    }

    @Test
    fun eachCategoryKeepsItsOwn() {
        show(kept("LENGTH" to listOf("km"), "MASS" to listOf("lb")))
        val converter = converter()
        assertEquals("km", converter.choices().first().id)
        converter.choose(Category.AREA)
        assertEquals(emptyList<String>(), converter.favorites)
        converter.choose(Category.MASS)
        assertEquals("lb", converter.choices().first().id)
    }

    @Test
    fun anUnknownIdIsDroppedAtReading() {
        show(kept("LENGTH" to listOf("parsnip", "km", "km", "")))
        val converter = converter()
        assertEquals(listOf("km"), converter.favorites)
        assertEquals(listOf("km") + (length - "km"), converter.choices().map { it.id })
        show(kept("CURRENCY" to listOf("nope", "JPY"), category = "CURRENCY"))
        assertEquals(listOf("JPY"), converter().favorites)
    }

    @Test
    fun currenciesAreKeptTheSameWay() {
        rates.writeText("""{"date":"2026-12-01","fetched":$FIXED_NOW,"rates":{"EUR":"1","USD":"1.1","GBP":"0.8","JPY":"170","DZD":"150","CHF":"0.9"}}""")
        try {
            show(kept(category = "CURRENCY"))
            val usual = ids()
            assertEquals(6, usual.size)
            val converter = converter()
            converter.favorite("DZD")
            assertEquals(listOf("DZD") + (usual - "DZD"), ids())
        } finally {
            rates.delete()
        }
    }

    @Test
    fun theStarNeitherClosesTheListNorChoosesTheUnit() {
        show(Seeds.quiet, Asked.Convert)
        val units = store().current.convertUnits
        openUnits()
        compose.onNodeWithText("Convert from").assertExists()
        val star = compose.onNodeWithContentDescription("Keep Centimetre at the top")
        star.assertIsOff().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        star.performClick()
        rest()
        compose.onNodeWithText("Convert from").assertExists()
        star.assertIsOn()
        assertEquals(mapOf("LENGTH" to listOf("cm")), store().current.convertFavorites)
        assertEquals(units, store().current.convertUnits)
        // At the next opening, it is the first line.
        compose.onNodeWithText("Close").performClick()
        rest()
        openUnits()
        val stars = compose.onAllNodes(SemanticsMatcher("a star") { node ->
            node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.any { it.startsWith("Keep ") }
        }).fetchSemanticsNodes()
        val first = stars.minBy { it.boundsInRoot.top }
        assertEquals(listOf("Keep Centimetre at the top"), first.config[SemanticsProperties.ContentDescription])
    }
}
