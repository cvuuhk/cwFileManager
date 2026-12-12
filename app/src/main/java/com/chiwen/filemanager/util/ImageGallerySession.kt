package com.chiwen.filemanager.util

import com.chiwen.filemanager.data.SmbConnection
import java.io.File

data class RemoteGalleryImage(
    val name: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
)

data class RemoteImageGallery(
    val connection: SmbConnection,
    val parentPath: String,
    val images: List<RemoteGalleryImage>,
    val initialIndex: Int,
)

/**
 * 浏览器把当前目录中可查看的图片列表和初始索引传给图片查看 Activity。
 */
object ImageGallerySession {

    private var images: List<File> = emptyList()
    private var initialIndex: Int = 0
    private var remoteGallery: RemoteImageGallery? = null
    private var skipNextBrowserReload = false

    @Synchronized
    fun set(newImages: List<File>, index: Int) {
        images = newImages
        initialIndex = index.coerceIn(0, (newImages.size - 1).coerceAtLeast(0))
        remoteGallery = null
    }

    @Synchronized
    fun setRemote(gallery: RemoteImageGallery) {
        remoteGallery = gallery.copy(
            initialIndex = gallery.initialIndex.coerceIn(
                0,
                (gallery.images.size - 1).coerceAtLeast(0),
            ),
        )
        images = emptyList()
        initialIndex = 0
    }

    @Synchronized
    fun snapshot(): Pair<List<File>, Int> = images to initialIndex

    @Synchronized
    fun remoteSnapshot(): RemoteImageGallery? = remoteGallery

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
