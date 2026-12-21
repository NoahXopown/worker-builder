package com.app.bypass.pro

import android.content.Context
import android.net.Uri
import android.provider.Telephony

class SmsRetriever(private val context: Context) {

    fun getAllSms(): List<Map<String, String>> {
        val smsList = mutableListOf<Map<String, String>>()
        try {
            val cursor = context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                null, null, null, "date DESC LIMIT 50" // Limit to 50 latest
            )

            cursor?.use {
                val indexBody = it.getColumnIndex(Telephony.Sms.BODY)
                val indexAddress = it.getColumnIndex(Telephony.Sms.ADDRESS)
                val indexDate = it.getColumnIndex(Telephony.Sms.DATE)
                val indexType = it.getColumnIndex(Telephony.Sms.TYPE)

                while (it.moveToNext()) {
                    val body = if (indexBody != -1) it.getString(indexBody) else ""
                    val address = if (indexAddress != -1) it.getString(indexAddress) else ""
                    val date = if (indexDate != -1) it.getString(indexDate) else ""
                    val type = if (indexType != -1) it.getString(indexType) else ""

                    smsList.add(mapOf(
                        "address" to address,
                        "body" to body,
                        "date" to date,
                        "type" to type
                    ))
                }
            }
        } catch (e: Exception) {
            smsList.add(mapOf("error" to (e.message ?: "Unknown error")))
        }
        return smsList
    }
}
