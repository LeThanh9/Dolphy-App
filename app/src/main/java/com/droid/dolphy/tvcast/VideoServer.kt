package com.droid.dolphy.tvcast

import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream

class VideoServer(private val file: File, private val contentType: String) : NanoHTTPD(0) {
    override fun serve(session: IHTTPSession): Response {
        if (session.method == Method.OPTIONS) {
            return newFixedLengthResponse(Response.Status.OK, "text/plain", "").apply {
                applyCorsHeaders(this)
            }
        }

        val uri = session.uri.orEmpty()
        if (uri == "/" || uri == "/play") {
            val html = """
                <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"></head>
                <body style="margin:0;background:#111"><video src="/video" controls autoplay playsinline style="width:100%;height:100vh"></video></body></html>
            """.trimIndent()
            return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html).apply {
                applyCorsHeaders(this)
            }
        }

        if (uri != "/video" && !uri.startsWith("/video.")) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not found").apply {
                applyCorsHeaders(this)
            }
        }

        val size = file.length()
        val header = session.headers["range"]
        val range = header?.let { HttpByteRange.parse(it, size) }
        if (header != null && range == null) {
            return newFixedLengthResponse(Response.Status.RANGE_NOT_SATISFIABLE, "text/plain", "Invalid range").apply {
                addHeader("Content-Range", "bytes */$size")
                applyCorsHeaders(this)
            }
        }

        val status = if (range == null) Response.Status.OK else Response.Status.PARTIAL_CONTENT
        val length = range?.length ?: size

        val response = if (session.method == Method.HEAD) {
            newFixedLengthResponse(status, contentType, ByteArrayInputStream(ByteArray(0)), 0).apply {
                addHeader("Content-Length", length.toString())
            }
        } else {
            val start = range?.start ?: 0L
            val stream = FileInputStream(file)
            stream.channel.position(start)
            newFixedLengthResponse(status, contentType, stream, length)
        }

        return response.apply {
            addHeader("Accept-Ranges", "bytes")
            addHeader("Cache-Control", "no-cache")
            addHeader("Connection", "close")
            addHeader("transferMode.dlna.org", "Streaming")
            addHeader(
                "contentFeatures.dlna.org",
                "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000",
            )
            if (range != null) {
                addHeader("Content-Range", "bytes ${range.start}-${range.end}/$size")
            }
            applyCorsHeaders(this)
        }
    }

    private fun applyCorsHeaders(response: Response) {
        response.addHeader("Access-Control-Allow-Origin", "*")
        response.addHeader("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS")
        response.addHeader("Access-Control-Allow-Headers", "Range, Content-Type, Origin, Accept, User-Agent")
        response.addHeader(
            "Access-Control-Expose-Headers",
            "Content-Length, Content-Range, Accept-Ranges, Content-Type, transferMode.dlna.org, contentFeatures.dlna.org",
        )
    }
}
