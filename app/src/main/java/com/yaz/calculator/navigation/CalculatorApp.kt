package com.yaz.calculator.navigation

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.compose.material3.Surface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.yaz.calculator.ui.component.StartRevealOverlay
import com.yaz.calculator.ui.component.StartRevealState
import com.yaz.calculator.ui.component.startRevealHole
import com.yaz.calculator.ui.glass.glassGround
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.yaz.calculator.BuildConfig
import com.yaz.calculator.data.history.Entry
import com.yaz.calculator.data.settings.SettingsStore
import com.yaz.calculator.data.sheets.SheetStore
import com.yaz.calculator.engine.NumberStyle
import com.yaz.calculator.feature.calc.CalcScreen
import com.yaz.calculator.feature.calc.CalcViewModel
import com.yaz.calculator.feature.convert.ConvertScreen
import com.yaz.calculator.feature.convert.ConvertViewModel
import com.yaz.calculator.feature.main.WelcomeScreen
import com.yaz.calculator.feature.settings.SettingsScreen
import com.yaz.calculator.feature.sheet.SheetScreen
import com.yaz.calculator.feature.sheet.SheetsScreen
import com.yaz.calculator.processtext.Handed
import com.yaz.calculator.ui.component.FloatingAction
import com.yaz.calculator.ui.component.FloatingFrame
import com.yaz.calculator.ui.component.FloatingPane
import com.yaz.calculator.ui.component.FloatingTop
import com.yaz.calculator.ui.component.UpdatePrompt
import com.yaz.calculator.ui.component.rememberHaptics
import com.yaz.calculator.ui.glass.LocalGlass
import com.yaz.calculator.ui.icon.AppIcons
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

/** The app's three places, side by side under one switch. */
enum class Mode(val label: String, val icon: ImageVector) {
    CALCULATOR("Calculator", AppIcons.Calculate),
    CONVERT("Convert", AppIcons.Convert),
    SHEETS("Sheets", AppIcons.Sheet)
}

/** What a shortcut on the app's icon, or Open on the panel of the selected text, asked for. */
sealed interface Asked {
    data object Convert : Asked
    data object NewSheet : Asked
    // https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/main/java/com/yaz/language/processtext/ProcessTextActivity.kt#openLanguage
    data class Text(val handed: Handed) : Asked
}

object Routes {
    const val MAIN = "main"
    const val SETTINGS = "settings"
    const val SHEET = "sheet/{id}"
    fun sheet(id: String) = "sheet/$id"
}

@Composable
fun CalculatorApp(asked: MutableState<Asked?>) {
    val nav = rememberNavController()
    val store: SettingsStore = koinInject()
    val sheets: SheetStore = koinInject()
    val settings by store.settings.collectAsState()
    val locale = LocalConfiguration.current.locales[0]
    val style = remember(locale, settings.grouping) { NumberStyle.of(locale, settings.grouping) }
    var mode by rememberSaveable { mutableStateOf(Mode.CALCULATOR) }
    // The expression handed by the panel, kept until the calculator is on screen (the guide or Settings may be there).
    var handed by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(asked.value) {
        when (val it = asked.value) {
            Asked.Convert -> mode = Mode.CONVERT
            Asked.NewSheet -> {
                mode = Mode.SHEETS
                // With the app closed: the sheet is made once the others are read.
                sheets.loaded.first { it }
                // The sheets not read: the list's own page says so.
                if (!sheets.isError.value) nav.navigate(Routes.sheet(sheets.create().id))
            }
            is Asked.Text -> if (it.handed.expression != null) {
                mode = Mode.CALCULATOR
                handed = it.handed.expression
                nav.popBackStack(Routes.MAIN, inclusive = false)
            } else {
                mode = Mode.SHEETS
                sheets.loaded.first { it }
                if (!sheets.isError.value) {
                    val sheet = sheets.create()
                    sheets.write(sheet.id, it.handed.text)
                    nav.navigate(Routes.sheet(sheet.id))
                }
            }
            null -> Unit
        }
        asked.value = null
    }

    NavHost(nav, startDestination = Routes.MAIN) {
        composable(Routes.MAIN) {
            Main(nav, style, mode, handed, { handed = null }) { mode = it }
        }
        composable(Routes.SETTINGS) {
            ReadableScroll { SettingsScreen(onBack = { nav.popBackStack() }) }
        }
        composable(Routes.SHEET) { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            ReadableScroll { SheetScreen(id, style, onBack = { nav.popBackStack() }) }
        }
    }
    PlainBack(nav)
}

