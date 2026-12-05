package com.simbuild.castora

import android.content.Context
import android.net.wifi.WifiManager
import android.net.Uri
import fi.iki.elonen.NanoHTTPD
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Streams granted local media over the LAN so a TV can fetch it.
 * The receiver must be on a network that can reach the phone's Wi-Fi IP.
 */
object LocalMediaHttpServer {
    private data class MediaSource(val uri: Uri, val mimeType: String, val length: Long)
    private val sources = ConcurrentHashMap<String, MediaSource>()
    @Volatile private var server: MediaServer? = null

    @Synchronized
    fun urlFor(context: Context, video: LocalVideo): String {
        val appContext = context.applicationContext
        var active = server
        if (active == null) {
            active = MediaServer(appContext)
            active.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
            server = active
        }
        val token = UUID.randomUUID().toString()
        sources[token] = MediaSource(
            uri = video.uri,
            mimeType = appContext.contentResolver.getType(video.uri) ?: "video/mp4",
            length = video.sizeBytes
        )
        val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val ip = wifi.connectionInfo.ipAddress
        val host = listOf(ip and 0xff, ip shr 8 and 0xff, ip shr 16 and 0xff, ip shr 24 and 0xff).joinToString(".")
        require(host != "0.0.0.0") { "Connect to Wi-Fi before sending a local video." }
        return "http://$host:${active.listeningPort}/media/$token"
    }

    private class MediaServer(private val context: Context) : NanoHTTPD(0) {
        override fun serve(session: IHTTPSession): Response {
            if (session.method != Method.GET && session.method != Method.HEAD) {
                return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, MIME_PLAINTEXT, "GET only")
            }
            val token = session.uri.removePrefix("/media/")
            val source = sources[token]
                ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Media URL expired")
            val total = source.length
            val range = session.headers["range"]
            val start = range?.let { Regex("bytes=(\\d+)-").find(it)?.groupValues?.getOrNull(1)?.toLongOrNull() } ?: 0L
            if (start < 0 || (total > 0 && start >= total)) {
                return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Invalid byte range")
            }
            val input = try {
                context.contentResolver.openInputStream(source.uri)
            } catch (_: Exception) {
                null
            } ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Media unavailable")

            var skipped = 0L
            while (skipped < start) {
                val amount = input.skip(start - skipped)
                if (amount <= 0) {
                    input.close()
                    return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Could not seek media")
                }
                skipped += amount
            }
            val response = if (total > 0) {
                val remaining = total - start
                newFixedLengthResponse(
                    if (start > 0) Response.Status.PARTIAL_CONTENT else Response.Status.OK,
                    source.mimeType,
                    input,
                    remaining
                )
            } else {
                newChunkedResponse(Response.Status.OK, source.mimeType, input)
            }
            response.addHeader("Accept-Ranges", "bytes")
            response.addHeader("Access-Control-Allow-Origin", "*")
            if (total > 0 && start > 0) response.addHeader("Content-Range", "bytes $start-${total - 1}/$total")
            return response
        }
    }
}
