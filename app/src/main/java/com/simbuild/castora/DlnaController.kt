package com.simbuild.castora

import java.net.HttpURLConnection
import java.net.URL

/** Minimal UPnP AVTransport SOAP commands for a discovered MediaRenderer. */
object DlnaController {
    fun play(device: DlnaDevice, mediaUrl: String, title: String, mimeType: String = "video/mp4") {
        require(device.controlUrl.isNotBlank() && device.serviceType.isNotBlank()) {
            "This DLNA device did not advertise an AVTransport control service."
        }
        action(
            device,
            "SetAVTransportURI",
            "<CurrentURI>${escape(mediaUrl)}</CurrentURI><CurrentURIMetaData>${escape(didl(title, mediaUrl, mimeType))}</CurrentURIMetaData>"
        )
        action(device, "Play", "<Speed>1</Speed>")
    }

    fun pause(device: DlnaDevice) = action(device, "Pause", "")
    fun resume(device: DlnaDevice) = action(device, "Play", "<Speed>1</Speed>")
    fun stop(device: DlnaDevice) = action(device, "Stop", "")
    fun seek(device: DlnaDevice, positionMs: Long) {
        val seconds = (positionMs.coerceAtLeast(0) / 1000).toInt()
        val time = String.format("%02d:%02d:%02d", seconds / 3600, (seconds % 3600) / 60, seconds % 60)
        action(device, "Seek", "<Unit>REL_TIME</Unit><Target>$time</Target>")
    }

    private fun action(device: DlnaDevice, name: String, arguments: String) {
        val body = """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
<s:Body><u:$name xmlns:u="${device.serviceType}"><InstanceID>0</InstanceID>$arguments</u:$name></s:Body></s:Envelope>"""
        val connection = (URL(device.controlUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 4_000
            readTimeout = 4_000
            doOutput = true
            setRequestProperty("Content-Type", "text/xml; charset=utf-8")
            setRequestProperty("SOAPACTION", "\" ${device.serviceType}#$name \"".trim())
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) {
                val detail = runCatching { connection.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
                throw IllegalStateException("DLNA $name failed (HTTP $code) $detail")
            }
            connection.inputStream?.close()
        } finally {
            connection.disconnect()
        }
    }

    private fun didl(title: String, url: String, mimeType: String): String =
        """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="0" parentID="-1" restricted="1"><dc:title>${escape(title)}</dc:title><upnp:class>object.item.videoItem</upnp:class><res protocolInfo="http-get:*:\${escape(mimeType)}:*">${escape(url)}</res></item></DIDL-Lite>"""

    private fun escape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
