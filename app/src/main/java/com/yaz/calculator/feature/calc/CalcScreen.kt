package com.yaz.calculator.feature.calc

import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.text.style.TextAlign
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.yaz.calculator.ui.component.PageGutter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.yaz.calculator.data.settings.SettingsStore
import com.yaz.calculator.engine.NumberStyle
import com.yaz.calculator.engine.Sym
import com.yaz.calculator.ui.component.PillItem
import com.yaz.calculator.ui.component.PillMenu
import com.yaz.calculator.ui.component.PillMotion
import com.yaz.calculator.ui.component.rememberHaptics
import com.yaz.calculator.ui.component.rememberPillMenu
import com.yaz.calculator.ui.icon.AppIcons
import com.yaz.calculator.ui.glass.LocalGlass
import com.yaz.calculator.ui.glass.groundHere
import androidx.compose.material3.MaterialTheme
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import com.yaz.calculator.feature.advanced.AdvancedScreen
import com.yaz.calculator.feature.advanced.AdvancedViewModel
import org.koin.androidx.compose.koinViewModel
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.size
import com.yaz.calculator.ui.component.ZoneSurface
import com.yaz.calculator.ui.component.SparkleRipple
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import org.koin.compose.koinInject

/**
 * The calculator. A phone held upright: the display over the keys, the
 * scientific keys on a band that unfolds. Turned sideways: every key at
 * once. A large tablet: the history beside it, always there.
 */