/**
 * The three places, the guide over them until closed, and the app opening from the Start button.
 * https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/main/java/com/yaz/contacts/navigation/ContactsApp.kt#Main
 * not ported: Main's list, wide list and page, add button and glass backdrop (platform: the calculator's own three places)
 */
@Composable
private fun Main(nav: NavHostController, style: NumberStyle, mode: Mode, handed: String?, onHanded: () -> Unit, onMode: (Mode) -> Unit) {
    val store: SettingsStore = koinInject()
    var showWelcome by rememberSaveable { mutableStateOf(!store.current.welcomeSeen) }
    val settings by store.settings.collectAsState()
    // Settings > Guide asks for the welcome pages again: the button then reads Done.
    var reopened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(settings.welcomeSeen) {
        if (!settings.welcomeSeen) {
            if (!showWelcome) reopened = true
            showWelcome = true
        }
    }
    if (!showWelcome) UpdatePrompt(settings.updates, BuildConfig.VERSION_NAME)

    Box(Modifier.fillMaxSize()) {
        // Not drawn under the guide, so TalkBack and the keyboard never reach what is hidden.
        if (!showWelcome) MainScreen(nav, style, mode, handed, onHanded, onMode)
        // The guide stays drawn while the app opens from the Start button outward. Not saved: a turn of the screen ends it.
        val startReveal = remember { StartRevealState() }
        var revealing by remember { mutableStateOf(false) }
        LaunchedEffect(revealing) {
            if (revealing) startReveal.startRipple { revealing = false }
        }

        // [origin] is the Start button's centre, null when the guide closes any other way (back).
        fun closeWelcome(origin: Offset? = null) {
            showWelcome = false
            reopened = false
            if (!store.current.welcomeSeen) store.update { it.copy(welcomeSeen = true) }
            if (origin != null && origin != Offset.Unspecified) {
                startReveal.origin = origin
                startReveal.currentPlayTime = 0f
                revealing = true
            }
        }
        BackHandler(enabled = showWelcome) { closeWelcome() }

        // Above the app. A Surface also stops touches from reaching the screen underneath.
        if (showWelcome || revealing) {
            // Opaque over the app, with the page's ground and its ambient light. While the reveal runs, a hole opens in it.
            Surface(
                Modifier
                    .fillMaxSize()
                    .then(if (revealing) Modifier.startRevealHole(startReveal) else Modifier)
                    .glassGround(LocalGlass.current, MaterialTheme.colorScheme.background),
                color = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onBackground
            ) {
                Readable {
                    WelcomeScreen(reopened = reopened, onStart = { origin -> closeWelcome(origin) })
                }
            }
        }
        // The sparkle ripple over the guide and the app, gone with the reveal.
        if (revealing) StartRevealOverlay(startReveal)
    }
}

