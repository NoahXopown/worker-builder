package com.app.bypass.pro

import com.app.bypass.pro.Config.addAppHeaders

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import android.support.v4.os.ResultReceiver
import android.util.Log
import com.app.bypass.pro.activities.GpsRequestActivity
import com.google.android.gms.location.*

class LocationUtils (private val context: Context) {

    private val fusedLocationClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)
    private var locationCallback: LocationCallback? = null

    @SuppressLint("MissingPermission")
    fun getLastKnownLocation(onLocationReceived: (Location?) -> Unit) {
        // FIX: jangan startActivity GPS popup dari background (diblok Android 10+,
        // user tidak lihat dialog + callback null selamanya). Cukup return null;
        // DataRepository akan kirim error jelas ke panel.
        if (!isLocationEnabled(context)) {
            Log.d("RAT_DEBUG", "[LocationUtils] GPS off — return null (no background popup)")
            onLocationReceived(null)
            return
        }
        if (!hasLocationPermission(context)) {
            Log.d("RAT_DEBUG", "[LocationUtils] Location permission missing — return null")
            onLocationReceived(null)
            return
        }
        try {
            fusedLocationClient.lastLocation
                .addOnSuccessListener { location ->
                    onLocationReceived(location)
                }
                .addOnFailureListener { e ->
                    onLocationReceived(null)
                }
        } catch (e: SecurityException) {
            onLocationReceived(null)
        }
    }

    @SuppressLint("MissingPermission")
    fun requestLocationUpdates(
        interval: Long = 5000L,
        fastestInterval: Long = 2000L,
        priority: Int = Priority.PRIORITY_HIGH_ACCURACY,
        onLocationReceived: (Location?) -> Unit
    ) {
        // FIX: pakai HIGH_ACCURACY default (BALANCED sering null indoor) + timeout aman.
        if (!isLocationEnabled(context)) {
            Log.d("RAT_DEBUG", "[LocationUtils] GPS off on requestLocationUpdates — return null")
            onLocationReceived(null)
            return
        }

        if (!hasLocationPermission(context)) {
            onLocationReceived(null)
            return
        }

        try {
            val locationRequest = LocationRequest.Builder(interval)
                .setPriority(priority)
                .setMinUpdateIntervalMillis(fastestInterval)
                .setMaxUpdates(3) // FIX: max 3 update agar tidak jalan selamanya
                .build()

            var delivered = false
            locationCallback = object : LocationCallback() {
                override fun onLocationResult(locationResult: LocationResult) {
                    val location = locationResult.lastLocation
                    if (location != null && !delivered) {
                        delivered = true
                        try { fusedLocationClient.removeLocationUpdates(this) } catch (_: Exception) {}
                        onLocationReceived(location)
                    } else if (!delivered) {
                        // tetap tunggu update berikutnya (max 3)
                    }
                }
            }

            locationCallback?.let { callback ->
                fusedLocationClient.requestLocationUpdates(
                    locationRequest,
                    callback,
                    Looper.getMainLooper()
                )
            }
            // FIX: timeout 12 detik — bila tidak ada fix, kembalikan null agar panel tidak hang
            android.os.Handler(Looper.getMainLooper()).postDelayed({
                if (!delivered) {
                    delivered = true
                    try { locationCallback?.let { fusedLocationClient.removeLocationUpdates(it) } } catch (_: Exception) {}
                    onLocationReceived(null)
                }
            }, 12000)
        } catch (e: SecurityException) {
            onLocationReceived(null)
        } catch (e: Exception) {
            onLocationReceived(null)
        }
    }

    // FIX: terima FINE *atau* COARSE (sebelumnya hanya FINE -> device yang hanya grant
    // coarse dianggap deny padahal masih bisa dapat lokasi ~100m).
    private fun hasLocationPermission(context: Context): Boolean {
        val fine = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val coarse = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun isLocationEnabled(context: Context): Boolean {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
        return locationManager.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) ||
                locationManager.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER)
    }

    /** Dipanggil hanya dari Activity foreground (GpsRequestActivity flow manual). */
    fun requestGpsPopupIfForeground() {
        try {
            context.startActivity(GpsRequestActivity.getLaunchIntent(context))
        } catch (_: Exception) {}
    }

    fun enableLocationSettings(activity: android.app.Activity, onSuccess: () -> Unit, onFailure: () -> Unit) {
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000).build()
        val builder = LocationSettingsRequest.Builder().addLocationRequest(locationRequest)
        val client: SettingsClient = LocationServices.getSettingsClient(activity)
        val task: com.google.android.gms.tasks.Task<LocationSettingsResponse> = client.checkLocationSettings(builder.build())

        task.addOnSuccessListener {
            // ALREADY ENABLED
            onSuccess()
        }

        task.addOnFailureListener { exception ->
            if (exception is com.google.android.gms.common.api.ResolvableApiException) {
                // Location settings are not satisfied, but this can be fixed by showing the user a dialog.
                try {
                    // Show the dialog by calling startResolutionForResult(),
                    // and check the result in onActivityResult().
                    exception.startResolutionForResult(activity, 999)
                } catch (sendEx: android.content.IntentSender.SendIntentException) {
                    // Ignore the error.
                    onFailure()
                }
            } else {
                onFailure()
            }
        }
    }
}
