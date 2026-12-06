package com.floatimage.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.res.Configuration
import android.os.IBinder

/** Keeps the app alive while overlays are on screen. */
class OverlayService : Service() {
    companion object { @Volatile var running = false }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        val pr = getSharedPreferences("fi", MODE_PRIVATE)
        Overlays.autoLayout = pr.getBoolean("auto_layout", true)
        if (pr.getBoolean("watch", false)) LiveMonitor.start(applicationContext)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val ctx = applicationContext
        val pr = getSharedPreferences("fi", MODE_PRIVATE)
        val land = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        Overlays.autoLayout = pr.getBoolean("auto_layout", true)
        Overlays.onOrientation(ctx, land)
        ChatWindow.onOrientation(ctx, land)
        Particles.clear()
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("ov", "Floating images", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 0, Intent(this, OverlayService::class.java).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(this, "ov")
            .setContentTitle("Floating images are on")
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop all", stop)
            .build()
        startForeground(1, n)
        if (i?.action == "STOP") { stopSelf(); return START_NOT_STICKY }
        return START_STICKY
    }

    override fun onDestroy() {
        LiveMonitor.stop()
        ChatWindow.hide()
        LivePrompt.dismiss()
        Particles.clear()
        Overlays.removeAll(applicationContext)
        running = false
        super.onDestroy()
    }
}
