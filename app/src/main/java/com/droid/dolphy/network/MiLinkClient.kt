package com.droid.dolphy.network

import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket








object MiLinkClient {
    private const val PORT = 6091
    private const val FRAME_KEY = 4
    private const val ACTION_DOWN = 0
    private const val ACTION_UP = 1

    const val KEY_HOME = 3
    const val KEY_BACK = 4
    const val KEY_MENU = 82
    const val KEY_VOLUME_UP = 24
    const val KEY_VOLUME_DOWN = 25
    const val KEY_TV_INPUT = 178

    fun tap(ip: String, keycode: Int): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(ip, PORT), 900)
            val output = socket.getOutputStream()
            var id = (System.nanoTime() and 0x7fffffff).toInt()
            output.write(frame(id++, keycode, ACTION_DOWN))
            output.write(frame(id, keycode, ACTION_UP))
            output.flush()
        }
        true
    }.getOrDefault(false)

    private fun frame(id: Int, keycode: Int, action: Int): ByteArray {
        val tlv = ByteArrayOutputStream()
        tlv.write(tlvI32(1, 0))
        tlv.write(tlvI32(2, action))
        tlv.write(tlvI32(3, keycode))
        tlv.write(tlvI32(4, 0))
        tlv.write(tlvI32(5, 0))
        tlv.write(tlvI32(6, 0))
        tlv.write(tlvI64(7, 0))
        tlv.write(tlvI64(8, 0))
        tlv.write(tlvI32(10, -1))
        tlv.write(tlvI32(11, 0x101))
        val data = tlv.toByteArray()

        val body = ByteArrayOutputStream()
        body.write(1)
        body.write(u32(id))
        body.write(u16(data.size))
        body.write(data)
        val bodyBytes = body.toByteArray()

        val frame = ByteArrayOutputStream()
        frame.write(FRAME_KEY)
        frame.write(u16(bodyBytes.size))
        frame.write(bodyBytes)
        return frame.toByteArray()
    }

    private fun u16(value: Int): ByteArray = byteArrayOf(
        ((value ushr 8) and 0xff).toByte(),
        (value and 0xff).toByte(),
    )

    private fun u32(value: Int): ByteArray = byteArrayOf(
        ((value ushr 24) and 0xff).toByte(),
        ((value ushr 16) and 0xff).toByte(),
        ((value ushr 8) and 0xff).toByte(),
        (value and 0xff).toByte(),
    )

    private fun tlvI32(tag: Int, value: Int): ByteArray =
        byteArrayOf(tag.toByte()) + u32(value)

    private fun tlvI64(tag: Int, value: Long): ByteArray {
        val high = if (value < 0) -1 else 0
        return byteArrayOf(tag.toByte()) + u32(high) + u32(value.toInt())
    }
}
