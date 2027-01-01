package com.simbuild.castora

import android.content.Context
import android.net.wifi.WifiManager
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.MulticastSocket
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors

data class DlnaDevice(
    val name: String,
    val manufacturer: String,
    val location: String,
    val controlUrl: String,
    val serviceType: String,
    val renderingUrl: String = "",
    val renderingType: String = ""
)

/**
 * Discovers DLNA MediaRenderer receivers using SSDP.
 * Some receivers (including software receivers) don't answer only to MediaRenderer:1,
 * so query the common targets and deduplicate their LOCATION URLs.
 */
object DlnaDiscovery {
    private const val SSDP_ADDRESS = "239.255.255.250"
    private const val SSDP_PORT = 1900
    private val SEARCH_TARGETS = listOf(
        "urn:schemas-upnp-org:device:MediaRenderer:1",
        "urn:schemas-upnp-org:device:MediaRenderer:2",
        "urn:schemas-upnp-org:service:AVTransport:1",
        "urn:schemas-upnp-org:service:AVTransport:2",
        "upnp:rootdevice",
        "ssdp:all"
    )

    fun discover(context: Context, timeoutMs: Long = 4_500): List<DlnaDevice> {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = wifi?.createMulticastLock("Castora-SSDP")?.apply {
            setReferenceCounted(false)
            acquire()
        }
        val locations = linkedSetOf<String>()
        try {
            MulticastSocket(null).use { socket ->
                socket.reuseAddress = true
                socket.bind(java.net.InetSocketAddress(0))
                socket.soTimeout = 250
                val buffer = ByteArray(8_192)
                val address = InetAddress.getByName(SSDP_ADDRESS)

                // Android hotspot and Wi-Fi may expose different interfaces. Send SSDP
                // searches on every usable interface instead of relying on the default route.
                val interfaces = runCatching {
                    NetworkInterface.getNetworkInterfaces().toList().filter { networkInterface ->
                        runCatching { networkInterface.isUp && !networkInterface.isLoopback && networkInterface.supportsMulticast() }
                            .getOrDefault(false)
                    }
                }.getOrDefault(emptyList())
                val targets = interfaces.ifEmpty { listOfNotNull(runCatching { NetworkInterface.getByInetAddress(InetAddress.getLocalHost()) }.getOrNull()) }

                fun search() = targets.forEach { networkInterface ->
                    runCatching { socket.networkInterface = networkInterface }
                    SEARCH_TARGETS.forEach { target ->
                        val request = (
                            "M-SEARCH * HTTP/1.1\r\n" +
                            "HOST: $SSDP_ADDRESS:$SSDP_PORT\r\n" +
                            "MAN: \"ssdp:discover\"\r\n" +
                            "MX: 2\r\n" +
                            "ST: $target\r\n\r\n"
                        ).toByteArray(Charsets.US_ASCII)
                        runCatching {
                            socket.send(DatagramPacket(request, request.size, address, SSDP_PORT))
                        }
                    }
                }

                search()
                var resendAt = System.currentTimeMillis() + 1_000
                val deadline = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < deadline) {
                    // UDP searches and replies can be lost, so ask once more.
                    if (System.currentTimeMillis() >= resendAt) {
                        resendAt = Long.MAX_VALUE
                        search()
                    }
                    try {
                        val packet = DatagramPacket(buffer, buffer.size)
                        socket.receive(packet)
                        val response = String(packet.data, 0, packet.length, Charsets.US_ASCII)
                        val location = response.lineSequence()
                            .firstOrNull { it.startsWith("LOCATION:", true) }
                            ?.substringAfter(':')?.trim()
                            ?.takeIf { it.startsWith("http", true) }
                        if (location != null) locations.add(location)
                    } catch (_: java.net.SocketTimeoutException) {
                        // Keep listening until the discovery window closes.
                    }
                }
            }

            // In parallel: one slow or dead device must not hold up the TV.
            val pool = Executors.newFixedThreadPool(6)
            val found = try {
                locations.map { location ->
                    pool.submit(Callable { runCatching { readDeviceDescription(location) }.getOrNull() })
                }.mapNotNull { runCatching { it.get() }.getOrNull() }
            } finally {
                pool.shutdown()
            }
            return found
                .filter { it.controlUrl.isNotBlank() && it.serviceType.contains("AVTransport", true) }
                .distinctBy { it.location }
                .sortedBy { it.name.lowercase(Locale.ROOT) }
        } finally {
            runCatching { lock?.release() }
        }
    }

    private fun readDeviceDescription(location: String): DlnaDevice? {
        val connection = (URL(location).openConnection() as HttpURLConnection).apply {
            connectTimeout = 2_000
            readTimeout = 2_000
            requestMethod = "GET"
        }
        try {
            val xml = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val parser = XmlPullParserFactory.newInstance().newPullParser().apply {
                // Some TVs send a byte-order mark or blank lines first, which the parser rejects.
                setInput(xml.trimStart('\uFEFF', ' ', '\t', '\r', '\n').reader())
            }
            var inService = false
            var name = ""
            var manufacturer = ""
            var serviceType = ""
            var controlPath = ""
            var currentServiceType = ""
            var currentControlPath = ""
            var renderingPath = ""
            var renderingType = ""
            var tag = ""

            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        tag = parser.name.lowercase(Locale.ROOT)
                        if (tag == "service") {
                            inService = true
                            currentServiceType = ""
                            currentControlPath = ""
                        }
                    }
                    XmlPullParser.TEXT -> {
                        val value = parser.text?.trim().orEmpty()
                        if (value.isNotEmpty()) {
                            when {
                                tag == "friendlyname" && name.isBlank() -> name = value
                                tag == "manufacturer" && manufacturer.isBlank() -> manufacturer = value
                                inService && tag == "servicetype" -> currentServiceType = value
                                inService && tag == "controlurl" -> currentControlPath = value
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        // The order of the fields inside <service> is not the same on every TV.
                        if (parser.name.equals("service", true)) {
                            if (currentServiceType.contains("AVTransport", true)) {
                                serviceType = currentServiceType
                                controlPath = currentControlPath
                            } else if (currentServiceType.contains("RenderingControl", true)) {
                                renderingType = currentServiceType
                                renderingPath = currentControlPath
                            }
                            inService = false
                        }
                        tag = ""
                    }
                }
                parser.next()
            }

            if (name.isBlank() || serviceType.isBlank() || controlPath.isBlank()) return null
            return DlnaDevice(
                name = name,
                manufacturer = manufacturer,
                location = location,
                controlUrl = resolveUrl(location, controlPath),
                serviceType = serviceType,
                renderingUrl = if (renderingPath.isBlank()) "" else resolveUrl(location, renderingPath),
                renderingType = renderingType
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun resolveUrl(base: String, path: String): String = runCatching {
        URL(URL(base), path).toString()
    }.getOrDefault("")
}
