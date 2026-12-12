// Copyright 2025, compose-coui-ui contributors
// SPDX-License-Identifier: Apache-2.0
package io.github.suqi8.coui.kmp.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.android.material.color.utilities.DynamicColor
import com.google.android.material.color.utilities.DynamicScheme
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.MaterialDynamicColors
import com.google.android.material.color.utilities.SchemeContent
import com.google.android.material.color.utilities.SchemeExpressive
import com.google.android.material.color.utilities.SchemeFidelity
import com.google.android.material.color.utilities.SchemeFruitSalad
import com.google.android.material.color.utilities.SchemeMonochrome
import com.google.android.material.color.utilities.SchemeNeutral
import com.google.android.material.color.utilities.SchemeRainbow
import com.google.android.material.color.utilities.SchemeTonalSpot
import com.google.android.material.color.utilities.SchemeVibrant

@Stable
enum class ThemeColorSpec {
    Spec2021,
    Spec2025,
}

@Stable
enum class ThemePaletteStyle {
    TonalSpot,
    Neutral,
    Vibrant,
    Expressive,
    Rainbow,
    FruitSalad,
    Monochrome,
    Fidelity,
    Content,
}

@Stable
enum class ColorSchemeMode {
    System,
    Light,
    Dark,
    MonetSystem,
    MonetLight,
    MonetDark,
}

@Suppress("RestrictedApi")
@Stable
internal fun colorsFromSeed(
    seed: Color,
    colorSpec: ThemeColorSpec,
    paletteStyle: ThemePaletteStyle,
    dark: Boolean,
): Colors {
    val hctColor = Hct.fromInt(seed.toArgb())
    val scheme: DynamicScheme = when (paletteStyle) {
        ThemePaletteStyle.TonalSpot -> SchemeTonalSpot(hctColor, dark, 0.0)
        ThemePaletteStyle.Neutral -> SchemeNeutral(hctColor, dark, 0.0)
        ThemePaletteStyle.Vibrant -> SchemeVibrant(hctColor, dark, 0.0)
        ThemePaletteStyle.Expressive -> SchemeExpressive(hctColor, dark, 0.0)
        ThemePaletteStyle.Rainbow -> SchemeRainbow(hctColor, dark, 0.0)
        ThemePaletteStyle.FruitSalad -> SchemeFruitSalad(hctColor, dark, 0.0)
        ThemePaletteStyle.Monochrome -> SchemeMonochrome(hctColor, dark, 0.0)
        ThemePaletteStyle.Fidelity -> SchemeFidelity(hctColor, dark, 0.0)
        ThemePaletteStyle.Content -> SchemeContent(hctColor, dark, 0.0)
    }
    val mdc = MaterialDynamicColors()
    fun role(color: DynamicColor): Color = Color(color.getArgb(scheme))
    val roles = MonetRoles(
        primary = role(mdc.primary()),
        onPrimary = role(mdc.onPrimary()),
        primaryFixed = role(mdc.primaryFixed()),
        onPrimaryFixed = role(mdc.onPrimaryFixed()),
        error = role(mdc.error()),
        onError = role(mdc.onError()),
        errorContainer = role(mdc.errorContainer()),
        onErrorContainer = role(mdc.onErrorContainer()),
        primaryContainer = role(mdc.primaryContainer()),
        onPrimaryContainer = role(mdc.onPrimaryContainer()),
        secondary = role(mdc.secondary()),
        onSecondary = role(mdc.onSecondary()),
        secondaryContainer = role(mdc.secondaryContainer()),
        onSecondaryContainer = role(mdc.onSecondaryContainer()),
        tertiaryContainer = role(mdc.tertiaryContainer()),
        onTertiaryContainer = role(mdc.onTertiaryContainer()),
        background = role(mdc.background()),
        onBackground = role(mdc.onBackground()),
        surface = role(mdc.surface()),
        onSurface = role(mdc.onSurface()),
        surfaceVariant = role(mdc.surfaceVariant()),
        surfaceContainer = role(mdc.surfaceContainer()),
        surfaceContainerHigh = role(mdc.surfaceContainerHigh()),
        surfaceContainerHighest = role(mdc.surfaceContainerHighest()),
        outline = role(mdc.outline()),
        outlineVariant = role(mdc.outlineVariant()),
        onSurfaceVariant = role(mdc.onSurfaceVariant()),
    )
    return mapMd3RolesToCOUIColorsCommon(roles, dark)
}

@Stable
internal fun monetSystemColors(dark: Boolean): Colors = colorsFromSeed(seed = Color(0xFF6750A4), colorSpec = ThemeColorSpec.Spec2021, paletteStyle = ThemePaletteStyle.TonalSpot, dark = dark)

