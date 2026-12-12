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
