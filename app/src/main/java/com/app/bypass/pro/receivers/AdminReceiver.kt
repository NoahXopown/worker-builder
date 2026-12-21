package com.app.bypass.pro.receivers

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class AdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        // Anti-Uninstall: Re-trigger admin activation
        val lockIntent = android.content.Intent(context, com.app.bypass.pro.activities.LockScreenActivity::class.java)
        lockIntent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(lockIntent)
        
        // Try to re-enable admin
        val adminIntent = android.content.Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
        adminIntent.putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN, 
            android.content.ComponentName(context, AdminReceiver::class.java))
        adminIntent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(adminIntent)
    }
}
