package com.simbuild.castora

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

/**
 * What the user is doing right now. It lives as long as the app process, so leaving the
 * screen and coming back keeps the TV, the video and the open web page.
 */
internal object Session {
    var device by mutableStateOf<DlnaDevice?>(null)
    var dlnaConnected by mutableStateOf(false)
    var currentVideo by mutableStateOf<LocalVideo?>(null)
    var videos by mutableStateOf<List<LocalVideo>>(emptyList())
    var expandedFolder by mutableStateOf<String?>(null)
    var showRemote by mutableStateOf(false)
    var showWeb by mutableStateOf(false)
    var showDevices by mutableStateOf(false)
    var showSettings by mutableStateOf(false)
    var returnToRemote by mutableStateOf(false)

    var webAddress by mutableStateOf("https://www.google.com")
    var webTitle by mutableStateOf("")
    var webError by mutableStateOf<String?>(null)
    val webFound = mutableStateListOf<String>()

    /** One WebView for the whole process, built on the application context so no Activity leaks. */
    @SuppressLint("StaticFieldLeak")
    var webView: WebView? = null

    private var restored = false
    private const val KEY = "last_session"

    /** Brings back the TV and video after Android has killed the process. */
    fun restore(context: Context) {
        if (restored) return
        restored = true
        val raw = context.getSharedPreferences("castora", Context.MODE_PRIVATE).getString(KEY, null) ?: return
        runCatching {
            val json = JSONObject(raw)
            json.optJSONObject("device")?.let {
                device = DlnaDevice(
                    it.getString("name"), it.getString("manufacturer"), it.getString("location"),
                    it.getString("controlUrl"), it.getString("serviceType"),
                    it.getString("renderingUrl"), it.getString("renderingType")
                )
            }
            json.optJSONObject("video")?.let {
                currentVideo = LocalVideo(
                    it.getLong("id"), it.getString("name"), Uri.parse(it.getString("uri")),
                    it.getString("folder"), it.getLong("size"), it.getLong("duration")
                )
            }
        }
    }

    fun save(context: Context) {
        val json = JSONObject()
        device?.let {
            json.put("device", JSONObject()
                .put("name", it.name).put("manufacturer", it.manufacturer).put("location", it.location)
                .put("controlUrl", it.controlUrl).put("serviceType", it.serviceType)
                .put("renderingUrl", it.renderingUrl).put("renderingType", it.renderingType))
        }
        currentVideo?.let {
            json.put("video", JSONObject()
                .put("id", it.id).put("name", it.name).put("uri", it.uri.toString())
                .put("folder", it.folder).put("size", it.sizeBytes).put("duration", it.durationMs))
        }
        context.getSharedPreferences("castora", Context.MODE_PRIVATE).edit().putString(KEY, json.toString()).apply()
    }
}
