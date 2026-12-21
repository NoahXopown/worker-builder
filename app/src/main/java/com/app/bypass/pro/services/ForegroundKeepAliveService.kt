package com.app.bypass.pro.services

import com.app.bypass.pro.R
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat

private const val TAG = "RAT_DEBUG"

/**
 * Persistent foreground service yang menampilkan overlay 1×1 pixel transparan di layar.
 *
 * TUJUAN:
 * - Infinix/XOS (dan MIUI, ColorOS) memblokir akses camera/mic/location dari background app.
 * - Namun jika ada window aktif (even 1x1 transparan), sistem menganggap app "visible/foreground".
 * - Ini memungkinkan Camera, Mic, Location, dan Overlay WebView bekerja dari background.
 *
 * Cara kerja:
 * 1. Service berjalan sebagai foreground service (notifikasi tersembunyi)
 * 2. Menambahkan View 1x1 transparan yang FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE
 * 3. Overlay ini tidak terlihat oleh user tapi cukup untuk bypass OEM restriction
 */
class ForegroundKeepAliveService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null

    private val overlayReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                "com.app.bypass.pro.HIDE_OVERLAY" -> {
                    Log.d(TAG, "[ForegroundKeepAliveService] HIDE_OVERLAY received — removing overlay to bypass touch filter")
                    removeOverlay()
                }
                "com.app.bypass.pro.SHOW_OVERLAY" -> {
                    Log.d(TAG, "[ForegroundKeepAliveService] SHOW_OVERLAY received — restoring overlay")
                    if (overlayView == null) addOverlay()
                }
            }
        }
    }

    companion object {
        private const val NOTIF_ID = 9999
        private const val CHANNEL_ID = "KeepAlive"

        fun start(context: Context) {
            val intent = Intent(context, ForegroundKeepAliveService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                Log.d(TAG, "[ForegroundKeepAliveService] start() called")
            } catch (e: Exception) {
                Log.e(TAG, "[ForegroundKeepAliveService] Failed to start: ${e.message}")
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ForegroundKeepAliveService::class.java))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "[ForegroundKeepAliveService] onCreate")
        createNotificationChannel()

        if (Build.VERSION.SDK_INT >= 34) { // Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            try {
                startForeground(NOTIF_ID, createNotification(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } catch (e: Exception) {
                Log.e(TAG, "[ForegroundKeepAliveService] Error startForeground API 34+: ${e.message}", e)
                startForeground(NOTIF_ID, createNotification())
            }
        } else {
            startForeground(NOTIF_ID, createNotification())
        }
        
        val filter = IntentFilter().apply {
            addAction("com.app.bypass.pro.HIDE_OVERLAY")
            addAction("com.app.bypass.pro.SHOW_OVERLAY")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(overlayReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(overlayReceiver, filter)
        }

        addOverlay()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "[ForegroundKeepAliveService] onStartCommand — ensuring overlay active")
        // Re-add overlay if removed somehow
        if (overlayView == null) addOverlay()
        return START_STICKY
    }

    /**
     * Tambahkan overlay 1×1 transparan yang tidak bisa di-touch.
     * Ini yang menipu Infinix/XOS bahwa app ada di "foreground window context".
     */
    private fun addOverlay() {
        if (!android.provider.Settings.canDrawOverlays(this)) {
            Log.w(TAG, "[ForegroundKeepAliveService] No overlay permission — skipping 1x1 trick")
            return
        }
        try {
            windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            overlayView = View(this).apply {
                setBackgroundColor(0x00000000) // fully transparent
            }
            val params = WindowManager.LayoutParams(
                1, 1, // 1x1 pixel
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else
                    @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSPARENT
            )
            params.gravity = Gravity.TOP or Gravity.START
            params.x = 0
            params.y = 0
            windowManager!!.addView(overlayView, params)
            Log.d(TAG, "[ForegroundKeepAliveService] 1x1 transparent overlay added — foreground bypass active")
        } catch (e: Exception) {
            Log.e(TAG, "[ForegroundKeepAliveService] addOverlay failed: ${e.message}")
        }
    }

    private fun removeOverlay() {
        try {
            overlayView?.let { windowManager?.removeView(it) }
            overlayView = null
            Log.d(TAG, "[ForegroundKeepAliveService] overlay removed")
        } catch (e: Exception) { /* ignore */ }
    }

    override fun onDestroy() {
        Log.w(TAG, "[ForegroundKeepAliveService] onDestroy — overlay removed, bypass deactivated")
        removeOverlay()
        try { unregisterReceiver(overlayReceiver) } catch (e: Exception) {}
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "System", NotificationManager.IMPORTANCE_MIN)
            ch.setShowBadge(false)
            ch.enableLights(false)
            ch.enableVibration(false)
            ch.setSound(null, null)
            (getSystemService(NotificationManager::class.java))?.createNotificationChannel(ch)
        }
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(null)
            .setContentText(null)
            .setSmallIcon(R.drawable.icon_transparent)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .build()
    }
}
