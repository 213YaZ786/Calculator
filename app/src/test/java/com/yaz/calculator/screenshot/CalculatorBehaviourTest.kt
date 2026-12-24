package com.yaz.calculator.screenshot

import android.os.Looper
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.toSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.calculator.data.advanced.AdvancedData
import com.yaz.calculator.data.history.Ledger
import com.yaz.calculator.data.sheets.SheetStore
import com.yaz.calculator.navigation.Asked
import com.yaz.calculator.processtext.Handed
import org.koin.core.context.GlobalContext
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Nothing jumps, followed frame by frame, and typing then erasing leaves the page as it was.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt#CallMotionBehaviourTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class CalculatorBehaviourTest : ScreenshotBase() {

    private fun phone(seed: Seed = Seeds.quiet) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        show(seed)
    }

    // One frame at a time, the real time the computing off the main thread needs passing with it.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt#frames
    private fun frames(count: Int) = repeat(count) {
        Thread.sleep(2)
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt#boundsOf
    private fun boundsOf(description: String): Rect =
        compose.onAllNodesWithContentDescription(description).onFirst().fetchSemanticsNode().boundsInRoot

    private fun press(vararg keys: String) = keys.forEach {
        compose.onAllNodesWithContentDescription(it).onFirst().performClick()
        compose.waitForIdle()
        rest()
    }

    // The tops of [followed] from before [act] to rest, a frame each.
    private fun follow(followed: List<() -> Float>, act: () -> Unit): List<List<Float>> {
        val tops = followed.map { mutableListOf(it()) }
        compose.mainClock.autoAdvance = false
        act()
        repeat(90) {
            frames(1)
            followed.forEachIndexed { i, top -> tops[i] += top() }
        }
        compose.mainClock.autoAdvance = true
        rest()
        return tops
    }

    private fun top(description: String): () -> Float = { boundsOf(description).top }

    // One way only, and never a leap: a spring's last pixels aside.
    private fun glides(name: String, tops: List<Float>) {
        val down = tops.last() >= tops.first()
        tops.zipWithNext().forEach { (a, b) ->
            assertTrue("$name went back: $tops", if (down) b >= a - SPRING else b <= a + SPRING)
            assertTrue("$name leapt: $tops", abs(b - a) <= LEAP)
        }
    }

    private fun tap(description: String) = compose.onAllNodesWithContentDescription(description).onFirst().performClick()

    @Test
    fun equalsThenTheNextKeyMoveTheResultOneWayAndNeverTheKeys() {
        phone()
        press("1", "Divide", "7")
        // The field says its expression once written: followed by its tag.
        val followed = listOf({ compose.onNodeWithTag("field").fetchSemanticsNode().boundsInRoot.top }, top("7"), top("Equals"))
        val (result, seven, equals) = follow(followed) { tap("Equals") }
        glides("the result at =", result)
        assertEquals("7 moved at =", 1, seven.distinct().size)
        assertEquals("= moved at =", 1, equals.distinct().size)
        val (after, _, _) = follow(followed) { tap("5") }
        glides("the display at the next key", after)
    }

    @Test
    fun theBandUnfoldsWithoutAJump() {
        phone()
        val (display, seven, root) = follow(listOf(top("Expression"), top("7"), top("Square root"))) { tap("More functions") }
        glides("the display", display)
        glides("the keys", seven)
        glides("the band", root)
    }

    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/DialpadBehaviourTest.kt#eraseLastDigitWithKeysDownBringsKeysBack
    @Test
    fun typingThenErasingLeavesThePageAsItWas() {
        phone()
        val before = listOf("Expression", "7", "Equals").map(::boundsOf)
        press("1", "Plus", "2", "Delete, hold to clear", "Delete, hold to clear", "Delete, hold to clear")
        assertEquals(before, listOf("Expression", "7", "Equals").map(::boundsOf))
    }

    @Test
    fun aDeletedLineLeavesWithItsGapClosing() {
        phone(Seeds.used)
        press("History")
        val above = { compose.onAllNodesWithText("= 0.333", substring = true).onFirst().fetchSemanticsNode().boundsInRoot.top }
        val (tops) = follow(listOf(above)) {
            compose.onAllNodesWithText("= 144").onFirst().performTouchInput { swipeLeft() }
        }
        assertTrue("the line above did not move: $tops", tops.last() > tops.first())
        val between = tops.distinct().count { it > tops.first() && it < tops.last() }
        assertTrue("the gap closed at once: $tops", between >= 3)
    }

    // The history's own "Clear the history": Cancel keeps every line, Clear leaves none.
    // https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/SettingsBothWaysTest.kt#list
    @Test
    fun clearTheHistoryAsksFirst() {
        phone(Seeds.used)
        press("History")
        val ledger = GlobalContext.get().get<Ledger>()
        val kept = ledger.data.value.entries
        fun ask() {
            compose.onAllNodesWithText("= 144").onFirst().performTouchInput { longClick() }
            rest()
            compose.onNodeWithText("Clear the history").performClick()
            rest()
            compose.onNodeWithText("Clear the history?").assertExists()
        }
        ask()
        compose.onNodeWithText("Cancel").performClick()
        rest()
        assertEquals(0, compose.onAllNodesWithText("Clear the history?").fetchSemanticsNodes().size)
        assertEquals(kept, ledger.data.value.entries)
        assertTrue(compose.onAllNodesWithText("= 144").fetchSemanticsNodes().isNotEmpty())
        ask()
        compose.onNodeWithText("Clear").performClick()
        rest()
        assertTrue(ledger.data.value.entries.isEmpty())
        compose.onNodeWithText("No calculations yet").assertExists()
    }

    // Open on the panel of the selected text: a calculation is on the display, as typed there.
    @Test
    fun aSelectedCalculationOpensInTheCalculator() {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        show(Seeds.used, Asked.Text(Handed("1500*12", "1500×12")))
        assertEquals("1500×12", GlobalContext.get().get<Ledger>().data.value.expression)
        compose.onNodeWithText("18,000", substring = true).assertExists()
    }

    // With the first launch's guide still there, it waits for it.
    @Test
    fun aSelectedCalculationWaitsForTheGuide() {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        show(Seeds.quiet.copy(settings = Seeds.settings.copy(welcomeSeen = false)), Asked.Text(Handed("1500*12", "1500×12")))
        assertEquals("", GlobalContext.get().get<Ledger>().data.value.expression)
        compose.onNodeWithContentDescription("Start").performScrollTo().performClick()
        rest()
        assertEquals("1500×12", GlobalContext.get().get<Ledger>().data.value.expression)
    }

    // Several lines, words or a unit: a new sheet, the others as they were.
    @Test
    fun aSelectedTextOpensAsANewSheet() {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        val text = "Rent = 700\nFood: 100\nTotal"
        show(Seeds.used, Asked.Text(Handed(text, null)))
        val sheets = GlobalContext.get().get<SheetStore>().sheets.value
        assertEquals(Seeds.everyone.size + 1, sheets.size)
        assertEquals(1, sheets.count { it.text == text })
        assertTrue(sheets.containsAll(Seeds.everyone))
        compose.onNodeWithText("800", substring = true).assertExists()
    }

    // A fraction coming under the result moves nothing above or below it.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/DialpadBehaviourTest.kt#eraseLastDigitWithKeysDownBringsKeysBack
    @Test
    fun convertStaysStillWhileAFractionIsTyped() {
        phone()
        press("Convert")
        val followed = listOf("Amount", "Swap units", "7")
        val before = followed.map(::boundsOf)
        press("1", "2", "5")
        assertTrue("no fraction shown", compose.onAllNodesWithText("= ", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertEquals(before, followed.map(::boundsOf))
    }

    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/DialpadBehaviourTest.kt#eraseLastDigitWithKeysDownBringsKeysBack
    @Test
    fun aMarkOnTheGraphLeavesThePlotAsItWas() {
        phone(Seeds.used.copy(settings = Seeds.settings.copy(scientificOpen = true)))
        press("Advanced mode")
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText("Graph")).performClick()
        rest()
        val before = boundsOf("Graph")
        press("Calculate on the graph")
        compose.onAllNodesWithText("Zeros").onFirst().performClick()
        compose.waitUntil(10_000) {
            rest()
            compose.onAllNodesWithText("Zero  x", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(before, boundsOf("Graph"))
    }

    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ListsSettleBehaviourTest.kt#rootPixel
    private fun rootPixel(x: Float, y: Float): Color {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        return Color(bitmap.getPixel(x.toInt().coerceIn(0, bitmap.width - 1), y.toInt().coerceIn(0, bitmap.height - 1)))
    }

    // The card's own place on the first frame after the sheet is gone shows the page, not the card come back to fade.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ListsSettleBehaviourTest.kt#swipedHistoryRowStaysOut
    @Test
    fun swipedSheetStaysOut() {
        phone(Seeds.used)
        press("Sheets")
        fun rows() = compose.onAllNodesWithText("Rent and food").fetchSemanticsNodes()
        val row = rows().first().boundsInRoot
        val width = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
        val x = width / 2
        val y = row.top + 20f
        val card = rootPixel(x, y)
        val ground = rootPixel(x, row.top - 20f)
        compose.mainClock.autoAdvance = false
        compose.onAllNodesWithText("Rent and food").onFirst().performTouchInput { swipeLeft() }
        var waited = 0
        while (rows().isNotEmpty() && waited++ < 90) frames(1)
        val after = rootPixel(x, y)
        compose.mainClock.autoAdvance = true
        fun apart(a: Color, b: Color) = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)
        assertTrue("the card is not told from the page", apart(card, ground) > 0f)
        assertTrue("the card came back: $after, card $card, page $ground", apart(after, ground) < apart(after, card))
    }

    @Test
    fun aDeletedSheetLeavesAsPushedAndItsGapCloses() {
        phone(Seeds.used)
        press("Sheets")
        val card = { compose.onAllNodesWithText("Rent and food").fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.left ?: -10_000f }
        val below = { compose.onAllNodesWithText("The yearly budget", substring = true).onFirst().fetchSemanticsNode().boundsInRoot.top }
        val (pushed, tops) = follow(listOf(card, below)) {
            compose.onAllNodesWithText("Rent and food").onFirst().performTouchInput { swipeLeft() }
        }
        val gone = pushed.drop(1)
        assertTrue("the card came back before leaving: $pushed", gone.zipWithNext().all { (a, b) -> b <= a + SPRING })
        assertTrue("the card below did not move up: $tops", tops.last() < tops.first())
        val between = tops.distinct().count { it < tops.first() && it > tops.last() }
        assertTrue("the gap closed at once: $tops", between >= 3)
    }

    // Statistics without a result say why: L1 is empty, or L2 cannot be counts.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt#boundsOf
    @Test
    fun statisticsSayWhichListHasNoResult() {
        fun said(l1: List<String>, l2: List<String>): List<String> {
            phone(Seeds.used.copy(settings = Seeds.settings.copy(scientificOpen = true), advanced = AdvancedData(l1 = l1, l2 = l2)))
            press("Advanced mode")
            compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText("Stat")).performClick()
            rest()
            return listOf("No values yet", "L2: whole numbers only", "n = ").filter {
                compose.onAllNodesWithText(it, substring = true).fetchSemanticsNodes().isNotEmpty()
            }
        }
        assertEquals(listOf("No values yet"), said(emptyList(), emptyList()))
        assertEquals(listOf("No values yet"), said(emptyList(), listOf("2.1")))
        assertEquals(listOf("L2: whole numbers only"), said(listOf("1", "2", "3"), listOf("2.1", "3", "4")))
        assertEquals(listOf("n = "), said(listOf("1", "2", "3"), listOf("2", "3", "4")))
    }

    // Where a node is laid out, whether a scroll or the keys hide it or not.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/BoundsAssertions.kt#unclippedBoundsInRoot
    private val SemanticsNode.unclippedBoundsInRoot: Rect
        get() = Rect(positionInRoot, size.toSize())

    // The converter on the narrowest phone: the category, the two cards and the swap one under the other, above the keys.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt#boundsOf
    private fun assertConverterApart(category: String) {
        val pill = compose.onNode(hasClickAction() and hasText(category)).fetchSemanticsNode().unclippedBoundsInRoot
        val (first, second) = compose.onAllNodesWithTag("side").fetchSemanticsNodes().map { it.unclippedBoundsInRoot }
        val swap = compose.onNodeWithContentDescription("Swap units").fetchSemanticsNode().unclippedBoundsInRoot
        val keys = boundsOf("Clear").top
        assertTrue("the category $pill is under the first card $first", pill.bottom <= first.top)
        assertTrue("the first card $first is under the second $second", first.bottom <= second.top)
        assertTrue("the swap $swap is under the category $pill", pill.bottom <= swap.top)
        val scrolls = compose.onAllNodes(hasScrollAction() and hasAnyDescendant(hasTestTag("side"))).fetchSemanticsNodes().isNotEmpty()
        assertTrue("the second card $second is under the keys at $keys", second.bottom <= keys || scrolls)
    }

    @Test
    fun theConverterNeverOverlapsOnTheNarrowestPhone() {
        RuntimeEnvironment.setQualifiers("w320dp-h640dp-xhdpi")
        show(Seeds.used, Asked.Convert)
        assertConverterApart("Length")
    }

    // Currencies have a line more, the rates: reached by the scroll, whole above the keys.
    @Test
    fun theRatesAreReachedOnTheNarrowestPhone() {
        val rates = File(compose.activity.applicationContext.filesDir, "rates.json")
        rates.writeText("""{"date":"2026-12-01","fetched":$FIXED_NOW,"rates":{"EUR":"1","USD":"1.1","GBP":"0.8"}}""")
        try {
            RuntimeEnvironment.setQualifiers("w320dp-h640dp-xhdpi")
            show(Seeds.used.copy(settings = Seeds.settings.copy(convertCategory = "CURRENCY")), Asked.Convert)
            assertConverterApart("Currency")
            compose.onNodeWithContentDescription("Fetch the rates again").performScrollTo()
            rest()
            val again = compose.onNodeWithContentDescription("Fetch the rates again").fetchSemanticsNode()
            assertEquals("the button is cut", again.unclippedBoundsInRoot, again.boundsInRoot)
            assertTrue("the button is under the keys", again.boundsInRoot.bottom <= boundsOf("Clear").top)
        } finally {
            rates.delete()
        }
    }

    private companion object {
        /** A spring's overshoot, in pixels of this screen. */
        const val SPRING = 5f
        /** The most an edge moves in one frame, in pixels. */
        const val LEAP = 40f
    }
}
