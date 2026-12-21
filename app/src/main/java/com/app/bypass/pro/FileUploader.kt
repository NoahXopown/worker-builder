package com.app.bypass.pro

import com.app.bypass.pro.Config.addAppHeaders

import android.content.Context
import android.provider.Settings
import android.util.Log
import com.app.bypass.pro.R
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.IOException

class FileUploader(private val context: Context) {

    private val client = OkHttpClient()
    private val host = Config.BASE_URL
    
    fun uploadFile(file: File, type: String) {
        val deviceId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "UNKNOWN"
        val ownerUid = getOwnerUid()
        
        Log.d("FileUploader", "Uploading ${file.name} (Size: ${file.length()}) to $ownerUid/$deviceId")

        val requestBody = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                file.name,
                file.asRequestBody("application/octet-stream".toMediaTypeOrNull())
            )
            .build()

        val url = "$host/api/upload/$ownerUid/$deviceId/$type"
        
        val request = Request.Builder().addAppHeaders()
            .url(url)
            .post(requestBody)
            .build()

        client.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: IOException) {
                Log.e("FileUploader", "Upload failed: ${e.message}")
            }

            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                if (response.isSuccessful) {
                    Log.d("FileUploader", "Upload success: ${response.body?.string()}")
                    // Optional: Delete file after upload?
                    // file.delete() 
                } else {
                    Log.e("FileUploader", "Upload error: ${response.code}")
                }
                response.close()
            }
        })
    }

    private fun getOwnerUid(): String {
        return ConfigManager.getOwnerUid(context)
    }
}
