package com.droid.dolphy.nfc.uid

import android.content.Context
import android.nfc.NfcAdapter
import android.nfc.NfcManager
import android.os.Build
import java.lang.reflect.Method

open class UidEmulationException(message: String, cause: Throwable? = null) : Exception(message, cause)
class ExperimentalRawConsentRequiredException(message: String) : UidEmulationException(message)

private const val CoordinatorPreferences = "nfc_emulation_state"
private const val ActiveBackendKey = "active_backend"
private const val ExperimentalFingerprintKey = "experimental_raw_fingerprint"
private const val ForceRawKey = "force_raw"
private const val RestartDiscoveryAfterSwitchKey = "restart_discovery_after_switch"
internal const val NfcFieldResetDelayMillis = 250L

internal interface UidEmulationBackend {
    val isSupported: Boolean
    fun activate(uid: ByteArray)
    fun deactivate()
}


private class OemUidEmulator(
    private val context: Context,
    private val shouldRestartDiscovery: () -> Boolean,
) : UidEmulationBackend {
    private val adapter: NfcAdapter? = context.getSystemService(NfcManager::class.java)?.defaultAdapter
    private val pollingControl = UidPollingControl(context, adapter)

    override val isSupported: Boolean
        get() = runCatching { resolveApi(requireEnabled = false) }.isSuccess

    override fun activate(uid: ByteArray) {
        require(uid.size in SupportedUidSizes) { "Unsupported UID length" }
        val api = resolveApi()


        val profile = RawNfcDeviceCatalog.profile
        withOptionalDiscoveryRestart {
            invoke(
                api,
                enabled = true,
                bitFrameSdd = profile.bitFrameSdd.toInt(),
                platformConfig = profile.platformConfig.toInt(),
                selInfo = profile.selInfo.toInt(),
                nfcid1 = uid,
                rats = profile.rats.toInt(),
            )
        }
    }

    override fun deactivate() {
        val api = resolveApi()
        withOptionalDiscoveryRestart {
            invoke(
                api,
                enabled = false,
                bitFrameSdd = 0x00,
                platformConfig = 0x00,
                selInfo = 0x00,
                nfcid1 = ByteArray(0),
                rats = 0x00,
            )
        }
    }

    fun setActivity(activity: android.app.Activity?) {
        pollingControl.setActivity(activity)
    }

    private fun <T> withOptionalDiscoveryRestart(block: () -> T): T =
        if (shouldRestartDiscovery()) {
            pollingControl.withBestEffortPause(NfcFieldResetDelayMillis, block)
        } else {
            block()
        }

    private fun resolveApi(requireEnabled: Boolean = true): Api {
        val nfcAdapter = adapter ?: throw UidEmulationException("This device does not have NFC.")
        if (requireEnabled && !nfcAdapter.isEnabled) {
            throw UidEmulationException("Turn on NFC before activating a card.")
        }

        try {
            val getExtension = findMethod(NfcAdapter::class.java, "getNfcOemExtension")
            val extension = getExtension.invoke(nfcAdapter)
                ?: throw UidEmulationException("The NFC OEM extension is unavailable.")
            val emulate = findMethod(
                extension.javaClass,
                "emulateNfcTechnologyATag",
                Boolean::class.javaPrimitiveType!!,
                Byte::class.javaPrimitiveType!!,
                Byte::class.javaPrimitiveType!!,
                Byte::class.javaPrimitiveType!!,
                ByteArray::class.java,
                Byte::class.javaPrimitiveType!!,
                ByteArray::class.java,
            )
            return Api(extension, emulate)
        } catch (error: UidEmulationException) {
            throw error
        } catch (error: Throwable) {
            throw UidEmulationException("This NFC controller does not expose UID emulation.", error)
        }
    }

    private fun invoke(
        api: Api,
        enabled: Boolean,
        bitFrameSdd: Int,
        platformConfig: Int,
        selInfo: Int,
        nfcid1: ByteArray,
        rats: Int,
    ) {
        val status = try {
            api.emulate.invoke(
                api.extension,
                enabled,
                bitFrameSdd.toByte(),
                platformConfig.toByte(),
                selInfo.toByte(),
                nfcid1.copyOf(),
                rats.toByte(),
                null,
            ) as? Int
        } catch (error: Throwable) {
            throw UidEmulationException("The NFC system service rejected the request.", error)
        }

        when (status) {
            0 -> Unit
            1 -> throw UidEmulationException("Turn on NFC before activating a card.")
            2 -> throw UidEmulationException("The NFC controller rejected this card profile.")
            null -> throw UidEmulationException("The NFC system service returned no status.")
            else -> throw UidEmulationException("Unknown NFC OEM status %1\$d.".format(status))
        }
    }

    private data class Api(val extension: Any, val emulate: Method)
}


