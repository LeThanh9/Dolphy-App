package com.droid.dolphy

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.scale
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor as MaterialLocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.suqi8.coui.kmp.basic.ButtonDefaults as CouiButtonDefaults
import io.github.suqi8.coui.kmp.basic.COUIScrollBehavior
import io.github.suqi8.coui.kmp.basic.CardDefaults as CouiCardDefaults
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.CardListGroupScope
import io.github.suqi8.coui.kmp.basic.DividerDefaults as CouiDividerDefaults
import io.github.suqi8.coui.kmp.basic.ScrollBehavior as CouiScrollBehavior
import io.github.suqi8.coui.kmp.basic.SwitchColors as CouiSwitchColors
import io.github.suqi8.coui.kmp.basic.SwitchDefaults as CouiSwitchDefaults
import io.github.suqi8.coui.kmp.basic.TopAppBarDefaults as CouiTopAppBarDefaults
import io.github.suqi8.coui.kmp.basic.glowScrollOffsetPx
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.PreferenceCategoryMarginStartType
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.blur.Backdrop
import io.github.suqi8.coui.kmp.blur.LayerBackdrop
import io.github.suqi8.coui.kmp.blur.TopAppBarGlow
import io.github.suqi8.coui.kmp.blur.ViewBlurStyle
import io.github.suqi8.coui.kmp.blur.couiViewBlur
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.effect.MaterialBackdropProvider
import io.github.suqi8.coui.kmp.effect.MaterialBackdropSpec
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Back
import io.github.suqi8.coui.kmp.icon.extended.GridView
import io.github.suqi8.coui.kmp.icon.extended.Settings
import io.github.suqi8.coui.kmp.shader.isRuntimeShaderSupported
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.colorsFromMaterialRoles
import io.github.suqi8.coui.kmp.utils.PressFeedbackType
import io.github.suqi8.coui.kmp.theme.Colors as CouiColors
import io.github.suqi8.coui.kmp.basic.Button as CouiButton
import io.github.suqi8.coui.kmp.basic.Card as CouiCard
import io.github.suqi8.coui.kmp.basic.Checkbox as CouiCheckbox
import io.github.suqi8.coui.kmp.basic.CircularProgressIndicator as CouiCircularProgressIndicator
import io.github.suqi8.coui.kmp.basic.FloatingActionButton as CouiFloatingActionButton
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar as CouiFloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarAccessory as CouiFloatingNavigationBarAccessory
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem as CouiFloatingNavigationBarItem
import io.github.suqi8.coui.kmp.basic.HorizontalDivider as CouiHorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon as CouiIcon
import io.github.suqi8.coui.kmp.basic.IconButton as CouiIconButton
import io.github.suqi8.coui.kmp.basic.LinearProgressIndicator as CouiLinearProgressIndicator
import io.github.suqi8.coui.kmp.basic.RadioButton as CouiRadioButton
import io.github.suqi8.coui.kmp.basic.SegmentButton as CouiSegmentButton
import io.github.suqi8.coui.kmp.basic.Slider as CouiSlider
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar as CouiSmallTopAppBar
import io.github.suqi8.coui.kmp.basic.Switch as CouiSwitch
import io.github.suqi8.coui.kmp.basic.TabRow as CouiTabRow
import io.github.suqi8.coui.kmp.basic.TopAppBar as CouiTopAppBar





fun couiColorsFromMaterialScheme(
    scheme: ColorScheme,
    darkTheme: Boolean,
): CouiColors = colorsFromMaterialRoles(
    primary = scheme.primary,
    onPrimary = scheme.onPrimary,
    primaryFixed = scheme.primaryFixed,
    onPrimaryFixed = scheme.onPrimaryFixed,
    error = scheme.error,
    onError = scheme.onError,
    errorContainer = scheme.errorContainer,
    onErrorContainer = scheme.onErrorContainer,
    primaryContainer = scheme.primaryContainer,
    onPrimaryContainer = scheme.onPrimaryContainer,
    secondary = scheme.secondary,
    onSecondary = scheme.onSecondary,
    secondaryContainer = scheme.secondaryContainer,
    onSecondaryContainer = scheme.onSecondaryContainer,
    tertiaryContainer = scheme.tertiaryContainer,
    onTertiaryContainer = scheme.onTertiaryContainer,
    background = scheme.background,
    onBackground = scheme.onBackground,
    surface = scheme.background,
    onSurface = scheme.onSurface,
    surfaceVariant = scheme.surfaceVariant,
    surfaceContainer = scheme.surfaceContainerHigh,
    surfaceContainerHigh = scheme.surfaceContainerHighest,
    surfaceContainerHighest = scheme.surfaceContainerHighest,
    outline = scheme.outline,
    outlineVariant = scheme.outlineVariant,
    onSurfaceVariant = scheme.onSurfaceVariant,
    dark = darkTheme,
)

