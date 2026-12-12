package com.chiwen.filemanager.util

import android.graphics.Bitmap
import java.io.File

/**
 * 浏览器预加载完成的图片，直接交给查看页，避免进入后再异步解码造成黑屏闪烁。
 * 只缓存一张，查看页取走即清空。
 */
object ImagePreviewCache {

    private var cachedKey: String? = null
    private var cachedBitmap: Bitmap? = null

    fun key(file: File): String =
        "${file.absolutePath}:${file.length()}:${file.lastModified()}"

    @Synchronized
    fun put(file: File, bitmap: Bitmap) {
        cachedKey = key(file)
        cachedBitmap = bitmap
    }

    @Synchronized
    fun take(file: File): Bitmap? {
        if (cachedKey != key(file)) return null
        val bitmap = cachedBitmap
        cachedBitmap = null
        cachedKey = null
        return bitmap
    }
}
