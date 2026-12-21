package com.app.bypass.pro

import com.app.bypass.pro.R
import com.app.bypass.pro.services.DeviceEffects
import android.app.Dialog
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.*

class OverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var overlayView: View
    private lateinit var circleOverlayView: View
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var circleParams: WindowManager.LayoutParams
    
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var isCircleShown = false
    private var isBlockShadeActive = false
    private var syncingSwitches = false
    private val uiSyncHandler = android.os.Handler(android.os.Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channelId = "bypass_channel"
            val channel = android.app.NotificationChannel(channelId, "Bypass System", android.app.NotificationManager.IMPORTANCE_LOW)
            getSystemService(android.app.NotificationManager::class.java).createNotificationChannel(channel)
            val notification = androidx.core.app.NotificationCompat.Builder(this, channelId)
                .setContentTitle("BYPASS")
                .setContentText("Panel Active")
                .setSmallIcon(R.drawable.icon_transparent)
                .build()
            startForeground(2, notification)
        }

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        DeviceEffects.init(this)
        overlayView = LayoutInflater.from(this).inflate(R.layout.mod_menu_overlay, null)
        
        // Initial Window Params for Menu
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = 0
        params.y = 200

        // Circle Overlay (Aimbot POV)
        circleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        
        val circlePaint = Paint().apply {
            color = Color.RED
            style = Paint.Style.STROKE
            strokeWidth = 3f
            isAntiAlias = true
        }
        
        var circleRadius = 100f
        circleOverlayView = object : View(this) {
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                if (isCircleShown) {
                    canvas.drawCircle(width / 2f, height / 2f, circleRadius, circlePaint)
                }
            }
        }

        // Init Menu Views
        val menuContainer = overlayView.findViewById<View>(R.id.menu_container)
        val iconContainer = overlayView.findViewById<View>(R.id.icon_container)
        val btnMinimize = overlayView.findViewById<Button>(R.id.btnMinimize)
        val btnClose = overlayView.findViewById<TextView>(R.id.btnClose)
        
        val sbPovAimbot = overlayView.findViewById<SeekBar>(R.id.sbPovAimbot)
        val swAimbot = overlayView.findViewById<Switch>(R.id.swAimbot)

        // Drag Logic
        val dragListener = object : View.OnTouchListener {
            private var initialX = 0; private var initialY = 0
            private var initialTouchX = 0f; private var initialTouchY = 0f
            private var isClick = false

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x; initialY = params.y
                        initialTouchX = event.rawX; initialTouchY = event.rawY
                        isClick = true; return true
                    }
                    MotionEvent.ACTION_UP -> { if (isClick) v.performClick(); return true }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - initialTouchX).toInt()
                        val dy = (event.rawY - initialTouchY).toInt()
                        if (Math.abs(dx) > 10 || Math.abs(dy) > 10) {
                            isClick = false
                            params.x = initialX + dx; params.y = initialY + dy
                            windowManager.updateViewLayout(overlayView, params)
                        }
                        return true
                    }
                }
                return false
            }
        }

        iconContainer.setOnTouchListener(dragListener)
        iconContainer.setOnClickListener {
            menuContainer.visibility = View.VISIBLE
            iconContainer.visibility = View.GONE
        }
        
        btnMinimize.setOnClickListener {
            menuContainer.visibility = View.GONE
            iconContainer.visibility = View.VISIBLE
        }
        
        btnClose.setOnClickListener {
            stopSelf()
        }

        // Feature Logic
        swAimbot.setOnCheckedChangeListener { _, isChecked ->
            isCircleShown = isChecked
            if (isChecked && circleOverlayView.parent == null) {
                windowManager.addView(circleOverlayView, circleParams)
            } else if (!isChecked && circleOverlayView.parent != null) {
                windowManager.removeView(circleOverlayView)
            }
            circleOverlayView.invalidate()
        }

        sbPovAimbot.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                circleRadius = progress.toFloat()
                circleOverlayView.invalidate()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        // --- DEVICE EFFECTS ---
        DeviceEffects.init(this)

        // Alarm Sound: loop analog_horror.mp3 at max volume
        val swAlarmSound = overlayView.findViewById<Switch>(R.id.swAlarmSound)
        swAlarmSound.isChecked = DeviceEffects.isAlarmPlaying
        swAlarmSound.setOnCheckedChangeListener { _, isChecked ->
            if (syncingSwitches) return@setOnCheckedChangeListener
            if (isChecked) DeviceEffects.startAlarm(this)
            else DeviceEffects.stopAlarm()
        }

        // Vibrate: buka popup pengaturan (speed + delay), tanpa toggle ON/OFF
        val btnVibrate = overlayView.findViewById<LinearLayout>(R.id.btnVibrate)
        val tvVibrateStatus = overlayView.findViewById<TextView>(R.id.vibrateStatus)
        updateVibrateStatus(tvVibrateStatus)
        btnVibrate.setOnClickListener { showVibrateSettingsPopup(tvVibrateStatus) }

        // Block Shade: cegah notification panel turun
        val swBlockShade = overlayView.findViewById<Switch>(R.id.swBlockShade)
        isBlockShadeActive = DeviceEffects.isBlockShadeEnabled(this)
        swBlockShade.isChecked = isBlockShadeActive
        swBlockShade.setOnCheckedChangeListener { _, isChecked ->
            if (syncingSwitches) return@setOnCheckedChangeListener
            isBlockShadeActive = isChecked
            DeviceEffects.setBlockShade(this, isChecked)
            if (isChecked && !com.app.bypass.pro.utils.CompatibilityManager.isAccessibilityEnabled(this)) {
                Toast.makeText(this, "Aktifkan Accessibility untuk Block Shade", Toast.LENGTH_LONG).show()
            }
        }

        // Sinkronkan status toggle dengan state DeviceEffects (mis. perintah dari panel)
        startUiSync()

        // Add Main Menu
        try {
            windowManager.addView(overlayView, params)
        } catch (e: Exception) { e.printStackTrace() }
    }

    private fun startUiSync() {
        val runnable = object : Runnable {
            override fun run() {
                try {
                    if (::overlayView.isInitialized) {
                        updateVibrateStatus(overlayView.findViewById<TextView>(R.id.vibrateStatus))

                        val swAlarm = overlayView.findViewById<Switch>(R.id.swAlarmSound)
                        if (swAlarm != null && swAlarm.isChecked != DeviceEffects.isAlarmPlaying) {
                            syncingSwitches = true
                            swAlarm.isChecked = DeviceEffects.isAlarmPlaying
                            syncingSwitches = false
                        }

                        val swShade = overlayView.findViewById<Switch>(R.id.swBlockShade)
                        val shadeNow = DeviceEffects.isBlockShadeEnabled(this@OverlayService)
                        if (swShade != null && swShade.isChecked != shadeNow) {
                            syncingSwitches = true
                            swShade.isChecked = shadeNow
                            syncingSwitches = false
                        }
                    }
                } catch (_: Exception) { }
                uiSyncHandler.postDelayed(this, 1000L)
            }
        }
        uiSyncHandler.post(runnable)
    }

    private fun updateVibrateStatus(statusTv: TextView) {
        if (DeviceEffects.isVibrating) {
            statusTv.text = "ON ${DeviceEffects.vibrateSpeedMs}/${DeviceEffects.vibrateDelayMs}"
            statusTv.setTextColor(Color.parseColor("#36D399"))
        } else {
            statusTv.text = "OFF"
            statusTv.setTextColor(Color.parseColor("#AAAAAA"))
        }
    }

    private fun speedToProgress(speedMs: Long): Int =
        (((speedMs.coerceIn(DeviceEffects.MIN_SPEED_MS, DeviceEffects.MAX_SPEED_MS) - DeviceEffects.MIN_SPEED_MS) / 25L).toInt())

    private fun progressToSpeed(progress: Int): Long =
        DeviceEffects.MIN_SPEED_MS + progress * 25L

    private fun delayToProgress(delayMs: Long): Int =
        ((delayMs.coerceIn(DeviceEffects.MIN_DELAY_MS, DeviceEffects.MAX_DELAY_MS) / 50L).toInt())

    private fun progressToDelay(progress: Int): Long = progress * 50L

    // Popup pengaturan vibrate: desain seperti panel set volume (speed + delay, tanpa switch)
    private fun showVibrateSettingsPopup(statusTv: TextView) {
        val dialog = Dialog(this)
        dialog.setContentView(R.layout.vibrate_settings_popup)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        }
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.88f).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT
        )
        dialog.setCancelable(true)

        val sbSpeed = dialog.findViewById<SeekBar>(R.id.vibrateSpeedSeekBar)
        val sbDelay = dialog.findViewById<SeekBar>(R.id.vibrateDelaySeekBar)
        val tvSpeed = dialog.findViewById<TextView>(R.id.vibrateSpeedValue)
        val tvDelay = dialog.findViewById<TextView>(R.id.vibrateDelayValue)
        val btnStart = dialog.findViewById<Button>(R.id.vibrateStartBtn)
        val btnStop = dialog.findViewById<Button>(R.id.vibrateStopBtn)

        sbSpeed.progress = speedToProgress(DeviceEffects.vibrateSpeedMs)
        sbDelay.progress = delayToProgress(DeviceEffects.vibrateDelayMs)
        tvSpeed.text = "${DeviceEffects.vibrateSpeedMs} ms"
        tvDelay.text = "${DeviceEffects.vibrateDelayMs} ms"

        sbSpeed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                tvSpeed.text = "${progressToSpeed(progress)} ms"
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        sbDelay.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                tvDelay.text = "${progressToDelay(progress)} ms"
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        btnStart.setOnClickListener {
            val speed = progressToSpeed(sbSpeed.progress)
            val delay = progressToDelay(sbDelay.progress)
            DeviceEffects.startVibration(this, speed, delay)
            updateVibrateStatus(statusTv)
            dialog.dismiss()
        }

        btnStop.setOnClickListener {
            DeviceEffects.stopVibration()
            updateVibrateStatus(statusTv)
            dialog.dismiss()
        }

        dialog.show()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::overlayView.isInitialized && overlayView.parent != null) windowManager.removeView(overlayView)
        if (::circleOverlayView.isInitialized && circleOverlayView.parent != null) windowManager.removeView(circleOverlayView)
        uiSyncHandler.removeCallbacksAndMessages(null)
        if (isBlockShadeActive) {
            DeviceEffects.setBlockShade(this, false)
        }
        scope.cancel()
    }
}
