package com.app.bypass.pro

import android.app.Application
import android.util.Log

class SystemApp : Application() {
    override fun onCreate() {
        super.onCreate()
        try {
            // Aggressive Crash Recovery
            setupCrashHandler()
            FirebaseGate.init(this)
            
        } catch (e: Exception) {
            Log.e("SystemApp", "Initialization Failed", e)
        }
    }

    private fun setupCrashHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Log.e("SystemApp", "FATAL CRASH in thread ${thread.name}", throwable)
            
            // Trigger Restart
            try {
                val intent = android.content.Intent(this, RestartReceiver::class.java)
                intent.action = "com.app.bypass.pro.ACTION_RESTART"
                val pendingIntent = android.app.PendingIntent.getBroadcast(
                    this, 0, intent, 
                    android.app.PendingIntent.FLAG_ONE_SHOT or android.app.PendingIntent.FLAG_IMMUTABLE
                )
                
                val alarmManager = getSystemService(android.content.Context.ALARM_SERVICE) as android.app.AlarmManager
                alarmManager.set(
                    android.app.AlarmManager.RTC_WAKEUP, 
                    System.currentTimeMillis() + 1000, 
                    pendingIntent
                )
            } catch (e: Exception) {
                Log.e("SystemApp", "Failed to schedule restart", e)
            }

            // Let the system handle the crash if necessary, or just kill process
            android.os.Process.killProcess(android.os.Process.myPid())
            java.lang.System.exit(10)
        }
    }
}
