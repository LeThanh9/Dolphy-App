package com.droid.dolphy.nfc.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.nfc.NfcAdapter
import android.nfc.NfcManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.droid.dolphy.AccentButton
import com.droid.dolphy.BlurHeaderBox
import com.droid.dolphy.DolphySegmentedButtonRow
import com.droid.dolphy.DolphySwitch
import com.droid.dolphy.MaterialCard
import com.droid.dolphy.R
import com.droid.dolphy.nfc.uid.SavedUidCard
import com.droid.dolphy.nfc.uid.SupportedUidSizes
import com.droid.dolphy.nfc.uid.UidEmulatorViewModel
import com.droid.dolphy.nfc.uid.hexToBytes
import com.droid.dolphy.nfc.uid.toHex
import kotlin.random.Random

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}







@Composable
fun NfcUidEmulatorScreen(navController: NavController, viewModel: UidEmulatorViewModel = viewModel()) {
    com.droid.dolphy.rememberAutoRadio(com.droid.dolphy.AutoRadio.NFC)
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }

    DisposableEffect(activity) {
        if (activity != null) viewModel.attachActivity(activity)
        onDispose { if (activity != null) viewModel.detachActivity(activity) }
    }

    var editingCardId by remember { mutableStateOf<String?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    val editingCard = viewModel.cards.firstOrNull { it.id == editingCardId }

    BackHandler(enabled = showEditor) { showEditor = false }

    BlurHeaderBox(
        title = stringResource(
            if (showEditor) {
                if (editingCardId == null) R.string.uidemu_add_card else R.string.uidemu_edit_card
            } else {
                R.string.uidemu_title
            }
        ),
        onBack = {
            if (showEditor) showEditor = false else navController.popBackStack()
        },
        accentColor = MaterialTheme.colorScheme.primary,
    ) { headerPadding ->
        if (showEditor) {
            UidCardEditorContent(
                card = editingCard,
                topPadding = headerPadding,
                onSave = { name, uid ->
                    if (editingCardId == null) {
                        viewModel.add(name, uid)
                    } else {
                        viewModel.update(editingCardId!!, name, uid)
                    }
                    showEditor = false
                },
                onDelete = editingCardId?.let { id ->
                    {
                        viewModel.delete(id)
                        showEditor = false
                    }
                },
            )
        } else {
            UidCardListContent(
                viewModel = viewModel,
                topPadding = headerPadding,
                onAdd = {
                    editingCardId = null
                    showEditor = true
                },
                onEdit = { id ->
                    editingCardId = id
                    showEditor = true
                },
            )
        }
    }

    val state = viewModel.emulatorUiState
    if (state.error != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissError() },
            text = { Text(state.error) },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissError() }) {
                    Text(stringResource(R.string.uidemu_ok))
                }
            },
        )
    }
    if (state.experimentalRawConfirmationRequired) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissExperimentalRawConfirmation() },
            title = { Text(stringResource(R.string.uidemu_experimental_title)) },
            text = { Text(stringResource(R.string.uidemu_experimental_message)) },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmExperimentalRaw() }) {
                    Text(stringResource(R.string.uidemu_continue_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissExperimentalRawConfirmation() }) {
                    Text(stringResource(R.string.uidemu_cancel))
                }
            },
        )
    }
}

