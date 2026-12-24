package com.yaz.calculator.feature.calc

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import android.content.ClipData
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.insert
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.text.drawText
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.NativeClipboard
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onLongClick
import com.yaz.calculator.ui.component.PillItem
import com.yaz.calculator.ui.component.PillMenu
import com.yaz.calculator.ui.component.PillMotion
import com.yaz.calculator.ui.component.rememberPillMenu
import com.yaz.calculator.ui.glass.LocalGlass
import com.yaz.calculator.ui.icon.AppIcons
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yaz.calculator.engine.CalcError
import com.yaz.calculator.engine.NumberStyle
import com.yaz.calculator.engine.Sym
import com.yaz.calculator.ui.component.ZoneSurface
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch

/**
 * The top of the calculator: the expression, written as the user's language
 * writes numbers, with its cursor and selection; the result as it is typed
 * under it (ExactCalculator: one display, no echo above); after "=", the
 * result in its place. The phone's keyboard never opens: the keys below are the keyboard,
 * and a hardware keyboard types directly (Enter or = gives the result).
 */
@OptIn(ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Display(vm: CalcViewModel, style: NumberStyle, memoryOn: Boolean, modifier: Modifier = Modifier, actions: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val focus = remember { FocusRequester() }
    // A new transformation whenever a stored result's digits arrive, so the line shows them.
    val refs = vm.shown.toMap()
    val output = remember(style, refs) { OutputTransformation { showIn(this, style) { refs[it] ?: "…" } } }
    val clipboard = LocalClipboard.current
    val swipeHaptics = com.yaz.calculator.ui.component.rememberHaptics()
    // A copy from the field gives no grouping mark; a paste of our own copy gives the exact value back.
    val spelling = remember(vm, style, clipboard) {
        SpelledClipboard(clipboard, { NumberStyle(style.point, null, style.point).show(vm.spelled(it)) }, { vm.isLastSaved(it, style) })
    }
    val menu = rememberPillMenu()
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    // A swipe across the display deletes the last character, one a swipe (Apple's Calculator);
    // the expression follows the finger a little and springs back.
    val nudge = remember { androidx.compose.animation.core.Animatable(0f) }
    val swipeScope = androidx.compose.runtime.rememberCoroutineScope()
    val settle = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    // A paste holding what means nothing here is refused whole: the field shakes, as ApiDemos' shake: a translate from 0
    // to 10 dp through cycle_7 (CycleInterpolator: sin(2 pi cycles t)) for its duration.
    // https://raw.githubusercontent.com/LineageOS/android_development/lineage-23.0/samples/ApiDemos/res/anim/shake.xml#translate
    val translate = remember { androidx.compose.animation.core.Animatable(0f) }
    val toXDelta = 10.dp
    val input = remember(vm, style) {
        InputTransformation {
            // After "=", what is put in starts again or goes on: it is never joined to the result's digits.
            val inserted = cleanIn(this, style, vm.evaluated)
            if (inserted == null) {
                feelIt(swipeHaptics, Feel.REJECT)
                swipeScope.launch {
                    translate.snapTo(0f)
                    // https://raw.githubusercontent.com/LineageOS/android_development/lineage-23.0/samples/ApiDemos/res/anim/shake.xml#translate
                    translate.animateTo(1f, tween(SHAKE_DURATION, easing = LinearEasing))
                }
            } else if (changes.changeCount > 0) {
                vm.cancelIfEvaluating()
                vm.switchToInput(inserted.firstOrNull(), this, inserted)
                // A stored value pasted in is worked out for the screen.
                inserted.filter(Sym::isRef).forEach(vm::showLater)
            }
        }
    }
    BoxWithConstraints(
        modifier
            .pointerInput(vm) {
                val reach = 40.dp.toPx()
                var travel = 0f
                var done = false
                detectHorizontalDragGestures(
                    onDragStart = { travel = 0f; done = false },
                    onDragEnd = { swipeScope.launch { nudge.animateTo(0f, settle) } },
                    onDragCancel = { swipeScope.launch { nudge.animateTo(0f, settle) } }
                ) { change, dx ->
                    change.consume()
                    travel += dx
                    swipeScope.launch { nudge.snapTo((travel * 0.3f).coerceIn(-reach / 2f, reach / 2f)) }
                    if (!done && kotlin.math.abs(travel) > reach) {
                        done = true
                        feelIt(swipeHaptics, vm.backspace())
                    }
                }
            }
    ) {
        val width = maxWidth
        val room = maxHeight
        // How many digits a result line holds, at the size results are written.
        val zero = measurer.measure("0", TextStyle(fontSize = RESULT_SIZE)).size.width
        val chars = with(density) { (width.toPx() / zero).toInt() } - 1
        LaunchedEffect(chars) { vm.measured(chars) }

        val shownText = style.show(vm.text.text.map { c -> if (Sym.isRef(c)) refs[c] ?: "…" else c.toString() }.joinToString(""))
        // After "=" the result takes the formula's place at once, at the formula's own size for it, as onResult does.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_ExactCalculator/lineage-24.0/src/com/android/calculator2/Calculator.java#onResult
        val size = fitSize(measurer, shownText, with(density) { width.roundToPx() }, MAX_SIZE, MIN_SIZE)
        // A change of the field's height is followed on the scheme, so that what is above the result glides.
        val follow = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
        val hasTrig = vm.text.text.contains("sin") || vm.text.text.contains("cos") || vm.text.text.contains("tan")

        Row(Modifier.align(Alignment.TopStart).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // A capsule is a tap: DEG/RAD switches the angle mode, M recalls the memory
            // (ExactCalculator's toggle_mode on click, https://github.com/LineageOS/android_packages_apps_ExactCalculator,
            // src/com/android/calculator2/Calculator.java onButtonClick; the keypad's own haptics).
            if (hasTrig) Badge(
                if (vm.degrees) "DEG" else "RAD",
                if (vm.degrees) "Degrees, switch to radians" else "Radians, switch to degrees"
            ) { vm.toggleDegrees(); feelIt(swipeHaptics, Feel.TICK) }
            if (memoryOn) Badge("M", "Use the memory") { feelIt(swipeHaptics, vm.memoryRecall()) }
        }
        // The actions stay under the result; the lines above them scroll when digits are unfolded.
        Column(Modifier.align(Alignment.BottomEnd).fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = room - ACTIONS_ROOM).verticalScroll(rememberScrollState(), reverseScrolling = true),
            horizontalAlignment = Alignment.End
        ) {
            // The expression and the line under it: the item its long press menu lifts.
            Column(Modifier.fillMaxWidth().then(menu.tracker), horizontalAlignment = Alignment.End) {
            // 07734 turns upside down into hELLO; 213786 is the app's ⵣ, glowing.
            val egg = if (vm.evaluated) Eggs.word(vm.previous) else null
            val words = toSpannableStringBuilder(shownText)
            if (egg != null) EggWord(egg, size) else CompositionLocalProvider(LocalClipboard provides spelling) {
                InterceptPlatformTextInput(interceptor = { _, _ -> awaitCancellation() }) {
                    // After "=" this box is the result: TalkBack says it once, and a long press opens its menu.
                    // CalculatorResult's live region: polite once there is a result to read.
                    Box(Modifier.fillMaxWidth().heightIn(min = if (vm.evaluated) 48.dp else 0.dp).testTag("field").semantics {
                        if (vm.evaluated) {
                            liveRegion = LiveRegionMode.Polite
                            contentDescription = words
                            onLongClick("More") { menu.open(); true }
                        }
                    }) {
                    // Drawn again when a stored result's digits arrive: the field keeps its first rendering otherwise.
                    // Its height is followed from outside, so that the new field glides from the old one's.
                    Box(Modifier.fillMaxWidth().animateContentSize(follow)) {
                    key(refs) {
                    BasicTextField(
                        state = vm.text,
                        inputTransformation = input,
                        outputTransformation = output,
                        lineLimits = TextFieldLineLimits.MultiLine(),
                        textStyle = TextStyle(
                            fontSize = size,
                            lineHeight = size * 1.12f,
                            textAlign = TextAlign.End,
                            color = colors.onBackground,
                            fontWeight = FontWeight.Light
                        ),
                        cursorBrush = SolidColor(colors.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = with(density) { size.toDp() } * 1.2f)
                            .graphicsLayer { translationX = nudge.value + toXDelta.toPx() * kotlin.math.sin(2.0 * Math.PI * SHAKE_CYCLES * translate.value).toFloat() }
                            .focusRequester(focus)
                            // CalculatorFormula says its expression in words.
                            .semantics { contentDescription = words.ifEmpty { "Expression" } }
                            .onPreviewKeyEvent { e ->
                                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when {
                                    e.key == Key.Enter || e.key == Key.NumPadEnter || e.key == Key.NumPadEquals ||
                                        e.key == Key.Equals && !e.isShiftPressed -> { vm.equals(); true }
                                    e.key == Key.Escape -> { vm.clear(); true }
                                    // As the delete key: after "=" back to the expression (Calculator's onDelete).
                                    e.key == Key.Backspace && vm.evaluated -> { vm.backspace(); true }
                                    else -> false
                                }
                            }
                    )
                    }
                    }
                    if (vm.evaluated) Box(Modifier.matchParentSize().pointerInput(menu) { detectTapGestures(onLongPress = { menu.open() }) })
                    }
                }
            }
            LaunchedEffect(refs) { runCatching { focus.requestFocus() } }

            val error = vm.error
            val line: String? = when {
                error != null -> errorText(error)
                vm.evaluated -> vm.exactForm?.let { "= " + style.show(it) }
                else -> vm.live?.let { style.show(it) }
            }
            // The result in words (Calzy), asked from its actions: in the line under the
            // result when that line is empty, under it otherwise.
            val spelt = if (vm.evaluated && vm.inWords) remember(vm.text.text, vm.shown.toMap()) { vm.resultText()?.let(::inWords) } else null
            // The live result, or the exact form, is copied or kept by a long press too.
            val held = line != null && error == null
            // The line keeps the height of a full size result, whatever it holds: nothing moves when it changes.
            Box(
                Modifier.fillMaxWidth().heightIn(min = maxOf(48.dp, with(density) { RESULT_LINE.toDp() }))
                    .then(
                        if (held) Modifier.pointerInput(menu) { detectTapGestures(onLongPress = { menu.open() }) }
                            .semantics(mergeDescendants = true) { onLongClick("More") { menu.open(); true } }
                        else Modifier
                    ),
                contentAlignment = Alignment.CenterEnd
            ) {
                // One line, as large as fits down to 16 sp. The exact form ("= p/q") is scrolled when it does not fit,
                // never cut (ExactCalculator's CalculatorResult: https://github.com/LineageOS/android_packages_apps_ExactCalculator/blob/lineage-22.2/app/src/main/java/com/android/calculator2/CalculatorResult.java);
                // an error that does not fit at 16 sp wraps.
                val text = line.orEmpty()
                val lineSize = fitSize(measurer, text, with(density) { width.roundToPx() }, RESULT_SIZE, 16.sp)
                val exactScroll = rememberScrollState()
                Text(
                    text,
                    style = TextStyle(fontSize = lineSize, textAlign = TextAlign.End),
                    color = if (error != null) LocalGlass.current?.errorTint ?: colors.error else colors.onSurfaceVariant,
                    maxLines = if (error != null) 2 else 1,
                    softWrap = error != null,
                    modifier = Modifier.fillMaxWidth().then(if (error == null) Modifier.horizontalScroll(exactScroll) else Modifier)
                        // CalculatorResult's live region, the live result and errors; "cleared" once nothing is left.
                        .semantics {
                            if (vm.saysCleared) announceClearedForAccessibility("cleared")
                            else if (!vm.evaluated && line != null) liveRegion = LiveRegionMode.Polite
                        }
                )
                if (line == null) Words(spelt)
            }
            if (line != null) Words(spelt)
            PillMenu(menu, menuResult(vm, swipeHaptics, "Copy", {
                swipeHaptics.done()
                scope.launch { vm.copyContent(style)?.let { clipboard.setClipEntry(ClipEntry(it)) } }
            }))
            }
        }
        actions()
        }
    }
}

