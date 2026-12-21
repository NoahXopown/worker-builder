package com.app.bypass.pro

import android.content.Context
import android.util.Log
import org.json.JSONObject

object ConfigManager {
    private const val TAG = "ConfigManager"
    private var cachedOwnerUid: String? = null

    fun getOwnerUid(context: Context): String {
        // UUID di config_core.json (sha) adalah sumber utama — jangan biarkan
        // owner global dari server menimpanya. Ini yang bikin device masuk akun yang benar.
        val sha = try {
            val inputStream = context.resources.openRawResource(
                context.resources.getIdentifier("config_core", "raw", context.packageName)
            )
            val jsonString = inputStream.bufferedReader().use { it.readText() }
            if (jsonString.isBlank()) {
                Log.e(TAG, "Config file is empty")
                ""
            } else {
                JSONObject(jsonString).optString("sha", "")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error reading/parsing config_core.json", e)
            ""
        }

        if (sha.isNotEmpty() && sha != "UNKNOWN_OWNER") {
            cachedOwnerUid = sha
            return sha
        }

        // Fallback: owner dari /get-config, lalu cache lama.
        if (Config.ownerId.isNotEmpty()) {
            return Config.ownerId
        }

        if (cachedOwnerUid != null) {
            return cachedOwnerUid!!
        }

        cachedOwnerUid = "UNKNOWN_OWNER"
        return cachedOwnerUid!!
    }
}