@Composable
fun CalcScreen(
    vm: CalcViewModel,
    style: NumberStyle,
    padding: PaddingValues,
    historyOpen: Boolean,
    historyState: androidx.compose.foundation.lazy.LazyListState,
    onHistory: (Boolean) -> Unit
) {
    val store: SettingsStore = koinInject()
    val settings by store.settings.collectAsState()
    val ledger by vm.entries.collectAsState()
    val haptics = rememberHaptics()
    val density = LocalDensity.current

    // AOSP Calculator's clear: a disc of the accent grows from the key over the
    // display (and the status bar), the expression cleared under it, then it fades.
    var displayRect by remember { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    var origin by remember { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val reveal = remember { androidx.compose.animation.core.Animatable(0f) }
    val fade = remember { androidx.compose.animation.core.Animatable(0f) }
    val sparkleRipple = remember { if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) SparkleRipple() else null }
    val sparkle = remember { androidx.compose.animation.core.Animatable(0f) }
    var sparkleStart by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    androidx.compose.runtime.LaunchedEffect(vm.reveals) {
        if (vm.reveals == vm.revealsPlayed) return@LaunchedEffect
        vm.revealsPlayed = vm.reveals
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU && sparkleRipple != null && vm.sparkles) {
            // Android 12's sparkle ripple, at RippleAnimationSession's pace.
            vm.clear()
            sparkleStart = android.os.SystemClock.uptimeMillis()
            sparkle.snapTo(0f)
            sparkle.animateTo(0.5f, tween(SparkleRipple.ENTER_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            sparkle.animateTo(1f, tween(SparkleRipple.EXIT_MS, easing = androidx.compose.animation.core.LinearEasing))
            sparkle.snapTo(0f)
            return@LaunchedEffect
        }
        fade.snapTo(1f)
        reveal.snapTo(0f)
        // Cleared as the reveal starts (AOSP's onAnimationStart): what is typed meanwhile stays.
        vm.clear()
        reveal.animateTo(1f, tween(REVEAL_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        fade.animateTo(0f, tween(FADE_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        reveal.snapTo(0f)
    }
    val accent = MaterialTheme.colorScheme.primary
    // The scientific eggs (φ, c, Avogadro), each played once after its "=".
    var warp by remember { androidx.compose.runtime.mutableStateOf(false) }
    if (warp) LightSpeed { warp = false }
    val egg = remember { androidx.compose.animation.core.Animatable(0f) }
    var eggStart by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    val eggText = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.runtime.LaunchedEffect(vm.scienceEggs) {
        if (vm.scienceEggs == vm.scienceEggsPlayed) return@LaunchedEffect
        vm.scienceEggsPlayed = vm.scienceEggs
        val kind = vm.scienceEgg ?: return@LaunchedEffect
        // c has its own full-screen jump to light speed.
        if (kind == ScienceEgg.LIGHT) { warp = true; return@LaunchedEffect }
        haptics.done()
        eggStart = android.os.SystemClock.uptimeMillis()
        egg.snapTo(0f)
        egg.animateTo(1f, tween(kind.millis(), easing = androidx.compose.animation.core.LinearEasing))
        egg.snapTo(0f)
    }
    // The history over the calculator: once it is there and settled, what it covers is neither drawn nor read.
    val history = remember { MutableTransitionState(historyOpen) }
    history.targetState = historyOpen
    val motion = MaterialTheme.motionScheme

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .drawWithContent {
                drawContent()
                val playing = vm.scienceEgg
                if (playing != null && egg.value > 0f && egg.value < 1f) {
                    val area = androidx.compose.ui.geometry.Rect(displayRect.left - origin.x, displayRect.top - origin.y, displayRect.right - origin.x, displayRect.bottom - origin.y)
                    val result = Offset(area.right - area.width * 0.18f, area.bottom - area.height * 0.3f)
                    val elapsed = android.os.SystemClock.uptimeMillis() - eggStart
                    // The sparkle's phase exists from Android 13, as the ripple does.
                    val phase = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) eggStart % 100_000 + elapsed * SparkleRipple.PHASE_PER_MS else 0f
                    scienceEgg(playing, egg.value, area, result, sparkleRipple, phase, eggText, accent)
                }
                if (sparkleRipple != null && sparkle.value > 0f && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    // Over the whole screen, from ⌫.
                    val centre = vm.clearFrom - origin
                    val far = listOf(Offset.Zero, Offset(size.width, 0f), Offset(0f, size.height), Offset(size.width, size.height)).maxOf { (it - centre).getDistance() }
                    val elapsed = android.os.SystemClock.uptimeMillis() - sparkleStart
                    // RippleShader.setRadius: the bounds' radius × 2.3.
                    sparkleRipple.update(centre, size, far * 2.3f, sparkle.value, sparkleStart % 100_000 + elapsed * SparkleRipple.PHASE_PER_MS, accent.copy(alpha = 0.45f), androidx.compose.ui.graphics.Color.White)
                    drawRect(androidx.compose.ui.graphics.ShaderBrush(sparkleRipple.shader))
                }
                if (reveal.value > 0f && fade.value > 0f) {
                    val area = androidx.compose.ui.geometry.Rect(displayRect.left - origin.x, 0f, displayRect.right - origin.x, displayRect.bottom - origin.y)
                    val centre = vm.clearFrom - origin
                    val far = listOf(area.topLeft, area.topRight, area.bottomLeft, area.bottomRight).maxOf { (it - centre).getDistance() }
                    clipRect(area.left, area.top, area.right, area.bottom) {
                        drawCircle(accent.copy(alpha = fade.value), radius = far * reveal.value, center = centre)
                    }
                }
            }
    ) {
        val maxW = maxWidth
        val maxH = maxHeight
        val wide = maxWidth > maxHeight * 1.1f
        // The advanced mode takes the whole width.
        val sideHistory = wide && maxWidth >= 840.dp && maxHeight >= 480.dp && !vm.advanced
        val tablet = !wide && maxWidth >= 600.dp
        val sciOpen = tablet || settings.scientificOpen

        val basic = basicKeys(vm, style)
        val bottom = Modifier.padding(bottom = 12.dp)

        val covered = !sideHistory && history.currentState && history.targetState && history.isIdle
        Row(
            Modifier
                .fillMaxSize()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) { if (!covered) placeable.place(0, 0) }
                }
                .then(if (covered) Modifier.semantics { hideFromAccessibility() } else Modifier)
        ) {
            // Beside the history, the calculator as wide as its keys need to be near round
            // (seven columns, 58 % of the height), the history taking the rest.
            val available = maxH - padding.calculateTopPadding()
            val calcWidth = if (sideHistory) minOf(maxW * 0.7f, ((available * 0.58f - 32.dp) / 5) * 7 * 1.12f + 60.dp + PageGutter * 2) else maxW
            if (sideHistory) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    // Its last line level with the keys' bottom row: the keys' margin and the navigation bar.
                    val navigation = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    HistoryList(vm, style, PaddingValues(top = padding.calculateTopPadding(), bottom = 12.dp + navigation), onTaken = {}, state = historyState)
                }
            }
            Column(
                Modifier
                    .then(if (sideHistory) Modifier.width(calcWidth) else Modifier.weight(1f))
                    .fillMaxHeight()
                    .padding(top = padding.calculateTopPadding())
                    .padding(horizontal = PageGutter)
            ) {
                // The gold key turns the keypad into the advanced mode: Material's fade through.
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation/samples/src/main/java/androidx/compose/animation/samples/AnimatedContentSamples.kt#SimpleAnimatedContentSample
                val fadeThroughIn = motion.defaultEffectsSpec<Float>()
                val fadeThroughOut = motion.fastEffectsSpec<Float>()
                val grow = motion.defaultSpatialSpec<Float>()
                val resize = motion.defaultSpatialSpec<IntSize>()
                AnimatedContent(
                    targetState = vm.advanced,
                    transitionSpec = {
                        (fadeIn(fadeThroughIn) + scaleIn(grow, initialScale = 0.92f) togetherWith fadeOut(fadeThroughOut))
                            .using(SizeTransform(clip = false, sizeAnimationSpec = { _, _ -> resize }))
                    },
                    label = "advanced",
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) { advanced ->
                    val turned = Modifier.fillMaxSize()
                    if (advanced) {
                        val adv: AdvancedViewModel = koinViewModel()
                        AdvancedScreen(
                            vm, adv, style, wide,
                            keysHeight = if (wide) maxH * 0.62f else minOf(maxH * 0.50f, maxW * 1.35f),
                            calcDisplay = { m -> Display(vm, style, memoryOn = ledger.memory != null, modifier = m.onGloballyPositioned { displayRect = it.boundsInRoot() }) { ResultActions(vm, style) } },
                            onQuit = { feelIt(haptics, vm.toggleAdvanced()) },
                            modifier = turned.then(bottom)
                        )
                    } else if (wide && maxH < 480.dp) Row(turned.then(bottom)) {
                        // A phone on its side: the display on the left, the keys on the right, each the whole height.
                        Display(
                            vm,
                            style,
                            memoryOn = ledger.memory != null,
                            modifier = Modifier
                                .weight(0.4f)
                                .fillMaxHeight()
                                .onGloballyPositioned { displayRect = it.boundsInRoot() }
                        ) { ResultActions(vm, style) }
                        Spacer(Modifier.width(12.dp))
                        Row(Modifier.weight(0.6f).fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KeyGrid(wideScientific(vm), Modifier.weight(3f).fillMaxHeight(), gap = 8.dp)
                            KeyGrid(basic, Modifier.weight(4f).fillMaxHeight(), gap = 8.dp, firstIndex = 15)
                        }
                    } else Column(turned) {
                        Display(
                            vm,
                            style,
                            memoryOn = ledger.memory != null,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .onGloballyPositioned { displayRect = it.boundsInRoot() }
                        ) { ResultActions(vm, style) }
                        Spacer(Modifier.height(8.dp))
                        if (wide) {
                            // The display keeps its expression, result and actions (about 240 dp); the keys take the rest, near round.
                    Row(Modifier.fillMaxWidth().height(if (sideHistory) (maxH - padding.calculateTopPadding()) * 0.58f else (maxH - padding.calculateTopPadding() - 260.dp).coerceIn(maxH * 0.42f, maxH * 0.7f)).then(bottom), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                KeyGrid(wideScientific(vm), Modifier.weight(3f).fillMaxHeight(), gap = 8.dp)
                                KeyGrid(basic, Modifier.weight(4f).fillMaxHeight(), gap = 8.dp, firstIndex = 15)
                            }
                        } else {
                            // Unfolded, the scientific band takes room from the keys, then from the display.
                            val keyHeight by animateDpAsState(minOf(maxH * if (sciOpen) 0.42f else 0.50f, maxW * 1.25f), motion.defaultSpatialSpec(), label = "keys")
                            // A band key is never under 48 dp.
                            val rowHeight = maxOf(keyHeight / 5 * 0.72f, KEY_MIN)
                            val rows = scientific(vm, sciOpen, showFold = !tablet) { store.update { it.copy(scientificOpen = !it.scientificOpen) } }
                            KeyGrid(rows.take(1), Modifier.fillMaxWidth().height(rowHeight), gap = 8.dp)
                            val extent = motion.defaultSpatialSpec<IntSize>()
                            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation/samples/src/main/java/androidx/compose/animation/samples/AnimatedVisibilitySamples.kt#ExpandShrinkVerticallySample
                            AnimatedVisibility(
                                visible = sciOpen,
                                enter = expandVertically(animationSpec = extent),
                                exit = shrinkVertically(animationSpec = extent),
                            ) {
                                // Content that needs to appear/disappear goes here:
                                KeyGrid(rows.drop(1), Modifier.fillMaxWidth().padding(top = 8.dp).height(rowHeight * 2 + 8.dp), gap = 8.dp, firstIndex = 5)
                            }
                            Spacer(Modifier.height(10.dp))
                            KeyGrid(basic, Modifier.fillMaxWidth().height(keyHeight).then(bottom), firstIndex = 15)
                        }
                    }
                }
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }

        // On a phone or a small tablet the history comes over the calculator.
        if (!sideHistory) {
            val slide = motion.defaultSpatialSpec<IntOffset>()
            val shade = motion.defaultEffectsSpec<Float>()
            AnimatedVisibility(
                visibleState = history,
                enter = androidx.compose.animation.slideInVertically(slide) { -it } + fadeIn(shade),
                exit = androidx.compose.animation.slideOutVertically(slide) { -it } + fadeOut(shade)
            ) {
                Box(Modifier.fillMaxSize().groundHere(LocalGlass.current, MaterialTheme.colorScheme.background)) {
                    HistoryList(
                        vm,
                        style,
                        PaddingValues(top = padding.calculateTopPadding(), bottom = 32.dp + with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }),
                        onTaken = { onHistory(false) },
                        state = historyState
                    )
                }
            }
        }
    }
}

