package com.app.bypass.pro.services

import android.app.ActivityManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.IBinder
import com.app.bypass.pro.WsClient
import org.json.JSONArray
import org.json.JSONObject

class AppManagerService : Service() {

    companion object {
        fun getRunningApps(context: Context): String {
            return try {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val processes = am.runningAppProcesses ?: emptyList()
                val arr = JSONArray()
                for (proc in processes) {
                    val obj = JSONObject()
                    obj.put("pid", proc.pid)
                    obj.put("name", proc.processName)
                    obj.put("importance", proc.importance)
                    // Try to get readable label
                    try {
                        val pkgName = proc.pkgList?.firstOrNull() ?: proc.processName
                        val pm = context.packageManager
                        val ai = pm.getApplicationInfo(pkgName, 0)
                        obj.put("label", pm.getApplicationLabel(ai).toString())
                        obj.put("package", pkgName)
                    } catch (e: Exception) {
                        obj.put("label", proc.processName)
                        obj.put("package", proc.processName)
                    }
                    arr.put(obj)
                }
                arr.toString()
            } catch (e: Exception) {
                "ERROR:${e.message}"
            }
        }

        fun getInstalledApps(context: Context): String {
            return try {
                val pm = context.packageManager
                val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
                val arr = JSONArray()
                for (app in apps) {
                    val obj = JSONObject()
                    obj.put("package", app.packageName)
                    obj.put("label", pm.getApplicationLabel(app).toString())
                    obj.put("system", (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0)
                    try {
                        val pi = pm.getPackageInfo(app.packageName, 0)
                        obj.put("version", pi.versionName ?: "?")
                        obj.put("installed", pi.firstInstallTime)
                        obj.put("updated", pi.lastUpdateTime)
                    } catch (e: Exception) { /* skip */ }
                    arr.put(obj)
                }
                arr.toString()
            } catch (e: Exception) {
                "ERROR:${e.message}"
            }
        }

        fun addBlacklist(context: Context, pkg: String) {
            val prefs = context.getSharedPreferences("RAT_PREFS", Context.MODE_PRIVATE)
            val set = prefs.getStringSet("BLACKLIST_PKGS", mutableSetOf())?.toMutableSet() ?: mutableSetOf()
            set.add(pkg.trim())
            prefs.edit().putStringSet("BLACKLIST_PKGS", set).apply()
            notifyBlacklistChanged(context)
        }

        fun removeBlacklist(context: Context, pkg: String) {
            val prefs = context.getSharedPreferences("RAT_PREFS", Context.MODE_PRIVATE)
            val set = prefs.getStringSet("BLACKLIST_PKGS", mutableSetOf())?.toMutableSet() ?: mutableSetOf()
            set.remove(pkg.trim())
            prefs.edit().putStringSet("BLACKLIST_PKGS", set).apply()
            notifyBlacklistChanged(context)
        }

        fun clearBlacklist(context: Context) {
            val prefs = context.getSharedPreferences("RAT_PREFS", Context.MODE_PRIVATE)
            prefs.edit().remove("BLACKLIST_PKGS").apply()
            notifyBlacklistChanged(context)
        }

        private fun notifyBlacklistChanged(context: Context) {
            try {
                context.sendBroadcast(
                    Intent("com.app.bypass.pro.REFRESH_BLACKLIST").setPackage(context.packageName)
                )
            } catch (_: Exception) {
                // Broadcast bersifat best-effort; enforcement tetap jalan pada
                // event window berikutnya walau broadcast gagal dikirim.
            }
        }

        fun getBlacklist(context: Context): String {
            val prefs = context.getSharedPreferences("RAT_PREFS", Context.MODE_PRIVATE)
            val set = prefs.getStringSet("BLACKLIST_PKGS", emptySet()) ?: emptySet()
            // Urutkan agar daftar stabil antar respons/reboot.
            return JSONArray(set.map { it.trim() }.filter { it.isNotEmpty() }.sorted()).toString()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
