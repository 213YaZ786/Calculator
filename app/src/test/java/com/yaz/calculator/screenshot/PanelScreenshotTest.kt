package com.yaz.calculator.screenshot

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.runtime.Composable
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.calculator.processtext.PanelSheet
import com.yaz.calculator.processtext.Ui
import com.yaz.calculator.ui.component.OneHandedMode
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The panel of the selected text ("Calculate") by day and by night, with fixed data: a result with Replace, one read
 * only, no result, a text too long, an Arabic one, Left-handed.
 * https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/test/java/com/yaz/language/screenshot/PanelScreenshotTest.kt#PanelScreenshotTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class PanelScreenshotTest : ScreenshotBase() {

    private val done = Ui.Done(source = "1500 * 12 + 250", result = "18,250", copied = "18,250")

    private val long = "Rent = 800\nFood: 320.50\nTransport: 74\nPhone: 19.99\nTotal"

    // Shown from the first frame: the slide in is the activity's, not the content's.
    private fun panel(state: Ui, canReplace: Boolean = false): @Composable () -> Unit = {
        PanelSheet(
            shown = MutableTransitionState(true), state = state, copied = false, canReplace = canReplace,
            onCopy = {}, onReplace = {}, onOpen = {}, onCancel = {}
        )
    }

    @Test
    fun result() = capture("panel_result", tablet = true, panel = panel(done, canReplace = true))

    @Test
    fun resultEdge() = captureEdge("panel_result", panel = panel(done, canReplace = true))

    @Test
    fun readOnly() = capture("panel_read_only", panel = panel(Ui.Done(long, "1,214.49", "1,214.49")))

    @Test
    fun noResult() = capture("panel_no_result", panel = panel(Ui.Failed("Shall we meet on Thursday?")))

    @Test
    fun tooLong() = capture("panel_too_long", panel = panel(Ui.TooLong("12 + 7 * 3 - 8 / 2 + ".repeat(180))))

    @Test
    fun arabic() = capture("panel_arabic", panel = panel(Ui.Done("الإيجار = 800 * 12", "9,600", "9,600"), canReplace = true))

    @Test
    fun leftHanded() = capture(
        "panel_left_handed",
        seed = Seeds.used.copy(settings = Seeds.settings.copy(oneHandedMode = OneHandedMode.START)),
        panel = panel(done, canReplace = true)
    )
}