/** Under a result: copy it, share it, keep it in the memory. */
@Composable
private fun ResultActions(vm: CalcViewModel, style: NumberStyle) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val menu = rememberPillMenu()
    val ledger by vm.entries.collectAsState()
    val result = if (vm.evaluated) vm.resultText() else null
    LaunchedEffect(vm.evaluated) { if (!vm.evaluated) vm.inWords = false }
    val offer = vm.offer
    // The offer stays a few seconds, and goes as soon as the user types on.
    LaunchedEffect(offer) {
        if (offer == null) return@LaunchedEffect
        launch { snapshotFlow { vm.text.text.toString() }.first { it != vm.offerText }; vm.dropOffer() }
        delay(OFFER_MS)
        vm.dropOffer()
    }
    // The row comes and goes with its height, so the result above it glides.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation/samples/src/main/java/androidx/compose/animation/samples/AnimatedVisibilitySamples.kt#ExpandShrinkVerticallySample
    val extent = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    val shade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    AnimatedVisibility(
        visible = result != null || ledger.memory != null || offer != null || vm.offersMoreTime,
        enter = expandVertically(extent) + fadeIn(shade),
        exit = shrinkVertically(extent) + fadeOut(shade)
    ) {
        // As tall as its buttons even while it leaves with none of them left.
        Row(
            Modifier.padding(top = 4.dp, bottom = 4.dp).heightIn(min = 48.dp).then(menu.tracker),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (offer != null) UndoPill(offer) { feelIt(haptics, vm.undoOrRedo()) }
            // Under a calculation its limit stopped: ExactCalculator's "Use longer timeouts".
            if (vm.offersMoreTime) ZoneSurface(shape = CircleShape, accent = true, onClick = { feelIt(haptics, vm.setLongTimeout()) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("More time", style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, modifier = Modifier.heightIn(min = 48.dp).wrapContentHeight().padding(horizontal = 16.dp, vertical = 8.dp))
            }
            if (result != null) {
                val text = style.show(result)
                var copied by remember { mutableStateOf(false) }
                LaunchedEffect(copied) {
                    if (copied) {
                        delay(1_200)
                        copied = false
                    }
                }
                ResultAction(if (copied) AppIcons.CheckCircle else AppIcons.Copy, if (copied) "Copied" else "Copy") {
                    haptics.done()
                    copied = true
                    scope.launch { vm.copyContent(style)?.let { clipboard.setClipEntry(ClipEntry(it)) } }
                }
                ResultAction(AppIcons.Share, "Share") {
                    haptics.tick()
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, style.show(vm.spelled(vm.previous.orEmpty())) + " = " + text)
                    runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }
            if (result != null && inWords(result) != null) {
                ResultAction(AppIcons.Abc, if (vm.inWords) "Hide the words" else "In words") {
                    haptics.tick()
                    vm.inWords = !vm.inWords
                }
            }
            if (vm.unfoldable) ResultAction(AppIcons.ExpandMore, "More digits") { if (vm.unfold()) haptics.tick() }
            if (result != null || ledger.memory != null) ResultAction(null, "Memory", sign = "M") { menu.open() }
            PillMenu(
                menu,
                buildList {
                    if (result != null) add(PillItem(AppIcons.Memory, "Keep in memory", PillMotion.DROP) { feelIt(haptics, vm.memoryStore()) })
                    if (result != null) add(PillItem(AppIcons.Add, "Add to memory", PillMotion.BOUNCE) { feelIt(haptics, vm.memoryAdd()) })
                    if (result != null) add(PillItem(AppIcons.Remove, "Subtract from memory", PillMotion.WIGGLE) { feelIt(haptics, vm.memorySubtract()) })
                    if (ledger.memory != null) add(PillItem(AppIcons.Calculate, "Use the memory", PillMotion.DROP) { feelIt(haptics, vm.memoryRecall()) })
                    if (ledger.memory != null) add(PillItem(AppIcons.Delete, "Clear the memory", PillMotion.WIGGLE) { feelIt(haptics, vm.memoryClear()) })
                },
                columns = 2
            )
        }
    }
}

