package com.simbuild.castora

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat

/** Keeps the phone serving the video while the screen is off or another app is open. */
class CastService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel("cast", "Casting", NotificationManager.IMPORTANCE_LOW))
            Notification.Builder(this, "cast")
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }
        val stop = PendingIntent.getService(this, 1, Intent(this, CastService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(
            this, 2,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        startForeground(1, builder
            .setContentIntent(open)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Castora is casting")
            .setContentText("Tap Stop when you are done")
            .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, "Stop", stop).build())
            .build())
        if (intent?.action == STOP) {
            stopSelf()
        } else if (wake == null) {
            wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "castora:cast")
                .apply { acquire(6 * 60 * 60 * 1000L) }
            @Suppress("DEPRECATION")
            wifi = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "castora:cast").apply { acquire() }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        wake?.let { if (it.isHeld) it.release() }
        wifi?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    companion object {
        private const val STOP = "com.simbuild.castora.STOP"
        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, CastService::class.java)) }
        }
        fun stop(context: Context) {
            context.stopService(Intent(context, CastService::class.java))
        }
    }
}
