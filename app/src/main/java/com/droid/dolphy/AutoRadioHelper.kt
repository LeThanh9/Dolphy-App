package com.droid.dolphy

import android.bluetooth.BluetoothManager
import android.content.Context
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

enum class AutoRadio { BLUETOOTH, WIFI, LOCATION, NFC }







object AutoRadioHelper {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val holders = mutableMapOf<AutoRadio, MutableSet<String>>()
    private val turnedOnByUs = mutableSetOf<AutoRadio>()

    fun isSettingEnabled(context: Context): Boolean =
        context.getSharedPreferences("DolphyPrefs", Context.MODE_PRIVATE)
            .getBoolean("auto_radio_shizuku", false)

    fun isOn(context: Context, radio: AutoRadio): Boolean = runCatching {
        when (radio) {
            AutoRadio.BLUETOOTH -> {
                val manager = context.getSystemService(android.bluetooth.BluetoothManager::class.java)
                manager?.adapter?.isEnabled == true
            }
            AutoRadio.WIFI -> {
                val manager = context.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)
                manager?.isWifiEnabled == true
            }
            AutoRadio.LOCATION -> {
                val manager = context.getSystemService(android.location.LocationManager::class.java) ?: return@runCatching false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    manager.isLocationEnabled
                } else {
                    manager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                        manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
                }
            }
            AutoRadio.NFC -> {
                android.nfc.NfcAdapter.getDefaultAdapter(context)?.isEnabled == true
            }
        }
    }.getOrDefault(false)

    private fun shellSetRadio(radio: AutoRadio, on: Boolean): Boolean {
        val command = when (radio) {
            AutoRadio.BLUETOOTH -> if (on) "svc bluetooth enable" else "svc bluetooth disable"
            AutoRadio.WIFI -> if (on) "svc wifi enable" else "svc wifi disable"
            AutoRadio.LOCATION -> if (on) "settings put secure location_mode 3" else "settings put secure location_mode 0"
            AutoRadio.NFC -> if (on) {
                "svc nfc enable; cmd nfc enable-nfc; settings put global nfc_on 1"
            } else {
                "svc nfc disable; cmd nfc disable-nfc; settings put global nfc_on 0"
            }
        }
        return ShizukuHelper.runShellCommand(command)
    }


    fun acquire(context: Context, radio: AutoRadio, holder: String) {
        if (!isSettingEnabled(context)) return
        synchronized(lock) {
            holders.getOrPut(radio) { mutableSetOf() } += holder
        }
        val appContext = context.applicationContext
        scope.launch {



            val alreadyOurs = synchronized(lock) { radio in turnedOnByUs }
            if (!alreadyOurs && !isOn(appContext, radio)) {
                var turned = shellSetRadio(radio, on = true)
                if (radio == AutoRadio.NFC && !isOn(appContext, radio)) {
                    delay(800)
                    if (!isOn(appContext, radio)) {
                        turned = setNfcViaBinder(appContext, on = true)
                    }
                }
                if (turned || isOn(appContext, radio)) {
                    synchronized(lock) { turnedOnByUs += radio }
                }
            }
        }
    }


    fun release(context: Context, radio: AutoRadio, holder: String) {
        val shouldTurnOff = synchronized(lock) {
            holders[radio]?.remove(holder)
            holders[radio].isNullOrEmpty() && turnedOnByUs.remove(radio)
        }
        if (!shouldTurnOff) return
        if (!isSettingEnabled(context)) return
        val appContext = context.applicationContext
        scope.launch {
            shellSetRadio(radio, on = false)
            if (radio == AutoRadio.NFC && isOn(appContext, radio)) {
                delay(800)
                if (isOn(appContext, radio)) {
                    setNfcViaBinder(appContext, on = false)
                }
            }
        }
    }






    private fun setNfcViaBinder(context: Context, on: Boolean): Boolean {
        if (!runCatching { rikka.shizuku.Shizuku.pingBinder() }.getOrDefault(false)) return false
        if (rikka.shizuku.Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) return false
        val appContext = context.applicationContext
        val latch = java.util.concurrent.CountDownLatch(1)
        val result = java.util.concurrent.atomic.AtomicInteger(-1)
        val args = rikka.shizuku.Shizuku.UserServiceArgs(
            android.content.ComponentName(appContext.packageName, UidPrivilegeService::class.java.name),
        )
            .daemon(false)
            .processNameSuffix("nfc-privilege")
            .tag("uidemu-nfc")
            .version(2)
        val connection = object : android.content.ServiceConnection {
            override fun onServiceConnected(name: android.content.ComponentName?, binder: android.os.IBinder?) {
                Thread {
                    result.set(
                        runCatching {
                            if (binder == null || !binder.pingBinder()) -1
                            else IUidPrivilegeService.Stub.asInterface(binder).setNfcEnabled(on)
                        }.getOrDefault(-1)
                    )
                    latch.countDown()
                }.start()
            }

            override fun onServiceDisconnected(name: android.content.ComponentName?) {
                latch.countDown()
            }
        }
        return try {
            val bound = runCatching {
                rikka.shizuku.Shizuku.bindUserService(args, connection)
                true
            }.getOrDefault(false)
            bound && latch.await(8, java.util.concurrent.TimeUnit.SECONDS) && result.get() == 0
        } catch (_: Exception) {
            false
        } finally {
            runCatching { rikka.shizuku.Shizuku.unbindUserService(args, connection, true) }
        }
    }
}






@Composable
fun rememberNfcEnabledState(): State<Boolean> {
    val context = LocalContext.current
    rememberAutoRadio(AutoRadio.NFC)
    val adapter = remember(context) { android.nfc.NfcAdapter.getDefaultAdapter(context) }
    val state = remember(adapter) { mutableStateOf(adapter?.isEnabled == true) }
    LaunchedEffect(adapter) {
        while (!state.value) {
            delay(700)
            state.value = adapter?.isEnabled == true
        }
    }
    return state
}

@Composable
fun rememberAutoRadio(radio: AutoRadio): String {
    val context = LocalContext.current
    val holder = remember(radio) { "auto-radio-$radio-${UUID.randomUUID()}" }
    DisposableEffect(holder) {
        AutoRadioHelper.acquire(context, radio, holder)
        onDispose { AutoRadioHelper.release(context, radio, holder) }
    }
    return holder
}