class UidEmulationCoordinator(private val context: Context) {
    private val preferences = context.getSharedPreferences(CoordinatorPreferences, Context.MODE_PRIVATE)
    private val oem = OemUidEmulator(context) { restartDiscoveryAfterSwitch }
    private val raw = RawNciUidEmulator(context) { restartDiscoveryAfterSwitch }

    val isSupported: Boolean
        get() = oem.isSupported || raw.isSupported

    val hasPendingRestore: Boolean
        get() = preferences.contains(ActiveBackendKey) || raw.hasPendingRestore

    var forceRaw: Boolean
        get() = preferences.getBoolean(ForceRawKey, false)
        set(value) {
            check(preferences.edit().putBoolean(ForceRawKey, value).commit()) {
                "Could not save raw NFC preference"
            }
        }

    var restartDiscoveryAfterSwitch: Boolean
        get() = preferences.getBoolean(RestartDiscoveryAfterSwitchKey, true)
        set(value) {
            check(preferences.edit().putBoolean(RestartDiscoveryAfterSwitchKey, value).commit()) {
                "Could not save NFC discovery restart preference"
            }
        }

    val requiresExperimentalRawConsent: Boolean
        get() = raw.isSupported && (!oem.isSupported || forceRaw) && !RawNfcDeviceCatalog.isAllowlisted &&
            preferences.getString(ExperimentalFingerprintKey, null) != Build.FINGERPRINT

    fun setActivity(activity: android.app.Activity?) {
        oem.setActivity(activity)
        raw.setActivity(activity)
    }

    fun allowExperimentalRawForCurrentFirmware() {
        check(
            preferences.edit()
                .putString(ExperimentalFingerprintKey, Build.FINGERPRINT)
                .commit(),
        ) { "Could not save raw NFC consent" }
    }

    fun activate(uid: ByteArray) {
        val backendName = preferences.getString(ActiveBackendKey, null)
        val (name, backend) = when (backendName) {
            "oem" -> "oem" to oem
            "raw" -> "raw" to raw
            else -> selectBackend()
        }
        check(preferences.edit().putString(ActiveBackendKey, name).commit()) {
            "Could not save the NFC recovery route."
        }
        backend.activate(uid)
    }

    fun deactivate() {
        val backend = when (preferences.getString(ActiveBackendKey, null)) {
            "raw" -> raw
            "oem" -> oem
            else -> if (raw.hasPendingRestore) raw else oem
        }
        backend.deactivate()
        check(preferences.edit().remove(ActiveBackendKey).commit()) {
            "Could not clear the NFC recovery route."
        }
    }

    private fun selectBackend(): Pair<String, UidEmulationBackend> {
        if (raw.isSupported && RawNfcDeviceCatalog.isAllowlisted && (!oem.isSupported || forceRaw)) {
            return "raw" to raw
        }
        if (oem.isSupported && !forceRaw) return "oem" to oem
        if (!raw.isSupported) throw UidEmulationException("UID emulation is not supported by this NFC system.")
        if (!RawNfcDeviceCatalog.isAllowlisted && requiresExperimentalRawConsent) {
            throw ExperimentalRawConsentRequiredException("Raw NFC access has not been approved for this firmware.")
        }
        return "raw" to raw
    }
}

internal fun findMethod(owner: Class<*>, name: String, vararg parameters: Class<*>): Method {
    return try {
        owner.getMethod(name, *parameters)
    } catch (_: NoSuchMethodException) {
        owner.getDeclaredMethod(name, *parameters).apply { isAccessible = true }
    }
}