@Composable
private fun MainScreen(nav: NavHostController, style: NumberStyle, mode: Mode, handed: String?, onHanded: () -> Unit, onMode: (Mode) -> Unit) {
    val calc: CalcViewModel = koinViewModel()
    val convert: ConvertViewModel = koinViewModel()
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(handed) {
        if (handed == null) return@LaunchedEffect
        // The calculator's own display, as a line of the history taken back.
        historyOpen = false
        if (calc.advanced) calc.toggleAdvanced()
        if (calc.programmer) calc.toggleProgrammer()
        calc.takeExpression(Entry(handed, "", "", calc.degrees, System.currentTimeMillis()))
        onHanded()
    }
    BackHandler(historyOpen) { historyOpen = false }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // A tablet lying down; a phone on its side keeps its height for the keys.
        val sideHistory = maxWidth > maxHeight * 1.1f && maxWidth >= 840.dp && maxHeight >= 480.dp && !calc.advanced
        // The list in view is what a drag on the header scrolls: the history (drawn from the bottom) or the sheets.
        val historyState = androidx.compose.foundation.lazy.rememberLazyListState()
        val sheetsGrid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
        FloatingFrame(
            bottom = 0.dp,
            scroll = when (mode) {
                Mode.CALCULATOR -> if (historyOpen || sideHistory) historyState else null
                Mode.SHEETS -> sheetsGrid
                else -> null
            },
            reverseLayout = mode == Mode.CALCULATOR,
            top = {
                FloatingTop(
                    title = null,
                    leading = {
                        if (mode == Mode.CALCULATOR && !sideHistory) {
                            FloatingAction(if (historyOpen) AppIcons.Close else AppIcons.History, if (historyOpen) "Close the history" else "History", onClick = {
                                historyOpen = !historyOpen
                            })
                        }
                    },
                    center = { ModeSwitch(mode) { historyOpen = false; calc.cancelIfEvaluating(); onMode(it) } },
                    trailing = { FloatingAction(AppIcons.Settings, "Settings", onClick = { nav.navigate(Routes.SETTINGS) }) }
                )
            }
        ) { padding ->
            val slide = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
            val resize = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
            val shade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation/samples/src/main/java/androidx/compose/animation/samples/AnimatedContentSamples.kt#SimpleAnimatedContentSample
            AnimatedContent(
                targetState = mode,
                transitionSpec = {
                    val forward = targetState.ordinal > initialState.ordinal
                    ((slideInHorizontally(slide) { if (forward) it / 3 else -it / 3 } + fadeIn(shade)) togetherWith
                        (slideOutHorizontally(slide) { if (forward) -it / 3 else it / 3 } + fadeOut(shade)))
                        .using(SizeTransform { _, _ -> resize })
                },
                label = "mode"
            ) { m ->
                when (m) {
                    Mode.CALCULATOR -> CalcScreen(calc, style, padding, historyOpen, historyState) { historyOpen = it }
                    Mode.CONVERT -> ConvertScreen(convert, style, padding)
                    Mode.SHEETS -> SheetsScreen(padding, sheetsGrid) { nav.navigate(Routes.sheet(it)) }
                }
            }
        }
    }
}

/**
 * The switch between the three places: a pill of glass, the place chosen
 * in a drop of the accent; icons only.
 */
@Composable
private fun ModeSwitch(mode: Mode, onMode: (Mode) -> Unit) {
    val haptics = rememberHaptics()
    val accent = LocalGlass.current?.accentTint ?: MaterialTheme.colorScheme.secondaryContainer
    // The chosen place's drop of accent slides from one to the other.
    val at by androidx.compose.animation.core.animateFloatAsState(
        Mode.entries.indexOf(mode).toFloat(),
        MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "tab"
    )
    FloatingPane(shape = CircleShape, modifier = Modifier.fillMaxWidth()) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(4.dp)) {
            val width = maxWidth / Mode.entries.size
            Box(
                Modifier
                    .offset(x = width * at)
                    .width(width)
                    .height(TAB_HEIGHT)
                    .background(accent, CircleShape)
            )
            Row(Modifier.fillMaxWidth()) {
                Mode.entries.forEach { m ->
                    val on = m == mode
                    Column(
                        Modifier
                            .weight(1f)
                            .height(TAB_HEIGHT)
                            .clip(CircleShape)
                            .clickable(role = Role.Tab) {
                                if (!on) {
                                    haptics.firm()
                                    onMode(m)
                                }
                            }
                            .semantics { contentDescription = m.label },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        // Icons alone, large enough to read at a glance; the name stays for TalkBack.
                        Icon(
                            m.icon,
                            contentDescription = null,
                            tint = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
        }
    }
}

/** The tabs' height: the place switch is reached at a glance and a thumb. */
private val TAB_HEIGHT = 52.dp
