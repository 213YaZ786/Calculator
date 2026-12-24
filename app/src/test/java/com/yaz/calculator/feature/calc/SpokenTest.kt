package com.yaz.calculator.feature.calc

import android.app.Application
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.calculator.data.PlainAead
import com.yaz.calculator.data.history.Ledger
import com.yaz.calculator.data.settings.SettingsStore
import com.yaz.calculator.di.ledgerDataStore
import com.yaz.calculator.engine.NumberStyle
import com.yaz.calculator.engine.Sym
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The keys under the finger, and what TalkBack is told (points 13 and 14), on the composables' semantics, as
 * androidx's ui-test samples read them.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/samples/src/main/java/androidx/compose/ui/test/samples/SemanticsNodeInteractionSamples.kt
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
class SpokenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var vm: CalcViewModel
    private lateinit var view: View

    @Before
    fun open() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val ledger = Ledger(ledgerDataStore(context.filesDir, scope, PlainAead()), scope)
        vm = CalcViewModel(ledger, SettingsStore(context))
        waitUntil { ledger.loaded.value }
    }

    // https://robolectric.org/getting-started/
    private fun waitUntil(done: () -> Boolean) {
        repeat(1_000) {
            Snapshot.sendApplyNotifications()
            // The live result waits 40 ms: the looper's clock moves on.
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(10))
            if (done()) return
            Thread.sleep(5)
        }
        fail("never")
    }

    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/samples/src/main/java/androidx/compose/ui/test/samples/SemanticsNodeInteractionSamples.kt#useUnmergedTree
    private fun setDisplay() = composeTestRule.setContent {
        MaterialTheme {
            Box(Modifier.size(360.dp, 400.dp)) { Display(vm, NumberStyle.of(Locale.US, true), memoryOn = false) {} }
        }
    }

    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/samples/src/main/java/androidx/compose/ui/test/samples/SemanticsNodeInteractionSamples.kt#useUnmergedTree
    private fun setKey(press: () -> Feel) = composeTestRule.setContent {
        view = LocalView.current
        MaterialTheme { KeyGrid(listOf(listOf(KeyDef("7", KeyKind.DIGIT, "7", press = press))), Modifier.size(100.dp)) }
    }

    private val polite = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    private fun keys(line: String) {
        for (c in line) if (c.isDigit()) vm.digit(c) else if (c in Sym.BINARY) vm.operator(c) else vm.suffix(c)
        composeTestRule.waitForIdle()
    }

    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/samples/src/main/java/androidx/compose/ui/test/samples/SemanticsNodeInteractionSamples.kt#clickAndVerifyCheckbox
    @Test
    fun aKeyVibratesAsTheFingerLands() {
        setKey { Feel.TICK }
        composeTestRule.onNodeWithContentDescription("7").performTouchInput { down(center) }
        composeTestRule.waitForIdle()
        assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, shadowOf(view).lastHapticFeedbackPerformed())
    }

    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/samples/src/main/java/androidx/compose/ui/test/samples/SemanticsNodeInteractionSamples.kt#clickAndVerifyCheckbox
    @Test
    fun aKeyRefusedStillSaysSo() {
        setKey { Feel.REJECT }
        composeTestRule.onNodeWithContentDescription("7").performTouchInput { down(center); up() }
        composeTestRule.waitForIdle()
        assertEquals(HapticFeedbackConstants.REJECT, shadowOf(view).lastHapticFeedbackPerformed())
    }

    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/samples/src/main/java/androidx/compose/ui/test/samples/SemanticsNodeInteractionSamples.kt#waitForDisplayed
    @Test
    fun theFieldSaysTheExpressionInWords() {
        setDisplay()
        composeTestRule.onNodeWithContentDescription("Expression").assertExists()
        keys("12+3×4%")
        composeTestRule.onNodeWithContentDescription("12 plus 3 multiply 4 percent").assertExists()
    }

    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/samples/src/main/java/androidx/compose/ui/test/samples/SemanticsNodeInteractionSamples.kt#waitForDisplayed
    @Test
    fun theLiveResultAndTheResultAreSpoken() {
        setDisplay()
        keys("12+3")
        waitUntil { vm.live != null }
        composeTestRule.waitForIdle()
        composeTestRule.onNode(hasText("15") and polite).assertExists()
        assertEquals(Feel.DONE, vm.equals())
        waitUntil { vm.evaluated }
        composeTestRule.waitForIdle()
        composeTestRule.onNode(hasContentDescription("15") and polite).assertExists()
    }

    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/samples/src/main/java/androidx/compose/ui/test/samples/SemanticsNodeInteractionSamples.kt#waitForDisplayed
    @Test
    fun anErrorIsSpoken() {
        setDisplay()
        keys("1÷0")
        vm.equals()
        waitUntil { vm.error != null }
        composeTestRule.waitForIdle()
        composeTestRule.onNode(hasText("Can't divide by 0") and polite).assertExists()
    }

    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/samples/src/main/java/androidx/compose/ui/test/samples/SemanticsNodeInteractionSamples.kt#waitForNotDisplayed
    @Test
    fun clearedIsSpoken() {
        setDisplay()
        keys("12")
        vm.clear()
        composeTestRule.waitForIdle()
        composeTestRule.onNode(hasContentDescription("cleared") and polite).assertExists()
        keys("1")
        composeTestRule.onNode(hasContentDescription("cleared")).assertDoesNotExist()
    }
}