private fun basicKeys(vm: CalcViewModel, style: NumberStyle): List<List<KeyDef?>> {
    fun d(c: Char) = KeyDef(c.toString(), KeyKind.DIGIT, c.toString()) { vm.digit(c) }
    fun op(c: Char, name: String) = KeyDef(c.toString(), KeyKind.OPERATOR, name) { vm.operator(c) }
    return listOf(
        listOf(
            KeyDef("AC", KeyKind.CLEAR, "Clear", pressAt = { vm.clearWithReveal(it) }),
            KeyDef("( )", KeyKind.FUNCTION, "Parenthesis") { vm.parenthesis() },
            KeyDef("%", KeyKind.OPERATOR, "Percent") { vm.suffix(Sym.PERCENT) },
            op(Sym.DIVIDE, "Divide")
        ),
        listOf(d('7'), d('8'), d('9'), op(Sym.TIMES, "Multiply")),
        listOf(d('4'), d('5'), d('6'), op(Sym.MINUS, "Minus")),
        listOf(d('1'), d('2'), d('3'), op(Sym.PLUS, "Plus")),
        listOf(
            d('0'),
            KeyDef(style.point.toString(), KeyKind.DIGIT, "Point") { vm.point() },
            KeyDef(null, KeyKind.BACK, "Delete, hold to clear", icon = AppIcons.Backspace, longPress = { vm.clearWithReveal(it, sparkle = true) }) { vm.backspace() },
            KeyDef("=", KeyKind.EQUALS, "Equals") { vm.equals() }
        )
    )
}

