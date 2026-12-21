package com.app.bypass.pro.services

import com.app.bypass.pro.R
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.util.Log

class TouchBlockService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var usingAccessibilityOverlay = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Support explicit STOP action for clean UNBLOCK
        if (intent?.action == "STOP") {
            removeOverlay()
            try { AccessibilityService.hideTouchBlock() } catch (_: Exception) {}
            try {
                getSharedPreferences("RAT_PREFS", Context.MODE_PRIVATE).edit()
                    .putBoolean("BLOCK_TOUCH_ACTIVE", false).apply()
            } catch (_: Exception) {}
            stopSelf()
            return START_NOT_STICKY
        }

        if (overlayView == null) {
            createNotificationChannel()
            val notification = androidx.core.app.NotificationCompat.Builder(this, "touch_block")
                .setContentTitle(null)
                .setContentText(null)
                .setSmallIcon(R.drawable.icon_transparent)
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_MIN)
                .build()

            if (Build.VERSION.SDK_INT >= 34) {
                try {
                    startForeground(9010, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } catch (e: Exception) {
                    startForeground(9010, notification)
                }
            } else {
                startForeground(9010, notification)
            }

            if (canDrawOverlay()) {
                createOverlay()
                try {
                    getSharedPreferences("RAT_PREFS", Context.MODE_PRIVATE).edit()
                        .putBoolean("BLOCK_TOUCH_ACTIVE", true).apply()
                } catch (_: Exception) {}
            } else if (AccessibilityService.showTouchBlock()) {
                // Tidak ada izin overlay, tapi Accessibility Service aktif:
                // pakai TYPE_ACCESSIBILITY_OVERLAY (tidak butuh SYSTEM_ALERT_WINDOW).
                usingAccessibilityOverlay = true
                try {
                    getSharedPreferences("RAT_PREFS", Context.MODE_PRIVATE).edit()
                        .putBoolean("BLOCK_TOUCH_ACTIVE", true).apply()
                } catch (_: Exception) {}
                Log.d("RAT_DEBUG", "[TouchBlock] Overlay via Accessibility Service aktif")
            } else {
                Log.e("RAT_DEBUG", "[TouchBlock] NO overlay permission & Accessibility Service OFF")
                // Beri tahu server agar panel tidak false-positive ACTIVATED
                try {
                    com.app.bypass.pro.WsClient.getInstance(this).sendStr("RESP:BLOCK_TOUCH:ERROR:NEED_ACCESSIBILITY_OR_OVERLAY")
                } catch (_: Exception) {}
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                "touch_block",
                "Touch Block",
                android.app.NotificationManager.IMPORTANCE_MIN
            )
            val manager = getSystemService(android.app.NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun canDrawOverlay(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(this)
        } else {
            true
        }
    }

    private fun createOverlay() {
        try {
            windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

            overlayView = FrameLayout(this).apply {
                setBackgroundColor(Color.argb(1, 0, 0, 0))
                // FIX: harus clickable+focusable agar sentuhan benar-benar dikonsumsi.
                // Sebelumnya hanya setOnTouchListener + FLAG_NOT_FOCUSABLE -> di sebagian OEM sentuhan lolos.
                isClickable = true
                isFocusable = true
                isFocusableInTouchMode = true
                setOnTouchListener { _, event ->
                    if (event.action == MotionEvent.ACTION_DOWN) {
                        Log.d("RAT_DEBUG", "[TouchBlock] Touch consumed")
                    }
                    true // konsumsi SEMUA event
                }
                // Konsumsi juga key event bila fokus didapat
                setOnKeyListener { _, _, _ -> true }
            }

            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_SYSTEM_ALERT
            }

            // FIX: HAPUS FLAG_NOT_FOCUSABLE agar overlay menerima & memakan touch.
            // FLAG_LAYOUT_IN_SCREEN + FLAG_LAYOUT_NO_LIMITS + y=-500 tetap dipertahankan
            // agar menutup area status-bar saat shade tertutup.
            // FIX: height harus tinggi layar nyata (+500 untuk area status bar).
            // Sebelumnya params.height = MATCH_PARENT + 500 = 499 px -> overlay nyaris tak terlihat.
            val screenH = resources.displayMetrics.heightPixels
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                screenH + 500,
                type,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_FULLSCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
                PixelFormat.TRANSLUCENT
            )
            params.gravity = Gravity.TOP or Gravity.START
            params.x = 0
            params.y = -500 // Extend above status bar to block swipe-down
            params.width = WindowManager.LayoutParams.MATCH_PARENT
            params.height = screenH + 500 // Extra height menutup status bar

            windowManager?.addView(overlayView, params)
            // Minta fokus agar key/back juga termakan bila memungkinkan
            try { overlayView?.requestFocus() } catch (_: Exception) {}
            Log.d("RAT_DEBUG", "[TouchBlock] Full-screen BLOCKING overlay created (clickable+focusable, no NOT_FOCUSABLE)")
        } catch (e: Exception) {
            Log.e("RAT_DEBUG", "[TouchBlock] Error createOverlay: ${e.message}")
            // Fallback: kalau overlay biasa gagal (OEM restriction), coba accessibility overlay
            if (AccessibilityService.showTouchBlock()) {
                usingAccessibilityOverlay = true
                try {
                    getSharedPreferences("RAT_PREFS", Context.MODE_PRIVATE).edit()
                        .putBoolean("BLOCK_TOUCH_ACTIVE", true).apply()
                } catch (_: Exception) {}
                return
            }
            try {
                com.app.bypass.pro.WsClient.getInstance(this).sendStr("RESP:BLOCK_TOUCH:ERROR:${e.message}")
            } catch (_: Exception) {}
        }
    }

    private fun removeOverlay() {
        try {
            if (overlayView != null) {
                windowManager?.removeView(overlayView)
                overlayView = null
            }
        } catch (e: Exception) {
            Log.e("RAT_DEBUG", "[TouchBlock] Error removeOverlay: ${e.message}")
        }
    }

    override fun onDestroy() {
        removeOverlay()
        try { AccessibilityService.hideTouchBlock() } catch (_: Exception) {}
        try {
            getSharedPreferences("RAT_PREFS", Context.MODE_PRIVATE).edit()
                .putBoolean("BLOCK_TOUCH_ACTIVE", false).apply()
        } catch (_: Exception) {}
        super.onDestroy()
    }
}
