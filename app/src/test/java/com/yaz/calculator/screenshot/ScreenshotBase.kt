package com.yaz.calculator.screenshot

import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.yaz.calculator.data.PlainAead
import com.yaz.calculator.data.advanced.AdvancedData
import com.yaz.calculator.data.advanced.AdvancedStore
import com.yaz.calculator.data.history.Ledger
import com.yaz.calculator.data.history.LedgerData
import com.yaz.calculator.data.settings.Settings
import com.yaz.calculator.data.sheets.Sheet
import com.yaz.calculator.data.sheets.SheetStore
import com.yaz.calculator.di.advancedDataStore
import com.yaz.calculator.di.appModule
import com.yaz.calculator.di.ledgerDataStore
import com.yaz.calculator.di.sheetsDataStore
import com.yaz.calculator.navigation.Asked
import com.yaz.calculator.navigation.CalculatorApp
import com.yaz.calculator.processtext.PanelSurface
import com.yaz.calculator.ui.checkScreen
import com.yaz.calculator.ui.theme.AppSurface
import java.io.File
import java.util.Locale
import java.util.TimeZone
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

// The one instant every screenshot test draws at, 2026-12-03T12:00:00Z.
// https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/ScreenshotBase.kt#FIXED_NOW
const val FIXED_NOW = 1_796_299_200_000L

/** What a picture's stores hold before the app reads them. */
data class Seed(
    val settings: Settings = Settings(),
    val ledger: LedgerData = LedgerData(),
    val sheets: List<Sheet> = emptyList(),
    val advanced: AdvancedData = AdvancedData()
)

/**
 * What every screenshot test shares: the app drawn through its own AppSurface on a phone by day and by night, with
 * fresh seeded stores for each picture (plain bytes in the Vault's place, never the Keystore), then measured.
 * https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/ScreenshotBase.kt#ScreenshotBase
 */
// Not intercepted: java.time's now() reads the JDK's own clock, so no picture shows a sheet's dates.
@OptIn(ExperimentalRoborazziApi::class)
@Config(instrumentedPackages = ["com.yaz.calculator"])
abstract class ScreenshotBase {

    // Outer to the compose rule (order 0 runs first), so the clock, the zone and the language are set before the activity starts.
    @get:Rule(order = 0)
    val fixedClock = object : ExternalResource() {
        private var zone: TimeZone? = null
        private var locale: Locale? = null

        override fun before() {
            zone = TimeZone.getDefault()
            locale = Locale.getDefault()
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            Locale.setDefault(Locale.US)
            SystemClock.setCurrentTimeMillis(FIXED_NOW)
        }

        override fun after() {
            TimeZone.setDefault(zone)
            Locale.setDefault(locale)
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    @After
    fun stopKoinAgain() = stopKoin()

    // Phone and tablet, the tablet for the main pages only.
    private val devices = listOf(
        "phone" to "w411dp-h914dp-420dpi",
        "tablet" to "w1280dp-h800dp-320dpi"
    )

    private var pictures = 0

    private val options = RoborazziOptions(
        // Pixel-perfect: a word changed is a change.
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f),
        recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)
    )

    // A new process as each picture sees it: the view models forgotten, Koin started again on its own seeded files.
    private fun fresh(seed: Seed, picture: Int) {
        compose.activity.setContent { }
        compose.waitForIdle()
        compose.activity.viewModelStore.clear()
        stopKoin()
        val context = compose.activity.applicationContext
        File(context.filesDir, "settings.json").writeText(Json.encodeToString(Settings.serializer(), seed.settings))
        val dir = File(context.filesDir, "picture$picture").apply { mkdirs() }
        fun seal(name: String, text: String) = File(dir, "$name.bin").writeText(name + text)
        seal("ledger", Json.encodeToString(LedgerData.serializer(), seed.ledger))
        seal("sheets", Json.encodeToString(ListSerializer(Sheet.serializer()), seed.sheets))
        seal("advanced", Json.encodeToString(AdvancedData.serializer(), seed.advanced))
        startKoin {
            androidContext(context)
            modules(
                appModule,
                module {
                    single { Ledger(ledgerDataStore(dir, get(), PlainAead()), get()) }
                    single { SheetStore(sheetsDataStore(dir, get(), PlainAead()), get()) }
                    single { AdvancedStore(advancedDataStore(dir, get(), PlainAead()), get()) }
                }
            )
        }
    }

    // MainActivity's frame and root, as it sets them.
    @Composable
    private fun Frame(picture: Int, asked: Asked?, panel: (@Composable () -> Unit)?) {
        CompositionLocalProvider(LocalInspectionMode provides true) {
            key(picture) {
                val asking = remember { mutableStateOf(asked) }
                if (panel != null) compose.activity.PanelSurface(GlobalContext.get().get(), panel)
                else compose.activity.AppSurface { CalculatorApp(asking) }
            }
        }
    }