@Composable
fun rememberCouiMaterialBackdropProvider(backdrop: Backdrop?): MaterialBackdropProvider? {
    val active = backdrop != null && isRuntimeShaderSupported()
    return remember(backdrop, active) {
        if (active && backdrop != null) {
            MaterialBackdropProvider { spec, shape ->
                Modifier.couiViewBlur(backdrop = backdrop, style = spec.toViewBlurStyle(), shape = shape)
            }
        } else {
            null
        }
    }
}

private fun MaterialBackdropSpec.toViewBlurStyle(): ViewBlurStyle = ViewBlurStyle(
    blurRadiusPx = blurRadiusPx,
    layer1 = layer1,
    mode1 = mode1,
    layer2 = layer2,
    mode2 = mode2,
)





@Composable
fun ColorUiFloatingBottomBar(
    bluetoothSelected: Boolean,
    modulesSelected: Boolean,
    settingsSelected: Boolean,
    onBluetoothClick: () -> Unit,
    onModulesClick: () -> Unit,
    onSettingsClick: () -> Unit,
    fabIcon: ImageVector,
    fabTitle: String,
    onFabClick: () -> Unit,
    fabEnabled: Boolean,
    backdrop: LayerBackdrop? = LocalColorUiBackdrop.current,
    modifier: Modifier = Modifier,
) {
    val backdropProvider = rememberCouiMaterialBackdropProvider(backdrop)
    CompositionLocalProvider(LocalMaterialBackdrop provides backdropProvider) {
        CouiFloatingNavigationBar(
            modifier = modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            expansionVisible = fabEnabled,
            expansion = if (fabEnabled) {
                {
                    CouiFloatingNavigationBarAccessory(
                        onClick = onFabClick,
                        icon = fabIcon,
                        contentDescription = fabTitle,
                    )
                }
            } else {
                null
            },
        ) {
            CouiFloatingNavigationBarItem(
                selected = bluetoothSelected,
                onClick = onBluetoothClick,
                icon = Icons.Default.Bluetooth,
                label = stringResource(R.string.nav_bluetooth),
            )
            CouiFloatingNavigationBarItem(
                selected = modulesSelected,
                onClick = onModulesClick,
                icon = COUIIcons.GridView,
                label = stringResource(R.string.nav_modules),
            )
            CouiFloatingNavigationBarItem(
                selected = settingsSelected,
                onClick = onSettingsClick,
                icon = COUIIcons.Settings,
                label = stringResource(R.string.nav_settings),
            )
        }
    }
}





@Composable
fun couiSwitchColors(): CouiSwitchColors {
    val coui = COUITheme.colorScheme
    return CouiSwitchDefaults.switchColors(
        checkedThumbColor = Color.White,
        uncheckedThumbColor = Color.White,
        disabledCheckedThumbColor = Color.White.copy(alpha = 0.54f),
        disabledUncheckedThumbColor = Color.White.copy(alpha = 0.54f),
        checkedTrackColor = coui.primary,
        uncheckedTrackColor = if (coui.isDark) Color(0x4DFFFFFF) else Color(0x2E000000),
        disabledCheckedTrackColor = coui.primary.copy(alpha = 0.35f),
        disabledUncheckedTrackColor = if (coui.isDark) Color(0x26FFFFFF) else Color(0x14000000),
    )
}