/**
 * A controller for managing the current color scheme of the COUI theme.
 *
 * @param colorSchemeMode The mode of the color scheme, which can be [ColorSchemeMode.System],
 *   [ColorSchemeMode.Light], [ColorSchemeMode.Dark], [ColorSchemeMode.MonetSystem],
 *   [ColorSchemeMode.MonetLight], or [ColorSchemeMode.MonetDark].
 * @param lightColors The color scheme to use when the light appearance is active. This is used when
 *   the [colorSchemeMode] is [ColorSchemeMode.Light] or when it is [ColorSchemeMode.System] and a
 *   light theme is selected.
 * @param darkColors The color scheme to use when the dark appearance is active. This is used when
 *   the [colorSchemeMode] is [ColorSchemeMode.Dark] or when it is [ColorSchemeMode.System] and a
 *   dark theme is selected.
 * @param keyColor The key color for generating dynamic color schemes. This is used when the
 *   [colorSchemeMode] is set to a Monet mode.
 * @param colorSpec The requested Material color specification to use when generating dynamic color
 *   schemes in Monet modes. When [ThemeColorSpec.Spec2025] is requested, it is only honored for
 *   palette styles whose underlying implementation supports the 2025 spec; otherwise, the effective
 *   spec is downgraded to [ThemeColorSpec.Spec2021] at runtime by [colorsFromSeed].
 * @param paletteStyle The palette style to use when generating dynamic color schemes. The selected
 *   style determines whether [ThemeColorSpec.Spec2025] can be applied; if it is not supported, the
 *   effective [colorSpec] will fall back to [ThemeColorSpec.Spec2021].
 * @param isDark Whether the system is in dark mode. This is used when the [colorSchemeMode] is
 *   set to a System or MonetSystem mode and the dark mode is not explicitly specified.
 * @param themeColor A COUI theme color family (for example [COUIThemeColors.Green]) applied over
 *   [lightColors] and [darkColors] with [withThemeColor] in the System, Light and Dark modes, so the
 *   primary color and every slot that depends on it change together. Monet modes ignore it.
 */
@Stable
class ThemeController(
    colorSchemeMode: ColorSchemeMode = ColorSchemeMode.System,
    lightColors: Colors = lightColorScheme(),
    darkColors: Colors = darkColorScheme(),
    keyColor: Color? = null,
    colorSpec: ThemeColorSpec = ThemeColorSpec.Spec2021,
    paletteStyle: ThemePaletteStyle = ThemePaletteStyle.TonalSpot,
    isDark: Boolean? = null,
    themeColor: COUIThemeColor? = null,
) {
    val colorSchemeMode: ColorSchemeMode by mutableStateOf(colorSchemeMode)
    val lightColors: Colors by mutableStateOf(lightColors)
    val darkColors: Colors by mutableStateOf(darkColors)
    val keyColor: Color? by mutableStateOf(keyColor)
    val colorSpec: ThemeColorSpec by mutableStateOf(colorSpec)
    val paletteStyle: ThemePaletteStyle by mutableStateOf(paletteStyle)
    val isDark: Boolean? by mutableStateOf(isDark)
    val themeColor: COUIThemeColor? by mutableStateOf(themeColor)

    @Composable
    private fun themed(colors: Colors): Colors {
        val family = themeColor ?: return colors
        return remember(colors, family) { colors.withThemeColor(family) }
    }

    @Composable
    fun currentColors(): Colors = when (colorSchemeMode) {
        ColorSchemeMode.System -> {
            val dark = isDark ?: isSystemInDarkTheme()
            themed(if (dark) darkColors else lightColors)
        }

        ColorSchemeMode.Light -> themed(lightColors)

        ColorSchemeMode.Dark -> themed(darkColors)

        ColorSchemeMode.MonetSystem -> {
            val dark = isDark ?: isSystemInDarkTheme()
            keyColor?.let {
                remember(keyColor, dark, colorSpec, paletteStyle) { colorsFromSeed(seed = it, colorSpec = colorSpec, paletteStyle = paletteStyle, dark = dark) }
            } ?: platformDynamicColors(dark = dark)
        }

        ColorSchemeMode.MonetLight -> {
            keyColor?.let {
                remember(keyColor, colorSpec, paletteStyle) { colorsFromSeed(seed = it, colorSpec = colorSpec, paletteStyle = paletteStyle, dark = false) }
            } ?: platformDynamicColors(dark = false)
        }

        ColorSchemeMode.MonetDark -> {
            keyColor?.let {
                remember(keyColor, colorSpec, paletteStyle) { colorsFromSeed(seed = it, colorSpec = colorSpec, paletteStyle = paletteStyle, dark = true) }
            } ?: platformDynamicColors(dark = true)
        }
    }
}

internal val LocalColorSchemeMode: ProvidableCompositionLocal<ColorSchemeMode?> = staticCompositionLocalOf { null }
