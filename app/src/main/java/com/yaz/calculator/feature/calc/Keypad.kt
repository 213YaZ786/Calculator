package com.yaz.calculator.feature.calc

import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalView
import com.yaz.calculator.ui.component.Haptics
import com.yaz.calculator.ui.component.LABEL_CONTRAST
import com.yaz.calculator.ui.component.ZoneSurface
import com.yaz.calculator.ui.component.chosenTint
import com.yaz.calculator.ui.component.readableOver
import com.yaz.calculator.ui.component.rememberHaptics
import com.yaz.calculator.ui.component.washedGround
import com.yaz.calculator.ui.glass.GlassLook
import com.yaz.calculator.ui.glass.LocalGlass
import kotlinx.coroutines.delay

/** What a key is, which gives its colour. */
enum class KeyKind { DIGIT, OPERATOR, EQUALS, CLEAR, BACK, FUNCTION, TOGGLE, GOLD }

class KeyDef(
    val label: String?,
    val kind: KeyKind,
    val description: String,
    val icon: ImageVector? = null,
    /** A toggle switched on (DEG, INV): washed in the accent. */
    val on: Boolean = false,
    /** A key that does nothing here (8 in octal): faded, the vibration refuses it. */
    val dim: Boolean = false,
    /** A key that glows, as π on its day. */
    val glow: Boolean = false,
    /** A long press, given the key's centre in the window (⌫ clears all). */
    val longPress: ((androidx.compose.ui.geometry.Offset) -> Feel)? = null,
    /** In place of [press] when the key needs its centre in the window (AC). */
    val pressAt: ((androidx.compose.ui.geometry.Offset) -> Feel)? = null,
    val press: () -> Feel = { Feel.TICK }
)

/**
 * Keys in a grid that fills the room it is given: every cell the same size,
 * the key a pill or a disc depending on the cell.
 */
@Composable
fun KeyGrid(rows: List<List<KeyDef?>>, modifier: Modifier = Modifier, gap: Dp = 10.dp, firstIndex: Int = 0) {
    BoxWithConstraints(modifier) {
        val columns = rows.maxOf { it.size }
        val cellW = (maxWidth - gap * (columns - 1)) / columns
        val cellH = (maxHeight - gap * (rows.size - 1)) / rows.size
        // Keys lying flat (a phone on its side): their labels sized on more than their height.
        val side = if (cellW > cellH * 1.5f) min(cellH * 1.4f, cellW) else min(cellW, cellH)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            rows.forEachIndexed { r, row ->
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEachIndexed { c, key ->
                        Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) {
                            // Never taller than wide: a disc in a tall cell, a pill in a wide one.
                            if (key != null) CalcKey(key, side, firstIndex + r * columns + c, Modifier.fillMaxWidth().height(min(cellH, cellW)))
                        }
                    }
                }
            }
        }
    }
}

/** A key that vibrates on finger down (HapticButton); the system's setting rules. */
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_ExactCalculator/lineage-24.0/src/com/android/calculator2/HapticButton.java#initVibration
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun Modifier.initVibration(view: View) = pointerInteropFilter { event ->
    if (event.action == MotionEvent.ACTION_DOWN) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }
    // Passthrough
    false
}

