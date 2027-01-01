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
    private data class MediaSource(val uri: Uri, val mimeType: String, val length: Long, val createdAtMs: Long = System.currentTimeMillis())
    private val sources = ConcurrentHashMap<String, MediaSource>()
    @Volatile private var server: MediaServer? = null

    @Synchronized
    fun urlFor(context: Context, video: LocalVideo): String {
        // Web videos are fetched by the receiver directly.
        if (video.uri.scheme == "http" || video.uri.scheme == "https") return video.uri.toString()
        val appContext = context.applicationContext
        CastService.start(appContext)
        var active = server
        if (active == null) {
            active = MediaServer(appContext)
            active.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
            server = active
        }
        // Expire old share URLs so abandoned sessions do not accumulate in memory.
        val expiry = System.currentTimeMillis() - 6 * 60 * 60 * 1000L
        sources.entries.removeIf { it.value.createdAtMs < expiry }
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

        // Prefer hotspot/Wi-Fi gateway-style addresses over mobile-data or VPN
        // addresses. Receivers on the phone hotspot must be able to reach this IP.
        val host = addresses
            .sortedByDescending { (name, address) ->
                when {
                    address == "192.168.43.1" || address == "192.168.137.1" -> 100
                    name.contains("wlan") || name.contains("swlan") || name.contains("wifi") -> 80
                    name.contains("ap") || name.contains("softap") -> 70
                    address.startsWith("192.168.") -> 60
                    address.startsWith("172.") -> 40
                    address.startsWith("10.") -> 20
                    else -> 0
                }
            }
            .firstOrNull()?.second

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

/** MIME type for a library file or a web video link. */
internal fun mimeOf(context: Context, video: LocalVideo): String =
    context.contentResolver.getType(video.uri) ?: webMime(video.uri.toString())

internal fun webMime(url: String): String {
    val path = runCatching { Uri.parse(url).path.orEmpty() }.getOrDefault(url.substringBefore('?'))
    return when {
        path.endsWith(".m3u8", true) || path.endsWith(".m3u", true) ->
            "application/vnd.apple.mpegurl"
        path.endsWith(".mpd", true) -> "application/dash+xml"
        path.endsWith(".ism/manifest", true) -> "application/vnd.ms-sstr+xml"
        path.endsWith(".webm", true) -> "video/webm"
        path.endsWith(".mkv", true) -> "video/x-matroska"
        path.endsWith(".mov", true) -> "video/quicktime"
        else -> "video/mp4"
    }
}
