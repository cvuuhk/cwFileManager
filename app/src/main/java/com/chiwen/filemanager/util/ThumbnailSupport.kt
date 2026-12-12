package com.chiwen.filemanager.util

import java.io.File
import java.util.Locale

object ThumbnailSupport {

    private val imageExtensions = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg",
    )

    private val videoExtensions = setOf(
        "mp4", "mkv", "avi", "mov", "webm", "flv", "m4v", "ts",
    )

    fun isGlideSupported(file: File): Boolean {
        if (file.isDirectory) return false
        val extension = extensionOf(file)
        return extension in imageExtensions || extension in videoExtensions
    }

    fun isVideo(file: File): Boolean =
        !file.isDirectory && extensionOf(file) in videoExtensions

    fun isDocumentSupported(file: File): Boolean {
        if (file.isDirectory) return false
        val extension = extensionOf(file)
        return extension == "pdf" || extension == "apk"
    }

    fun isViewableImage(file: File): Boolean {
        if (file.isDirectory) return false
        return extensionOf(file) in viewableImageExtensions
    }

    private val viewableImageExtensions = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif",
    )

    private fun extensionOf(file: File): String =
        file.extension.lowercase(Locale.getDefault())
}
