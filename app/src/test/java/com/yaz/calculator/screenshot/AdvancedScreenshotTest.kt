package com.yaz.calculator.screenshot

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.calculator.engine.programs.programs
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The advanced mode, each of its pages and one program opened, on the phone by day and by night.
 * https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/PagesScreenshotTest.kt#PagesScreenshotTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class AdvancedScreenshotTest : ScreenshotBase() {

    private val scientific = Seeds.used.copy(settings = Seeds.settings.copy(scientificOpen = true))

    private fun key(name: String) {
        compose.onNodeWithContentDescription(name).performClick()
        rest()
    }

    private fun tab(label: String): () -> Unit = {
        key("Advanced mode")
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText(label)).performClick()
        rest()
    }

    private val list: () -> Unit = {
        key("Advanced mode")
        key("Programs")
    }

    private val program: () -> Unit = {
        list()
        compose.onNodeWithText(programs.first().title.get()).performScrollTo().performClick()
        rest()
    }

    @Test
    fun calc() = capture("advanced_calc", seed = scientific, interact = tab("Calc"))

    @Test
    fun functions() = capture("advanced_functions", seed = scientific, interact = tab("f(x)"))

    @Test
    fun graph() = capture("advanced_graph", seed = scientific, interact = tab("Graph"))

    @Test
    fun table() = capture("advanced_table", seed = scientific, interact = tab("Table"))

    @Test
    fun stat() = capture("advanced_stat", seed = scientific, interact = tab("Stat"))

    @Test
    fun hex() = capture("advanced_hex", seed = scientific, interact = tab("HEX"))

    @Test
    fun programList() = capture("advanced_programs", seed = scientific, interact = list)

    @Test
    fun programOpened() = capture("advanced_program", seed = scientific, interact = program)
}
