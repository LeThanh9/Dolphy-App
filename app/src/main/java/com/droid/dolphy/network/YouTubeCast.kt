package com.droid.dolphy.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class YouTubeCastResult(val ok: Boolean, val message: String)








object YouTubeCast {
    private const val YOUTUBE_RECEIVER = "233637DE"
    private const val RECEIVER_ID = "receiver-0"
    private const val SENDER_ID = "sender-0"
    private const val NS_CONNECTION = "urn:x-cast:com.google.cast.tp.connection"
    private const val NS_HEARTBEAT = "urn:x-cast:com.google.cast.tp.heartbeat"
    private const val NS_RECEIVER = "urn:x-cast:com.google.cast.receiver"
    private const val NS_YOUTUBE = "urn:x-cast:com.google.youtube.mdx"

    val randomVideoIds = listOf(
        "dQw4w9WgXcQ",
        "jNQXAC9IVRw",
        "9bZkp7q19f0",
        "kJQP7kiw5Fk",
        "fJ9rUzIMcZQ",
        "60ItHLz5WEA",
        "hT_nvWreIhg",
        "OPf0YbXqDm0",
        "CevxZvSJLk8",
        "L_jWHffIx5E",
    )

    fun randomVideoId(): String = randomVideoIds.random()

    suspend fun play(ip: String, videoId: String): YouTubeCastResult = withContext(Dispatchers.IO) {
        runCatching {
            val screenId = launchAndGetScreenId(ip)
                ?: return@runCatching YouTubeCastResult(false, "YouTube не запустился на ТВ")
            val lounge = LoungeSession(screenId)
            lounge.play(videoId)
            YouTubeCastResult(true, "YouTube: $videoId")
        }.getOrElse {
            YouTubeCastResult(false, it.message ?: "YouTube cast failed")
        }
    }

    private fun launchAndGetScreenId(ip: String): String? {
        val socket = tlsSocket(ip, 8009)
        try {
            socket.soTimeout = 6_000
            val input = DataInputStream(socket.inputStream)
            val output = DataOutputStream(socket.outputStream)
            var sessionId: String? = null

            send(output, RECEIVER_ID, NS_CONNECTION, """{"type":"CONNECT"}""")
            send(output, RECEIVER_ID, NS_RECEIVER, """{"type":"GET_STATUS","requestId":1}""")
            send(
                output,
                RECEIVER_ID,
                NS_RECEIVER,
                """{"type":"LAUNCH","appId":"$YOUTUBE_RECEIVER","requestId":2}""",
            )

            val deadline = System.currentTimeMillis() + 10_000
            while (System.currentTimeMillis() < deadline) {
                val frame = read(output, input) ?: break
                if (frame.namespace == NS_HEARTBEAT) {
                    send(output, frame.source.ifBlank { RECEIVER_ID }, NS_HEARTBEAT, """{"type":"PONG"}""")
                    continue
                }
                val json = runCatching { JSONObject(frame.payload) }.getOrNull() ?: continue
                when (json.optString("type")) {
                    "PING" -> send(
                        output,
                        frame.source.ifBlank { RECEIVER_ID },
                        NS_HEARTBEAT,
                        """{"type":"PONG"}""",
                    )

                    "RECEIVER_STATUS" -> {
                        val applications = json.optJSONObject("status")?.optJSONArray("applications")
                        val app = applications?.optJSONObject(0)
                        if (app?.optString("appId") == YOUTUBE_RECEIVER) {
                            val id = app.optString("sessionId")
                            if (id.isNotBlank() && id != sessionId) {
                                sessionId = id
                                send(output, id, NS_CONNECTION, """{"type":"CONNECT"}""")
                                send(output, id, NS_YOUTUBE, """{"type":"getMdxSessionStatus"}""")
                            }
                        }
                    }

                    "mdxSessionStatus" -> {
                        val screenId = json.optJSONObject("data")?.optString("screenId")
                        if (!screenId.isNullOrBlank()) return screenId
                    }
                }
            }
            return null
        } finally {
            runCatching { socket.close() }
        }
    }

    private class LoungeSession(private val screenId: String) {
        private var loungeToken: String = ""
        private var sid: String = ""
        private var gsessionId: String = ""
        private var cookie: String? = null

        fun play(videoId: String) {
            loungeToken = fetchLoungeToken(screenId)
            bind()
            playVideo(videoId)
        }

        private fun fetchLoungeToken(screenId: String): String {
            val response = post(
                "https://www.youtube.com/api/lounge/pairing/get_lounge_token_batch",
                "screen_ids=" + encode(screenId),
                emptyMap(),
            )
            check(response.code == 200) { "lounge token HTTP ${response.code}" }
            val screens = JSONObject(response.body).optJSONArray("screens")
            return screens?.optJSONObject(0)?.optString("loungeToken")
                ?.takeIf { it.isNotBlank() }
                ?: error("lounge token missing")
        }

        private fun bind() {
            val body = listOf(
                "device" to "REMOTE_CONTROL",
                "id" to "aaaaaaaaaaaaaaaaaaaaaaaaaa",
                "name" to "Dolphy",
                "mdx-version" to "3",
                "pairing_type" to "cast",
                "app" to "android-phone-13.14.55",
            ).joinToString("&") { (key, value) -> "$key=${encode(value)}" }
            val response = post(
                "https://www.youtube.com/api/lounge/bc/bind?RID=0&VER=8&CVER=1",
                body,
                mapOf("X-YouTube-LoungeId-Token" to loungeToken),
            )
            check(response.code == 200) { "lounge bind HTTP ${response.code}" }
            cookie = response.cookie
            val text = response.body.replace("\n", "")
            sid = Regex("\"c\",\"(.*?)\",").find(text)?.groupValues?.get(1)
                ?: error("YouTube session id missing")
            gsessionId = Regex("\"S\",\"(.*?)\"]").find(text)?.groupValues?.get(1)
                ?: error("YouTube gsessionid missing")
        }

