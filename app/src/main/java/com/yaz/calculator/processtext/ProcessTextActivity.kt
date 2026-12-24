/*
 * Ported from Language's text panel, GPL-3.0:
 * https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/main/java/com/yaz/language/processtext/ProcessTextActivity.kt
 * itself from DavidVentura/offline-translator, GPL-3.0, Copyright (C) 2024 David V.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * not ported: initial, share, listen, speak, releaseVoice, onStop, onDestroy (point 21)
 * not ported: translate (in app/src/main/java/com/yaz/calculator/engine/SheetEval.kt#evaluate)
 */
package com.yaz.calculator.processtext

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scrim
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.yaz.calculator.MainActivity
import com.yaz.calculator.core.Shortcuts
import com.yaz.calculator.data.rates.RateTable
import com.yaz.calculator.data.rates.Rates
import com.yaz.calculator.data.settings.SettingsStore
import com.yaz.calculator.data.settings.ThemeMode
import com.yaz.calculator.engine.NumberStyle
import com.yaz.calculator.engine.Outcome
import com.yaz.calculator.engine.SheetEval
import com.yaz.calculator.engine.UnifiedReal
import com.yaz.calculator.engine.Written
import com.yaz.calculator.engine.compute
import com.yaz.calculator.feature.calc.Typing
import com.yaz.calculator.feature.calc.addChars
import com.yaz.calculator.feature.sheet.shownOf
import com.yaz.calculator.feature.sheet.shownText
import com.yaz.calculator.feature.thumbArrangement
import com.yaz.calculator.ui.component.BoldButton
import com.yaz.calculator.ui.component.ButtonGap
import com.yaz.calculator.ui.component.LocalLeftHanded
import com.yaz.calculator.ui.component.OneHandedMode
import com.yaz.calculator.ui.component.PageGutter
import com.yaz.calculator.ui.component.ZoneSurface
import com.yaz.calculator.ui.glass.LocalGlass
import com.yaz.calculator.ui.glass.rememberGlassLook
import com.yaz.calculator.ui.theme.AppTheme
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.android.ext.android.inject

/** What the panel shows. Its texts live in memory alone. */
internal sealed interface Ui {
    data object Working : Ui

    /** [copied] is what Copy and Replace write: the result alone, no fraction before it and no "…" after it. */
    data class Done(val source: String, val result: String, val copied: String) : Ui

    data class Failed(val source: String) : Ui

    /** Longer than [MAX_CHARS]: half a calculation has no result. */
    data class TooLong(val source: String) : Ui
}

/** What Open hands to the app: the text, and its [expression] when the calculator can read it, else it goes to a new sheet. */
data class Handed(val text: String, val expression: String?)

private const val COPIED_MILLIS = 2000L
/** The calculator's live limit. */
private const val LIVE_MS = 1_500L
/** The rates' own file is read when the app starts: the panel waits for it this long, and never asks the network. */
private const val RATES_MS = 1_000L
private const val PROCESS_TEXT_READONLY = "android.intent.action.PROCESS_TEXT_READONLY"

/** "Calculate" in the text selection of any app: the sheet's reading of the text, over the app that asked. */
class ProcessTextActivity : ComponentActivity() {

    private val store: SettingsStore by inject()
    private val rates: Rates by inject()
    private val shown = MutableTransitionState(false)
    private var closing by mutableStateOf(false)
    private var ui by mutableStateOf<Ui>(Ui.Working)
    private var copied by mutableStateOf(false)
    private var copiedFor: Job? = null
    private var replaceable = false