@Composable
fun ColorUiSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @Suppress("UNUSED_PARAMETER") interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    CouiSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = couiSwitchColors(),
        enabled = enabled,
    )
}

@Composable
fun ColorUiSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    CouiSlider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
    )
}

@Composable
fun ColorUiButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isPrimary: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit,
) {
    val couiColors = if (isPrimary) {
        val customContainer = colors.containerColor
        val customContent = colors.contentColor
        if (customContainer != Color.Unspecified &&
            customContainer != MaterialTheme.colorScheme.primary &&
            customContainer != MaterialTheme.colorScheme.primaryFixed
        ) {
            CouiButtonDefaults.buttonColorsPrimary(
                color = customContainer,
                contentColor = if (customContent != Color.Unspecified) customContent else COUITheme.colorScheme.onPrimary,
            )
        } else {
            CouiButtonDefaults.buttonColorsPrimary()
        }
    } else {
        CouiButtonDefaults.buttonColors()
    }
    val resolvedContentColor = if (enabled) couiColors.contentColor else couiColors.disabledContentColor
    CouiButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = couiColors,
        insideMargin = contentPadding,
        interactionSource = interactionSource,
    ) {
        CompositionLocalProvider(MaterialLocalContentColor provides resolvedContentColor) {
            content()
        }
    }
}

@Composable
fun ColorUiIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    CouiIconButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
    ) {
        CompositionLocalProvider(MaterialLocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            content()
        }
    }
}

@Composable
private fun resolveCardColors(containerType: String): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return when (containerType) {
        "primary" -> scheme.primaryContainer to scheme.onPrimaryContainer
        "secondary" -> scheme.secondaryContainer to scheme.onSecondaryContainer
        "tertiary" -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        "low" -> scheme.surfaceContainerLow to scheme.onSurface
        "highest" -> scheme.surfaceContainerHighest to scheme.onSurface
        else -> scheme.surfaceContainerHigh to scheme.onSurface
    }
}

@Composable
fun ColorUiCard(
    modifier: Modifier = Modifier,
    containerType: String = "surface",
    contentPadding: Dp = 16.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val (cardColor, cardContentColor) = resolveCardColors(containerType)
    CouiCard(
        modifier = modifier,
        insideMargin = PaddingValues(contentPadding),
        colors = CouiCardDefaults.defaultColors(
            color = cardColor,
            contentColor = cardContentColor,
            pressedColor = scheme.surfaceContainerHighest,
        ),
        pressFeedbackType = if (onClick != null) PressFeedbackType.Tint else PressFeedbackType.None,
        onClick = onClick,
    ) {
        CompositionLocalProvider(MaterialLocalContentColor provides cardContentColor) {
            content()
        }
    }
}

val LocalInsideColorUiCardGroup = compositionLocalOf { false }

@Composable
fun ColorUiCardGroup(
    modifier: Modifier = Modifier,
    containerType: String = "surface",
    showDividers: Boolean = true,
    content: CardListGroupScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val (cardColor, cardContentColor) = resolveCardColors(containerType)
    CouiCard(
        modifier = modifier,
        insideMargin = PaddingValues(0.dp),
        colors = CouiCardDefaults.defaultColors(
            color = cardColor,
            contentColor = cardContentColor,
            pressedColor = scheme.surfaceContainerHighest,
        ),
        pressFeedbackType = PressFeedbackType.None,
    ) {
        CompositionLocalProvider(
            MaterialLocalContentColor provides cardContentColor,
            LocalInsideColorUiCardGroup provides true,
        ) {
            CardListGroup(
                showDividers = showDividers,
                content = content,
            )
        }
    }
}