        private fun playVideo(videoId: String) {
            val body = listOf(
                "req0__sc" to "setPlaylist",
                "req0_listId" to "",
                "req0_currentTime" to "0",
                "req0_currentIndex" to "-1",
                "req0_audioOnly" to "false",
                "req0_videoId" to videoId,
                "count" to "1",
            ).joinToString("&") { (key, value) -> "$key=${encode(value)}" }
            val url = "https://www.youtube.com/api/lounge/bc/bind" +
                "?SID=${encode(sid)}&gsessionid=${encode(gsessionId)}&RID=1&VER=8&CVER=1"
            val headers = buildMap {
                put("X-YouTube-LoungeId-Token", loungeToken)
                cookie?.let { put("Cookie", it) }
            }
            val response = post(url, body, headers)
            check(response.code == 200) { "YouTube play HTTP ${response.code}" }
        }

        private fun post(url: String, body: String, headers: Map<String, String>): HttpResponse {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 6_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("Origin", "https://www.youtube.com")
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Dolphy/2.7",
                )
                headers.forEach { (name, value) -> setRequestProperty(name, value) }
            }
            try {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val cookieHeader = connection.headerFields["Set-Cookie"]?.firstOrNull()
                    ?.substringBefore(';')?.trim()
                return HttpResponse(code, text, cookieHeader)
            } finally {
                connection.disconnect()
            }
        }

        private fun encode(value: String): String =
            URLEncoder.encode(value, "UTF-8")
    }

    private data class HttpResponse(val code: Int, val body: String, val cookie: String?)

    private data class CastFrame(
        val source: String,
        val namespace: String,
        val payload: String,
    )

    private fun tlsSocket(ip: String, port: Int): SSLSocket {
        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        val context = SSLContext.getInstance("TLS").apply {
            init(null, trustAll, SecureRandom())
        }
        val socket = context.socketFactory.createSocket() as SSLSocket
        socket.connect(InetSocketAddress(ip, port), 5_000)
        socket.startHandshake()
        return socket
    }

    private fun send(output: DataOutputStream, destination: String, namespace: String, payload: String) {
        val message = encodeMessage(destination, namespace, payload)
        output.writeInt(message.size)
        output.write(message)
        output.flush()
    }

    private fun read(output: DataOutputStream, input: DataInputStream): CastFrame? {
        val length = runCatching { input.readInt() }.getOrNull() ?: return null
        if (length <= 0 || length > 2_000_000) return null
        val bytes = ByteArray(length)
        runCatching { input.readFully(bytes) }.getOrNull() ?: return null
        val fields = parseFields(bytes)
        val frame = CastFrame(
            source = fields[2] as? String ?: RECEIVER_ID,
            namespace = fields[4] as? String ?: "",
            payload = fields[6] as? String ?: "",
        )
        return frame
    }

    private fun encodeMessage(destination: String, namespace: String, payload: String): ByteArray {
        val output = ByteArrayOutputStream()
        writeIntField(output, 1, 0)
        writeStringField(output, 2, SENDER_ID)
        writeStringField(output, 3, destination)
        writeStringField(output, 4, namespace)
        writeIntField(output, 5, 0)
        writeStringField(output, 6, payload)
        return output.toByteArray()
    }

    private fun writeIntField(output: ByteArrayOutputStream, field: Int, value: Int) {
        writeVarint(output, (field shl 3) or 0)
        writeVarint(output, value)
    }

    private fun writeStringField(output: ByteArrayOutputStream, field: Int, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        writeVarint(output, (field shl 3) or 2)
        writeVarint(output, bytes.size)
        output.write(bytes)
    }

    private fun writeVarint(output: ByteArrayOutputStream, value: Int) {
        var current = value
        while (true) {
            val byte = current and 0x7f
            current = current ushr 7
            if (current != 0) output.write(byte or 0x80) else {
                output.write(byte)
                return
            }
        }
    }

    private fun parseFields(data: ByteArray): Map<Int, Any> {
        val reader = ProtoReader(data)
        val fields = mutableMapOf<Int, Any>()
        while (reader.pos < data.size) {
            val tag = reader.varint()
            val field = tag ushr 3
            when (tag and 7) {
                0 -> fields[field] = reader.varint()
                2 -> fields[field] = reader.string(reader.varint())
                1 -> reader.pos += 8
                5 -> reader.pos += 4
                else -> return fields
            }
        }
        return fields
    }

    private class ProtoReader(private val data: ByteArray) {
        var pos: Int = 0

        fun varint(): Int {
            var result = 0
            var shift = 0
            while (pos < data.size && shift <= 28) {
                val byte = data[pos++].toInt() and 0xff
                result = result or ((byte and 0x7f) shl shift)
                if (byte and 0x80 == 0) return result
                shift += 7
            }
            return result
        }

        fun string(length: Int): String {
            val end = (pos + length).coerceAtMost(data.size)
            val value = String(data, pos, end - pos, Charsets.UTF_8)
            pos = end
            return value
        }
    }
}
