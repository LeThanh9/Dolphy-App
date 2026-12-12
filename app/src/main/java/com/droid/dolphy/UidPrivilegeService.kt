package com.droid.dolphy

import android.Manifest
import android.content.Context
import android.os.IBinder
import android.os.RemoteException
import androidx.annotation.Keep







class UidPrivilegeService() : IUidPrivilegeService.Stub() {

    @Keep
    constructor(context: Context) : this()

    override fun grantSecureSettings(packageName: String): Int {
        if (!packageName.matches(Regex("[A-Za-z0-9_.]+"))) {
            throw IllegalArgumentException("Invalid package name")
        }

        try {
            val serviceManager = Class.forName("android.os.ServiceManager")
            val binder = serviceManager.getMethod("getService", String::class.java)
                .invoke(null, "package") as? IBinder
            if (binder != null) {
                val ipManagerStub = Class.forName("android.content.pm.IPackageManager\$Stub")
                val ipManager = ipManagerStub.getMethod("asInterface", IBinder::class.java)
                    .invoke(null, binder)
                val grant = ipManager.javaClass.getMethod(
                    "grantRuntimePermission",
                    String::class.java,
                    String::class.java,
                    Int::class.javaPrimitiveType,
                )
                grant.invoke(ipManager, packageName, Manifest.permission.WRITE_SECURE_SETTINGS, 0)
                return 0
            }
        } catch (e: RemoteException) {
            throw e
        } catch (_: Throwable) {

        }
        return try {
            val process = ProcessBuilder(
                "/system/bin/pm",
                "grant",
                packageName,
                Manifest.permission.WRITE_SECURE_SETTINGS,
            ).redirectErrorStream(true).start()
            process.inputStream.use { input ->
                while (input.read() != -1) {

                }
            }
            process.waitFor()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            -1
        } catch (_: Throwable) {
            -1
        }
    }

    override fun setNfcEnabled(enabled: Boolean): Int {
        return try {
            val serviceManager = Class.forName("android.os.ServiceManager")
            val binder = serviceManager.getMethod("getService", String::class.java)
                .invoke(null, "nfc") as? IBinder ?: return -1
            val stub = Class.forName("android.nfc.INfcAdapter\$Stub")
            val nfcAdapter = stub.getMethod("asInterface", IBinder::class.java)
                .invoke(null, binder) ?: return -1
            val wanted = if (enabled) "enable" else "disable"
            val method = try {
                nfcAdapter.javaClass.getMethod(wanted)
            } catch (_: NoSuchMethodException) {
                val iface = nfcAdapter.javaClass.interfaces.firstOrNull {
                    it.name.contains("INfcAdapter")
                } ?: throw IllegalStateException("INfcAdapter interface not found")
                try {
                    iface.getMethod(wanted)
                } catch (_: NoSuchMethodException) {
                    val exact = (iface.methods + nfcAdapter.javaClass.methods)
                        .filter { it.name == wanted }
                    android.util.Log.i(
                        "UidPrivilegeService",
                        "exact $wanted signatures: ${exact.map { it.name + it.parameterTypes.map { p -> p.simpleName } }.distinct()}",
                    )
                    val candidates = exact.filter { it.parameterCount == 0 }
                    candidates.firstOrNull()
                        ?: exact.firstOrNull()
                        ?: throw IllegalStateException("No $wanted method on INfcAdapter")
                }
            }
            val args = method.parameterTypes.map { type ->
                when (type) {
                    java.lang.Boolean.TYPE -> false
                    java.lang.Integer.TYPE -> 0
                    java.lang.Long.TYPE -> 0L
                    java.lang.Short.TYPE -> 0.toShort()
                    java.lang.Byte.TYPE -> 0.toByte()
                    java.lang.Character.TYPE -> 0.toChar()
                    java.lang.Float.TYPE -> 0f
                    java.lang.Double.TYPE -> 0.0
                    String::class.java -> "com.android.shell"
                    else -> null
                }
            }.toTypedArray()
            method.invoke(nfcAdapter, *args)
            android.util.Log.i("UidPrivilegeService", "setNfcEnabled($enabled) invoked ok")
            0
        } catch (e: Throwable) {
            android.util.Log.e("UidPrivilegeService", "setNfcEnabled($enabled) failed", e)
            -1
        }
    }

    override fun destroy() {
        kotlin.system.exitProcess(0)
    }
}
