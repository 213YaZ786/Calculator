package com.yaz.calculator.feature.advanced

import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.calculator.data.advanced.Window
import com.yaz.calculator.engine.Curve
import com.yaz.calculator.engine.NumberStyle
import com.yaz.calculator.engine.programs.Figure
import com.yaz.calculator.engine.programs.P2
import com.yaz.calculator.engine.programs.Scene
import com.yaz.calculator.engine.programs.Shape2
import com.yaz.calculator.engine.programs.Shape3
import com.yaz.calculator.engine.programs.Vec3
import com.yaz.calculator.navigation.Asked
import com.yaz.calculator.navigation.CalculatorApp
import com.yaz.calculator.screenshot.ScreenshotBase
import com.yaz.calculator.screenshot.Seeds
import com.yaz.calculator.ui.theme.AppSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The graph, the figures and the scenes drawn at every size, down to none.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt#CallMotionBehaviourTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class PlotterSizesTest : ScreenshotBase() {

    private val style = NumberStyle('.', ',', ',')
    private val curve = checkNotNull(Curve.of("x^2−3", false))
    private val lengths = listOf(300, 40, 12, 1, 0)
    private val low = lengths.map { DpSize(300.dp, it.dp) }
    private val narrow = lengths.map { DpSize(it.dp, 300.dp) }

    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt#frames
    private fun frames(count: Int) = repeat(count) {
        Thread.sleep(2)
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.onRoot().captureToImage()
    }

    private fun page(content: @Composable () -> Unit) = compose.activity.setContent {
        CompositionLocalProvider(LocalInspectionMode provides true) {
            compose.activity.AppSurface { Box(Modifier.fillMaxSize()) { content() } }
        }
    }

    // Each size really drawn, the largest first: the message names the first that fails.
    private fun drawnAt(sizes: List<DpSize>, content: @Composable (DpSize) -> Unit) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        show(Seeds.quiet)
        val size = mutableStateOf(sizes.first())
        page { content(size.value) }
        sizes.forEach {
            size.value = it
            rest()
            try {
                compose.onRoot().captureToImage()
            } catch (e: RuntimeException) {
                throw AssertionError("not drawn at $it: $e", e)
            }
        }
    }

    @Composable
    private fun Plot(size: DpSize, window: Window = Window()) = Plotter(
        listOf(curve to Color.Red), window, {}, style, Modifier.requiredSize(size),
        marks = listOf(Mark(1.7320508, 0.0, 0, CalcKind.ZEROS) to Color.Red),
        shade = Shade(0, -1.0, 1.0, -5.33) to curve,
        shadeColor = Color.Red,
        traced = 2.0
    )

    private val figure = Figure(
        listOf(
            Shape2.Curve({ it * it }, label = "f"),
            Shape2.Curve({ -it }, label = "g"),
            Shape2.Area({ it * it }, 0.0, 2.0, label = "A"),
            Shape2.Arrow(P2(0.0, 0.0), P2(2.0, 1.0), label = "u"),
            Shape2.Point(P2(1.0, 1.0), label = "P")
        )
    )

    private val scene = Scene(
        listOf(
            Shape3.Point(Vec3(1.0, 1.0, 1.0), label = "P"),
            Shape3.Arrow(Vec3.ZERO, Vec3(2.0, 1.0, 0.0), label = "u"),
            Shape3.Plane(Vec3.ZERO, Vec3(0.0, 0.0, 1.0), label = "Plane")
        )
    )

    @Test
    fun aLowGraph() = drawnAt(low) { Plot(it) }

    @Test
    fun aNarrowGraph() = drawnAt(narrow) { Plot(it) }

    @Test
    fun aLowFigure() = drawnAt(low) { FigureView(figure, style, Modifier.requiredSize(it), it.height, instant = true) }

    @Test
    fun aNarrowFigure() = drawnAt(narrow) { FigureView(figure, style, Modifier.requiredSize(it), it.height, instant = true) }

    @Test
    fun aLowScene() = drawnAt(low) { SceneView(scene, Modifier.requiredSize(it), it.height) }

    @Test
    fun aNarrowScene() = drawnAt(narrow) { SceneView(scene, Modifier.requiredSize(it), it.height) }

    // Steps under x's own precision: the axes are counted, never waited for.
    @Test
    fun aWindowUnderThePrecisionOfItsPlaceEnds() = listOf(1e9 to 1e-6, 1e10 to 4e-6).forEach { (place, width) ->
        val window = Window(place, place + width, place, place + width)
        drawnAt(low.take(1)) { size ->
            val measurer = rememberTextMeasurer()
            Canvas(Modifier.requiredSize(size)) {
                var asked = 0
                fun place(v: Double, from: Double, length: Float): Float {
                    check(asked++ < 1000) { "the axes never end" }
                    return ((v - from) / width * length).toFloat()
                }
                gridAndAxes(
                    window, measurer, TextStyle(fontSize = 14.sp), style, Color.Gray, Color.Black,
                    { place(it, window.xMin, this.size.width) }, { this.size.height - place(it, window.yMin, this.size.height) }
                )
            }
        }
        drawnAt(low.take(1)) { Plot(it, window) }
    }

    @Test
    fun everyNumberIsWritten() {
        val values = listOf(5e-324, -5e-324, 1e-320, Double.MAX_VALUE, -Double.MAX_VALUE, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)
        val failed = values.filter { v -> runCatching { number(v, style, 3) }.getOrDefault("").isBlank() }
        assertEquals(emptyList<Double>(), failed)
        assertEquals("4.94×10⁻³²⁴", number(5e-324, style, 3))
        assertEquals("−4.94×10⁻³²⁴", number(-5e-324, style, 3))
        assertEquals("1×10⁻³²⁰", number(1e-320, style, 3))
        assertEquals("1.8×10³⁰⁸", number(Double.MAX_VALUE, style, 3))
    }

    // A tab opened frame by frame to rest, each frame drawn.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt#frames
    private fun open(tab: String, tap: () -> Unit = { tab(tab).performClick() }) {
        compose.mainClock.autoAdvance = false
        tap()
        frames(40)
        compose.mainClock.autoAdvance = true
        rest()
        compose.onRoot().captureToImage()
        assertEquals("$tab is not open", true, tab(tab).fetchSemanticsNode().config[SemanticsProperties.Selected])
    }

    private fun tab(label: String) = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText(label))

    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt#frames
    private fun opensThenTurns(upright: String, turned: String, fontScale: Float, graph: () -> Unit) {
        val scale = RuntimeEnvironment.getFontScale()
        try {
            RuntimeEnvironment.setQualifiers(upright)
            RuntimeEnvironment.setFontScale(fontScale)
            show(Seeds.used.copy(settings = Seeds.settings.copy(scientificOpen = true)))
            // The same content before and after the turn: what it saves comes back.
            val app = @Composable { CalculatorApp(remember { mutableStateOf<Asked?>(null) }) }
            page(app)
            rest()
            compose.onAllNodesWithContentDescription("Advanced mode").onFirst().performClick()
            rest()
            graph()
            open("f(x)")
            graph()
            RuntimeEnvironment.setQualifiers(turned)
            compose.activityRule.scenario.recreate()
            page(app)
            rest()
            compose.onRoot().captureToImage()
            assertTrue("the graph is gone", compose.onAllNodesWithContentDescription("Graph").fetchSemanticsNodes().isNotEmpty())
        } finally {
            RuntimeEnvironment.setFontScale(scale)
        }
    }

    @Test
    fun theGraphOpensOnAPhoneThenTurned() = opensThenTurns("w411dp-h914dp-420dpi", "w914dp-h411dp-land-420dpi", 1f) { open("Graph") }

    // Robolectric draws no system bar: the same phone less its status bar under a tall cutout (76 dp) and its three buttons (48 dp).
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt#theNameStandsStillAcrossPhasesAtDoubleFont
    @Test
    fun theGraphOpensOnAPhoneLessItsBarsThenTurned() = opensThenTurns("w411dp-h790dp-420dpi", "w790dp-h411dp-land-420dpi", 1f) { open("Graph") }

    // The keys leave no room to the tabs there: the graph is reached by its Zoom key.
    @Test
    fun theGraphOpensOnASmallPhoneThenTurned() = opensThenTurns("w320dp-h533dp-hdpi", "w533dp-h320dp-land-hdpi", 1.3f) {
        compose.onAllNodesWithContentDescription("Zoom").onFirst().performClick()
        rest()
        open("Graph") { compose.onAllNodesWithText("Standard").onFirst().performClick() }
    }
}