/** The band above the keys: its first row always shown, the two others unfolded ([open] turns the fold key). */
private fun scientific(vm: CalcViewModel, open: Boolean, showFold: Boolean, fold: () -> Unit): List<List<KeyDef?>> {
    val inv = vm.inverse
    val root = if (inv) KeyDef("x²", KeyKind.FUNCTION, "Square") { vm.suffix(Sym.SQUARE) } else KeyDef("√", KeyKind.FUNCTION, "Square root") { vm.piece("√") }
    val first = listOf(
        root,
        KeyDef("π", KeyKind.FUNCTION, "Pi", glow = Eggs.piDay()) { vm.piece("π") },
        KeyDef("^", KeyKind.FUNCTION, "Power") { vm.operator(Sym.POWER) },
        KeyDef(null, KeyKind.GOLD, "Advanced mode", icon = AppIcons.ShowChart) { vm.toggleAdvanced() },
        if (showFold) KeyDef(null, KeyKind.TOGGLE, if (open) "Fewer functions" else "More functions", icon = if (open) AppIcons.ExpandLess else AppIcons.ExpandMore) { fold(); Feel.TICK }
        else KeyDef("e", KeyKind.FUNCTION, "Euler's number") { vm.piece("e") }
    )
    return listOf(
        first,
        listOf(
            KeyDef(if (vm.degrees) "DEG" else "RAD", KeyKind.TOGGLE, if (vm.degrees) "Degrees, switch to radians" else "Radians, switch to degrees") { vm.toggleDegrees(); Feel.TICK },
            fn(vm, inv, "sin", "sin⁻¹"),
            fn(vm, inv, "cos", "cos⁻¹"),
            fn(vm, inv, "tan", "tan⁻¹"),
            KeyDef("!", KeyKind.FUNCTION, "Factorial") { vm.suffix(Sym.FACT) }
        ),
        listOf(
            KeyDef("INV", KeyKind.TOGGLE, "Inverse functions", on = inv) { vm.inverse = !vm.inverse; Feel.TICK },
            if (showFold) KeyDef("e", KeyKind.FUNCTION, "Euler's number") { vm.piece("e") } else KeyDef("x²", KeyKind.FUNCTION, "Square") { vm.suffix(Sym.SQUARE) },
            if (inv) KeyDef("eˣ", KeyKind.FUNCTION, "e to the power") { vm.piece("e^") } else KeyDef("ln", KeyKind.FUNCTION, "Natural logarithm") { vm.piece("ln(") },
            if (inv) KeyDef("10ˣ", KeyKind.FUNCTION, "Ten to the power") { vm.piece("10^") } else KeyDef("log", KeyKind.FUNCTION, "Logarithm") { vm.piece("log(") },
            KeyDef(")", KeyKind.FUNCTION, "Close parenthesis") { vm.suffix(Sym.CLOSE) }
        )
    )
}

