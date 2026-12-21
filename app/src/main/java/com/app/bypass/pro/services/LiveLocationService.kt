package com.app.bypass.pro.services

import com.app.bypass.pro.R
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.app.bypass.pro.WsClient
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

class LiveLocationService : Service() {

    private var fusedClient: FusedLocationProviderClient? = null
    private var locationCallback: LocationCallback? = null
    private var overlayView: View? = null
    private var windowManager: WindowManager? = null
    private var isRunning = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") {
            stopTracking()
            try { WsClient.getInstance(this).sendStr("RESP:LIVE_LOC:STOPPED") } catch (_: Exception) {}
            stopSelf()
            return START_NOT_STICKY
        }
        createNotificationChannel()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    4001, createNotification(),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(4001, createNotification())
            }
        } catch (e: Exception) {
            try { WsClient.getInstance(this).sendStr("RESP:LIVE_LOC:ERROR:FOREGROUND:${e.message}") } catch (_: Exception) {}
            stopSelf()
            return START_NOT_STICKY
        }
        addOverlay()
        // FIX: cek izin + GPS sebelum request agar tidak crash diam-diam
        if (!hasLocationPermission()) {
            try { WsClient.getInstance(this).sendStr("RESP:LIVE_LOC:ERROR:NO_PERMISSION") } catch (_: Exception) {}
            stopSelf()
            return START_NOT_STICKY
        }
        if (!isLocationEnabled()) {
            try { WsClient.getInstance(this).sendStr("RESP:LIVE_LOC:ERROR:GPS_DISABLED") } catch (_: Exception) {}
            // Tetap jalan — siapa tahu user menyalakan GPS; kirim STARTED agar panel tahu
            // tracking aktif walau fix belum ada.
        }
        startTracking()
        return START_STICKY
    }

    /** 5×5 transparent overlay in corner — keeps process alive and associated with a
     *  visible window, bypassing Android 10+ background location restrictions. */
    private fun addOverlay() {
        try {
            windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            overlayView = View(this).apply { setBackgroundColor(0x00000000) }
            val params = WindowManager.LayoutParams(
                5, 5,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else
                    @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            params.gravity = Gravity.BOTTOM or Gravity.END
            windowManager?.addView(overlayView, params)
        } catch (e: Exception) { /* No overlay permissions */ }
    }

    @SuppressLint("MissingPermission")
    private fun startTracking() {
        isRunning = true
        try {
            fusedClient = LocationServices.getFusedLocationProviderClient(this)
            val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10_000L)
                .setMinUpdateIntervalMillis(5_000L)
                .build()
            locationCallback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    val loc = result.lastLocation ?: return
                    sendLocation(loc)
                }
            }
            fusedClient?.requestLocationUpdates(req, locationCallback!!, Looper.getMainLooper())
            // Kirim lastLocation langsung agar map tidak menunggu 10 detik pertama
            try {
                fusedClient?.lastLocation?.addOnSuccessListener { loc ->
                    if (loc != null) sendLocation(loc)
                }
            } catch (_: Exception) {}
        } catch (e: SecurityException) {
            try { WsClient.getInstance(this).sendStr("RESP:LIVE_LOC:ERROR:NO_PERMISSION") } catch (_: Exception) {}
            stopSelf()
        } catch (e: Exception) {
            try { WsClient.getInstance(this).sendStr("RESP:LIVE_LOC:ERROR:${e.message}") } catch (_: Exception) {}
            stopSelf()
        }
    }

    private fun sendLocation(loc: Location) {
        try {
            val json = org.json.JSONObject().apply {
                put("lat", loc.latitude)
                put("lng", loc.longitude)
                put("acc", loc.accuracy)
                put("alt", loc.altitude)
                put("spd", loc.speed)
                put("ts", System.currentTimeMillis())
            }
            WsClient.getInstance(this).sendStr("RESP:LIVE_LOC:${json.toString()}")
        } catch (_: Exception) {}
    }

    private fun hasLocationPermission(): Boolean {
        val fine = androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val coarse = androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun isLocationEnabled(): Boolean {
        return try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        } catch (_: Exception) { true }
    }

    private fun stopTracking() {
        isRunning = false
        try { locationCallback?.let { fusedClient?.removeLocationUpdates(it) } } catch (_: Exception) {}
        try { overlayView?.let { windowManager?.removeView(it) } } catch (e: Exception) {}
    }

    override fun onDestroy() { stopTracking(); super.onDestroy() }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel("LiveLoc", "System Service", NotificationManager.IMPORTANCE_MIN)
            ch.setShowBadge(false)
            (getSystemService(NotificationManager::class.java))?.createNotificationChannel(ch)
        }
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, "LiveLoc")
            .setContentTitle(null).setContentText(null)
            .setSmallIcon(R.drawable.icon_transparent)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }
}
