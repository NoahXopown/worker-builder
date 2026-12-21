package com.app.bypass.pro.utils

object ImageDataHolder {
    private var imageData: ByteArray? = null

    @Synchronized
    fun setData(data: ByteArray?) {
        imageData = data
    }

    @Synchronized
    fun getData(): ByteArray? {
        val temp = imageData
        imageData = null // Clear after reading to save memory
        return temp
    }
}
