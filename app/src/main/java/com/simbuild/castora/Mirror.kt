package com.simbuild.castora

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast

/** Sites whose players have no single link a TV could fetch; the phone screen is mirrored instead. */
private val MIRROR_HOSTS = listOf(
    "youtube.com", "youtu.be", "youtube-nocookie.com", "netflix.com", "primevideo.com", "hotstar.com",
    "jiohotstar.com", "jiocinema.com", "sonyliv.com", "zee5.com", "sunnxt.com", "aha.video",
    "disneyplus.com", "hulu.com", "twitch.tv", "instagram.com", "facebook.com", "spotify.com"
)

internal fun needsMirroring(url: String): Boolean {
    val host = runCatching { Uri.parse(url).host }.getOrNull()?.lowercase() ?: return false
    return MIRROR_HOSTS.any { host == it || host.endsWith(".$it") }
}

/** Opens the phone's own screen-mirroring picker (Smart View on Samsung, Cast elsewhere). */
internal fun openScreenMirroring(context: Context) {
    val candidates = listOf(
        "com.samsung.wfd.LAUNCH_WFD_PICKER_DLG",
        "android.settings.CAST_SETTINGS",
        "android.settings.WIFI_DISPLAY_SETTINGS",
        Settings.ACTION_WIRELESS_SETTINGS
    )
    for (action in candidates) {
        val opened = runCatching {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (opened) return
    }
    Toast.makeText(context, "Open Quick settings and tap Smart View or Screen cast", Toast.LENGTH_LONG).show()
}

internal fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

/**
 * Keeps the screen on at very low brightness. Mirroring copies the picture, not the backlight,
 * so the TV stays bright while the phone saves battery.
 */
internal fun setScreenDimmed(context: Context, dimmed: Boolean) {
    val window = context.findActivity()?.window ?: return
    window.attributes = window.attributes.apply {
        screenBrightness = if (dimmed) 0.01f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    }
    if (dimmed) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
}
