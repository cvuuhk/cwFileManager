package com.chiwen.filemanager.util

import java.io.File

/**
 * 浏览器把当前目录中可查看的图片列表和初始索引传给图片查看 Activity。
 */
object ImageGallerySession {

    private var images: List<File> = emptyList()
    private var initialIndex: Int = 0

    @Synchronized
    fun set(newImages: List<File>, index: Int) {
        images = newImages
        initialIndex = index.coerceIn(0, (newImages.size - 1).coerceAtLeast(0))
    }

    @Synchronized
    fun snapshot(): Pair<List<File>, Int> = images to initialIndex
}
