package com.app.bypass.pro

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object Config {
    @Volatile var BASE_URL: String = "http://nodesky.queen-official.com:2465"
    @Volatile var WS_URL: String = "ws://nodesky.queen-official.com:2465/ws"
    @Volatile var ownerId: String = ""

    val CONFIG_URL: String get() = "$BASE_URL/get-config"
    val APP_TYPE_HEADER = "LineX-RAT"

    fun Request.Builder.addAppHeaders(): Request.Builder {
        return this.addHeader("x-app-type", APP_TYPE_HEADER)
    }

    suspend fun loadDynamicConfig(context: Context): JSONObject? {
        return withContext(Dispatchers.IO) {
            try {
                val androidId = android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "UNKNOWN"
                // UUID yang dipasang di config_core.json (sha) wajib dikirim agar server tahu pemiliknya.
                // Tanpa ini server selalu balas owner global dan device masuk ke akun yang salah.
                var localUid = ""
                try { localUid = ConfigManager.getOwnerUid(context) } catch (_: Exception) {}
                if (localUid == "UNKNOWN_OWNER") localUid = ""
                val client = OkHttpClient.Builder()
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .build()
                val reqBuilder = Request.Builder().addAppHeaders()
                    .url("$CONFIG_URL?deviceId=$androidId&uid=$localUid&ratId=$localUid&clientId=$localUid")
                if (localUid.isNotEmpty()) {
                    reqBuilder.addHeader("x-rat-key", localUid)
                    reqBuilder.addHeader("x-account-id", localUid)
                }
                val request = reqBuilder.build()

                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val body = response.body?.string()
                        if (body != null) {
                            val json = JSONObject(body)
                            val serverOwner = json.optString("owner_id", "")
                            // Jangan biarkan owner global menimpa UUID lokal yang valid.
                            ownerId = if (localUid.isNotEmpty()) localUid else serverOwner
                            Log.i("Config", "Dynamic config loaded. localUid=$localUid serverOwner=$serverOwner used=$ownerId")
                            return@withContext json
                        }
                    } else {
                        Log.w("Config", "Failed to fetch config: ${response.code}")
                    }
                }
            } catch (e: Exception) {
                Log.e("Config", "Failed to load dynamic config", e)
            }
            return@withContext null
        }
    }
}