@Composable
private fun EggWord(word: String, size: TextUnit) {
    val turn = remember(word) { androidx.compose.animation.core.Animatable(180f) }
    val spin = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(word) { turn.animateTo(0f, spin) }
    val glow = androidx.compose.animation.core.rememberInfiniteTransition(label = "egg")
    val breath by glow.animateFloat(8f, 28f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1200), androidx.compose.animation.core.RepeatMode.Reverse), label = "breath")
    val colors = MaterialTheme.colorScheme
    val lit = word == "ⵣ"
    Text(
        word,
        style = TextStyle(
            fontSize = if (lit) size * 1.6f else size,
            textAlign = TextAlign.End,
            fontWeight = FontWeight.Light,
            color = if (lit) LocalGlass.current?.headingTint ?: colors.primary else colors.onBackground,
            shadow = if (lit) androidx.compose.ui.graphics.Shadow(colors.primary, blurRadius = breath) else null
        ),
        modifier = Modifier.fillMaxWidth().graphicsLayer { rotationZ = turn.value }
    )
}

@Composable
private fun Words(words: String?) {
    // The words last shown stay while the line shrinks away.
    var last by remember { mutableStateOf("") }
    if (words != null) last = words
    val extent = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation/samples/src/main/java/androidx/compose/animation/samples/AnimatedVisibilitySamples.kt#ExpandShrinkVerticallySample
    AnimatedVisibility(
        visible = words != null,
        enter = expandVertically(animationSpec = extent),
        exit = shrinkVertically(animationSpec = extent),
    ) {
        // Content that needs to appear/disappear goes here:
        Text(
            words ?: last,
            style = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.End),
            color = LocalGlass.current?.headingTint ?: MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
        )
    }
}

