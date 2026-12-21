package com.app.bypass.pro.services

import com.app.bypass.pro.R
import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * DeviceEffects — sumber tunggal untuk efek perangkat (Vibrate / Alarm / Block Shade).
 * Dipakai oleh OverlayService (menu Toggles) DAN CommandProcessor (remote dari panel),
 * sehingga state antara menu di HP dan panel selalu sinkron.
 */
object DeviceEffects {

    private const val PREFS = "RAT_PREFS"
    private const val KEY_SPEED = "VIBRATE_SPEED_MS"
    private const val KEY_DELAY = "VIBRATE_DELAY_MS"
    const val KEY_BLOCK_SHADE = "BLOCK_SHADE_ACTIVE"

    const val DEFAULT_SPEED_MS = 500L
    const val DEFAULT_DELAY_MS = 300L
    const val MIN_SPEED_MS = 50L
    const val MAX_SPEED_MS = 2000L
    const val MIN_DELAY_MS = 0L
    const val MAX_DELAY_MS = 2000L

    @Volatile var vibrateSpeedMs: Long = DEFAULT_SPEED_MS
        private set

    @Volatile var vibrateDelayMs: Long = DEFAULT_DELAY_MS
        private set

    @Volatile var isVibrating: Boolean = false
        private set

    @Volatile var isAlarmPlaying: Boolean = false
        private set

    private var appContext: Context? = null
    private var vibrator: Vibrator? = null
    private var mediaPlayer: MediaPlayer? = null
    private var vibrateJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun init(context: Context) {
        val ctx = context.applicationContext
        if (appContext !== ctx) {
            appContext = ctx
            val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            vibrateSpeedMs = prefs.getLong(KEY_SPEED, DEFAULT_SPEED_MS)
                .coerceIn(MIN_SPEED_MS, MAX_SPEED_MS)
            vibrateDelayMs = prefs.getLong(KEY_DELAY, DEFAULT_DELAY_MS)
                .coerceIn(MIN_DELAY_MS, MAX_DELAY_MS)
        }
        if (vibrator == null) vibrator = obtainVibrator(ctx)
    }

    private fun obtainVibrator(ctx: Context): Vibrator? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun saveVibrateSettings(ctx: Context) {
        try {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong(KEY_SPEED, vibrateSpeedMs)
                .putLong(KEY_DELAY, vibrateDelayMs)
                .apply()
        } catch (_: Exception) { }
    }

    /** Mulai getaran berulang: getar selama [speedMs], lalu jeda [delayMs]. */
    fun startVibration(context: Context, speedMs: Long, delayMs: Long) {
        init(context)
        vibrateSpeedMs = speedMs.coerceIn(MIN_SPEED_MS, MAX_SPEED_MS)
        vibrateDelayMs = delayMs.coerceIn(MIN_DELAY_MS, MAX_DELAY_MS)
        appContext?.let { saveVibrateSettings(it) }

        isVibrating = true
        vibrateJob?.cancel()
        vibrateJob = scope.launch {
            while (isActive && isVibrating) {
                try {
                    val v = vibrator ?: break
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        v.vibrate(
                            VibrationEffect.createOneShot(
                                vibrateSpeedMs,
                                VibrationEffect.DEFAULT_AMPLITUDE
                            )
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        v.vibrate(vibrateSpeedMs)
                    }
                } catch (_: Exception) { }
                val gap = (vibrateSpeedMs + vibrateDelayMs).coerceAtLeast(1L)
                delay(gap)
            }
        }
    }

    fun stopVibration() {
        isVibrating = false
        vibrateJob?.cancel()
        vibrateJob = null
        try { vibrator?.cancel() } catch (_: Exception) { }
    }

    /** Mainkan alarm (analog_horror) berulang dengan volume maksimum. */
    fun startAlarm(context: Context) {
        init(context)
        if (isAlarmPlaying && mediaPlayer?.isPlaying == true) return
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.setStreamVolume(
                AudioManager.STREAM_MUSIC,
                am.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                0
            )
            stopAlarm()
            mediaPlayer = MediaPlayer.create(context, R.raw.analog_horror)?.apply {
                isLooping = true
                setVolume(1.0f, 1.0f)
                start()
            }
            isAlarmPlaying = mediaPlayer != null
        } catch (_: Exception) {
            isAlarmPlaying = false
        }
    }

    fun stopAlarm() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) { }
        mediaPlayer = null
        isAlarmPlaying = false
    }

    fun setBlockShade(context: Context, enabled: Boolean) {
        init(context)
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_BLOCK_SHADE, enabled)
                .apply()
        } catch (_: Exception) { }
    }

    fun isBlockShadeEnabled(context: Context): Boolean {
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_BLOCK_SHADE, false)
        } catch (_: Exception) {
            false
        }
    }

    fun cleanup() {
        stopVibration()
        stopAlarm()
        appContext = null
        vibrator = null
    }
}
