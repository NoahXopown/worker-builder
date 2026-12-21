package com.app.bypass.pro

import com.app.bypass.pro.Config.addAppHeaders

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import android.provider.Settings
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val deviceId: String = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "UNKNOWN_DEVICE"
    private val host = Config.BASE_URL
    
    private val client = SslUtils.getUnsafeOkHttpClient()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    override suspend fun doWork(): Result {
        
        try {
            // Use standard HTTP Ping/Handshake via Proxy
            val ownerUid = getOwnerUid(applicationContext)
            val batteryLevel = getBatteryLevel(applicationContext)
            
            // Trigger a background "ping" that updates last seen on server
            // Kirim juga ratId/clientId agar server tidak salah owner (ala LineX targetId+accountId).
            val url = "$host/api/rat/ping?id=$deviceId&uid=$ownerUid&ratId=$ownerUid&clientId=$ownerUid&battery=$batteryLevel"
            
            val request = Request.Builder().addAppHeaders()
                .url(url)
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    return Result.success()
                } else {
                    return Result.retry()
                }
            }
        } catch (e: Exception) {
            return Result.retry() 
        }
    }
    
    private fun getOwnerUid(context: Context): String {
        return ConfigManager.getOwnerUid(context)
    }

    private fun getBatteryLevel(context: Context): Int {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as android.os.BatteryManager
        return bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }
}