@Composable
private fun CalcKey(key: KeyDef, side: Dp, index: Int, modifier: Modifier) {
    val haptics = rememberHaptics()
    val view = LocalView.current
    val press = remember { MutableInteractionSource() }
    // The keys fall off the screen and come back (Settings' version tapped seven times).
    val fall = remember { Animatable(0f) }
    val fellAt = Eggs.fellAt
    val back = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(fellAt) {
        if (!Eggs.falling(fellAt)) return@LaunchedEffect
        delay(500L + index * 25L)
        fall.animateTo(1f, tween(650, easing = androidx.compose.animation.core.FastOutLinearInEasing))
        delay(350)
        fall.animateTo(0f, back)
    }
    var centre by remember { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val density = LocalDensity.current
    // Dialer's key: round, morphing to Material's large pressed shape under the finger, on the scheme.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/GlassKeypad.kt#shapeForInteraction
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    val shape = shapeForInteraction(IconButtonDefaults.shapes(pressedShape = IconButtonDefaults.largePressedShape), press)
    val colors = MaterialTheme.colorScheme
    val glass = LocalGlass.current

    // How much of its tint a pane takes: a wash, or nearly all of it for a loud key.
    val washAlpha = if (glass?.dark == true) 0.42f else 0.62f
    val loudAlpha = if (glass?.dark == true) 0.80f else 0.88f

    // In glass, a word on a container's tint is read against that tint over the page's ground, as the dock's chosen icon.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/FloatingDock.kt#L113-L121
    val (tint, ink) = when (key.kind) {
        KeyKind.EQUALS -> colors.primary to colors.onPrimary
        KeyKind.CLEAR -> colors.tertiaryContainer to if (glass == null) {
            colors.onTertiaryContainer
        } else {
            readableOver(washedGround(glass.haloGround ?: glass.ground, colors.tertiaryContainer.copy(alpha = loudAlpha)), colors.onTertiaryContainer, colors.onSurface, LABEL_CONTRAST)
        }
        KeyKind.OPERATOR -> colors.secondaryContainer to colors.primary
        KeyKind.TOGGLE -> when {
            !key.on -> Color.Unspecified to colors.primary
            glass != null -> colors.primaryContainer to chosenTint(glass, colors, colors.primaryContainer.copy(alpha = washAlpha), ratio = LABEL_CONTRAST)
            else -> colors.primaryContainer to colors.onPrimaryContainer
        }
        KeyKind.FUNCTION, KeyKind.BACK -> Color.Unspecified to colors.primary
        KeyKind.DIGIT -> Color.Unspecified to colors.onSurface
        // The advanced mode's own keys, in gold, as the user asked.
        KeyKind.GOLD -> (if (glass?.dark == true) GOLD_NIGHT else GOLD_DAY) to ON_GOLD
    }
    // Coloured glass for the loud keys: the same pane, tinted.
    val look = when {
        glass == null || tint == Color.Unspecified -> glass
        key.kind == KeyKind.OPERATOR || key.kind == KeyKind.TOGGLE -> tinted(glass, tint.copy(alpha = washAlpha))
        else -> tinted(glass, tint.copy(alpha = loudAlpha))
    }

    Box(
        modifier
            .graphicsLayer {
                alpha = if (key.dim) 0.38f else 1f
                rotationZ = fall.value * ((index * 37) % 61 - 30)
                translationY = with(density) { fall.value * 1400.dp.toPx() }
            },
        contentAlignment = Alignment.Center
    ) {
        // π on its day: a halo breathing around it.
        if (key.glow) {
            val halo = androidx.compose.animation.core.rememberInfiniteTransition(label = "glow")
            val breath by halo.animateFloat(0.25f, 0.7f, androidx.compose.animation.core.infiniteRepeatable(tween(1400), androidx.compose.animation.core.RepeatMode.Reverse), label = "breath")
            val ring = colors.primary
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(ring.copy(alpha = breath * 0.5f), radius = size.minDimension / 2f * (1f + breath * 0.18f))
            }
        }
        CompositionLocalProvider(LocalGlass provides look) {
            ZoneSurface(
                shape = shape,
                color = if (tint == Color.Unspecified) colors.surfaceContainerHigh else tint,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .semantics { contentDescription = key.description }
                    .onGloballyPositioned { centre = it.boundsInRoot().center }
                    .initVibration(view)
                    .combinedClickable(
                        interactionSource = press,
                        indication = LocalIndication.current,
                        role = Role.Button,
                        onLongClick = key.longPress?.let { long -> {
                            val feel = long(centre)
                            if (feel == Feel.REJECT) haptics.reject() else haptics.firm()
                        } }
                    ) {
                        val feel = key.pressAt?.invoke(centre) ?: key.press()
                        // The key was felt as the finger landed; a refusal is said when it acts.
                        if (feel == Feel.REJECT) haptics.reject()
                    }
            ) {
                CompositionLocalProvider(LocalContentColor provides ink) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        // Labels sized from the key, so a tablet's keys read as well as a phone's.
                        val big = key.kind == KeyKind.DIGIT || key.kind == KeyKind.OPERATOR || key.kind == KeyKind.EQUALS || key.kind == KeyKind.CLEAR
                        val textSize = with(density) { maxOf((side * if (big) 0.36f else 0.28f).toSp().value, 14f).sp }
                        if (key.icon != null) {
                            Icon(key.icon, contentDescription = null, modifier = Modifier.size(maxOf(side * 0.34f, 24.dp)))
                        } else {
                            Text(
                                key.label.orEmpty(),
                                fontSize = textSize,
                                fontWeight = if (big) FontWeight.Normal else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The container's shape for the press: the shapes' own when static, else the pressed shape while pressed, morphing on
 * the theme's default effects spec (no bounce).
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/GlassKeypad.kt#shapeForInteraction
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun shapeForInteraction(shapes: IconButtonShapes, interactionSource: MutableInteractionSource): Shape {
    if (shapes.isStatic) {
        return shapes.shape
    }
    val defaultAnimationSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val pressed by interactionSource.collectIsPressedAsState()

    return shapeByInteraction(shapes, pressed, defaultAnimationSpec)
}

// https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/GlassKeypad.kt#isCornerBasedShape
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val IconButtonShapes.isCornerBasedShape: Boolean
    get() = shape is CornerBasedShape && pressedShape is CornerBasedShape

// https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/GlassKeypad.kt#isStatic
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val IconButtonShapes.isStatic: Boolean
    get() = shape === pressedShape

// https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/GlassKeypad.kt#shapeByInteraction
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun shapeByInteraction(shapes: IconButtonShapes, pressed: Boolean, animationSpec: FiniteAnimationSpec<Float>): Shape {
    val shape =
        if (pressed) {
            shapes.pressedShape
        } else shapes.shape

    if (shapes.isCornerBasedShape) {
        return key(shapes) { rememberAnimatedShape(shape as CornerBasedShape, animationSpec) }
    }
    return shape
}

/**
 * The morph between two corner based shapes, reversing smoothly when the target goes back to the start before the end.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/internal/AnimatedShape.kt#AnimatedShapeState
 * not ported: Interpolatable.lerp (platform: internal to compose ui)
 */
@Stable
private class AnimatedShapeState(
    initialShape: CornerBasedShape,
    val spec: FiniteAnimationSpec<Float>,
) {
    var startShape: CornerBasedShape = initialShape
    var targetShape: CornerBasedShape = initialShape
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/internal/AnimatedShape.kt#AnimatedShapeState
    val progress = Animatable(1f)

    private var cachedProgress: Float = -1f
    private var cachedMorphedShape: CornerBasedShape? = null

    /** The shape between start and target at [progress], kept while it does not move. */
    fun getMorphedShape(): CornerBasedShape {
        val currentProgress = progress.value
        val cached = cachedMorphedShape

        if (currentProgress == cachedProgress && cached != null) {
            return cached
        }

        val morphed = lerp(startShape, targetShape, currentProgress)
        cachedProgress = currentProgress
        cachedMorphedShape = morphed
        return morphed
    }

    suspend fun animateToShape(newTarget: CornerBasedShape) {
        if (targetShape == newTarget) return

        if (newTarget == startShape) {
            // The user reversed their action before the animation finished: flip the progress, reverse the velocity.
            startShape = targetShape
            targetShape = newTarget
            cachedMorphedShape = null

            val p = progress.value
            val v = progress.velocity

            progress.snapTo(1f - p)
            progress.animateTo(1f, spec, initialVelocity = -v)
        } else {
            // A new target: freeze the shape visible now and morph from it.
            val currentProgress = progress.value
            val capturedStart = startShape
            val capturedTarget = targetShape

            startShape =
                when (currentProgress) {
                    1f -> capturedTarget
                    0f -> capturedStart
                    else -> lerp(capturedStart, capturedTarget, currentProgress)
                }

            targetShape = newTarget
            cachedMorphedShape = null
            progress.snapTo(0f)
            progress.animateTo(1f, spec)
        }
    }

    // Interpolatable.lerp of two corner based shapes: each corner resolved at the shape's size.
    private fun lerp(start: CornerBasedShape, stop: CornerBasedShape, fraction: Float): CornerBasedShape =
        RoundedCornerShape(
            topStart = lerp(start.topStart, stop.topStart, fraction),
            topEnd = lerp(start.topEnd, stop.topEnd, fraction),
            bottomEnd = lerp(start.bottomEnd, stop.bottomEnd, fraction),
            bottomStart = lerp(start.bottomStart, stop.bottomStart, fraction)
        )

    private fun lerp(start: CornerSize, stop: CornerSize, fraction: Float): CornerSize = object : CornerSize {
        override fun toPx(shapeSize: Size, density: Density): Float =
            androidx.compose.ui.util.lerp(start.toPx(shapeSize, density), stop.toPx(shapeSize, density), fraction)
    }
}

// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/internal/AnimatedShape.kt#rememberAnimatedShape
// not ported: offset and CenterOpticallyCoefficient (platform: ShapeWithHorizontalCenterOptically is internal to material3)
@Composable
private fun rememberAnimatedShape(state: AnimatedShapeState): Shape {
    return remember(state) {
        object : Shape {
            override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
                // Returns the cached shape or allocates a new one if progress advanced
                val morphedShape = state.getMorphedShape()

                // Delegate outline creation to the morphed shape
                return morphedShape.createOutline(size, layoutDirection, density)
            }
        }
    }
}

// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/internal/AnimatedShape.kt#rememberAnimatedShape
@Composable
private fun rememberAnimatedShape(currentShape: CornerBasedShape, animationSpec: FiniteAnimationSpec<Float>): Shape {
    val state =
        remember(animationSpec) {
            AnimatedShapeState(initialShape = currentShape, spec = animationSpec)
        }

    LaunchedEffect(currentShape, state) { state.animateToShape(currentShape) }

    return rememberAnimatedShape(state)
}

private val GOLD_DAY = Color(0xFFD4AF37)
private val GOLD_NIGHT = Color(0xFFE3C565)
private val ON_GOLD = Color(0xFF3A2C00)

private fun tinted(glass: GlassLook, tint: Color) =
    GlassLook(glass.dark, glass.ground, glass.halos, tint, glass.floatTint, glass.accentTint)

fun feelIt(haptics: Haptics, feel: Feel) = when (feel) {
    Feel.TICK -> haptics.tick()
    Feel.DONE -> haptics.done()
    Feel.REJECT -> haptics.reject()
}

/** A row of space between groups of keys. */
@Composable
fun KeyGap(height: Dp) = Spacer(Modifier.size(height))
