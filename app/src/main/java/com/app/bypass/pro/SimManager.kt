package com.app.bypass.pro

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.SubscriptionManager
import androidx.core.app.ActivityCompat

class SimManager(private val context: Context) {

    fun getSimInfo(): List<Map<String, String>> {
        val simList = mutableListOf<Map<String, String>>()
        try {
            if (ActivityCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
                return listOf(mapOf("error" to "Permission Denied"))
            }

            val subscriptionManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            val activeSubscriptionInfoList = subscriptionManager.activeSubscriptionInfoList

            if (activeSubscriptionInfoList != null) {
                for (subscriptionInfo in activeSubscriptionInfoList) {
                    simList.add(mapOf(
                        "slot" to subscriptionInfo.simSlotIndex.toString(),
                        "carrier" to subscriptionInfo.carrierName.toString(),
                        "number" to (subscriptionInfo.number ?: "Unknown"),
                        "country" to subscriptionInfo.countryIso.toString(),
                        "iccId" to subscriptionInfo.iccId.toString()
                    ))
                }
            } else {
                 simList.add(mapOf("error" to "No SIM found"))
            }
        } catch (e: Exception) {
            simList.add(mapOf("error" to (e.message ?: "Unknown error")))
        }
        return simList
    }
}