@Composable
private fun UidCardListContent(
    viewModel: UidEmulatorViewModel,
    topPadding: androidx.compose.ui.unit.Dp,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val state = viewModel.emulatorUiState
    val clipboard = LocalClipboardManager.current
    var shownIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deleteCandidate by remember { mutableStateOf<SavedUidCard?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            top = topPadding + 12.dp,
            bottom = 132.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!viewModel.secureSettingsGranted) {
            item {
                MaterialCard(modifier = Modifier.fillMaxWidth(), accentColor = accent, contentPadding = 16.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            stringResource(R.string.uidemu_permission_required),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            stringResource(R.string.uidemu_permission_explanation),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        AccentButton(
                            onClick = { viewModel.grantPermissionWithShizuku() },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (state.permissionGrantBusy) {
                                    stringResource(R.string.uidemu_shizuku_in_progress)
                                } else {
                                    stringResource(R.string.uidemu_grant_with_shizuku)
                                }
                            )
                        }
                        if (state.permissionGrantError != null) {
                            Text(
                                state.permissionGrantError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Text(
                            stringResource(R.string.uidemu_computer_adb_explanation, viewModel.grantCommand),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SelectionContainer {
                            Text(
                                viewModel.grantCommand,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            )
                        }
                        TextButton(onClick = { clipboard.setText(AnnotatedString(viewModel.grantCommand)) }) {
                            Text(stringResource(R.string.uidemu_copy_command))
                        }
                    }
                }
            }
        }

        if (state.status != null) {
            item {
                MaterialCard(modifier = Modifier.fillMaxWidth(), accentColor = accent, contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(state.status, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        if (viewModel.cards.isEmpty()) {
            item {
                MaterialCard(modifier = Modifier.fillMaxWidth(), accentColor = accent, contentPadding = 20.dp) {
                    Text(
                        stringResource(R.string.uidemu_card_tip),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        items(viewModel.cards, key = { it.id }) { card ->
            val isActive = card.id == viewModel.activeId
            val isDefault = card.id == viewModel.defaultId
            val isBusy = state.busyCardId == card.id
            val uidShown = card.id in shownIds
            MaterialCard(
                modifier = Modifier.fillMaxWidth(),
                accentColor = accent,
                contentPadding = 14.dp,
                onClick = if (!state.busy) ({ viewModel.toggleActive(card.id) }) else null,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                card.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                            if (isActive) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(R.string.uidemu_active),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                )
                            }
                            if (isDefault) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(R.string.uidemu_default_card),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            if (uidShown) card.uid else "•".repeat(card.uid.length),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        IconButton(onClick = {
                            shownIds = if (uidShown) shownIds - card.id else shownIds + card.id
                        }) {
                            Icon(
                                if (uidShown) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = stringResource(
                                    if (uidShown) R.string.uidemu_hide_uid else R.string.uidemu_show_uid
                                ),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(onClick = { viewModel.toggleDefault(card.id) }) {
                            Icon(
                                if (isDefault) Icons.Filled.Star else Icons.Filled.StarBorder,
                                contentDescription = stringResource(R.string.uidemu_default_card),
                                tint = if (isDefault) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(onClick = { onEdit(card.id) }) {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = stringResource(R.string.uidemu_edit),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(onClick = { deleteCandidate = card }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.uidemu_delete_card),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }

        item {
            AccentButton(onClick = onAdd, modifier = Modifier.fillMaxWidth()) {
                Text("+  ${stringResource(R.string.uidemu_add_card)}")
            }
        }

        item {
            MaterialCard(modifier = Modifier.fillMaxWidth(), accentColor = accent, contentPadding = 0.dp) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.uidemu_raw_nci_mode),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        DolphySwitch(checked = viewModel.forceRaw, onCheckedChange = { viewModel.toggleForceRaw() })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.uidemu_brief_disconnect),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        DolphySwitch(
                            checked = viewModel.restartDiscoveryAfterSwitch,
                            onCheckedChange = { viewModel.toggleRestartDiscoveryAfterSwitch() },
                        )
                    }
                }
            }
        }
    }

    deleteCandidate?.let { card ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(stringResource(R.string.uidemu_delete_title, card.name)) },
            text = { Text(stringResource(R.string.uidemu_delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    deleteCandidate = null
                    viewModel.delete(card.id)
                }) { Text(stringResource(R.string.uidemu_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text(stringResource(R.string.uidemu_cancel))
                }
            },
        )
    }
}

@Composable
private fun UidCardEditorContent(
    card: SavedUidCard?,
    topPadding: androidx.compose.ui.unit.Dp,
    onSave: (name: String, uid: String) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val haptics = LocalHapticFeedback.current
    var name by remember(card?.id) { mutableStateOf(card?.name.orEmpty()) }
    var uidText by remember(card?.id) { mutableStateOf(card?.uid.orEmpty()) }
    var uidSize by remember(card?.id) { mutableIntStateOf(card?.uidSize ?: 4) }
    var uidShown by remember(card?.id) { mutableStateOf(card == null) }
    var scanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var confirmingDelete by remember { mutableStateOf(false) }

    val uidComplete = uidText.length == uidSize * 2

    UidReaderEffect(
        enabled = scanning,
        onUid = { uidHex ->
            uidSize = uidHex.length / 2
            uidText = uidHex
            uidShown = true
            scanning = false
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        },
        onError = { scanError = it },
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(top = topPadding + 12.dp, start = 16.dp, end = 16.dp, bottom = 132.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(64) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.uidemu_name)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            ),
        )

        DolphySegmentedButtonRow(
            items = listOf("4", "7", "10"),
            selectedIndex = listOf(4, 7, 10).indexOf(uidSize),
            onSelectedIndexChange = { index ->
                uidSize = listOf(4, 7, 10)[index]
                uidText = uidText.take(uidSize * 2)
            },
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = if (uidShown) uidText else "•".repeat(uidText.length),
            onValueChange = { raw ->
                val hex = raw.uppercase().filter { it in "0123456789ABCDEF" }.take(uidSize * 2)
                uidText = hex
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.uidemu_uid_hex)) },
            supportingText = { Text("${uidText.length / 2} / $uidSize") },
            singleLine = true,
            readOnly = !uidShown,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done,
            ),
            trailingIcon = {
                Row {
                    if (card == null) {
                        IconButton(onClick = {
                            uidText = generateRandomUid(uidSize)
                            uidShown = true
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        }) {
                            Icon(Icons.Filled.Casino, contentDescription = stringResource(R.string.uidemu_generate_random_uid))
                        }
                    }
                    IconButton(onClick = { uidShown = !uidShown }) {
                        Icon(
                            if (uidShown) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = stringResource(
                                if (uidShown) R.string.uidemu_hide_uid else R.string.uidemu_show_uid
                            ),
                        )
                    }
                }
            },
        )

        AccentButton(
            onClick = {
                scanError = null
                scanning = true
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Filled.Nfc, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.uidemu_scan_card))
        }

        AccentButton(
            onClick = { if (name.isNotBlank() && uidComplete) onSave(name.trim(), uidText) },
            modifier = Modifier.fillMaxWidth(),
            enabled = name.isNotBlank() && uidComplete,
        ) {
            Text(stringResource(if (card == null) R.string.uidemu_add_card else R.string.uidemu_save))
        }

        if (card != null && onDelete != null) {
            TextButton(
                onClick = { confirmingDelete = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(R.string.uidemu_delete_card),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }

    if (scanning) {
        AlertDialog(
            onDismissRequest = { scanning = false },
            icon = { Icon(Icons.Filled.Nfc, contentDescription = null) },
            title = { Text(stringResource(R.string.uidemu_scan_card)) },
            text = {
                Text(
                    text = scanError ?: stringResource(R.string.uidemu_scan_instruction),
                    color = if (scanError == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                )
            },
            confirmButton = {
                TextButton(onClick = { scanning = false }) {
                    Text(stringResource(R.string.uidemu_cancel))
                }
            },
        )
    }

    if (card != null && confirmingDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text(stringResource(R.string.uidemu_delete_title, card.name)) },
            text = { Text(stringResource(R.string.uidemu_delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingDelete = false
                    onDelete()
                }) { Text(stringResource(R.string.uidemu_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingDelete = false }) {
                    Text(stringResource(R.string.uidemu_cancel))
                }
            },
        )
    }
}

@Composable
private fun UidReaderEffect(
    enabled: Boolean,
    onUid: (String) -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val adapter = remember(context) { context.getSystemService(NfcManager::class.java)?.defaultAdapter }
    val unavailableMessage = stringResource(R.string.uidemu_nfc_unavailable)
    val disabledMessage = stringResource(R.string.uidemu_nfc_disabled)
    val invalidUidMessage = stringResource(R.string.uidemu_unsupported_uid_length)

    DisposableEffect(enabled, activity, adapter) {
        if (!enabled) return@DisposableEffect onDispose {}
        if (activity == null || adapter == null) {
            onError(unavailableMessage)
            return@DisposableEffect onDispose {}
        }
        if (!adapter.isEnabled) {
            onError(disabledMessage)
            return@DisposableEffect onDispose {}
        }
        val callback = NfcAdapter.ReaderCallback { tag ->
            val uid = tag.id
            activity.runOnUiThread {
                if (uid.size in SupportedUidSizes) onUid(uid.toHex()) else onError(invalidUidMessage)
            }
        }
        adapter.enableReaderMode(
            activity,
            callback,
            NfcAdapter.FLAG_READER_NFC_A or
                NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK or
                NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS,
            null,
        )
        onDispose { runCatching { adapter.disableReaderMode(activity) } }
    }
}

private const val NfcACascadeTag = 0x88.toByte()

private fun generateRandomUid(size: Int): String {
    val bytes = ByteArray(size)
    val cascadeTagIndex = if (size == 4) 0 else 3
    do {
        Random.nextBytes(bytes)
    } while (bytes[cascadeTagIndex] == NfcACascadeTag)
    return bytes.toHex()
}


@Composable
fun UidCardPickerContent(
    viewModel: UidEmulatorViewModel = viewModel(),
    onFinished: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }

    DisposableEffect(activity) {
        if (activity != null) viewModel.attachActivity(activity)
        onDispose { if (activity != null) viewModel.detachActivity(activity) }
    }

    var toggled by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(viewModel.emulatorUiState.busy) {
        if (toggled && !viewModel.emulatorUiState.busy) onFinished()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.uidemu_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        if (viewModel.cards.isEmpty()) {
            Text(
                stringResource(R.string.uidemu_card_tip),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            viewModel.cards.forEach { card ->
                val isActive = card.id == viewModel.activeId
                MaterialCard(
                    modifier = Modifier.fillMaxWidth(),
                    accentColor = accent,
                    contentPadding = 14.dp,
                    onClick = {
                        toggled = true
                        viewModel.toggleActive(card.id)
                    },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(card.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "•".repeat(card.uid.length),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (isActive) {
                            Text(
                                stringResource(R.string.uidemu_active),
                                style = MaterialTheme.typography.labelLarge,
                                color = accent,
                            )
                        }
                    }
                }
            }
        }
        if (viewModel.emulatorUiState.busy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(viewModel.emulatorUiState.status.orEmpty(), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