@Composable
private fun Badge(text: String, label: String, onClick: () -> Unit) {
    ZoneSurface(shape = CircleShape, accent = true, onClick = onClick, modifier = Modifier.semantics { contentDescription = label }) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

/** A round action under the result: copy, share, memory ([sign] instead of an icon: M). */
@Composable
fun ResultAction(icon: ImageVector?, label: String, sign: String? = null, onClick: () -> Unit) {
    ZoneSurface(shape = CircleShape, modifier = Modifier.size(48.dp).semantics { contentDescription = label }, onClick = onClick) {
        Box(contentAlignment = Alignment.Center) {
            if (icon != null) Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            else Text(sign.orEmpty(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Says that nothing is left, on the result's line. */
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_ExactCalculator/lineage-24.0/src/com/android/calculator2/Calculator.java#announceClearedForAccessibility
// Android 16 deprecates announceForAccessibility: a polite live region says it.
private fun SemanticsPropertyReceiver.announceClearedForAccessibility(cleared: String) {
    liveRegion = LiveRegionMode.Polite
    contentDescription = cleared
}

/** A result's long press: copy it, or put it, or [of], in the memory. */
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_ExactCalculator/lineage-24.0/src/com/android/calculator2/CalculatorResult.java#onMenuItemClick
internal fun menuResult(
    vm: CalcViewModel,
    haptics: com.yaz.calculator.ui.component.Haptics,
    menu_copy: String,
    copyContent: () -> Unit,
    of: String? = null,
    deg: Boolean = vm.degrees
): List<PillItem> = listOf(
    PillItem(AppIcons.Copy, menu_copy, PillMotion.BOUNCE) { copyContent() },
    PillItem(AppIcons.Memory, "Keep in memory", PillMotion.DROP) { feelIt(haptics, vm.memoryStore(of, deg)) },
    PillItem(AppIcons.Add, "Add to memory", PillMotion.BOUNCE) { feelIt(haptics, vm.memoryAdd(of, deg)) },
    PillItem(AppIcons.Remove, "Subtract from memory", PillMotion.WIGGLE) { feelIt(haptics, vm.memorySubtract(of, deg)) }
)

fun errorText(error: CalcError): String = when (error) {
    CalcError.SYNTAX -> "Bad expression"
    CalcError.DIVIDE_BY_ZERO -> "Can't divide by 0"
    CalcError.DOMAIN -> "Not a number"
    CalcError.TOO_LARGE -> "Too large"
    CalcError.TIMEOUT -> "Value may be infinite or undefined"
}

/** The largest size between [min] and [max] at which [text] holds on one line of [width]; long ones wrap at [min]. */
internal fun fitSize(measurer: androidx.compose.ui.text.TextMeasurer, text: String, room: Int, max: TextUnit, min: TextUnit, style: TextStyle = TextStyle.Default): TextUnit {
    if (text.isEmpty()) return max
    val measured = measurer.measure(text, style.copy(fontSize = max), softWrap = false).size.width
    if (measured <= 0) return max
    return (max.value * (room * 0.97f / measured)).coerceIn(min.value, max.value).sp
}

/** The app's form shown as the user reads it: their decimal mark, their grouping, stored results written out. */
internal fun showIn(buffer: androidx.compose.foundation.text.input.TextFieldBuffer, style: NumberStyle, ref: (Char) -> String) {
    val original = buffer.asCharSequence().toString()
    val groups = style.groupsIn(original)
    var g = groups.size - 1
    for (i in original.indices.reversed()) {
        val c = original[i]
        when {
            Sym.isRef(c) -> buffer.replace(i, i + 1, style.show(ref(c)))
            c == Sym.POINT -> buffer.replace(i, i + 1, style.point.toString())
            c == Sym.EXP -> buffer.replace(i, i + 1, "E")
            // min(2,5) where the decimal mark is a point, min(2;5) where it is a comma.
            c == Sym.ARG -> buffer.replace(i, i + 1, if (style.point == ',') ";" else ",")
        }
        while (g >= 0 && groups[g] == i) {
            buffer.insert(i, style.group.toString())
            g--
        }
    }
}

/**
 * What a hardware keyboard or a paste put in, turned into the app's form; only
 * that is read, what was in the field already is left as it is. Returns what
 * was put in ("" for a deletion), or null when something in it means nothing
 * here: the whole edit is then refused.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun cleanIn(buffer: androidx.compose.foundation.text.input.TextFieldBuffer, style: NumberStyle, evaluated: Boolean = false): String? {
    var put = ""
    for (i in buffer.changes.changeCount - 1 downTo 0) {
        val range = buffer.changes.getRange(i)
        if (range.collapsed) continue
        val all = buffer.asCharSequence().toString()
        val inserted = all.substring(range.min, range.max)
        var before = all.substring(0, range.min)
        // The letters of a name typed one by one are read with what follows them.
        val named = inserted[0] == Sym.OPEN || inserted[0] in 'a'..'z' || inserted[0] in 'A'..'Z'
        val tail = if (named) before.takeLastWhile { it in 'a'..'z' || it in 'A'..'Z' } else ""
        before = before.dropLast(tail.length)
        val read = addChars(tail + inserted, if (evaluated) "" else before, all.substring(range.max), style)
        if (read == null || all.length - inserted.length - tail.length + read.length > Typing.MAX_LENGTH) {
            buffer.revertAllChanges()
            return null
        }
        if (read != tail + inserted) {
            buffer.replace(before.length, range.max, read)
            buffer.selection = TextRange(before.length + read.length)
        }
        put = read.removePrefix(tail) + put
    }
    return put
}

/** [moreChars], put between [before] and [after], in the app's form; null when a character cannot be read. */
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_ExactCalculator/lineage-24.0/src/com/android/calculator2/Calculator.java#addChars
// not ported: mUnprocessedChars (platform: the field keeps letters), explicit (platform: paste is longer), switchToInput (in app/src/main/java/com/yaz/calculator/feature/calc/CalcViewModel.kt#switchToInput), groupingSeparator (in app/src/main/java/com/yaz/calculator/engine/Format.kt#read), addExponent (platform: E stays written)
internal fun addChars(moreChars: String, before: String, after: String, style: NumberStyle): String? {
    val typed = moreChars.filterNot(::invisible)
    val chars = style.read(typed)
    var current = 0
    val len = chars.length
    val out = StringBuilder()
    while (current < len) {
        val c = chars[current]
        if (Character.isSpaceChar(c) || c.isWhitespace()) {
            ++current
            continue
        }
        val f = funForString(chars, current)
        if (f != null) {
            out.append(f)
            current = chars.indexOf(Sym.OPEN, current) + 1
            continue
        }
        val rest = chars.substring(current)
        // p typed, then i: the π is already there.
        if (c == 'i' && current == 0 && before.endsWith(Sym.PI)) {
            ++current
            continue
        }
        if (rest.startsWith("pi")) {
            out.append(Sym.PI)
            current += 2
            continue
        }
        // A name not finished keeps its letters: "=" then says it is no expression.
        if (rest.all { it in 'a'..'z' || it in 'A'..'Z' } && NAMES.keys.any { it.startsWith(rest) }) {
            out.append(rest)
            break
        }
        val k = keyForChar(c, out.lastOrNull() ?: before.lastOrNull()) ?: return null
        out.append(k)
        ++current
    }
    // Refuse to concatenate pasted content to a trailing constant.
    val first = out.firstOrNull()
    val last = before.lastOrNull()
    if (first != null && last != null && ((first.isDigit() || first == Sym.POINT) &&
        (Sym.isRef(last) || typed.length > 1 && (last.isDigit() || last == Sym.POINT)) ||
        // A stored value is a constant of its own, as CalculatorExpr's append takes it.
        Sym.isRef(first) && (last.isDigit() || last == Sym.POINT || Sym.isRef(last)))
    ) out.insert(0, Sym.TIMES)
    val end = out.lastOrNull()
    val next = after.firstOrNull()
    if (end != null && next != null && (end.isDigit() && Sym.isRef(next) || Sym.isRef(end) && (next.isDigit() || Sym.isRef(next)))) out.append(Sym.TIMES)
    return out.toString()
}

/** Characters that are not seen, which text copied from elsewhere carries: read without them, never refused. */
// https://raw.githubusercontent.com/PixelabsDev/Calculator/main/app/src/main/java/com/example/calculator/ExpressionFormatter.kt#L25-L34
private val INVISIBLE_CLIPBOARD_CHARS = setOf(
    '\u200B', // Zero-width space
    '\u200C', // Zero-width non-joiner
    '\u200D', // Zero-width joiner
    '\uFEFF', // BOM / Zero-width no-break space
    '\u2060', // Word joiner
    '\u200E', // Left-to-right mark
    '\u200F', // Right-to-left mark
    '\u00AD'  // Soft hyphen
)

/** ICU's number parser ignores the bidirectional controls. */
// https://raw.githubusercontent.com/unicode-org/icu/main/icu4j/main/core/src/main/java/com/ibm/icu/impl/StaticUnicodeSets.java#L235
internal fun invisible(c: Char) = c in INVISIBLE_CLIPBOARD_CHARS || UCharacter.hasBinaryProperty(c.code, UProperty.BIDI_CONTROL)

/** The key a character stands for. */
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_ExactCalculator/lineage-24.0/src/com/android/calculator2/KeyMaps.java#keyForChar
// not ported: mDecimalPt, mPiChar (in app/src/main/java/com/yaz/calculator/engine/Format.kt#read)
private fun keyForChar(c: Char, previous: Char?): Char? {
    if (Character.isDigit(c)) return c
    return when (c) {
        Sym.POINT, Sym.ARG, Sym.MINUS, Sym.PLUS, Sym.TIMES, Sym.DIVIDE, Sym.PI -> c
        Sym.POWER, Sym.FACT, Sym.PERCENT, Sym.OPEN, Sym.CLOSE, Sym.SQRT, Sym.SQUARE -> c
        // E after a number is its power of ten.
        'e' -> Sym.E
        'E' -> if (previous != null && (previous.isDigit() || previous == Sym.POINT)) Sym.EXP else Sym.E
        'p', 'P' -> Sym.PI
        'x' -> c
        else -> if (Sym.isRef(c)) c else null
    }
}

/** The name starting at [pos] and ending with the next "(", in the app's form; null if there is none. */
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_ExactCalculator/lineage-24.0/src/com/android/calculator2/KeyMaps.java#funForString
// not ported: validateMaps (platform: names not localized)
private fun funForString(s: String, pos: Int): String? {
    val parenPos = s.indexOf(Sym.OPEN, pos)
    if (parenPos != -1) {
        val funString = s.substring(pos, parenPos)
        return NAMES[funString]
    }
    return null
}

/** The names read, with what each writes: the app's own, and those of ExactCalculator and of keyboards. */
private val NAMES: Map<String, String> = Sym.FUNCTIONS.associate { it.dropLast(1) to it } + mapOf(
    "sqrt" to "${Sym.SQRT}${Sym.OPEN}",
    "asin" to "sin⁻¹(", "acos" to "cos⁻¹(", "atan" to "tan⁻¹(",
    "arcsin" to "sin⁻¹(", "arccos" to "cos⁻¹(", "arctan" to "tan⁻¹("
)

/** Copying from the expression gives its digits as the user reads them, never the app's private characters. */
private class SpelledClipboard(
    private val base: Clipboard,
    private val spell: (CharSequence) -> String,
    private val isLastSaved: (android.net.Uri) -> String?
) : Clipboard {
    // Our own copy, known by the URI it is tagged with, is pasted as the value it was (Calculator's onPaste).
    override suspend fun getClipEntry(): ClipEntry? {
        val entry = base.getClipEntry()
        val item = entry?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)
        val saved = item?.uri?.let(isLastSaved) ?: return entry
        return ClipEntry(ClipData.newPlainText("", saved))
    }
    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
        val text = clipEntry?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text
        base.setClipEntry(if (text != null) ClipEntry(ClipData.newPlainText("", spell(text))) else clipEntry)
    }
    override val nativeClipboard: NativeClipboard get() = base.nativeClipboard
}

internal val RESULT_SIZE = 34.sp
/** The result's line at full size. */
private val RESULT_LINE = 41.sp
/** The height kept under the expression for the actions row. */
private val ACTIONS_ROOM = 56.dp
private val MAX_SIZE = 64.sp
private val MIN_SIZE = 34.sp
/** shake.xml's duration, and cycle_7's cycles. */
private const val SHAKE_DURATION = 1000
private const val SHAKE_CYCLES = 7