@Composable
fun ColorUiGroupedListSliceContainer(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val (cardColor, cardContentColor) = resolveCardColors(if (selected) "primary" else "surface")
    val outer = CouiCardDefaults.CornerRadius
    val topRadius = if (index == 0 || count <= 1) outer else 0.dp
    val bottomRadius = if (index == count - 1 || count <= 1) outer else 0.dp
    val shape = RoundedCornerShape(
        topStart = topRadius,
        topEnd = topRadius,
        bottomStart = bottomRadius,
        bottomEnd = bottomRadius,
    )
    val (interaction, pressScale) = rememberPressShrink(pressedScale = 0.985f)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null && enabled) Modifier.scale(pressScale) else Modifier),
        shape = shape,
        color = cardColor,
        contentColor = cardContentColor,
        onClick = if (onClick != null && enabled) onClick else ({}),
        enabled = onClick != null && enabled,
        interactionSource = interaction,
    ) {
        CompositionLocalProvider(MaterialLocalContentColor provides cardContentColor) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    content = content,
                )
                if (index < count - 1) {
                    CouiHorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = CouiDividerDefaults.Thickness,
                        color = CouiDividerDefaults.DividerColor,
                    )
                }
            }
        }
    }
}

@Composable
fun ColorUiSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    PreferenceCategory(
        title = title,
        modifier = modifier,
        marginStartType = PreferenceCategoryMarginStartType.Small,
    )
}

@Composable
fun ColorUiSwitchPreference(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) {
    SwitchPreference(
        checked = checked,
        onCheckedChange = onCheckedChange,
        title = title,
        modifier = modifier,
        summary = summary,
        startAction = startAction,
        switchColors = couiSwitchColors(),
        enabled = enabled,
    )
}

@Composable
fun ColorUiArrowPreference(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    endActions: @Composable RowScope.() -> Unit = {},
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    ArrowPreference(
        title = title,
        modifier = modifier,
        summary = summary,
        startAction = startAction,
        endActions = endActions,
        onClick = onClick,
        enabled = enabled,
    )
}

@Composable
fun ColorUiCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    CouiCheckbox(
        state = ToggleableState(checked),
        onClick = onCheckedChange?.let { cb -> { cb(!checked) } },
        modifier = modifier,
        enabled = enabled,
    )
}

@Composable
fun ColorUiRadioButton(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    CouiRadioButton(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
    )
}

@Composable
fun ColorUiLinearProgressIndicator(
    progress: Float? = null,
    modifier: Modifier = Modifier,
) {
    CouiLinearProgressIndicator(
        modifier = modifier,
        progress = progress,
    )
}

@Composable
fun ColorUiCircularProgressIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    strokeWidth: Dp = 3.dp,
) {
    CouiCircularProgressIndicator(
        modifier = modifier,
        progress = null,
        size = size,
        strokeWidth = strokeWidth,
    )
}

@Composable
fun ColorUiTabRow(
    selectedTabIndex: Int,
    tabs: List<String>,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    CouiTabRow(
        tabs = tabs,
        selectedTabIndex = selectedTabIndex,
        onTabSelected = onTabSelected,
        modifier = modifier,
    )
}

@Composable
fun ColorUiSegmentButton(
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    responsiveWidthEnabled: Boolean = true,
    height: Dp = io.github.suqi8.coui.kmp.basic.SegmentButtonDefaults.Height,
) {
    CouiSegmentButton(
        items = items,
        selectedIndex = selectedIndex,
        onSelectedIndexChange = onSelectedIndexChange,
        modifier = modifier,
        enabled = enabled,
        materialEffect = false,
        responsiveWidthEnabled = responsiveWidthEnabled,
        height = height,
    )
}

@Composable
fun ColorUiFloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    CouiFloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        content = content,
    )
}

@Composable
fun ColorUiHorizontalDivider(
    modifier: Modifier = Modifier,
) {
    CouiHorizontalDivider(modifier = modifier)
}





@Composable
fun ColorUiBackNavigationIcon(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val layoutDirection = LocalLayoutDirection.current
    CouiIconButton(
        modifier = modifier,
        onClick = onClick,
    ) {
        CouiIcon(
            modifier = Modifier.graphicsLayer {
                if (layoutDirection == LayoutDirection.Rtl) scaleX = -1f
            },
            imageVector = COUIIcons.Back,
            contentDescription = stringResource(R.string.cd_back),
            tint = COUITheme.colorScheme.labelPrimary,
        )
    }
}

