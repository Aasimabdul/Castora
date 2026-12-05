package com.simbuild.castora

import android.content.Context
import android.net.Uri
import fi.iki.elonen.NanoHTTPD
import java.net.Inet4Address
import java.net.NetworkInterface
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
        // WifiManager.connectionInfo.ipAddress is often 0.0.0.0 when this phone
        // is hosting a hotspot. Enumerate assigned IPv4 addresses instead.
        val addresses = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { networkInterface ->
                    networkInterface.inetAddresses.toList()
                        .filterIsInstance<Inet4Address>()
                        .filter { !it.isLoopbackAddress && it.isSiteLocalAddress }
                        .map { address -> networkInterface.name.lowercase() to address.hostAddress }
                }
        }.getOrDefault(emptyList())

        // Prefer common Android Wi-Fi/hotspot interface names; then fall back to
        // any private IPv4 interface. The HTTP server listens on all interfaces.
        val host = addresses.firstOrNull { (name, _) ->
            name.contains("wlan") || name.contains("ap") || name.contains("wifi")
        }?.second ?: addresses.firstOrNull()?.second

        require(!host.isNullOrBlank()) {
            "No local IPv4 address found. Turn on the phone hotspot and connect the receiver to it."
        }
        return "http://${host}:${active.listeningPort}/media/${token}"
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
            val rangeHeader = session.headers["range"]
            val rangeMatch = rangeHeader?.let { Regex("^bytes=(\\d*)-(\\d*)$").matchEntire(it.trim()) }
            if (rangeHeader != null && rangeMatch == null) {
                return newFixedLengthResponse(Response.Status.RANGE_NOT_SATISFIABLE, MIME_PLAINTEXT, "Invalid byte range")
            }
            val start = rangeMatch?.groupValues?.get(1)?.takeIf { it.isNotEmpty() }?.toLongOrNull() ?: 0L
            val requestedEnd = rangeMatch?.groupValues?.get(2)?.takeIf { it.isNotEmpty() }?.toLongOrNull()
            if (total > 0 && (start >= total || (requestedEnd != null && requestedEnd < start))) {
                val response = newFixedLengthResponse(Response.Status.RANGE_NOT_SATISFIABLE, MIME_PLAINTEXT, "Invalid byte range")
                response.addHeader("Content-Range", "bytes */$total")
                return response
            }
            val end = if (total > 0) (requestedEnd ?: (total - 1)).coerceAtMost(total - 1) else Long.MAX_VALUE
            val length = if (total > 0) end - start + 1 else -1L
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
                    return newFixedLengthResponse(Response.Status.RANGE_NOT_SATISFIABLE, MIME_PLAINTEXT, "Could not seek media")
                }
                skipped += amount
            }
            val boundedInput = if (total > 0) object : java.io.FilterInputStream(input) {
                private var remaining = length
                override fun read(): Int {
                    if (remaining <= 0) return -1
                    val value = super.read()
                    if (value >= 0) remaining--
                    return value
                }
                override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
                    if (remaining <= 0) return -1
                    val amount = super.read(buffer, offset, minOf(count.toLong(), remaining).toInt())
                    if (amount > 0) remaining -= amount
                    return amount
                }
            } else input
            val partial = rangeMatch != null
            val response = if (total > 0) {
                newFixedLengthResponse(
                    if (partial) Response.Status.PARTIAL_CONTENT else Response.Status.OK,
                    source.mimeType,
                    boundedInput,
                    length
                )
            } else {
                newChunkedResponse(Response.Status.OK, source.mimeType, boundedInput)
            }
            response.addHeader("Accept-Ranges", "bytes")
            response.addHeader("Access-Control-Allow-Origin", "*")
            if (partial && total > 0) response.addHeader("Content-Range", "bytes $start-$end/$total")
            return response
        }
    }
}