    /** The text as an expression of the calculator, when it is one. */
    private var expression: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val clip = clip(incomingText())
        if (clip == null) {
            finish()
            return
        }
        // Upstream: READONLY is true when the extra is missing.
        replaceable = intent.action == Intent.ACTION_PROCESS_TEXT &&
            !runCatching { intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true) }.getOrDefault(true)
        setContent { Panel() }
        // Nothing is saved, so a panel made again calculates again; a turn of the screen does not make it again
        // (configChanges)
        if (clip.clipped) ui = Ui.TooLong(clip.text.trim())
        else lifecycleScope.launch { ui = calculate(clip.text) }
    }

    /** The incoming text as upstream reads it: EXTRA_PROCESS_TEXT, EXTRA_TEXT when absent. A malformed extra reads as nothing. */
    private fun incomingText(): CharSequence? = runCatching {
        when (intent.action) {
            Intent.ACTION_PROCESS_TEXT, PROCESS_TEXT_READONLY ->
                if (intent.hasExtra(Intent.EXTRA_PROCESS_TEXT)) intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
                else intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
            else -> null
        }
    }.getOrNull()

    /**
     * The text read as a sheet, off the main thread and within the live limit; its result is the last line's that has
     * one. Currencies take the rates already on the phone.
     */
    private suspend fun calculate(text: String): Ui {
        val style = NumberStyle.of(Locale.getDefault(), store.current.grouping)
        var needsRates = false
        var done: Ui.Done? = null
        var plain = true
        suspend fun evaluate(table: RateTable?): Outcome = compute(LIVE_MS) {
            val eval = SheetEval(style, table?.rates)
            val value = eval.evaluate(text, store.current.degrees).lastOrNull { it != null && it.curve == null && it.egg == null }
            needsRates = eval.needsRates
            if (value != null) {
                plain = value.measure == null && value.moment == null
                val whole = shownOf(value, ROOM)
                val brief = shownOf(value).takeIf { it.exact != null } ?: whole
                done = Ui.Done(text.trim(), shownText(brief, style), shownText(whole.copy(text = whole.text.removeSuffix("…"), exact = null), style))
            }
            Outcome.Value(UnifiedReal.ZERO, Written("", true, false))
        }
        var outcome = evaluate(rates.table.value)
        if (needsRates) {
            withTimeoutOrNull(RATES_MS) { rates.table.filterNotNull().first() }?.let { outcome = evaluate(it) }
        }
        // One line the calculator's own keys could write; a unit, a date or a name is left to the sheet.
        val line = text.trim()
        expression = if (plain && '\n' !in line) {
            addChars(line, "", "", style)?.takeIf { e -> e.length <= Typing.MAX_LENGTH && e.any(Char::isDigit) && 'x' !in e }
        } else null
        return done?.takeIf { outcome is Outcome.Value } ?: Ui.Failed(line)
    }

    private fun copy(done: Ui.Done) {
        val clipboard = getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText(null, done.copied))
        copied = true
        // "Copied" for as long as a short Toast, then the button's own word comes back
        copiedFor?.cancel()
        copiedFor = lifecycleScope.launch {
            delay(COPIED_MILLIS)
            copied = false
        }
    }

    /** Hands the result back to the app that selected the text. */
    private fun replace(done: Ui.Done) {
        setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, done.copied))
        close()
    }

    /** The app's own screens, the text handed in memory: no other app can put one there through an intent. */
    // https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/main/java/com/yaz/language/processtext/ProcessTextActivity.kt#openLanguage
    private fun openLanguage() {
        val text = clip(incomingText())?.text ?: return
        handed = Handed(text.trim(), expression)
        val open = Intent(this, MainActivity::class.java).setAction(Shortcuts.ACTION_TEXT)
        startActivity(open)
        cancel()
    }

    private fun cancel() {
        setResult(RESULT_CANCELED)
        close()
    }

    /** The sheet slides down, then the activity ends (Panel). */
    private fun close() {
        closing = true
        shown.targetState = false
    }

    @Composable
    private fun Panel() = PanelSurface(store) {
        LaunchedEffect(Unit) { shown.targetState = true }
        LaunchedEffect(closing, shown.currentState, shown.targetState) {
            if (closing && !shown.currentState && !shown.targetState) finish()
        }
        BackHandler(enabled = !closing, onBack = ::cancel)
        // The action, unless the sheet is already leaving; the kit's button gives its own feel.
        PanelSheet(
            shown = shown,
            state = ui,
            copied = copied,
            canReplace = replaceable,
            onCopy = { done -> if (!closing) copy(done) },
            onReplace = { done -> if (!closing) replace(done) },
            onOpen = { if (!closing) openLanguage() },
            onCancel = { if (!closing) cancel() }
        )
    }

    companion object {
        /** Digits a result is copied with. */
        private const val ROOM = 20

        private var handed: Handed? = null

        /** What Open left for the app, given once. */
        fun take(): Handed? = handed.also { handed = null }
    }
}

/**
 * The window of the panel: the app's theme and glass over a window that stays see-through, bars transparent.
 */
// https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/main/java/com/yaz/language/processtext/ProcessTextActivity.kt#Panel
@Composable
internal fun ComponentActivity.PanelSurface(store: SettingsStore, content: @Composable () -> Unit) {
    val settings by store.settings.collectAsState()
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    DisposableEffect(dark) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
        )
        onDispose { }
    }
    AppTheme(darkTheme = dark, pureBlack = settings.pureBlack, textScale = settings.textScale) {
        val look = rememberGlassLook(MaterialTheme.colorScheme, settings.glass)
        val hand = LocalLeftHanded provides (settings.oneHandedMode == OneHandedMode.START)
        CompositionLocalProvider(LocalGlass provides look, LocalContentColor provides MaterialTheme.colorScheme.onBackground, hand) {
            content()
        }
    }
}

