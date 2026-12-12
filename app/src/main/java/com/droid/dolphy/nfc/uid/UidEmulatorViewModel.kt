package com.droid.dolphy.nfc.uid

import android.Manifest
import android.app.Application
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.droid.dolphy.UidEmulatorTileService
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors

data class UidEmulatorUiState(
    val busy: Boolean = false,
    val busyCardId: String? = null,
    val status: String? = null,
    val permissionRequired: Boolean = false,
    val permissionGrantBusy: Boolean = false,
    val permissionGrantStatus: String? = null,
    val permissionGrantError: String? = null,
    val experimentalRawConfirmationRequired: Boolean = false,
    val error: String? = null,
)

private sealed interface PendingAction {
    data class Activate(val card: SavedUidCard, val previousCard: SavedUidCard?) : PendingAction
    data class Deactivate(val deleteCardId: String? = null) : PendingAction
    data object RestoreAfterRestart : PendingAction
}






class UidEmulatorViewModel(application: Application) : AndroidViewModel(application) {
    private val store = UidCardStore(application)
    private val emulator = UidEmulationCoordinator(application)
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingAction: PendingAction? = null

    var cards by mutableStateOf(store.loadCards())
        private set

    var activeId by mutableStateOf(
        store.loadActiveCardId().takeIf { id -> emulator.hasPendingRestore && cards.any { it.id == id } },
    )
        private set

    var defaultId by mutableStateOf(store.loadDefaultCardId().takeIf { id -> cards.any { it.id == id } })
        private set

    var secureSettingsGranted by mutableStateOf(hasSecureSettingsPermission())
        private set

    var emulatorUiState by mutableStateOf(
        UidEmulatorUiState(permissionRequired = !secureSettingsGranted),
    )
        private set

    var forceRaw by mutableStateOf(emulator.forceRaw)
        private set

    var restartDiscoveryAfterSwitch by mutableStateOf(emulator.restartDiscoveryAfterSwitch)
        private set