@Composable
fun ColorUiTopAppBar(
    title: String,
    onBack: (() -> Unit)? = null,
    transparent: Boolean = false,
    backdrop: LayerBackdrop? = null,
    scrollBehavior: CouiScrollBehavior? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = COUITheme.colorScheme
    val barColor = if (transparent || backdrop != null) Color.Transparent else colors.backgroundWithCard
    val glow: (@Composable BoxScope.() -> Unit)? = if (backdrop != null && scrollBehavior != null) {
        {
            TopAppBarGlow(
                backdrop = backdrop,
                scrollOffsetPx = scrollBehavior.glowScrollOffsetPx(),
                isDark = colors.isDark,
                baseColor = colors.backgroundWithCard,
                enabled = true,
            )
        }
    } else if (backdrop != null) {
        {
            TopAppBarGlow(
                backdrop = backdrop,
                scrollOffsetPx = with(LocalDensity.current) { 30.dp.toPx() },
                isDark = colors.isDark,
                baseColor = colors.backgroundWithCard,
                enabled = true,
            )
        }
    } else {
        null
    }

    val backdropProvider = rememberCouiMaterialBackdropProvider(backdrop)
    CompositionLocalProvider(LocalMaterialBackdrop provides backdropProvider) {
        CouiSmallTopAppBar(
            title = title,
            color = barColor,
            titleColor = colors.labelPrimary,
            scrollBehavior = scrollBehavior,
            showDivider = !transparent && backdrop == null,
            glow = glow,
            navigationIcon = {
                if (onBack != null) {
                    ColorUiBackNavigationIcon(onClick = onBack)
                }
            },
            actions = actions,
        )
    }
}

@Composable
fun ColorUiLargeTopAppBar(
    title: String,
    scrollBehavior: CouiScrollBehavior,
    backdrop: LayerBackdrop? = null,
    onBack: (() -> Unit)? = null,
    settingsHome: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = COUITheme.colorScheme
    val barColor = if (backdrop != null) Color.Transparent else colors.backgroundWithCard
    val glow: (@Composable BoxScope.() -> Unit)? = if (backdrop != null) {
        {
            TopAppBarGlow(
                backdrop = backdrop,
                scrollOffsetPx = scrollBehavior.glowScrollOffsetPx(),
                isDark = colors.isDark,
                baseColor = colors.backgroundWithCard,
                enabled = true,
            )
        }
    } else {
        null
    }

    val backdropProvider = rememberCouiMaterialBackdropProvider(backdrop)
    CompositionLocalProvider(LocalMaterialBackdrop provides backdropProvider) {
        CouiTopAppBar(
            title = title,
            color = barColor,
            titleColor = colors.labelPrimary,
            largeTitleColor = colors.labelPrimary,
            scrollBehavior = scrollBehavior,
            expandedHeight = if (settingsHome) 116.dp else CouiTopAppBarDefaults.ExpandedHeight,
            largeTitleFontSize = if (settingsHome) 40.sp else CouiTopAppBarDefaults.largeTitleFontSize(),
            titlePadding = if (settingsHome) 24.dp else Dp.Unspecified,
            largeTitleBottomMargin = if (settingsHome) 18.dp else Dp.Unspecified,
            glow = glow,
            navigationIcon = {
                if (onBack != null) {
                    ColorUiBackNavigationIcon(onClick = onBack)
                }
            },
            actions = actions,
        )
    }
}

@Composable
fun ColorUiBlurHeaderBox(
    title: String,
    onBack: (() -> Unit)? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (headerPadding: Dp) -> Unit,
) {
    val density = LocalDensity.current
    var headerHeightPx by remember { mutableIntStateOf(0) }
    val headerPadding = with(density) { headerHeightPx.toDp() }
    val headerBackdrop = rememberLayerBackdrop()
    val scrollBehavior = COUIScrollBehavior()

    Box(Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .layerBackdrop(headerBackdrop),
        ) {
            MaterialBackgroundLayers(accentColor = accentColor)
            content(headerPadding)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .onSizeChanged { headerHeightPx = it.height },
        ) {
            ColorUiTopAppBar(
                title = title,
                onBack = onBack,
                transparent = true,
                backdrop = headerBackdrop,
                scrollBehavior = scrollBehavior,
                actions = actions,
            )
        }
    }
}
