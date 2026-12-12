package com.chiwen.filemanager.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Glide 不原生支持 PDF 与 APK，这两类仍使用轻量自定义解码。
 */
object DocumentThumbnailLoader {

    private const val DEFAULT_SIZE_PX = 160

    private val cacheSizeKb = (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()

    private val cache = object : LruCache<String, Bitmap>(cacheSizeKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    private val semaphore = Semaphore(2)

    fun supports(file: File): Boolean = ThumbnailSupport.isDocumentSupported(file)

    suspend fun load(
        context: Context,
        file: File,
        sizePx: Int = DEFAULT_SIZE_PX,
    ): Bitmap? {
        if (!supports(file)) return null
        val key = "${file.absolutePath}|${file.length()}|${file.lastModified()}|$sizePx"
        cache.get(key)?.let { return it }

        return withContext(Dispatchers.IO) {
            semaphore.withPermit {
                cache.get(key)?.let { return@withPermit it }
                val bitmap = runCatching {
                    when (file.extension.lowercase()) {
                        "pdf" -> renderPdf(file, sizePx)
                        "apk" -> loadApkIcon(context, file, sizePx)
                        else -> null
                    }
                }.getOrNull()
                if (bitmap != null) {
                    cache.put(key, bitmap)
                }
                bitmap
            }
        }
    }

    private fun renderPdf(file: File, sizePx: Int): Bitmap? {
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                if (renderer.pageCount == 0) return null
                renderer.openPage(0).use { page ->
                    val scale = min(
                        sizePx.toFloat() / page.width,
                        sizePx.toFloat() / page.height,
                    )
                    val width = (page.width * scale).roundToInt().coerceAtLeast(1)
                    val height = (page.height * scale).roundToInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }
    }

    private fun loadApkIcon(context: Context, file: File, sizePx: Int): Bitmap? {
        val packageManager = context.packageManager
        val packageInfo = packageManager.getPackageArchiveInfo(file.absolutePath, 0)
            ?: return null
        val applicationInfo = packageInfo.applicationInfo ?: return null
        applicationInfo.sourceDir = file.absolutePath
        applicationInfo.publicSourceDir = file.absolutePath
        val drawable = applicationInfo.loadIcon(packageManager) ?: return null
        return drawable.toBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    }
}