    val grantCommand: String
        get() = "adb shell pm grant ${getApplication<Application>().packageName} " +
            "android.permission.WRITE_SECURE_SETTINGS"

    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            "active_card" -> {
                mainHandler.post {
                    activeId = store.loadActiveCardId()?.takeIf { id -> cards.any { it.id == id } }
                }
            }
            "default_card" -> {
                mainHandler.post { defaultId = store.loadDefaultCardId() }
            }
            "cards" -> {
                mainHandler.post {
                    cards = store.loadCards()
                    activeId = store.loadActiveCardId()?.takeIf { id -> cards.any { it.id == id } }
                }
            }
        }
    }

    init {
        store.registerListener(preferenceListener)
        val hasPendingEmulation = emulator.hasPendingRestore
        if (hasPendingEmulation) {
            if (activeId == null) pendingAction = PendingAction.RestoreAfterRestart
        } else {
            store.saveActiveCardId(null)
            pendingAction = defaultId?.let { id -> cards.find { it.id == id } }
                ?.let { PendingAction.Activate(it, null) }
        }
    }

    fun setActive(id: String?) {
        activeId = id
        store.saveActiveCardId(id)
        UidEmulatorTileService.requestTileUpdate(getApplication())
    }

    fun toggleActive(id: String) {
        if (emulatorUiState.busy) return
        if (activeId == id) {
            runAction(PendingAction.Deactivate())
        } else {
            val card = cards.find { it.id == id } ?: return
            runAction(PendingAction.Activate(card, cards.find { it.id == activeId }))
        }
    }

    fun toggleDefault(id: String) {
        defaultId = if (defaultId == id) null else id
        store.saveDefaultCardId(defaultId)
        UidEmulatorTileService.requestTileUpdate(getApplication())
    }

    fun toggleForceRaw() {
        forceRaw = !forceRaw
        emulator.forceRaw = forceRaw
    }

    fun toggleRestartDiscoveryAfterSwitch() {
        restartDiscoveryAfterSwitch = !restartDiscoveryAfterSwitch
        emulator.restartDiscoveryAfterSwitch = restartDiscoveryAfterSwitch
    }

    fun add(name: String, uid: String) {
        cards = cards + SavedUidCard(name, uid)
        store.saveCards(cards)
    }

    fun update(id: String, name: String, uid: String) {
        val previous = cards.find { it.id == id }
        cards = cards.map { if (it.id == id) it.copy(name = name, uid = uid) else it }
        store.saveCards(cards)
        UidEmulatorTileService.requestTileUpdate(getApplication())
        if (activeId == id && !emulatorUiState.busy) {
            cards.find { it.id == id }?.let { runAction(PendingAction.Activate(it, previous)) }
        }
    }

    fun delete(id: String) {
        if (activeId == id) {
            if (!emulatorUiState.busy) runAction(PendingAction.Deactivate(deleteCardId = id))
            return
        }
        deleteStoredCard(id)
    }

    fun refreshPermission() {
        secureSettingsGranted = hasSecureSettingsPermission()
        if (!secureSettingsGranted) return
        if (emulatorUiState.permissionRequired) {
            emulatorUiState = emulatorUiState.copy(
                permissionRequired = false,
                permissionGrantBusy = false,
                permissionGrantStatus = null,
                permissionGrantError = null,
            )
        }
        if (pendingAction != null && !emulatorUiState.busy) pendingAction?.let(::runAction)
    }

    fun attachActivity(activity: android.app.Activity) {
        emulator.setActivity(activity)
        if (pendingAction != null && !emulatorUiState.busy && emulatorUiState.error == null) {
            pendingAction?.let(::runAction)
        }
    }

    fun detachActivity(activity: android.app.Activity) {
        emulator.setActivity(null)
    }

    fun dismissPermissionPrompt() {
        emulatorUiState = emulatorUiState.copy(permissionRequired = false)
    }

    fun showPermissionPrompt() {
        if (!secureSettingsGranted) {
            emulatorUiState = emulatorUiState.copy(permissionRequired = true)
        }
    }

    private val privilegeServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            android.content.ComponentName(
                getApplication<Application>().packageName,
                com.droid.dolphy.UidPrivilegeService::class.java.name,
            ),
        )
            .daemon(false)
            .processNameSuffix("uid-privilege")
            .tag("uidemu-grant")
            .version(2)
    }

    private var waitingForShizukuPermission = false

    private val shizukuPermissionListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode != SHIZUKU_REQUEST_CODE || !waitingForShizukuPermission) return@OnRequestPermissionResultListener
            waitingForShizukuPermission = false
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                scheduleGrantTimeout()
                bindPrivilegeService()
            } else {
                cancelGrantTimeout()
                emulatorUiState = emulatorUiState.copy(
                    permissionGrantBusy = false,
                    permissionGrantStatus = null,
                    permissionGrantError = localized(com.droid.dolphy.R.string.uidemu_shizuku_denied),
                )
            }
        }

    private val privilegeConnection = object : android.content.ServiceConnection {
        override fun onServiceConnected(name: android.content.ComponentName?, binder: android.os.IBinder?) {
            executor.execute {
                val result = runCatching {
                    if (binder == null || !binder.pingBinder()) {
                        -1
                    } else {
                        com.droid.dolphy.IUidPrivilegeService.Stub.asInterface(binder)
                            .grantSecureSettings(getApplication<Application>().packageName)
                    }
                }.getOrNull() ?: -1
                runCatching { Shizuku.unbindUserService(privilegeServiceArgs, this, true) }
                mainHandler.post {
                    cancelGrantTimeout()
                    if (result == 0 && hasSecureSettingsPermission()) {
                        refreshPermission()
                    } else {
                        emulatorUiState = emulatorUiState.copy(
                            permissionGrantBusy = false,
                            permissionGrantStatus = null,
                            permissionGrantError = localized(com.droid.dolphy.R.string.uidemu_shizuku_failed),
                        )
                    }
                }
            }
        }

        override fun onServiceDisconnected(name: android.content.ComponentName?) {
            cancelGrantTimeout()
            if (emulatorUiState.permissionGrantBusy) {
                emulatorUiState = emulatorUiState.copy(
                    permissionGrantBusy = false,
                    permissionGrantStatus = null,
                    permissionGrantError = localized(com.droid.dolphy.R.string.uidemu_shizuku_failed),
                )
            }
        }
    }

    private val grantTimeoutRunnable = Runnable {
        if (emulatorUiState.permissionGrantBusy) {
            waitingForShizukuPermission = false
            runCatching { Shizuku.unbindUserService(privilegeServiceArgs, privilegeConnection, true) }
            emulatorUiState = emulatorUiState.copy(
                permissionGrantBusy = false,
                permissionGrantStatus = null,
                permissionGrantError = localized(com.droid.dolphy.R.string.uidemu_shizuku_failed),
            )
        }
    }

    private fun scheduleGrantTimeout() {
        cancelGrantTimeout()
        mainHandler.postDelayed(grantTimeoutRunnable, GRANT_TIMEOUT_MS)
    }

    private fun cancelGrantTimeout() {
        mainHandler.removeCallbacks(grantTimeoutRunnable)
    }

    private var shizukuListenerRegistered = false

    private fun ensureShizukuPermissionListener() {
        if (!shizukuListenerRegistered) {
            Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
            shizukuListenerRegistered = true
        }
    }

    private fun bindPrivilegeService() {
        val bound = runCatching {
            Shizuku.bindUserService(privilegeServiceArgs, privilegeConnection)
            true
        }.getOrDefault(false)
        if (!bound) {
            emulatorUiState = emulatorUiState.copy(
                permissionGrantBusy = false,
                permissionGrantStatus = null,
                permissionGrantError = localized(com.droid.dolphy.R.string.uidemu_shizuku_failed),
            )
        }
    }

    fun grantPermissionWithShizuku() {
        if (emulatorUiState.permissionGrantBusy) return
        if (!runCatching { Shizuku.pingBinder() }.getOrDefault(false)) {
            emulatorUiState = emulatorUiState.copy(
                permissionGrantError = localized(com.droid.dolphy.R.string.uidemu_shizuku_not_running),
            )
            return
        }
        emulatorUiState = emulatorUiState.copy(
            permissionGrantBusy = true,
            permissionGrantStatus = localized(com.droid.dolphy.R.string.uidemu_shizuku_in_progress),
            permissionGrantError = null,
        )
        scheduleGrantTimeout()
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            ensureShizukuPermissionListener()
            waitingForShizukuPermission = true
            Shizuku.requestPermission(SHIZUKU_REQUEST_CODE)
            return
        }
        bindPrivilegeService()
    }

    fun confirmExperimentalRaw() {
        emulator.allowExperimentalRawForCurrentFirmware()
        emulatorUiState = emulatorUiState.copy(experimentalRawConfirmationRequired = false)
        pendingAction?.let(::runAction)
    }

    fun dismissExperimentalRawConfirmation() {
        emulatorUiState = emulatorUiState.copy(experimentalRawConfirmationRequired = false)
        pendingAction = null
    }

    fun dismissError() {
        emulatorUiState = emulatorUiState.copy(error = null)
    }

    override fun onCleared() {
        runCatching { Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener) }
        store.unregisterListener(preferenceListener)
        executor.shutdownNow()
        super.onCleared()
    }

    private fun deleteStoredCard(id: String) {
        cards = cards.filterNot { it.id == id }
        if (activeId == id) activeId = null
        if (defaultId == id) {
            defaultId = null
            store.saveDefaultCardId(null)
        }
        store.saveCards(cards)
        UidEmulatorTileService.requestTileUpdate(getApplication())
    }

    private fun runAction(action: PendingAction) {
        pendingAction = action
        if (!hasSecureSettingsPermission()) {
            secureSettingsGranted = false
            emulatorUiState = UidEmulatorUiState(permissionRequired = true)
            return
        }
        if (!emulator.isSupported) {
            emulatorUiState = UidEmulatorUiState(error = localized(com.droid.dolphy.R.string.uidemu_unsupported))
            pendingAction = null
            return
        }
        if (action is PendingAction.Activate && emulator.requiresExperimentalRawConsent) {
            emulatorUiState = UidEmulatorUiState(experimentalRawConfirmationRequired = true)
            return
        }

        emulatorUiState = UidEmulatorUiState(
            busy = true,
            busyCardId = (action as? PendingAction.Activate)?.card?.id,
            status = when (action) {
                is PendingAction.Activate -> localized(com.droid.dolphy.R.string.uidemu_status_activating, action.card.name)
                is PendingAction.Deactivate -> localized(com.droid.dolphy.R.string.uidemu_status_restoring)
                PendingAction.RestoreAfterRestart -> localized(com.droid.dolphy.R.string.uidemu_status_recovering)
            },
        )
        executor.execute { executeAction(action) }
    }

    private fun executeAction(action: PendingAction) {
        try {
            when (action) {
                is PendingAction.Activate -> executeActivation(action)
                is PendingAction.Deactivate -> {
                    emulator.deactivate()
                    mainHandler.post {
                        setActive(null)
                        action.deleteCardId?.let(::deleteStoredCard)
                        finishAction()
                    }
                }
                PendingAction.RestoreAfterRestart -> {
                    emulator.deactivate()
                    mainHandler.post {
                        setActive(null)
                        finishAction()
                        defaultId?.let { id -> cards.find { it.id == id } }?.let {
                            runAction(PendingAction.Activate(it, null))
                        }
                    }
                }
            }
        } catch (error: Throwable) {
            mainHandler.post {
                if (error is ExperimentalRawConsentRequiredException) {
                    emulatorUiState = UidEmulatorUiState(experimentalRawConfirmationRequired = true)
                } else {
                    emulatorUiState = UidEmulatorUiState(error = error.message ?: localized(com.droid.dolphy.R.string.uidemu_failed))
                    pendingAction = null
                }
            }
        }
    }

    private fun executeActivation(action: PendingAction.Activate) {
        try {
            emulator.activate(action.card.uid.hexToBytes())
            mainHandler.post {
                setActive(action.card.id)
                finishAction()
            }
        } catch (activationError: Throwable) {
            val rollbackError = runCatching {
                if (action.previousCard != null) {
                    emulator.activate(action.previousCard.uid.hexToBytes())
                    if (action.previousCard.id == action.card.id) {
                        mainHandler.post {
                            cards = cards.map { card ->
                                if (card.id == action.previousCard.id) action.previousCard else card
                            }
                            store.saveCards(cards)
                        }
                    }
                } else {
                    emulator.deactivate()
                }
            }.exceptionOrNull()
            if (rollbackError != null) {
                activationError.addSuppressed(rollbackError)
            }
            throw activationError
        }
    }

    private fun finishAction() {
        emulatorUiState = UidEmulatorUiState()
        pendingAction = null
    }

    private fun hasSecureSettingsPermission(): Boolean =
        getApplication<Application>().checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    private fun localized(@StringRes id: Int, vararg args: Any): String =
        getApplication<Application>().getString(id, *args)

    private companion object {
        const val SHIZUKU_REQUEST_CODE = 10001
        const val GRANT_TIMEOUT_MS = 15_000L
    }
}
