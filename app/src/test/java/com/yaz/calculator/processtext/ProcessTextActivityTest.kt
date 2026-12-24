package com.yaz.calculator.processtext

import android.app.Activity
import android.app.Application
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.yaz.calculator.MainActivity
import com.yaz.calculator.core.Shortcuts
import com.yaz.calculator.data.rates.Rates
import com.yaz.calculator.data.rates.RatesState
import com.yaz.calculator.di.appModule
import com.yaz.calculator.engine.SheetEvalTest
import java.io.File
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The panel of the selected text: what it answers, what each button does, and its manifest entry, in the
 * ActivityController protocol of Robolectric's lifecycle guide https://robolectric.org/activity-lifecycle/
 * https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/test/java/com/yaz/language/processtext/ProcessTextActivityTest.kt#ProcessTextActivityTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class ProcessTextActivityTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = RuntimeEnvironment.getApplication()
    private val locale = Locale.getDefault()

    @Before
    fun setUp() {
        Locale.setDefault(Locale.US)
        ProcessTextActivity.take()
        koin()
    }

    private fun koin() {
        stopKoin()
        startKoin {
            androidContext(app)
            modules(appModule)
        }
    }

    @After
    fun tearDown() {
        stopKoin()
        Locale.setDefault(locale)
    }

    private fun intent(text: CharSequence?, action: String = Intent.ACTION_PROCESS_TEXT) =
        Intent(action).apply { if (text != null) putExtra(Intent.EXTRA_PROCESS_TEXT, text) }

    private fun writable(text: CharSequence) = intent(text).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)

    private fun open(intent: Intent): ProcessTextActivity {
        val activity = Robolectric.buildActivity(ProcessTextActivity::class.java, intent).setup().get()
        if (!activity.isFinishing) until { !shows("Calculating") && (shows("Open")) }
        return activity
    }

    private fun shows(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    // It computes off the main thread: real time passes.
    private fun until(condition: () -> Boolean) = compose.waitUntil(20_000) {
        Thread.sleep(10)
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    private fun tap(text: String) {
        compose.onNodeWithText(text).performClick()
        compose.waitForIdle()
    }

    private val clipboard get() = app.getSystemService(ClipboardManager::class.java)

    @Test
    fun theResultIsShownAndCopied() {
        open(writable("1500*12"))
        compose.onNodeWithText("1500*12").assertExists()
        compose.onNodeWithText("18,000").assertExists()
        tap("Copy")
        assertEquals("18,000", clipboard.primaryClip!!.getItemAt(0).text.toString())
        compose.onNodeWithText("Copied").assertExists()
        assertTrue(shows("Replace"))
    }

    @Test
    fun replaceAnswersTheAppThatAsked() {
        val activity = open(writable("1500*12"))
        tap("Replace")
        until { activity.isFinishing }
        assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
        assertEquals("18,000", shadowOf(activity).resultIntent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT).toString())
    }

    @Test
    fun aTextThatCannotChangeHasNoReplace() {
        listOf(
            intent("2+3"),
            intent("2+3").putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true),
            intent("2+3", "android.intent.action.PROCESS_TEXT_READONLY").putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
        ).forEach {
            val activity = open(it)
            assertTrue(shows("5"))
            assertTrue(shows("Copy"))
            assertTrue("Replace shown for $it", !shows("Replace"))
            activity.finish()
            compose.waitForIdle()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun nothingToReadClosesAtOnce() {
        listOf(intent(null), intent(""), intent("  \n "), intent("\u200B\u2060"), intent("2+3", Intent.ACTION_SEND)).forEach {
            val activity = open(it)
            assertTrue("$it", activity.isFinishing)
            assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
        }
    }

    @Test
    fun wordsHaveNoResultAndOpen() {
        val activity = open(writable("Shall we meet"))
        compose.onNodeWithText("No result").assertExists()
        assertTrue(!shows("Copy") && !shows("Replace"))
        tap("Open")
        assertEquals(Handed("Shall we meet", null), ProcessTextActivity.take())
        assertNotNull(shadowOf(activity).nextStartedActivity)
    }

    // One line the keys can write goes to the calculator; the text is in no intent, and is given once.
    @Test
    fun openTakesACalculationToTheCalculator() {
        val activity = open(writable("1500*12"))
        tap("Open")
        val opened = shadowOf(activity).nextStartedActivity
        assertEquals(ComponentName(app, MainActivity::class.java), opened.component)
        assertEquals(Shortcuts.ACTION_TEXT, opened.action)
        assertNull(opened.extras)
        assertEquals(Handed("1500*12", "1500×12"), ProcessTextActivity.take())
        assertNull(ProcessTextActivity.take())
    }

    @Test
    fun severalLinesGiveTheLastResultAndOpenAsASheet() {
        val text = "Rent = 800\nFood: 320.50\nTotal"
        open(writable(text))
        compose.onNodeWithText("1,120.5", substring = true).assertExists()
        tap("Open")
        assertEquals(Handed(text, null), ProcessTextActivity.take())
    }

    @Test
    fun aUnitOpensAsASheet() {
        open(writable("12 km in m"))
        compose.onNodeWithText("12,000", substring = true).assertExists()
        tap("Open")
        assertEquals(Handed("12 km in m", null), ProcessTextActivity.take())
    }

    @Test
    fun aTextTooLongIsNotCalculated() {
        open(writable("1+".repeat(3_000) + "1"))
        assertTrue(!shows("Copy") && !shows("Replace"))
        tap("Open")
        val handed = ProcessTextActivity.take()!!
        assertEquals(MAX_CHARS, handed.text.length)
        assertNull(handed.expression)
    }

    // Hostile samples at the cap: nested, huge, never ending. Each answers, and the app still runs.
    @Test
    fun hostileTextsAreAnswered() {
        listOf("(".repeat(MAX_CHARS), "9^9^9^9^9", "2^".repeat(1_999) + "2", "9".repeat(MAX_CHARS), "1/".repeat(1_999) + "3", "5000!".repeat(700), "1=\n".repeat(1_300)).forEach {
            val from = System.currentTimeMillis()
            val activity = open(writable(it))
            val took = System.currentTimeMillis() - from
            assertTrue("${it.take(12)} took $took ms", took < 10_000)
            activity.finish()
            compose.waitForIdle()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    // Dates, units and currencies past every range, alone and between two good lines, whose last result stays.
    // https://raw.githubusercontent.com/openjdk/jdk/jdk-21-ga/test/jdk/java/time/tck/java/time/TCKLocalDate.java#test_plus_longTemporalUnit_invalidTooLarge
    @Test
    fun hostileDatesAndUnitsAreAnswered() {
        fun answered(text: String, result: String?) {
            val activity = open(writable(text))
            if (result != null) assertTrue("${text.take(40)}: $result is not shown", shows(result))
            activity.finish()
            compose.waitForIdle()
            shadowOf(Looper.getMainLooper()).idle()
        }
        mapOf(
            Locale.UK to SheetEvalTest.HUGE_DATES + SheetEvalTest.HUGE_VALUES + "days until 31/12/9999",
            Locale.FRANCE to SheetEvalTest.HUGE_DATES_FR + SheetEvalTest.HUGE_VALUES_FR + "jours jusqu'au 31/12/9999"
        ).forEach { (language, texts) ->
            Locale.setDefault(language)
            texts.forEach {
                answered(it, null)
                // The panel cuts a text at its cap: the last line is there for the shorter ones.
                answered("2 + 3\n$it\n4 × 5", "20".takeIf { _ -> it.length < 100 })
            }
        }
    }

    // Characters that are not seen are dropped, as the paste does.
    @Test
    fun invisibleCharactersAreDropped() {
        open(writable("15\u200B00\u2060*12"))
        compose.onNodeWithText("18,000").assertExists()
        compose.onNodeWithText("1500*12").assertExists()
    }

    // No rates on the phone: no result, and the network is not asked.
    @Test
    fun aCurrencyWithoutRatesNeverAsksTheNetwork() {
        open(writable("100 EUR in USD"))
        assertTrue(!shows("Copy"))
        assertEquals(RatesState.IDLE, GlobalContext.get().get<Rates>().state.value)
    }

    @Test
    fun aCurrencyTakesTheRatesOnThePhone() {
        val file = File(app.filesDir, "rates.json")
        file.writeText("""{"date":"2026-12-01","fetched":0,"rates":{"EUR":"1","USD":"2"}}""")
        koin()
        open(writable("100 EUR in USD"))
        compose.onNodeWithText("200", substring = true).assertExists()
        // The rates are old, and still not asked for again.
        assertEquals(RatesState.IDLE, GlobalContext.get().get<Rates>().state.value)
    }

    @Test
    fun aPanelMadeAgainCalculatesAgain() {
        val controller = Robolectric.buildActivity(ProcessTextActivity::class.java, writable("1500*12")).setup()
        until { shows("18,000") }
        controller.recreate()
        until { shows("18,000") }
    }

    @Test
    fun thePanelHasATaskAffinityOfItsOwn() {
        val info = app.packageManager.getActivityInfo(ComponentName(app, ProcessTextActivity::class.java), 0)
        assertTrue(info.taskAffinity.isNullOrEmpty())
    }

    @Test
    fun aCutNeverSplitsAPair() {
        val text = "1".repeat(MAX_CHARS - 1) + "\uD83E\uDDEE" + "2"
        val clip = clip(text)!!
        assertTrue(clip.clipped)
        assertEquals(MAX_CHARS - 1, clip.text.length)
    }
}
