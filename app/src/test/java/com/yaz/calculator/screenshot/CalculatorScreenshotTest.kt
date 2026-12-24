package com.yaz.calculator.screenshot

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The calculator, empty, typing, after "=", an error, its history and its scientific band.
 * https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/PagesScreenshotTest.kt#PagesScreenshotTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class CalculatorScreenshotTest : ScreenshotBase() {

    private fun keys(vararg names: String): () -> Unit = {
        names.forEach {
            compose.onNodeWithContentDescription(it).performClick()
            compose.waitForIdle()
        }
        rest()
    }

    private val typing = keys("1", "2", "Plus", "3", "Multiply", "4")

    private val scientific = Seeds.used.copy(settings = Seeds.settings.copy(scientificOpen = true))

    @Test
    fun empty() = capture("calc_empty", seed = Seeds.quiet, tablet = true)

    @Test
    fun emptyEdge() = captureEdge("calc_empty", seed = Seeds.quiet)

    @Test
    fun emptyShort() = captureShort("calc_empty", seed = Seeds.quiet)

    @Test
    fun live() = capture("calc_live", tablet = true, interact = typing)

    @Test
    fun livePlain() = capture("calc_live", plain = true, interact = typing)

    @Test
    fun liveEdge() = captureEdge("calc_live", interact = typing)

    @Test
    fun liveShort() = captureShort("calc_live", interact = typing)

    @Test
    fun equalled() = capture("calc_equals", interact = keys("1", "Divide", "7", "Equals"))

    @Test
    fun error() = capture("calc_error", interact = keys("1", "Divide", "0", "Equals"))

    // On a tablet the history is beside the keys, with no button: calc_live's tablet picture shows it.
    @Test
    fun history() = capture("calc_history", interact = keys("History"))

    @Test
    fun historyEdge() = captureEdge("calc_history", interact = keys("History"))

    @Test
    fun historyEmpty() = capture("calc_history_empty", seed = Seeds.quiet, interact = keys("History"))

    @Test
    fun band() = capture("calc_band", seed = scientific, tablet = true)

    @Test
    fun bandEdge() = captureEdge("calc_band", seed = scientific)

    // The result's long press menu, a window of its own.
    // https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/PagesScreenshotTest.kt#PagesScreenshotTest
    @Test
    fun resultMenu() = capture("calc_menu", window = true, interact = {
        // The keys by their click action, with no finger on them: a touch leaves a ripple Android times itself, outside
        // the test's clock, and it showed under the menu's blur.
        // https://developer.android.com/reference/kotlin/androidx/compose/ui/test/package-summary#performSemanticsAction
        listOf("1", "Divide", "7", "Equals").forEach {
            compose.onNodeWithContentDescription(it).performSemanticsAction(SemanticsActions.OnClick)
            compose.waitForIdle()
        }
        rest()
        // Robolectric draws no frame of its own: the menu lifts what was drawn, and a phone has always drawn the page.
        compose.onRoot().captureToImage()
        compose.onNodeWithTag("field").performTouchInput { longClick() }
        rest()
    })

    // A calculation too large for the first limits offers more time.
    // https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/PagesScreenshotTest.kt#PagesScreenshotTest
    @Test
    fun moreTime() = capture("calc_more_time", interact = keys("1", "0", "Power", "1", "0", "0", "0", "0", "0", "Equals"))
}
