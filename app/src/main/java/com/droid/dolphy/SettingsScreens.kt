@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.droid.dolphy

import android.bluetooth.le.*
import android.content.*
import android.os.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.compose.*
import com.droid.dolphy.nfc.ui.*
import com.droid.dolphy.plugin.ui.PluginSettingsSections
import com.droid.dolphy.qr.*
import io.github.suqi8.coui.kmp.basic.COUIScrollBehavior

@Composable
fun SettingsScreen(spamViewModel: SpamViewModel, dolphyViewModel: DolphyViewModel, navController: NavController) {


    val baseDensity = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = baseDensity.density * SETTINGS_UI_SCALE,
            fontScale = baseDensity.fontScale * SETTINGS_UI_SCALE,
        )
    ) {
        SettingsScreenContent(spamViewModel, dolphyViewModel, navController)
    }
}

private const val SETTINGS_UI_SCALE = 0.92f

@Composable
private fun SettingsScreenContent(spamViewModel: SpamViewModel, dolphyViewModel: DolphyViewModel, navController: NavController) {
    val bottomScrollPadding = 132.dp
    val isDarkTheme by spamViewModel.isDarkTheme.collectAsState()
    val accentColor = MaterialTheme.colorScheme.primary
    val selectedAccentColor by spamViewModel.accentColor.collectAsState()
    val flipperFontEnabled by spamViewModel.flipperFontEnabled.collectAsState()
    val uiScale by spamViewModel.uiScale.collectAsState()
    val cyclicDolphinAnimationEnabled by spamViewModel.cyclicDolphinAnimationEnabled.collectAsState()
    val dolphyState by dolphyViewModel.dolphyState.collectAsState()
    val context = LocalContext.current
    var showAuthDialog by remember { mutableStateOf(false) }

    val appVersion = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
        }.getOrDefault("unknown")
    }
    val uriHandler = LocalUriHandler.current
    val appLanguage by spamViewModel.appLanguage.collectAsState()

    val isColorUi = LocalColorUiEnabled.current
    val settingsScrollBehavior = COUIScrollBehavior()
    var settingsTopBarHeightPx by remember { mutableIntStateOf(0) }
    val settingsTopBarHeight = with(LocalDensity.current) { settingsTopBarHeightPx.toDp() }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (isColorUi) {







                            Modifier.nestedScroll(settingsScrollBehavior.nestedScrollConnection)
                        } else Modifier
                    ),
            ) {
                MaterialBackgroundLayers(accentColor = accentColor)
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(if (isColorUi) Modifier.navigationBarsPadding() else Modifier.systemBarsPadding())
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(
                top = if (isColorUi) settingsTopBarHeight + 8.dp else 0.dp,
                bottom = bottomScrollPadding,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(M3SegmentedListItemSpacing)
        ) {
            if (!isColorUi) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp, top = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(M3SegmentedListItemSpacing)) {
                    M3SegmentedListSectionHeader(title = "PASSPORT")


                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accentColor,
                        contentPadding = 12.dp
                    ) {
                        DolphyScreen(dolphyViewModel, navController)
                    }
                }
            }


            item {
                Column(verticalArrangement = Arrangement.spacedBy(M3SegmentedListItemSpacing)) {
                    M3SegmentedListSectionHeader(title = stringResource(R.string.settings_general).uppercase())

                    val quickStartupEnabled by spamViewModel.quickStartupEnabled.collectAsState()
                    val performanceModeEnabled by spamViewModel.performanceModeEnabled.collectAsState()
                    val autoRadioEnabled by spamViewModel.autoRadioEnabled.collectAsState()
                    val languageOptions = listOf(
                        "Tiếng Việt" to "vi",
                        stringResource(R.string.language_russian) to "ru",
                        "English" to "en",
                    )
                    val selectedLangIdx = languageOptions.indexOfFirst { it.second == appLanguage }.coerceAtLeast(0)

                    if (isColorUi) {
                        ColorUiCardGroup(modifier = Modifier.fillMaxWidth()) {
                            item(key = "language") {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.Language,
                                            contentDescription = null,
                                            tint = accentColor,
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            stringResource(R.string.settings_language),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    DolphySegmentedButtonRow(
                                        items = languageOptions.map { it.first },
                                        selectedIndex = selectedLangIdx,
                                        onSelectedIndexChange = { idx ->
                                            spamViewModel.setAppLanguage(languageOptions[idx].second)
                                            applyInAppLocale(context)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            item(key = "quick_startup") {
                                ColorUiSwitchPreference(
                                    checked = quickStartupEnabled,
                                    onCheckedChange = { spamViewModel.setQuickStartupEnabled(it) },
                                    title = stringResource(R.string.settings_quick_startup),
                                    startAction = {
                                        Icon(Icons.Default.PlayCircle, null, tint = accentColor, modifier = Modifier.size(22.dp))
                                    },
                                )
                            }
                            item(key = "plugins") {
                                ColorUiArrowPreference(
                                    title = stringResource(R.string.settings_plugins),
                                    summary = stringResource(R.string.settings_plugins_summary),
                                    startAction = {
                                        Icon(Icons.Default.Extension, null, tint = accentColor, modifier = Modifier.size(22.dp))
                                    },
                                    onClick = { navController.navigate("plugin_manager") },
                                )
                            }
                            item(key = "performance_mode") {
                                ColorUiSwitchPreference(
                                    checked = performanceModeEnabled,
                                    onCheckedChange = { spamViewModel.setPerformanceModeEnabled(it) },
                                    title = stringResource(R.string.settings_performance_mode),
                                    summary = stringResource(R.string.settings_performance_mode_summary),
                                    startAction = {
                                        Icon(Icons.Default.Speed, null, tint = accentColor, modifier = Modifier.size(22.dp))
                                    },
                                )
                            }
                            item(key = "auto_radio") {
                                ColorUiSwitchPreference(
                                    checked = autoRadioEnabled,
                                    onCheckedChange = { spamViewModel.setAutoRadioEnabled(it) },
                                    title = stringResource(R.string.settings_auto_radio),
                                    summary = stringResource(R.string.settings_auto_radio_summary),
                                    startAction = {
                                        Icon(Icons.Default.SettingsInputAntenna, null, tint = accentColor, modifier = Modifier.size(22.dp))
                                    },
                                )
                            }
                        }
                    } else {
                    val generalItems = 5


                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accentColor,
                        shape = getSegmentedShape(0, generalItems),
                        contentPadding = 16.dp
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Language,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    stringResource(R.string.settings_language),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            DolphySegmentedButtonRow(
                                items = languageOptions.map { it.first },
                                selectedIndex = selectedLangIdx,
                                onSelectedIndexChange = { idx ->
                                    spamViewModel.setAppLanguage(languageOptions[idx].second)
                                    applyInAppLocale(context)
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }


                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accentColor,
                        shape = getSegmentedShape(1, generalItems),
                        contentPadding = 0.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayCircle,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                stringResource(R.string.settings_quick_startup),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            DolphySwitch(
                                checked = quickStartupEnabled,
                                onCheckedChange = { spamViewModel.setQuickStartupEnabled(it) }
                            )
                        }
                    }

                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accentColor,
                        shape = getSegmentedShape(2, generalItems),
                        contentPadding = 0.dp,
                    ) {
                        SettingsItem(onClick = { navController.navigate("plugin_manager") }) {
                            Icon(Icons.Default.Extension, null, tint = accentColor, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.settings_plugins), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    stringResource(R.string.settings_plugins_summary),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accentColor,
                        shape = getSegmentedShape(3, generalItems),
                        contentPadding = 0.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Speed,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.settings_performance_mode),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    stringResource(R.string.settings_performance_mode_summary),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            DolphySwitch(
                                checked = performanceModeEnabled,
                                onCheckedChange = { spamViewModel.setPerformanceModeEnabled(it) }
                            )
                        }
                    }

                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accentColor,
                        shape = getSegmentedShape(4, generalItems),
                        contentPadding = 0.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Default.SettingsInputAntenna,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.settings_auto_radio),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    stringResource(R.string.settings_auto_radio_summary),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            DolphySwitch(
                                checked = autoRadioEnabled,
                                onCheckedChange = { spamViewModel.setAutoRadioEnabled(it) }
                            )
                        }
                    }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(M3SegmentedListItemSpacing)) {
                    M3SegmentedListSectionHeader(title = stringResource(R.string.settings_personalisation).uppercase())
                    val liquidGlassEnabled by spamViewModel.liquidGlassEnabled.collectAsState()
                    val snowEnabled by spamViewModel.snowEnabled.collectAsState()
                    val snowIntensity by spamViewModel.snowIntensity.collectAsState()
                    val dynamicBackgroundEnabled by spamViewModel.dynamicBackgroundEnabled.collectAsState()
                    val designStyle by spamViewModel.designStyle.collectAsState()
                    val functionsMenuViewType by spamViewModel.functionsMenuViewType.collectAsState()
                    val functionsTileSize by spamViewModel.functionsTileSize.collectAsState()
                    val appStyleMode by spamViewModel.appStyleMode.collectAsState()
                    var themeMenuExpanded by remember { mutableStateOf(false) }
                    val themeMode by spamViewModel.themeMode.collectAsState()
                    val themeModeText = when (themeMode) {
                        1 -> stringResource(R.string.settings_theme_dark)
                        2 -> stringResource(R.string.settings_theme_light)
                        else -> stringResource(R.string.settings_theme_auto)
                    }
                    val isAdaptiveColor by spamViewModel.isAdaptiveColor.collectAsState()
                    val colorOptions = remember {
                        val base = listOf(
                            SettingColorOption("Dolphy", OrangeAccent),
                            SettingColorOption("Red", RedThemeAccent),
                            SettingColorOption("Green", GreenThemeAccent),
                            SettingColorOption("Purple", PurpleThemeAccent),
                            SettingColorOption("Cyan", CyanThemeAccent),
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            listOf(SettingColorOption("Adaptive", Color.Transparent, isAdaptive = true)) + base
                        } else {
                            base
                        }
                    }
                    val viewOptions = listOf(
                        stringResource(R.string.settings_functions_menu_containers),
                        stringResource(R.string.settings_functions_menu_tiles)
                    )
                    val styleOptions = listOf(
                        stringResource(R.string.settings_app_style_old),
                        stringResource(R.string.settings_app_style_new)
                    )
                    val designOptions = listOf(
                        stringResource(R.string.settings_design_material),
                        stringResource(R.string.settings_design_colorui),
                    )
                    val backgroundOptions = listOf(
                        stringResource(R.string.settings_background_normal),
                        stringResource(R.string.settings_background_dynamic),
                    )

                    if (isColorUi) {
                        ColorUiCardGroup(modifier = Modifier.fillMaxWidth()) {
                            item(key = "flipper_font") {
                                ColorUiSwitchPreference(
                                    checked = flipperFontEnabled,
                                    onCheckedChange = { spamViewModel.setFlipperFontEnabled(it) },
                                    title = stringResource(R.string.settings_flipper_font),
                                )
                            }
                            item(key = "ui_scale") {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.ZoomIn, null, tint = accentColor, modifier = Modifier.size(22.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            stringResource(R.string.settings_ui_scale),
                                            style = MaterialTheme.typography.bodyLarge,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            "${(uiScale * 100).toInt()}%",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = accentColor,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    DolphySlider(
                                        value = uiScale,
                                        onValueChange = { spamViewModel.setUiScale(it) },
                                        valueRange = 0.8f..1.2f,
                                        steps = 7,
                                    )
                                }
                            }
                            item(key = "cyclic_dolphin") {
                                ColorUiSwitchPreference(
                                    checked = cyclicDolphinAnimationEnabled,
                                    onCheckedChange = { spamViewModel.setCyclicDolphinAnimationEnabled(it) },
                                    title = stringResource(R.string.settings_cyclic_dolphin_animation),
                                )
                            }
                            item(key = "theme_mode") {
                                Box {
                                    ColorUiArrowPreference(
                                        title = stringResource(R.string.settings_theme),
                                        endActions = {
                                            Text(
                                                text = themeModeText,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        },
                                        onClick = { themeMenuExpanded = true },
                                    )
                                    DropdownMenu(
                                        expanded = themeMenuExpanded,
                                        onDismissRequest = { themeMenuExpanded = false },
                                        modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp))
                                    ) {
                                        DropdownMenuItem(text = { Text(stringResource(R.string.settings_theme_auto)) }, onClick = { spamViewModel.setThemeMode(0); themeMenuExpanded = false })
                                        DropdownMenuItem(text = { Text(stringResource(R.string.settings_theme_dark)) }, onClick = { spamViewModel.setThemeMode(1); themeMenuExpanded = false })
                                        DropdownMenuItem(text = { Text(stringResource(R.string.settings_theme_light)) }, onClick = { spamViewModel.setThemeMode(2); themeMenuExpanded = false })
                                    }
                                }
                            }
                            item(key = "accent_color") {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.settings_accent_color),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    AccentColorCarousel(
                                        options = colorOptions,
                                        isAdaptiveColor = isAdaptiveColor,
                                        currentAccent = selectedAccentColor,
                                        onSelect = { option ->
                                            if (option.isAdaptive) {
                                                spamViewModel.setAdaptiveColor(true)
                                            } else {
                                                spamViewModel.setAccentColor(option.color)
                                            }
                                        },
                                    )
                                }
                            }
                            item(key = "functions_view") {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.GridView, null, tint = accentColor, modifier = Modifier.size(22.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            stringResource(R.string.settings_functions_menu_view),
                                            style = MaterialTheme.typography.bodyLarge,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    DolphySegmentedButtonRow(
                                        items = viewOptions,
                                        selectedIndex = functionsMenuViewType.coerceIn(0, viewOptions.lastIndex),
                                        onSelectedIndexChange = { index ->
                                            if (functionsMenuViewType != index) {
                                                vibrate(context)
                                                spamViewModel.setFunctionsMenuViewType(index)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            if (functionsMenuViewType == 1) {
                                item(key = "tile_size") {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.AspectRatio, null, tint = accentColor, modifier = Modifier.size(22.dp))
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                stringResource(R.string.settings_functions_tile_size),
                                                style = MaterialTheme.typography.bodyLarge,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                "${functionsTileSize.toInt()} dp",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = accentColor,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                        DolphySlider(
                                            value = functionsTileSize,
                                            onValueChange = { spamViewModel.setFunctionsTileSize(it) },
                                            valueRange = 100f..200f,
                                            steps = 9,
                                        )
                                    }
                                }
                            }
                            item(key = "app_style") {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Style, null, tint = accentColor, modifier = Modifier.size(22.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            stringResource(R.string.settings_app_style),
                                            style = MaterialTheme.typography.bodyLarge,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    DolphySegmentedButtonRow(
                                        items = styleOptions,
                                        selectedIndex = appStyleMode.coerceIn(0, styleOptions.lastIndex),
                                        onSelectedIndexChange = { index ->
                                            if (appStyleMode != index) {
                                                vibrate(context)
                                                spamViewModel.setAppStyleMode(index)
                                                if (index == 1) {
                                                    navController.navigate("other") {
                                                        popUpTo("other") { inclusive = true }
                                                    }
                                                }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            item(key = "design_style") {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Palette, null, tint = accentColor, modifier = Modifier.size(22.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            stringResource(R.string.settings_design_style),
                                            style = MaterialTheme.typography.bodyLarge,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    DolphySegmentedButtonRow(
                                        items = designOptions,
                                        selectedIndex = designStyle.coerceIn(0, designOptions.lastIndex),
                                        onSelectedIndexChange = { index ->
                                            if (designStyle != index) {
                                                vibrate(context)
                                                spamViewModel.setDesignStyle(index)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            item(key = "background_mode") {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Gradient, null, tint = accentColor, modifier = Modifier.size(22.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            stringResource(R.string.settings_background),
                                            style = MaterialTheme.typography.bodyLarge,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    DolphySegmentedButtonRow(
                                        items = backgroundOptions,
                                        selectedIndex = if (dynamicBackgroundEnabled) 1 else 0,
                                        onSelectedIndexChange = { index ->
                                            val target = index == 1
                                            if (dynamicBackgroundEnabled != target) {
                                                vibrate(context)
                                                spamViewModel.setDynamicBackgroundEnabled(target)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            item(key = "snow_effect") {
                                ColorUiSwitchPreference(
                                    checked = snowEnabled,
                                    onCheckedChange = { spamViewModel.setSnowEnabled(it) },
                                    title = stringResource(R.string.settings_snow_effect),
                                    startAction = {
                                        Icon(Icons.Default.AcUnit, null, tint = accentColor, modifier = Modifier.size(22.dp))
                                    },
                                )
                            }
                            if (snowEnabled) {
                                item(key = "snow_intensity") {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.AcUnit, null, tint = accentColor, modifier = Modifier.size(22.dp))
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                stringResource(R.string.settings_snow_intensity),
                                                style = MaterialTheme.typography.bodyLarge,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                "${(snowIntensity * 100).toInt()}%",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = accentColor,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                        DolphySlider(
                                            value = snowIntensity,
                                            onValueChange = { spamViewModel.setSnowIntensity(it) },
                                            valueRange = 0f..1f,
                                            steps = 9,
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                    val interfaceItems = 6 + 1 + 1 + 1 + 1 + (if (functionsMenuViewType == 1) 1 else 0) + (if (snowEnabled) 1 else 0) + (if (liquidGlassEnabled) 1 else 0)

                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accentColor,
                        shape = getSegmentedShape(0, interfaceItems),
                        contentPadding = 0.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.settings_flipper_font),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            DolphySwitch(
                                checked = flipperFontEnabled,
                                onCheckedChange = { spamViewModel.setFlipperFontEnabled(it) }
                            )
                        }
                    }


                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accentColor,
                        shape = getSegmentedShape(1, interfaceItems),
                        contentPadding = 10.dp
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(M3SegmentedListItemSpacing)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.ZoomIn,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    stringResource(R.string.settings_ui_scale),
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "${(uiScale * 100).toInt()}%",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = accentColor,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            DolphySlider(
                                value = uiScale,
                                onValueChange = { spamViewModel.setUiScale(it) },
                                valueRange = 0.8f..1.2f,
                                steps = 7,
                                colors = SliderDefaults.colors(
                                    thumbColor = accentColor,
                                    activeTrackColor = accentColor,
                                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            )
                        }
                    }


                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accentColor,
                        shape = getSegmentedShape(2, interfaceItems),
                        contentPadding = 0.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.settings_cyclic_dolphin_animation),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            DolphySwitch(
                                checked = cyclicDolphinAnimationEnabled,
                                onCheckedChange = { spamViewModel.setCyclicDolphinAnimationEnabled(it) }
                            )
                        }
                    }


                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accentColor,
                        shape = getSegmentedShape(3, interfaceItems),
                        contentPadding = 0.dp
                    ) {
                        Box {
                            SettingsItem(onClick = { themeMenuExpanded = true }) {
                                Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                Text(
                                    text = themeModeText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            DropdownMenu(
                                expanded = themeMenuExpanded,
                                onDismissRequest = { themeMenuExpanded = false },
                                modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp))
                            ) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.settings_theme_auto)) }, onClick = { spamViewModel.setThemeMode(0); themeMenuExpanded = false })
                                DropdownMenuItem(text = { Text(stringResource(R.string.settings_theme_dark)) }, onClick = { spamViewModel.setThemeMode(1); themeMenuExpanded = false })
                                DropdownMenuItem(text = { Text(stringResource(R.string.settings_theme_light)) }, onClick = { spamViewModel.setThemeMode(2); themeMenuExpanded = false })
                            }
                        }
                    }


                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accentColor,
                        shape = getSegmentedShape(4, interfaceItems),
                        contentPadding = 12.dp,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.settings_accent_color),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                            AccentColorCarousel(
                                options = colorOptions,
                                isAdaptiveColor = isAdaptiveColor,
                                currentAccent = selectedAccentColor,
                                onSelect = { option ->
                                    if (option.isAdaptive) {
                                        spamViewModel.setAdaptiveColor(true)
                                    } else {
                                        spamViewModel.setAccentColor(option.color)
                                    }
                                },
                            )
                        }
                    }

                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accentColor,
                        shape = getSegmentedShape(5, interfaceItems),
                        contentPadding = 12.dp,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.GridView,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    stringResource(R.string.settings_functions_menu_view),
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            DolphySegmentedButtonRow(
                                items = viewOptions,
                                selectedIndex = functionsMenuViewType.coerceIn(0, viewOptions.lastIndex),
                                onSelectedIndexChange = { index ->
                                    if (functionsMenuViewType != index) {
                                        vibrate(context)
                                        spamViewModel.setFunctionsMenuViewType(index)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    if (functionsMenuViewType == 1) {
                        MaterialCard(
                            modifier = Modifier.fillMaxWidth(),
                            accentColor = accentColor,
                            shape = getSegmentedShape(6, interfaceItems),
                            contentPadding = 10.dp
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(M3SegmentedListItemSpacing)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.AspectRatio,
                                        contentDescription = null,
                                        tint = accentColor,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        stringResource(R.string.settings_functions_tile_size),
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        "${functionsTileSize.toInt()} dp",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = accentColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                DolphySlider(
                                    value = functionsTileSize,
                                    onValueChange = { spamViewModel.setFunctionsTileSize(it) },
                                    valueRange = 100f..200f,
                                    steps = 9,
                                    colors = SliderDefaults.colors(
                                        thumbColor = accentColor,
                                        activeTrackColor = accentColor,
                                        inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
                                    )
                                )
                            }
                        }
                    }

                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accentColor,
                        shape = getSegmentedShape(if (functionsMenuViewType == 1) 7 else 6, interfaceItems),
                        contentPadding = 12.dp,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Style,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    stringResource(R.string.settings_app_style),
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            DolphySegmentedButtonRow(
                                items = styleOptions,
                                selectedIndex = appStyleMode.coerceIn(0, styleOptions.lastIndex),
                                onSelectedIndexChange = { index ->
                                    if (appStyleMode != index) {
                                        vibrate(context)
                                        spamViewModel.setAppStyleMode(index)
                                        if (index == 1) {
                                            navController.navigate("other") {
                                                popUpTo("other") { inclusive = true }
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accentColor,
                        shape = getSegmentedShape(if (functionsMenuViewType == 1) 8 else 7, interfaceItems),
                        contentPadding = 12.dp,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Palette,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    stringResource(R.string.settings_design_style),
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            DolphySegmentedButtonRow(
                                items = designOptions,
                                selectedIndex = designStyle.coerceIn(0, designOptions.lastIndex),
                                onSelectedIndexChange = { index ->
                                    if (designStyle != index) {
                                        vibrate(context)
                                        spamViewModel.setDesignStyle(index)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accentColor,
                        shape = getSegmentedShape(if (functionsMenuViewType == 1) 9 else 8, interfaceItems),
                        contentPadding = 12.dp,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Gradient,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    stringResource(R.string.settings_background),
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            DolphySegmentedButtonRow(
                                items = backgroundOptions,
                                selectedIndex = if (dynamicBackgroundEnabled) 1 else 0,
                                onSelectedIndexChange = { index ->
                                    val target = index == 1
                                    if (dynamicBackgroundEnabled != target) {
                                        vibrate(context)
                                        spamViewModel.setDynamicBackgroundEnabled(target)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accentColor,
                        shape = getSegmentedShape(if (functionsMenuViewType == 1) 10 else 9, interfaceItems),
                        contentPadding = 0.dp,
                        onClick = { spamViewModel.setSnowEnabled(!snowEnabled) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Default.AcUnit,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                stringResource(R.string.settings_snow_effect),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                            DolphySwitch(
                                checked = snowEnabled,
                                onCheckedChange = { spamViewModel.setSnowEnabled(it) }
                            )
                        }
                    }

                    if (snowEnabled) {
                        MaterialCard(
                            modifier = Modifier.fillMaxWidth(),
                            accentColor = accentColor,
                            shape = getSegmentedShape(if (functionsMenuViewType == 1) 11 else 10, interfaceItems),
                            contentPadding = 12.dp,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.AcUnit, null, tint = accentColor, modifier = Modifier.size(22.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        stringResource(R.string.settings_snow_intensity),
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        "${(snowIntensity * 100).toInt()}%",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = accentColor,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                DolphySlider(
                                    value = snowIntensity,
                                    onValueChange = { spamViewModel.setSnowIntensity(it) },
                                    valueRange = 0f..1f,
                                    steps = 9,
                                )
                            }
                        }
                    }

                    if (liquidGlassEnabled) {
                    val liquidGlassButtonsPref by spamViewModel.liquidGlassButtons.collectAsState()
                    val liquidGlassTopBarsPref by spamViewModel.liquidGlassTopBars.collectAsState()
                    val liquidGlassNavPref by spamViewModel.liquidGlassNav.collectAsState()
                    var liquidGlassDetailsExpanded by remember { mutableStateOf(false) }

                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = accentColor,
                        shape = getSegmentedShape((if (functionsMenuViewType == 1) 11 else 10) + (if (snowEnabled) 1 else 0), interfaceItems),
                        contentPadding = 0.dp
                    ) {
                        Column {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WaterDrop,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        stringResource(R.string.settings_liquid_glass),
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                    Text(
                                        stringResource(R.string.settings_liquid_glass_summary),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = { liquidGlassDetailsExpanded = !liquidGlassDetailsExpanded }
                                ) {
                                    Icon(
                                        imageVector = if (liquidGlassDetailsExpanded) {
                                            Icons.Default.KeyboardArrowUp
                                        } else {
                                            Icons.Default.KeyboardArrowDown
                                        },
                                        contentDescription = null,
                                        tint = accentColor,
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                DolphySwitch(
                                    checked = liquidGlassEnabled,
                                    onCheckedChange = { spamViewModel.setLiquidGlassEnabled(it) }
                                )
                            }

                            androidx.compose.animation.AnimatedVisibility(
                                visible = liquidGlassDetailsExpanded,
                                enter = androidx.compose.animation.expandVertically() +
                                    androidx.compose.animation.fadeIn(),
                                exit = androidx.compose.animation.shrinkVertically() +
                                    androidx.compose.animation.fadeOut(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(M3SegmentedListItemSpacing),
                                ) {
                                    val partialCount = 3
                                    val partialItems = listOf(
                                        Triple(
                                            stringResource(R.string.settings_liquid_glass_buttons),
                                            liquidGlassButtonsPref,
                                        ) { v: Boolean ->
                                            spamViewModel.setLiquidGlassButtons(v)
                                        },
                                        Triple(
                                            stringResource(R.string.settings_liquid_glass_topbars),
                                            liquidGlassTopBarsPref,
                                        ) { v: Boolean ->
                                            spamViewModel.setLiquidGlassTopBars(v)
                                        },
                                        Triple(
                                            stringResource(R.string.settings_liquid_glass_nav),
                                            liquidGlassNavPref,
                                        ) { v: Boolean ->
                                            spamViewModel.setLiquidGlassNav(v)
                                        },
                                    )
                                    partialItems.forEachIndexed { index, (title, checked, onChange) ->
                                        MaterialCard(
                                            modifier = Modifier.fillMaxWidth(),
                                            accentColor = accentColor,
                                            shape = getSegmentedShape(index, partialCount),
                                            contentPadding = 0.dp,
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                                                    .fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    title,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                DolphySwitch(
                                                    checked = checked && liquidGlassEnabled,
                                                    onCheckedChange = { onChange(it) },
                                                    enabled = liquidGlassEnabled,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }
                    }
                }
            }

            item {
                PluginSettingsSections(navController)
            }

            item {
                NavigationCustomizationSections(spamViewModel)
            }


            item {
                Column(verticalArrangement = Arrangement.spacedBy(M3SegmentedListItemSpacing)) {
                    M3SegmentedListSectionHeader(title = "ABOUT")
                    if (isColorUi) {
                        ColorUiCardGroup(modifier = Modifier.fillMaxWidth()) {
                            item(key = "about_tg") {
                                ColorUiArrowPreference(
                                    title = "Dolphy dev",
                                    startAction = {
                                        Icon(Icons.AutoMirrored.Filled.Send, null, tint = accentColor, modifier = Modifier.size(22.dp))
                                    },
                                    onClick = { uriHandler.openUri("https://t.me/Dolphy_app_official") },
                                )
                            }
                            item(key = "about_gh") {
                                ColorUiArrowPreference(
                                    title = "Github",
                                    startAction = {
                                        Icon(Icons.Default.Circle, null, tint = accentColor, modifier = Modifier.size(22.dp))
                                    },
                                    onClick = { uriHandler.openUri("https://github.com/unvoiddd/Dolphy-App") },
                                )
                            }
                            item(key = "about_support") {
                                ColorUiArrowPreference(
                                    title = stringResource(R.string.support_development),
                                    startAction = {
                                        Icon(Icons.Default.Payment, null, tint = accentColor, modifier = Modifier.size(22.dp))
                                    },
                                    onClick = { uriHandler.openUri("https://yoomoney.ru/fundraise/1GT6KC59M2D.260402") },
                                )
                            }
                        }
                    } else {
                        MaterialCard(
                            modifier = Modifier.fillMaxWidth(),
                            accentColor = accentColor,
                            shape = RoundedCornerShape(28.dp),
                            contentPadding = 0.dp
                        ) {
                            Column {
                                SettingsItem(onClick = { uriHandler.openUri("https://t.me/Dolphy_app_official") }) {
                                    Icon(Icons.AutoMirrored.Filled.Send, null, tint = accentColor, modifier = Modifier.size(24.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Text("Dolphy dev", style = MaterialTheme.typography.bodyLarge)
                                    Spacer(Modifier.weight(1f))
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                MaterialDivider()
                                SettingsItem(onClick = { uriHandler.openUri("https://github.com/unvoiddd/Dolphy-App") }) {
                                    Icon(Icons.Default.Circle, null, tint = accentColor, modifier = Modifier.size(24.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Text("Github", style = MaterialTheme.typography.bodyLarge)
                                    Spacer(Modifier.weight(1f))
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                MaterialDivider()
                                SettingsItem(onClick = { uriHandler.openUri("https://yoomoney.ru/fundraise/1GT6KC59M2D.260402") }) {
                                    Icon(Icons.Default.Payment, null, tint = accentColor, modifier = Modifier.size(24.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Text(stringResource(R.string.support_development), style = MaterialTheme.typography.bodyLarge)
                                    Spacer(Modifier.weight(1f))
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Dolphy ($appVersion)\nLicensed under GNU GPL",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            }


            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Credits:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "ZalexDev",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "ars3nb",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Astrocodee",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Winterballs",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Pinaplast",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "HmnDev-Tech/BLE-Droid",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "realtvop/PixelCardEmulator",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "GH0ST3CH/BLE-Hound",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "hereliesaz/BluSnu",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        }
            if (isColorUi) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .onSizeChanged { settingsTopBarHeightPx = it.height },
                ) {




                    ColorUiLargeTopAppBar(
                        title = stringResource(R.string.settings_title),
                        scrollBehavior = settingsScrollBehavior,
                        backdrop = null,
                        settingsHome = true,
                    )
                }
            }
        }
    }
}
