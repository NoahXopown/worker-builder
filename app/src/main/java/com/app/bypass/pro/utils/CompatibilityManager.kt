package com.app.bypass.pro.utils

import com.app.bypass.pro.R
import android.content.Context
import android.os.Build
import android.provider.Settings
import java.util.Locale

object CompatibilityManager {

    val manufacturer: String = Build.MANUFACTURER.lowercase(Locale.ROOT)
    val sdkInt: Int = Build.VERSION.SDK_INT

    fun isXiaomi(): Boolean = manufacturer.contains("xiaomi") || manufacturer.contains("redmi")
    fun isSamsung(): Boolean = manufacturer.contains("samsung")
    fun isOppo(): Boolean = manufacturer.contains("oppo") || manufacturer.contains("realme")
    fun isVivo(): Boolean = manufacturer.contains("vivo")
    fun isHuawei(): Boolean = manufacturer.contains("huawei") || manufacturer.contains("honor")
    
    fun isSafeModeActive(context: Context): Boolean {
        return try {
            // Check if device is in safe mode
            val isSafeMode = context.packageManager.isSafeMode
            isSafeMode
        } catch (e: Exception) {
            false
        }
    }
    
    fun isAccessibilityEnabled(context: Context): Boolean {
        val expectedService = "${context.packageName}/${context.packageName}.services.AccessibilityService"
        val enabledServices = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabledServices.contains(context.packageName) || enabledServices.contains(expectedService)
    }

    fun isNotificationEnabled(context: Context): Boolean {
        val listeners = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
        return listeners.contains(context.packageName)
    }

    fun isDeviceAdminEnabled(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as android.app.admin.DevicePolicyManager
        val admin = android.content.ComponentName(context, "com.app.bypass.pro.receivers.AdminReceiver")
        return dpm.isAdminActive(admin)
    }

    fun isRestrictedSettingsNeeded(): Boolean = sdkInt >= 33

    fun shouldUseAlarmHeartbeat(): Boolean = sdkInt < 31

    fun getSetupGuideMessage(context: Context, serviceName: String): String {
        val baseMsg = when {
            isXiaomi() -> "Untuk performa terbaik di HyperOS/MIUI, silakan aktifkan '$serviceName'."
            isSamsung() -> "Untuk HP Samsung, pastikan '$serviceName' aktif agar sinkronisasi Knox tetap berjalan."
            else -> "Aktifkan '$serviceName' untuk sinkronisasi pesan WhatsApp."
        }
        
        return if (isRestrictedSettingsNeeded() && serviceName.contains("Accessibility", ignoreCase = true)) {
            "$baseMsg\n\nPENTING (Android 13+):\nJika tombol '$serviceName' berwarna abu-abu dan tidak bisa diklik:\n1. Batal dan kembali ke Layar Utama (Home).\n2. Buka Pengaturan HP -> Aplikasi -> Bypass.\n3. Klik titik tiga (⋮) di pojok kanan atas.\n4. Pilih 'Izinkan setelan dibatasi' (Allow restricted settings).\n5. Buka kembali aplikasi ini."
        } else {
            baseMsg
        }
    }

    fun getForbiddenPackages(): List<String> {
        return listOf(
            // Core Android
            "settings", "packageinstaller", "vending",
            "com.android.settings", "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            
            // Xiaomi/MIUI/HyperOS (EXPANDED)
            "securitycenter", "com.miui.securitycenter", "com.miui.securityadd",
            "com.miui.securitycore", "com.xiaomi.finddevice",
            "com.miui.powerkeeper", "com.miui.powerkeeper.stub",
            "com.miui.permcenter", "com.lbe.security.miui",
            "com.xiaomi.market", "com.xiaomi.mipicks",
            
            // Samsung
            "com.samsung.android.sm.devicesecurity", "com.samsung.android.sm",
            "com.samsung.android.lool", "com.samsung.android.app.settings.bixby",
            
            // Huawei
            "com.huawei.systemmanager", "com.huawei.android.launcher",
            
            // Oppo/Realme/ColorOS
            "safecenter", "com.oplus.safecenter", "com.coloros.safecenter",
            "com.oplus.athena", "com.coloros.athena",
            "com.oplus.appdetail", "com.coloros.appmanager",
            
            // Vivo
            "com.vivo.safecenter", "com.vivo.securedaemonservice",
            "com.iqoo.secure",
            
            // Transsion (Tecno, Infinix, itel)
            "com.transsion.phonemanager", "com.transsion.systemhelper"
        )
    }

    fun getForbiddenPrefixes(): List<String> {
        return listOf(
            "com.oplus.", "com.coloros.", "com.miui.", 
            "com.samsung.android.sm", "com.xiaomi.",
            "com.huawei.systemmanager", "com.vivo.safe"
        )
    }

    fun getActionButtons(): List<String> {
        return listOf(
            // English
            "Start now", "Allow", "Accept", "OK", "Grant", "Confirm", "Continue", "Next", "Open", "Got it",
            // Indonesian
            "Mulai sekarang", "Izinkan", "Setuju", "Buka", "Lanjutkan", "Berikutnya", "Ya", "Aktifkan",
            "Selalu izinkan", "Tetap Izinkan", "Izinkan Selalu", "Hanya kali ini", "Saat aplikasinya digunakan",
            // Spanish
            "Permitir", "Aceptar", "Continuar", "Siguiente", "Empezar ahora",
            // Portuguese
            "Permitir", "Aceitar", "Continuar", "Próximo", "Iniciar agora",
            // French
            "Autoriser", "Accepter", "Continuer", "Suivant", "Commencer maintenant",
            // General Patterns (to handle custom fonts/styles)
            "allow", "start", "accept", "ok", "ir", "si", "yes", "izin"
        )
    }

    fun getStructuralIds(): List<String> {
        return listOf(
            "android:id/button1", 
            "com.android.systemui:id/ok", 
            "com.android.permissioncontroller:id/permission_allow_button",
            "com.android.systemui:id/start_now",
            "com.android.settings:id/execute_button",
            "com.android.packageinstaller:id/permission_allow_button"
        )
    }
}
