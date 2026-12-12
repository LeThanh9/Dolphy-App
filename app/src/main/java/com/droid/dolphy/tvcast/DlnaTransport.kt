package com.droid.dolphy.tvcast

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.NodeList
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.URL
import java.util.Collections
import javax.xml.parsers.DocumentBuilderFactory

data class DlnaRenderer(
    val name: String,
    val controlUrl: String,
    val serviceType: String,
    val host: String = runCatching { URL(controlUrl).host }.getOrDefault(""),
    val modelName: String? = null,
)

class DlnaTransport(private val context: Context) {

    suspend fun discover(onRenderer: (DlnaRenderer) -> Unit) {
        val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
        val lock = runCatching {
            wifi?.createMulticastLock("dolphy-dlna")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        try {
            val searchTargets = listOf(
                "urn:schemas-upnp-org:device:MediaRenderer:1",
                "urn:schemas-upnp-org:service:AVTransport:1",
                "upnp:rootdevice",
                "ssdp:all",
            )
            val ssdpGroup = InetAddress.getByName("239.255.255.250")
            val seenLocations = Collections.synchronizedSet(mutableSetOf<String>())
            val seenControlUrls = Collections.synchronizedSet(mutableSetOf<String>())
            val describeGate = Semaphore(8)

            coroutineScope {
                val sockets = createSearchSockets()
                try {

                    launch {
                        repeat(2) { burst ->
                            for (socket in sockets) {
                                for (st in searchTargets) {
                                    val request = (
                                        "M-SEARCH * HTTP/1.1\r\n" +
                                            "HOST: 239.255.255.250:1900\r\n" +
                                            "MAN: \"ssdp:discover\"\r\n" +
                                            "MX: 2\r\n" +
                                            "ST: $st\r\n\r\n"
                                        ).toByteArray(Charsets.US_ASCII)
                                    runCatching {
                                        socket.send(DatagramPacket(request, request.size, ssdpGroup, 1900))
                                    }
                                }
                            }
                            if (burst == 0) delay(200)
                        }
                    }

                    val receiveJobs = sockets.map { socket ->
                        async {
                            val deadline = System.nanoTime() + 3_500_000_000L
                            val buffer = ByteArray(8192)
                            while (System.nanoTime() < deadline) {
                                currentCoroutineContext().ensureActive()
                                val packet = DatagramPacket(buffer, buffer.size)
                                try {
                                    socket.receive(packet)
                                } catch (_: SocketTimeoutException) {
                                    continue
                                } catch (_: Exception) {
                                    break
                                }
                                val response = String(packet.data, 0, packet.length, Charsets.UTF_8)
                                val location = extractHeader(response, "location") ?: continue
                                if (!seenLocations.add(location)) continue

                                launch {
                                    describeGate.withPermit {
                                        val renderer = runCatching { describe(location) }.getOrNull() ?: return@withPermit
                                        if (seenControlUrls.add(renderer.controlUrl)) {
                                            onRenderer(renderer)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    receiveJobs.awaitAll()
                } finally {
                    sockets.forEach { runCatching { it.close() } }
                }
            }
        } finally {
            if (lock?.isHeld == true) runCatching { lock.release() }
        }
    }


    fun probeHostForDlna(ip: String, openPorts: Set<Int>): DlnaRenderer? {
        val candidates = mutableListOf<String>()
        if (7676 in openPorts) {
            candidates += "http://$ip:7676/smp_2_"
            candidates += "http://$ip:7676/smp_7_"
        }
        if (9197 in openPorts) {
            candidates += "http://$ip:9197/dmr"
        }
        if (49152 in openPorts) {
            candidates += "http://$ip:49152/description.xml"
            candidates += "http://$ip:49152/upnp/renderdesc.xml"
        }
        if (49153 in openPorts) {
            candidates += "http://$ip:49153/description.xml"
        }
        if (38400 in openPorts) {
            candidates += "http://$ip:38400/description.xml"
        }
        if (8200 in openPorts) {
            candidates += "http://$ip:8200/rootDesc.xml"
        }
        if (52235 in openPorts) {
            candidates += "http://$ip:52235/dmr/SamsungMRDesc.xml"
        }
        if (8008 in openPorts) {
            candidates += "http://$ip:8008/ssdp/device-desc.xml"
        }
        for (url in candidates) {
            val renderer = runCatching { describe(url) }.getOrNull()
            if (renderer != null) return renderer
        }
        return null
    }

    private fun createSearchSockets(): List<DatagramSocket> {
        val result = mutableListOf<DatagramSocket>()
        val interfaces = runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList()
                ?.filter { iface ->
                    iface.isUp && !iface.isLoopback && iface.supportsMulticast() &&
                        iface.inetAddresses.toList().any { it is Inet4Address && (it.isSiteLocalAddress || it.isLinkLocalAddress) }
                }
                ?.sortedBy {
                    val name = it.name.lowercase()
                    when {
                        name.startsWith("wlan") || name.startsWith("swlan") || name.startsWith("ap") -> 0
                        name.startsWith("eth") -> 1
                        else -> 2
                    }
                }
                .orEmpty()
        }.getOrDefault(emptyList())

        for (iface in interfaces.take(2)) {
            runCatching {
                MulticastSocket().apply {
                    soTimeout = 350
                    timeToLive = 4
                    networkInterface = iface
                }
            }.onSuccess { result += it }
        }

        if (result.isEmpty()) {
            runCatching {
                DatagramSocket().apply { soTimeout = 350 }
            }.onSuccess { result += it }
        }
        return result
    }

    private fun extractHeader(response: String, headerName: String): String? {
        for (line in response.lineSequence()) {
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            if (line.substring(0, idx).trim().equals(headerName, ignoreCase = true)) {
                return line.substring(idx + 1).trim().takeIf { it.isNotBlank() }
            }
        }
        return null
    }

    private fun describe(location: String, redirectsLeft: Int = 2): DlnaRenderer? {
        val url = URL(location)
        val address = InetAddress.getByName(url.host)
        require(address.isSiteLocalAddress || address.isLinkLocalAddress)
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 1800
        connection.readTimeout = 1800
        connection.instanceFollowRedirects = false
        try {
            val code = connection.responseCode
            if (code in 300..399 && redirectsLeft > 0) {
                val next = connection.getHeaderField("Location") ?: return null
                val nextUrl = URL(url, next)
                val nextAddress = InetAddress.getByName(nextUrl.host)
                require(nextAddress.isSiteLocalAddress || nextAddress.isLinkLocalAddress)
                return describe(nextUrl.toString(), redirectsLeft - 1)
            }
            check(code in 200..299)
            return connection.inputStream.use { parseDescriptionXml(it, url) }
        } finally {
            connection.disconnect()
        }
    }

    internal fun parseDescriptionXml(input: java.io.InputStream, sourceUrl: URL): DlnaRenderer? =
        Companion.parseDescriptionXml(input, sourceUrl)

    private fun buildVideoDidl(mediaUrl: String, title: String, protocolInfo: String): String =
        Companion.buildVideoDidl(mediaUrl, title, protocolInfo)

    fun play(renderer: DlnaRenderer, mediaUrl: String) {
        play(renderer, mediaUrl, "video/mp4", "Dolphy Video")
    }

    fun play(
        renderer: DlnaRenderer,
        mediaUrl: String,
        mimeType: String = "video/mp4",
        title: String = "Dolphy Video",
    ) {

        runCatching { soap(renderer, "Stop", "<InstanceID>0</InstanceID>") }

        val safeMime = mimeType.takeIf { it.startsWith("video/") && !it.contains('*') } ?: "video/mp4"
        val fullDidl = buildVideoDidl(
            mediaUrl = mediaUrl,
            title = title,
            protocolInfo = "http-get:*:$safeMime:DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000",
        )
        val minimalDidl = buildVideoDidl(
            mediaUrl = mediaUrl,
            title = title,
            protocolInfo = "http-get:*:$safeMime:*",
        )

        val setResult = runCatching {
            soap(
                renderer,
                "SetAVTransportURI",
                "<InstanceID>0</InstanceID><CurrentURI>${escape(mediaUrl)}</CurrentURI>" +
                    "<CurrentURIMetaData>${escape(fullDidl)}</CurrentURIMetaData>",
            )
        }
        if (setResult.isFailure) {
            val minimalResult = runCatching {
                soap(
                    renderer,
                    "SetAVTransportURI",
                    "<InstanceID>0</InstanceID><CurrentURI>${escape(mediaUrl)}</CurrentURI>" +
                        "<CurrentURIMetaData>${escape(minimalDidl)}</CurrentURIMetaData>",
                )
            }
            if (minimalResult.isFailure) {
                soap(
                    renderer,
                    "SetAVTransportURI",
                    "<InstanceID>0</InstanceID><CurrentURI>${escape(mediaUrl)}</CurrentURI><CurrentURIMetaData></CurrentURIMetaData>",
                )
            }
        }

        Thread.sleep(250)
        soap(renderer, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>")
    }


    fun playImage(renderer: DlnaRenderer, imageUrl: String, title: String = "Dolphy") {
        val metadata = "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" " +
            "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
            "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
            "<item id=\"0\" parentID=\"-1\" restricted=\"1\">" +
            "<dc:title>${escape(title)}</dc:title>" +
            "<upnp:class>object.item.imageItem.photo</upnp:class>" +
            "<res protocolInfo=\"http-get:*:image/png:*\">${escape(imageUrl)}</res>" +
            "</item></DIDL-Lite>"
        soap(
            renderer,
            "SetAVTransportURI",
            "<InstanceID>0</InstanceID><CurrentURI>${escape(imageUrl)}</CurrentURI>" +
                "<CurrentURIMetaData>${escape(metadata)}</CurrentURIMetaData>",
        )
        soap(renderer, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>")
    }

    private fun soap(renderer: DlnaRenderer, action: String, body: String) {
        val connection = URL(renderer.controlUrl).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 3500
        connection.readTimeout = 6000
        connection.setRequestProperty("Content-Type", "text/xml; charset=utf-8")
        connection.setRequestProperty("SOAPACTION", "\"${renderer.serviceType}#$action\"")
        connection.setRequestProperty("User-Agent", "Dolphy/1.0 UPnP/1.0")
        connection.doOutput = true
        try {
            val xml = "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
                "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">" +
                "<s:Body><u:$action xmlns:u=\"${renderer.serviceType}\">$body</u:$action></s:Body></s:Envelope>"
            connection.outputStream.use { it.write(xml.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) {
                val errBody = runCatching {
                    connection.errorStream?.bufferedReader()?.use { it.readText() }
                }.getOrNull().orEmpty()
                val upnpDesc = Regex("<errorDescription>([^<]+)</errorDescription>")
                    .find(errBody)?.groupValues?.getOrNull(1)
                val upnpCode = Regex("<errorCode>([^<]+)</errorCode>")
                    .find(errBody)?.groupValues?.getOrNull(1)
                val detail = listOfNotNull(upnpCode, upnpDesc).joinToString(": ").ifBlank { "HTTP $code" }
                error("${renderer.name}: $detail")
            }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        internal fun parseDescriptionXml(input: java.io.InputStream, sourceUrl: URL): DlnaRenderer? {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                isExpandEntityReferences = false
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            }
            val document = factory.newDocumentBuilder().parse(input)
            val name = firstTagText(document, "friendlyName")?.takeIf { it.isNotBlank() } ?: sourceUrl.host
            val model = firstTagText(document, "modelName")?.takeIf { it.isNotBlank() }
            val base = firstTagText(document, "URLBase")?.trim()?.takeIf { it.isNotBlank() }
                ?.let { runCatching { URL(it) }.getOrNull() } ?: sourceUrl
            val services = documentElements(document, "service")
            for (i in 0 until services.length) {
                val service = services.item(i) as? Element ?: continue
                val type = firstElementTagText(service, "serviceType")?.trim() ?: continue
                if (!type.contains("AVTransport", ignoreCase = true)) continue
                val control = firstElementTagText(service, "controlURL")?.trim()?.takeIf { it.isNotBlank() } ?: continue
                val endpoint = resolveControlUrl(base, control)
                val endpointAddr = InetAddress.getByName(endpoint.host)
                require(endpointAddr.isSiteLocalAddress || endpointAddr.isLinkLocalAddress)
                return DlnaRenderer(
                    name = name,
                    controlUrl = endpoint.toString(),
                    serviceType = type,
                    host = endpoint.host,
                    modelName = model,
                )
            }
            return null
        }

        internal fun buildVideoDidl(mediaUrl: String, title: String, protocolInfo: String): String {
            return "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" " +
                "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
                "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
                "<item id=\"0\" parentID=\"-1\" restricted=\"1\">" +
                "<dc:title>${escape(title)}</dc:title>" +
                "<upnp:class>object.item.videoItem</upnp:class>" +
                "<res protocolInfo=\"${escape(protocolInfo)}\">${escape(mediaUrl)}</res>" +
                "</item></DIDL-Lite>"
        }

        private fun resolveControlUrl(base: URL, control: String): URL {
            return if (control.startsWith("http://", true) || control.startsWith("https://", true)) {
                URL(control)
            } else if (control.startsWith("/")) {
                URL(base.protocol, base.host, base.port, control)
            } else {
                URL(base, control)
            }
        }

        private fun documentElements(doc: Document, tag: String): NodeList {
            val ns = doc.getElementsByTagNameNS("*", tag)
            return if (ns.length > 0) ns else doc.getElementsByTagName(tag)
        }

        private fun firstTagText(doc: Document, tag: String): String? {
            val list = documentElements(doc, tag)
            return if (list.length > 0) list.item(0)?.textContent?.trim() else null
        }

        private fun firstElementTagText(element: Element, tag: String): String? {
            val ns = element.getElementsByTagNameNS("*", tag)
            if (ns.length > 0) return ns.item(0)?.textContent?.trim()
            val plain = element.getElementsByTagName(tag)
            return if (plain.length > 0) plain.item(0)?.textContent?.trim() else null
        }

        private fun escape(value: String) = value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }
}
