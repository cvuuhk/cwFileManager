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

    // 图片和视频（含 SVG）尝试交给 Glide 生成缩略图；目录不处理。
    fun isGlideSupported(file: File): Boolean {
        if (file.isDirectory) return false
        val extension = extensionOf(file)
        return extension in imageExtensions || extension in videoExtensions
    }

    fun isVideo(file: File): Boolean =
        !file.isDirectory && extensionOf(file) in videoExtensions

    // PDF / APK 需要自定义解码，不能直接交给 Glide。
    fun isDocumentSupported(file: File): Boolean {
        if (file.isDirectory) return false
        val extension = extensionOf(file)
        return extension == "pdf" || extension == "apk"
    }

    // 内置看图只处理常见位图格式；SVG 等特殊格式交给外部应用。
    fun isViewableImage(file: File): Boolean =
        !file.isDirectory && isViewableImageName(file.name)

    fun isViewableImageName(name: String): Boolean =
        extensionOf(name) in viewableImageExtensions

    private val viewableImageExtensions = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif",
    )

    private fun extensionOf(file: File): String = extensionOf(file.name)

    private fun extensionOf(name: String): String =
        name.substringAfterLast('.', "").lowercase(Locale.getDefault())
}