/** Every scientific key at once, beside the others, when the screen is wide. */
private fun wideScientific(vm: CalcViewModel): List<List<KeyDef?>> {
    val inv = vm.inverse
    return listOf(
        listOf(
            KeyDef("INV", KeyKind.TOGGLE, "Inverse functions", on = inv) { vm.inverse = !vm.inverse; Feel.TICK },
            KeyDef(if (vm.degrees) "DEG" else "RAD", KeyKind.TOGGLE, if (vm.degrees) "Degrees, switch to radians" else "Radians, switch to degrees") { vm.toggleDegrees(); Feel.TICK },
            KeyDef("π", KeyKind.FUNCTION, "Pi", glow = Eggs.piDay()) { vm.piece("π") }
        ),
        listOf(fn(vm, inv, "sin", "sin⁻¹"), fn(vm, inv, "cos", "cos⁻¹"), fn(vm, inv, "tan", "tan⁻¹")),
        listOf(
            if (inv) KeyDef("eˣ", KeyKind.FUNCTION, "e to the power") { vm.piece("e^") } else KeyDef("ln", KeyKind.FUNCTION, "Natural logarithm") { vm.piece("ln(") },
            if (inv) KeyDef("10ˣ", KeyKind.FUNCTION, "Ten to the power") { vm.piece("10^") } else KeyDef("log", KeyKind.FUNCTION, "Logarithm") { vm.piece("log(") },
            KeyDef("e", KeyKind.FUNCTION, "Euler's number") { vm.piece("e") }
        ),
        listOf(
            if (inv) KeyDef("x²", KeyKind.FUNCTION, "Square") { vm.suffix(Sym.SQUARE) } else KeyDef("√", KeyKind.FUNCTION, "Square root") { vm.piece("√") },
            KeyDef("^", KeyKind.FUNCTION, "Power") { vm.operator(Sym.POWER) },
            KeyDef("!", KeyKind.FUNCTION, "Factorial") { vm.suffix(Sym.FACT) }
        ),
        listOf(
            KeyDef("(", KeyKind.FUNCTION, "Open parenthesis") { vm.piece("(") },
            KeyDef(")", KeyKind.FUNCTION, "Close parenthesis") { vm.suffix(Sym.CLOSE) },
            KeyDef(null, KeyKind.GOLD, "Advanced mode", icon = AppIcons.ShowChart) { vm.toggleAdvanced() }
        )
    )
}

private fun fn(vm: CalcViewModel, inv: Boolean, name: String, inverse: String) =
    // Named as ExactCalculator names its keys: "sine", "inverse sine".
    if (inv) KeyDef(inverse, KeyKind.FUNCTION, toDescriptiveString("$inverse(")?.removeSuffix(" left parenthesis") ?: inverse) { vm.piece("$inverse(") }
    else KeyDef(name, KeyKind.FUNCTION, toDescriptiveString("$name(")?.removeSuffix(" left parenthesis") ?: name) { vm.piece("$name(") }

/** Material's least touch target. */
private val KEY_MIN = 48.dp

/** AOSP Calculator's reveal: android's long and medium animation times. */
private const val REVEAL_MS = 500
private const val FADE_MS = 400

/** Undo after a clear, Redo after an undo: a pill beside the result's actions. */
@Composable
private fun UndoPill(offer: Offer, onClick: () -> Unit) {
    ZoneSurface(shape = CircleShape, accent = true, onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(if (offer == Offer.UNDO) AppIcons.Undo else AppIcons.Redo, contentDescription = null, modifier = Modifier.size(24.dp))
            Text(if (offer == Offer.UNDO) "Undo" else "Redo", style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** As long as a snackbar with an action (SnackbarDuration.Long). */
private const val OFFER_MS = 10_000L
