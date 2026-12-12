package com.chiwen.filemanager.util

import java.io.File

/**
 * 浏览器把当前目录中可查看的图片列表和初始索引传给图片查看 Activity。
 */
object ImageGallerySession {

    private var images: List<File> = emptyList()
    private var initialIndex: Int = 0
    private var skipNextBrowserReload = false

    @Synchronized
    fun set(newImages: List<File>, index: Int) {
        images = newImages
        initialIndex = index.coerceIn(0, (newImages.size - 1).coerceAtLeast(0))
    }

    @Synchronized
    fun snapshot(): Pair<List<File>, Int> = images to initialIndex

    /**
     * 从看图页返回时保留文件列表，不再重新遍历目录。
     * 只跳过下一次文件浏览页的 ON_RESUME 刷新。
     */
    @Synchronized
    fun skipNextBrowserReload() {
        skipNextBrowserReload = true
    }

    @Synchronized
    fun consumeBrowserReloadSkip(): Boolean {
        val skip = skipNextBrowserReload
        skipNextBrowserReload = false
        return skip
    }
}
