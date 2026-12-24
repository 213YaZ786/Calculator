package com.yaz.calculator.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.isSpecified
import kotlin.math.abs

/** Material 3 with the wallpaper's colours, the same way as the other apps. */
@Composable
fun AppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    pureBlack: Boolean = false,
    textScale: Float = 1f,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colors = when {
        // minSdk is 31, so dynamic colour is always available. The flag exists
        // for the fallback palette, should it ever be offered as a choice.
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> AppDarkColors
        else -> AppLightColors
    }.let { scheme ->
        if (darkTheme && pureBlack) {
            scheme.copy(
                background = Color.Black,
                surface = Color.Black,
                surfaceContainerLowest = Color.Black
            )
        } else {
            scheme
        }
    }

    // A stored 0.9 is read as its nearest step, so no text falls under 14 sp.
    val typography = remember(textScale) { AppTypography.scaled(textScaleOf(textScale)) }

    // Material 3 Expressive: the theme with its expressive springs, shapes left to MaterialExpressiveTheme's own.
    // https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/main/java/com/yaz/contacts/ui/theme/Theme.kt#AppTheme
    MaterialExpressiveTheme(
        colorScheme = colors,
        motionScheme = MotionScheme.expressive(),
        typography = typography,
        content = content
    )
}

/**
 * Text size steps offered in Settings, on top of Android's own font size, no step under 1.
 * https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/main/java/com/yaz/contacts/ui/theme/Theme.kt#textScaleOf
 */
// not ported: AppTheme (in app/src/main/java/com/yaz/calculator/ui/theme/Theme.kt#AppTheme)
val TEXT_SCALES = listOf(1f, 1.15f, 1.3f)

/** The step a stored scale is read as, the nearest of [TEXT_SCALES]. */
fun textScaleOf(scale: Float): Float = TEXT_SCALES.minBy { abs(it - scale) }

fun textScaleLabel(scale: Float): String = when (scale) {
    1f -> "Default"
    1.15f -> "Large"
    1.3f -> "Largest"
    else -> "${(scale * 100).toInt()}%"
}

/**
 * Every style scaled by [factor], line height included so lines keep their
 * rhythm. Scaling the typography rather than the density leaves icons,
 * padding and touch targets alone, only words grow.
 */
fun Typography.scaled(factor: Float): Typography {
    if (factor == 1f) return this
    fun TextStyle.s() = copy(
        fontSize = if (fontSize.isSpecified) fontSize * factor else fontSize,
        lineHeight = if (lineHeight.isSpecified) lineHeight * factor else lineHeight
    )
    return copy(
        displayLarge = displayLarge.s(),
        displayMedium = displayMedium.s(),
        displaySmall = displaySmall.s(),
        headlineLarge = headlineLarge.s(),
        headlineMedium = headlineMedium.s(),
        headlineSmall = headlineSmall.s(),
        titleLarge = titleLarge.s(),
        titleMedium = titleMedium.s(),
        titleSmall = titleSmall.s(),
        bodyLarge = bodyLarge.s(),
        bodyMedium = bodyMedium.s(),
        bodySmall = bodySmall.s(),
        labelLarge = labelLarge.s(),
        labelMedium = labelMedium.s(),
        labelSmall = labelSmall.s()
    )
}
