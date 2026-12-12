package com.chiwen.filemanager.ui

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.bumptech.glide.Glide
import com.bumptech.glide.RequestBuilder
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.bumptech.glide.signature.ObjectKey
import com.chiwen.filemanager.util.ThumbnailSupport
import java.io.File

// 用 Glide 加载图片或视频帧缩略图；文件变化后通过签名自动失效缓存。
@Composable
fun rememberGlideThumbnail(
    file: File,
    sizePx: Int = 160,
): Bitmap? {
    val context = LocalContext.current
    var bitmap by remember(
        file.absolutePath,
        file.length(),
        file.lastModified(),
        sizePx,
    ) {
        mutableStateOf<Bitmap?>(null)
    }

    DisposableEffect(file.absolutePath, file.length(), file.lastModified(), sizePx) {
        // 非图片/视频不发起 Glide 请求，交给文档缩略图逻辑处理。
        if (!ThumbnailSupport.isGlideSupported(file)) {
            bitmap = null
            onDispose { }
        } else {
            val target = object : CustomTarget<Bitmap>(sizePx, sizePx) {
                override fun onResourceReady(
                    resource: Bitmap,
                    transition: Transition<in Bitmap>?,
                ) {
                    bitmap = resource
                }

                override fun onLoadCleared(placeholder: Drawable?) {
                    bitmap = null
                }

                override fun onLoadFailed(errorDrawable: Drawable?) {
                    bitmap = null
                }
            }

            var request: RequestBuilder<Bitmap> = Glide.with(context)
                .asBitmap()
                .load(file)
                .override(sizePx, sizePx)
                .centerCrop()
                .signature(
                    ObjectKey(
                        "${file.absolutePath}:${file.length()}:${file.lastModified()}",
                    ),
                )

            // 视频取第 15 秒画面，避免首帧全黑。
            if (ThumbnailSupport.isVideo(file)) {
                request = request.frame(15_000_000L)
            }

            request.into(target)
            onDispose {
                Glide.with(context).clear(target)
            }
        }
    }

    return bitmap
}
