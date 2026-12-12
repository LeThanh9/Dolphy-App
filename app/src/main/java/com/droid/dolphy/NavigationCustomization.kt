package com.droid.dolphy

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NavigationCustomizationSections(viewModel: SpamViewModel) {
    val fabRoute by viewModel.fabDestinationRoute.collectAsState()
    val fabEnabled by viewModel.fabEnabled.collectAsState()
    val sections = functionDestinationSections()
    val destinations = sections.flatMap { it.second }
    val selectedFab = destinations.firstOrNull { it.route == fabRoute }
    var showFabSheet by rememberSaveable { mutableStateOf(false) }

    val isColorUi = LocalColorUiEnabled.current
    Column(verticalArrangement = Arrangement.spacedBy(m3ListSpacing())) {
        M3SegmentedListSectionHeader(title = stringResource(R.string.settings_bottom_panel).uppercase())
        if (isColorUi) {
            ColorUiCardGroup(modifier = Modifier.fillMaxWidth()) {
                item(key = "fab_enabled") {
                    ColorUiSwitchPreference(
                        checked = fabEnabled,
                        onCheckedChange = { viewModel.setFabEnabled(it) },
                        title = "FAB button",
                        summary = if (fabEnabled) "Shown on the bar" else "Hidden, bar is centered",
                    )
                }
                if (fabEnabled) {
                    item(key = "fab_action") {
                        ColorUiArrowPreference(
                            title = "FAB action",
                            summary = selectedFab?.title ?: stringResource(R.string.nav_modules),
                            onClick = { showFabSheet = true },
                        )
                    }
                }
            }
        } else {
            val count = if (fabEnabled) 2 else 1
            M3SegmentedListItem(
                index = 0,
                count = count,
                headline = "FAB button",
                supporting = if (fabEnabled) "Shown on the bar" else "Hidden, bar is centered",
                leadingIcon = Icons.Default.RadioButtonChecked,
                showChevron = false,
                trailingContent = {
                    DolphySwitch(
                        checked = fabEnabled,
                        onCheckedChange = { viewModel.setFabEnabled(it) },
                    )
                },
                onClick = { viewModel.setFabEnabled(!fabEnabled) },
            )
            if (fabEnabled) {
                M3SegmentedListItem(
                    index = 1,
                    count = count,
                    headline = "FAB action",
                    supporting = selectedFab?.title ?: stringResource(R.string.nav_modules),
                    leadingIcon = selectedFab?.icon ?: Icons.Default.Extension,
                    onClick = { showFabSheet = true },
                )
            }
        }
    }

    if (showFabSheet) {
        ModalBottomSheet(onDismissRequest = { showFabSheet = false }) {
            Text(
                text = stringResource(R.string.settings_fab_choose),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(if (isColorUi) 0.dp else 6.dp),
            ) {
                item {
                    M3SegmentedListItem(
                        index = 0,
                        count = 1,
                        headline = stringResource(R.string.nav_modules),
                        supporting = stringResource(R.string.settings_fab_functions_summary),
                        leadingIcon = Icons.Default.Extension,
                        selected = fabRoute == "other",
                        trailingContent = if (fabRoute == "other") {{ Icon(Icons.Default.Check, null) }} else null,
                        showChevron = false,
                        onClick = {
                            viewModel.setFabDestinationRoute("other")
                            showFabSheet = false
                        },
                    )
                }
                sections.forEach { (section, sectionItems) ->
                    item {
                        Spacer(Modifier.height(10.dp))
                        M3SegmentedListSectionHeader(title = section)
                    }
                    m3SegmentedItems(sectionItems, key = { it.route }) { index, count, destination ->
                        M3SegmentedListItem(
                            index = index,
                            count = count,
                            headline = destination.title,
                            supporting = destination.description,
                            leadingIcon = destination.icon,
                            selected = fabRoute == destination.route,
                            trailingContent = if (fabRoute == destination.route) {{ Icon(Icons.Default.Check, null) }} else null,
                            showChevron = false,
                            onClick = {
                                viewModel.setFabDestinationRoute(destination.route)
                                showFabSheet = false
                            },
                        )
                    }
                }
            }
        }
    }
}
