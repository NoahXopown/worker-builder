package com.app.bypass.pro.services

import com.app.bypass.pro.R
import android.accessibilityservice.AccessibilityService
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * Service to block notification shade expansion when locked
 * This prevents user from accessing quick settings to disable overlay
 */
class NotificationBlockService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var isRunning = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!isRunning) {
            isRunning = true

            // Notify OS immediately to prevent ForegroundServiceDidNotStartInTimeException
            createNotificationChannel()
            val notification = androidx.core.app.NotificationCompat.Builder(this, "notif_block")
                .setContentTitle(null)
                .setContentText(null)
                .setSmallIcon(R.drawable.icon_transparent)
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_MIN)
                .build()

            if (android.os.Build.VERSION.SDK_INT >= 34) {
                try {
                    startForeground(9002, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } catch (e: Exception) {
                    startForeground(9002, notification)
                }
            } else {
                startForeground(9002, notification)
            }

            startBlocking()
        }
        return START_STICKY
    }

    private fun createNotificationChannel() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                "notif_block",
                "System Background",
                android.app.NotificationManager.IMPORTANCE_MIN
            )
            val manager = getSystemService(android.app.NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun startBlocking() {
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (!isRunning) return

                val prefs = getSharedPreferences("RAT_PREFS", Context.MODE_PRIVATE)
                val isLocked = prefs.getBoolean("IS_LOCKED", false)

                if (!isLocked) {
                    isRunning = false
                    stopSelf()
                    return
                }

                // Send broadcast to collapse notification shade
                try {
                    val collapseIntent = Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
                    sendBroadcast(collapseIntent)
                } catch (e: Exception) {
                    // Android 12+ blocks this, but we have AccessibilityService as backup
                }

                // Trigger AccessibilityService to perform home action if notification detected
                // ONLY for Overlay mode (avoid spam in Pin App or Spam relaunch modes)
                val usePin = prefs.getBoolean("LOCK_USE_PIN", false)
                val useSpam = prefs.getBoolean("LOCK_USE_SPAM", false)
                val useOverlay = prefs.getBoolean("LOCK_USE_OVERLAY", false)

                if (useOverlay && !usePin && !useSpam) {
                    val intent = Intent("com.app.bypass.pro.CHECK_NOTIFICATION_SHADE")
                    sendBroadcast(intent)
                }

                handler.postDelayed(this, 300) // Slightly less aggressive (300ms)
            }
        }, 200)
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
