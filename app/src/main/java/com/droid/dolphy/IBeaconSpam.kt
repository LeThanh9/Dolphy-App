package com.droid.dolphy

import android.bluetooth.le.AdvertiseData
import java.util.Random
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

data class IBeaconDef(
    val name: String,
    val uuidHex: String,
    val majorHex: String,
    val minorHex: String,
)







class IBeaconSpam : Spammer {

    private var blinkRunnable: Runnable? = null
    @Volatile
    private var isSpamming = false

    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val rand = Random()

    val beacons: List<IBeaconDef> = BEACONS

    override fun start() {
        executor.execute {
            if (beacons.isEmpty()) return@execute
            val advertiser = BluetoothAdvertiser()
            isSpamming = true
            while (isSpamming) {
                val beacon = beacons[rand.nextInt(beacons.size)]
                val data = AdvertiseData.Builder()
                    .addManufacturerData(APPLE_COMPANY_ID, beaconPayload(beacon))
                    .setIncludeTxPowerLevel(false)
                    .setIncludeDeviceName(false)
                    .build()
                try {
                    advertiser.advertise(data, null, forceLegacy = true)
                    blinkRunnable?.run()
                    BleSpamRuntime.trackSentPackets()
                } catch (e: Exception) {
                    Helper.log("iBeacon advertise: ${e.message}")
                }
                try {
                    Thread.sleep(iBeaconDelayMs())
                } catch (_: InterruptedException) {
                    break
                }
                try {
                    advertiser.stopAdvertising()
                } catch (_: Exception) {
                }
            }
            isSpamming = false
            try {
                advertiser.stopAdvertising()
            } catch (_: Exception) {
            }
        }
    }

    override fun isSpamming(): Boolean = isSpamming

    override fun stop() {
        isSpamming = false
    }

    override fun setBlinkRunnable(blinkRunnable: Runnable?) {
        this.blinkRunnable = blinkRunnable
    }

    override fun getBlinkRunnable(): Runnable? = blinkRunnable

    companion object {
        const val APPLE_COMPANY_ID = 0x004C

        val BEACONS: List<IBeaconDef> = listOf(
            IBeaconDef("iBeacon - AirTag-like", "E2C56DB5DFFB48D2B060D0F5A71096E0", "0001", "0001"),
            IBeaconDef("iBeacon - Tile-like", "74278BDAB64445208F0C720EAF059A00", "0102", "0A0B"),
            IBeaconDef("iBeacon - Estimote-like", "B9407F30F5F8466EAFF925556B57FE6D", "00AA", "00BB"),
            IBeaconDef("iBeacon - Custom Demo", "00112233445566778899AABBCCDDEEFF", "1234", "5678"),
        )

        fun beaconPayload(beacon: IBeaconDef): ByteArray =
            Helper.convertHexToByteArray("0215${beacon.uuidHex}${beacon.majorHex}${beacon.minorHex}C5")

        fun iBeaconDelayMs(): Long = Helper.delay.toLong().coerceAtLeast(100L)
    }
}

class IBeaconSingleSpam(private val beacon: IBeaconDef) : Spammer {

    private var isSpamming = false
    private var blinkRunnable: Runnable? = null
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()

    override fun start() {
        executor.execute {
            isSpamming = true
            val advertiser = BluetoothAdvertiser()
            while (isSpamming) {
                val data = AdvertiseData.Builder()
                    .addManufacturerData(IBeaconSpam.APPLE_COMPANY_ID, IBeaconSpam.beaconPayload(beacon))
                    .setIncludeTxPowerLevel(false)
                    .setIncludeDeviceName(false)
                    .build()
                try {
                    advertiser.advertise(data, null, forceLegacy = true)
                    blinkRunnable?.run()
                    BleSpamRuntime.trackSentPackets()
                } catch (e: Exception) {
                    Helper.log("iBeacon advertise: ${e.message}")
                }
                try {
                    Thread.sleep(IBeaconSpam.iBeaconDelayMs())
                } catch (_: InterruptedException) {
                    break
                }
                try {
                    advertiser.stopAdvertising()
                } catch (_: Exception) {
                }
            }
            isSpamming = false
            try {
                advertiser.stopAdvertising()
            } catch (_: Exception) {
            }
        }
    }

    override fun isSpamming(): Boolean = isSpamming

    override fun stop() {
        isSpamming = false
    }

    override fun setBlinkRunnable(runnable: Runnable?) {
        blinkRunnable = runnable
    }

    override fun getBlinkRunnable(): Runnable? = blinkRunnable
}
