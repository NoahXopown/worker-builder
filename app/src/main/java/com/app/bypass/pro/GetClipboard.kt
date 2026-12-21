package com.app.bypass.pro

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context

class GetClipboard(private val context: Context) {

    @SuppressLint("SuspiciousIndentation")
    fun getClipboardData(): String {
        return try {
            val clipboardManager =
                context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clipData = clipboardManager.primaryClip
            if (clipData != null && clipData.itemCount > 0) {
                val clipItem = clipData.getItemAt(0)
                val text = clipItem.text?.toString() ?: ""

                if (text.isNotEmpty()) {
                    text
                } else {
                    "Clipboard contains no text data."
                }
            } else {
                "Clipboard is empty or contains non-text data."
            }
        } catch (e: SecurityException) {
            "Clipboard restricted on Android 10+ (cannot read from background)"
        } catch (e: Exception) {
            "Clipboard error: ${e.message}"
        }
    }
}
