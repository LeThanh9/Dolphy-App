package com.droid.dolphy.tvcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class TvCastTransportTest {

    @Test
    fun dlnaXmlWithDoctypeAndNestedDeviceParsesCorrectly() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <!DOCTYPE root>
            <root xmlns="urn:schemas-upnp-org:device-1-0">
              <device>
                <friendlyName>Living Room TV</friendlyName>
                <modelName>Samsung Q70</modelName>
                <deviceList>
                  <device>
                    <deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>
                    <serviceList>
                      <service>
                        <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
                        <controlURL>upnp/control/AVTransport1</controlURL>
                      </service>
                    </serviceList>
                  </device>
                </deviceList>
              </device>
            </root>
        """.trimIndent()

        val renderer = DlnaTransport.parseDescriptionXml(
            ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)),
            URL("http://192.168.1.50:7676/smp_2_"),
        )

        assertNotNull(renderer)
        assertEquals("Living Room TV", renderer!!.name)
        assertEquals("Samsung Q70", renderer.modelName)
        assertEquals("http://192.168.1.50:7676/upnp/control/AVTransport1", renderer.controlUrl)
        assertEquals("urn:schemas-upnp-org:service:AVTransport:1", renderer.serviceType)
    }

    @Test(expected = IllegalArgumentException::class)
    fun dlnaXmlRejectsNonLocalControlHost() {
        val xml = """
            <root xmlns="urn:schemas-upnp-org:device-1-0">
              <device>
                <friendlyName>Bad TV</friendlyName>
                <serviceList>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
                    <controlURL>http://8.8.8.8/control</controlURL>
                  </service>
                </serviceList>
              </device>
            </root>
        """.trimIndent()

        DlnaTransport.parseDescriptionXml(
            ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)),
            URL("http://192.168.1.50:49152/description.xml"),
        )
    }

    @Test
    fun didlContainsVideoClassAndEscapedMetadata() {
        val didl = DlnaTransport.buildVideoDidl(
            mediaUrl = "http://192.168.1.10:8080/video.mp4?a=1&b=2",
            title = "Clip <Test> & \"1\"",
            protocolInfo = "http-get:*:video/mp4:*",
        )
        assertTrue(didl.contains("object.item.videoItem"))
        assertTrue(didl.contains("Clip &lt;Test&gt; &amp; &quot;1&quot;"))
        assertTrue(didl.contains("http://192.168.1.10:8080/video.mp4?a=1&amp;b=2"))
    }

    @Test
    fun videoServerSupportsOptionsHeadAndByteRangesWithCors() {
        val tempFile = File.createTempFile("dolphy_video_test_", ".mp4").apply {
            writeBytes("0123456789ABCDEF".toByteArray(Charsets.US_ASCII))
            deleteOnExit()
        }
        val server = VideoServer(tempFile, "video/mp4")
        server.start()
        try {
            val port = server.listeningPort


            val optConn = (URL("http://127.0.0.1:$port/video.mp4").openConnection() as HttpURLConnection).apply {
                requestMethod = "OPTIONS"
            }
            assertEquals(200, optConn.responseCode)
            assertEquals("*", optConn.getHeaderField("Access-Control-Allow-Origin"))
            optConn.disconnect()


            val headConn = (URL("http://127.0.0.1:$port/video.mp4").openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
            }
            assertEquals(200, headConn.responseCode)
            assertEquals("16", headConn.getHeaderField("Content-Length"))
            assertEquals("bytes", headConn.getHeaderField("Accept-Ranges"))
            assertEquals("Streaming", headConn.getHeaderField("transferMode.dlna.org"))
            assertEquals("*", headConn.getHeaderField("Access-Control-Allow-Origin"))
            headConn.disconnect()


            val rangeConn = (URL("http://127.0.0.1:$port/video.mp4").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Range", "bytes=4-7")
            }
            assertEquals(206, rangeConn.responseCode)
            assertEquals("bytes 4-7/16", rangeConn.getHeaderField("Content-Range"))
            val slice = rangeConn.inputStream.bufferedReader().use { it.readText() }
            assertEquals("4567", slice)
            rangeConn.disconnect()
        } finally {
            server.stop()
            tempFile.delete()
        }
    }
}