    private fun draw(seed: Seed, asked: Asked?, night: Boolean, held: Boolean, interact: () -> Unit, panel: (@Composable () -> Unit)? = null) {
        RuntimeEnvironment.setQualifiers(if (night) "+night" else "+notnight")
        val picture = pictures++
        compose.mainClock.autoAdvance = true
        fresh(seed, picture)
        compose.mainClock.autoAdvance = !held
        compose.activity.setContent { Frame(picture, asked, panel) }
        settle(held)
        interact()
        settle(held)
    }

    private fun take(path: String, window: Boolean) {
        if (window) {
            captureScreenRoboImage(path, roborazziOptions = options)
        } else {
            compose.onRoot().captureRoboImage(path, roborazziOptions = options)
        }
        checkScreen(path)
    }

    // [interact] taps what the picture should show, once the screen has settled.
    // [window] takes the picture with captureScreenRoboImage, which draws a dialog's window too.
    // [plain] is Settings' "Glass effects" off.
    // [held] stops the test clock for a page that never rests.
    // [panel] is drawn in the app's place, in the window of the panel over the other apps.
    protected fun capture(
        name: String,
        seed: Seed = Seeds.used,
        asked: Asked? = null,
        tablet: Boolean = false,
        interact: () -> Unit = {},
        window: Boolean = false,
        plain: Boolean = false,
        held: Boolean = false,
        panel: (@Composable () -> Unit)? = null
    ) {
        val drawn = if (plain) seed.copy(settings = seed.settings.copy(glass = false)) else seed
        (if (tablet) devices else devices.take(1)).forEach { (device, qualifiers) ->
            listOf(false, true).forEach { night ->
                RuntimeEnvironment.setQualifiers(qualifiers)
                draw(drawn, asked, night, held, interact, panel)
                take("src/test/screenshots/${name}${if (plain) "_plain" else ""}_${device}_${if (night) "dark" else "light"}.png", window)
            }
        }
    }

    // Edge pictures, phone and day only: the screen at 200 % text and on a 360 dp phone.
    // https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/ScreenshotBase.kt#captureEdge
    protected fun captureEdge(
        name: String,
        seed: Seed = Seeds.used,
        asked: Asked? = null,
        interact: () -> Unit = {},
        window: Boolean = false,
        held: Boolean = false,
        panel: (@Composable () -> Unit)? = null
    ) {
        val savedQualifiers = RuntimeEnvironment.getQualifiers()
        val savedFontScale = RuntimeEnvironment.getFontScale()
        try {
            listOf(
                Triple("font200", "w411dp-h914dp-420dpi", 2f),
                Triple("narrow", "w360dp-h760dp-xhdpi", 1f)
            ).forEach { (edge, qualifiers, fontScale) ->
                RuntimeEnvironment.setQualifiers(qualifiers)
                RuntimeEnvironment.setFontScale(fontScale)
                draw(seed, asked, false, held, interact, panel)
                take("src/test/screenshots/${name}_edge_${edge}.png", window)
            }
        } finally {
            RuntimeEnvironment.setQualifiers(savedQualifiers)
            if (RuntimeEnvironment.getFontScale() != savedFontScale) RuntimeEnvironment.setFontScale(savedFontScale)
        }
    }

    // The app drawn on [seed] with no picture taken, for a test that taps and reads the stores.
    // https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/SettingsBothWaysTest.kt#list
    protected fun show(seed: Seed, asked: Asked? = null, interact: () -> Unit = {}) = draw(seed, asked, false, false, interact)

    // The narrowest phone, 320 dp wide, by day.
    // https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/ScreenshotBase.kt#captureEdge
    protected fun captureNarrowest(name: String, seed: Seed = Seeds.used, asked: Asked? = null, interact: () -> Unit = {}) {
        val savedQualifiers = RuntimeEnvironment.getQualifiers()
        try {
            RuntimeEnvironment.setQualifiers("w320dp-h640dp-xhdpi")
            draw(seed, asked, false, false, interact)
            take("src/test/screenshots/${name}_edge_320.png", false)
        } finally {
            RuntimeEnvironment.setQualifiers(savedQualifiers)
        }
    }

    // A short screen, the phone on its side, by day and by night.
    // https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/test/java/com/yaz/contacts/screenshot/ScreenshotBase.kt#captureShort
    protected fun captureShort(
        name: String,
        seed: Seed = Seeds.used,
        asked: Asked? = null,
        interact: () -> Unit = {}
    ) {
        val savedQualifiers = RuntimeEnvironment.getQualifiers()
        try {
            listOf(false, true).forEach { night ->
                RuntimeEnvironment.setQualifiers("w914dp-h411dp-land-420dpi")
                draw(seed, asked, night, false, interact)
                take("src/test/screenshots/${name}_short_${if (night) "dark" else "light"}.png", false)
            }
        } finally {
            RuntimeEnvironment.setQualifiers(savedQualifiers)
        }
    }

    // The stores read and compute off the main thread: real time passes between the frames.
    protected fun rest() {
        repeat(25) {
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
            if (compose.mainClock.autoAdvance) compose.waitForIdle() else compose.mainClock.advanceTimeBy(100L)
        }
    }

    private fun settle(held: Boolean) {
        if (held) compose.mainClock.advanceTimeBy(500L)
        rest()
    }
}
