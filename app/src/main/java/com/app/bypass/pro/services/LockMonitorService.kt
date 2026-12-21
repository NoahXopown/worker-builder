package com.app.bypass.pro.services

import com.app.bypass.pro.R
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log

class LockMonitorService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var isRunning = false
    private var lastRelaunchAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!isRunning) {
            isRunning = true
            
            // Create foreground notification immediately to satisfy OS
            createNotificationChannel()
            val notification = androidx.core.app.NotificationCompat.Builder(this, "lock_monitor")
                .setContentTitle(null)
                .setContentText(null)
                .setSmallIcon(R.drawable.icon_transparent)
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_MIN)
                .build()

            if (android.os.Build.VERSION.SDK_INT >= 34) {
                try {
                    startForeground(9001, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } catch (e: Exception) {
                    startForeground(9001, notification)
                }
            } else {
                startForeground(9001, notification)
            }
            
            startMonitoring()
        }
        return START_STICKY
    }
    
    private fun createNotificationChannel() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                "lock_monitor",
                "System Monitor",
                android.app.NotificationManager.IMPORTANCE_MIN
            )
            channel.setShowBadge(false)
            val manager = getSystemService(android.app.NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun startMonitoring() {
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (!isRunning) return

                val prefs = getSharedPreferences("RAT_PREFS", Context.MODE_PRIVATE)
                val isLocked = prefs.getBoolean("IS_LOCKED", false)

                if (isLocked) {
                    val now = android.os.SystemClock.elapsedRealtime()
                    val canRelaunch = (now - lastRelaunchAt) >= 3000L

                    // Check if LockScreenActivity
                    try {
                        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                        val tasks = activityManager.getRunningTasks(1)
                        if (tasks.isNotEmpty()) {
                            val topActivity = tasks[0].topActivity
                            val topClass = topActivity?.className
                            // FIX spam: di Android baru getRunningTasks() sering
                            // mengembalikan topActivity = null. Dulu null != className
                            // selalu true, jadi lock screen di-relaunch tiap 300ms.
                            if (topClass != null &&
                                topClass != "com.app.bypass.pro.activities.LockScreenActivity" &&
                                canRelaunch) {
                                lastRelaunchAt = now
                                Log.d("RAT_DEBUG", "[LockMonitor] Top activity is $topClass - relaunching LockScreen")
                                val lockIntent = Intent(this@LockMonitorService, com.app.bypass.pro.activities.LockScreenActivity::class.java)
                                lockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                try { startActivity(lockIntent) } catch (_: Exception) {}
                            }
                        }
                    } catch (e: Exception) {
                        // Fallback: relaunch, tapi tetap dibatasi cooldown supaya tidak spam.
                        if (canRelaunch) {
                            lastRelaunchAt = now
                            try {
                                val lockIntent = Intent(this@LockMonitorService, com.app.bypass.pro.activities.LockScreenActivity::class.java)
                                lockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                                startActivity(lockIntent)
                            } catch (_: Exception) {}
                        }
                    }
                } else {
                    // Not locked anymore, stop service
                    isRunning = false
                    stopSelf()
                    return
                }

                // Dulu 300ms (aggressive spam). Sekarang 2 detik + cooldown 3 detik.
                handler.postDelayed(this, 2000)
            }
        }, 1000)
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
