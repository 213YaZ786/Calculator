package com.yaz.calculator.screenshot

import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.calculator.ui.component.OneHandedMode
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The guide, Settings and each of its dialogs, drawn by the app's own root.
 * https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/PagesScreenshotTest.kt#PagesScreenshotTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class PagesScreenshotTest : ScreenshotBase() {

    private val first = Seed(settings = Seeds.settings.copy(welcomeSeen = false))

    private val leftHanded = Seeds.used.copy(settings = Seeds.settings.copy(oneHandedMode = OneHandedMode.START))

    private val settings: () -> Unit = {
        compose.onNodeWithContentDescription("Settings").performClick()
        rest()
    }

    private fun section(name: String): () -> Unit = {
        // invoke, not settings(): that name alone would run the test below.
        settings.invoke()
        compose.onNodeWithText(name).performScrollTo().performClick()
        rest()
    }

    private fun dialog(section: String, tile: String): () -> Unit = {
        section(section)()
        compose.onNodeWithContentDescription(tile).performScrollTo().performClick()
        rest()
    }

    // Settings > Guide: the guide again, its button Done.
    private val reopened: () -> Unit = {
        section("About")()
        compose.onNodeWithContentDescription("Guide").performScrollTo().performClick()
        rest()
    }

    @Test
    fun guide() = capture("guide", seed = first, tablet = true)

    @Test
    fun guideReopened() = capture("guide_reopened", interact = reopened)

    @Test
    fun guideEdge() = captureEdge("guide", seed = first)

    @Test
    fun guideNarrowest() = captureNarrowest("guide", seed = first)

    @Test
    fun settings() = capture("settings", tablet = true, interact = settings)

    @Test
    fun settingsCalculator() = capture("settings_calculator", interact = section("Calculator"))

    @Test
    fun settingsPrivacy() = capture("settings_privacy", interact = section("Privacy"))

    @Test
    fun settingsAppearance() = capture("settings_appearance", interact = section("Appearance"))

    @Test
    fun settingsAbout() = capture("settings_about", interact = section("About"))

    @Test
    fun settingsLeftHanded() = capture("settings_left_handed", seed = leftHanded, interact = section("Appearance"))

    @Test
    fun settingsPlain() = capture("settings_appearance", plain = true, interact = section("Appearance"))

    @Test
    fun settingsEdge() = captureEdge("settings_about", interact = section("About"))

    @Test
    fun settingsNarrowest() = captureNarrowest("settings_about", interact = section("About"))

    @Test
    fun settingsShort() = captureShort("settings", interact = settings)

    @Test
    fun angles() = capture("settings_angles", interact = dialog("Calculator", "Angles"), window = true)

    @Test
    fun theme() = capture("settings_theme", interact = dialog("Appearance", "Theme"), window = true)

    @Test
    fun textSize() = capture("settings_text_size", interact = dialog("Appearance", "Text size"), window = true)

    @Test
    fun updates() = capture("settings_updates", interact = dialog("About", "Updates"), window = true)

    @Test
    fun clearHistory() = capture("settings_clear_history", interact = dialog("Calculator", "Clear history"), window = true)
}
