package com.droid.dolphy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.kyant.backdrop.Backdrop
import io.github.suqi8.coui.kmp.blur.LayerBackdrop

val LocalExpressiveEnabled = staticCompositionLocalOf { false }
val LocalAnimatedBackgroundEnabled = staticCompositionLocalOf { false }
val LocalDynamicBackgroundEnabled = staticCompositionLocalOf { false }
val LocalSnowEnabled = staticCompositionLocalOf { true }
val LocalColorUiEnabled = staticCompositionLocalOf { false }
val LocalColorUiBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }


val LocalLiquidGlassEnabled = staticCompositionLocalOf { false }


val LocalLiquidGlassButtons = staticCompositionLocalOf { true }


val LocalLiquidGlassTopBars = staticCompositionLocalOf { true }


val LocalLiquidGlassNav = staticCompositionLocalOf { true }


val LocalLiquidGlassBackdrop = staticCompositionLocalOf<Backdrop?> { null }


val LocalLiquidGlassContentBackdrop = staticCompositionLocalOf<Backdrop?> { null }


@Composable
fun isLiquidGlassChrome(): Boolean =
    false


@Composable
fun isLiquidGlassTopBarChrome(): Boolean =
    false


@Composable
fun isLiquidGlassNavChrome(): Boolean =
    false