/**
 * The sheet: a glass pane at the bottom of a dimmed window, over the app that asked. A tap outside cancels. The text
 * and its result are text, not zones (nothing to tap); only the actions are glass buttons.
 */
// https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/main/java/com/yaz/language/processtext/ProcessTextActivity.kt#PanelSheet
@Composable
internal fun PanelSheet(
    shown: MutableTransitionState<Boolean>,
    state: Ui,
    copied: Boolean,
    canReplace: Boolean,
    onCopy: (Ui.Done) -> Unit,
    onReplace: (Ui.Done) -> Unit,
    onOpen: () -> Unit,
    onCancel: () -> Unit,
) {
    // The scrim beside the sheet is one named action for TalkBack, as in androidx's ModalBottomSheet
    Box(
        Modifier
            .fillMaxSize()
            .semantics { isTraversalGroup = true },
        contentAlignment = Alignment.BottomCenter
    ) {
        Scrim(
            contentDescription = "Close",
            onClick = onCancel,
            color = androidx.compose.ui.graphics.Color.Transparent
        )
        // The sheet moves on the theme's motion scheme: the slide and its height are spatial, the fade an effect
        val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
        val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        val height = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
        AnimatedVisibility(
            visibleState = shown,
            enter = slideInVertically(spatial, initialOffsetY = { it }) + fadeIn(effects),
            exit = slideOutVertically(spatial, targetOffsetY = { it }) + fadeOut(effects),
            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars).padding(start = PageGutter, end = PageGutter, bottom = PageGutter)
        ) {
            // Taps on the sheet itself are not "outside": they stop here, with no action of their own to be read.
            Box(
                Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .pointerInput(Unit) { detectTapGestures {} }
            ) {
                ZoneSurface(shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth()) {
                    // The height changes smoothly from "Calculating" to the result; a sheet taller than the window scrolls
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.animateContentSize(height).verticalScroll(rememberScrollState()).padding(16.dp)
                    ) {
                        SheetContent(state, copied, canReplace, onCopy, onReplace, onOpen)
                    }
                }
            }
        }
    }
}

// https://raw.githubusercontent.com/213YaZ786/Language/main/app/src/main/java/com/yaz/language/processtext/ProcessTextActivity.kt#SheetContent
@Composable
private fun SheetContent(
    state: Ui,
    copied: Boolean,
    canReplace: Boolean,
    onCopy: (Ui.Done) -> Unit,
    onReplace: (Ui.Done) -> Unit,
    onOpen: () -> Unit,
) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    when (state) {
        Ui.Working -> Message("Calculating", quiet)
        is Ui.Failed -> {
            Source(state.source)
            Message("No result", MaterialTheme.colorScheme.onSurface)
            Actions(listOf(Action("Open", onOpen)))
        }
        is Ui.TooLong -> {
            Source(state.source)
            Message("Too long, only its start opens", MaterialTheme.colorScheme.onSurface)
            Actions(listOf(Action("Open", onOpen)))
        }
        is Ui.Done -> {
            Source(state.source)
            Text(
                state.result,
                style = MaterialTheme.typography.headlineMedium.copy(textDirection = TextDirection.Content),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            val actions = buildList {
                // What the tap answers takes the word's place, so nothing moves
                add(Action(if (copied) "Copied" else "Copy") { onCopy(state) })
                if (canReplace) add(Action("Replace") { onReplace(state) })
                add(Action("Open", onOpen))
            }
            Actions(actions)
        }
    }
}

/** The text selected, two lines of it at most. */
@Composable
private fun Source(source: String) {
    Text(
        source,
        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        // The whole width, so the "…" after a short second line takes no letter of it.
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun Message(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = color,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}

private class Action(val label: String, val onClick: () -> Unit)

/**
 * Glass buttons two to a row, filling the width; an odd last one takes the whole row. The first is the main action.
 * Words wrap, nothing has a fixed size.
 */
@Composable
private fun Actions(actions: List<Action>) {
    Column(verticalArrangement = Arrangement.spacedBy(ButtonGap), modifier = Modifier.fillMaxWidth()) {
        var first = true
        actions.chunked(2).forEach { row ->
            Row(horizontalArrangement = thumbArrangement(Arrangement.spacedBy(ButtonGap)), modifier = Modifier.fillMaxWidth()) {
                row.forEach { action ->
                    BoldButton(onClick = action.onClick, filled = first, modifier = Modifier.weight(1f)) {
                        Text(action.label, textAlign = TextAlign.Center)
                    }
                    first = false
                }
            }
        }
    }
}
