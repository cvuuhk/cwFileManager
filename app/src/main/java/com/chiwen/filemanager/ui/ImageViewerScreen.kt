package com.chiwen.filemanager.ui

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.bumptech.glide.signature.ObjectKey
import com.chiwen.filemanager.util.ImagePreviewCache
import java.io.File

@Composable
fun ImageViewerScreen(
    file: File,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val initialBitmap = remember(file.absolutePath) { ImagePreviewCache.take(file) }
    var bitmap by remember(file.absolutePath) { mutableStateOf(initialBitmap) }
    var errorMessage by remember(file.absolutePath) { mutableStateOf<String?>(null) }
    var retryToken by remember { mutableIntStateOf(0) }

    BackHandler {
        onBack()
    }

    var scale by remember(file.absolutePath) { mutableFloatStateOf(1f) }
    var offset by remember(file.absolutePath) { mutableStateOf(Offset.Zero) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }

    DisposableEffect(file.absolutePath, retryToken) {
        if (bitmap != null) {
            onDispose { }
        } else {
            errorMessage = null

            val target = object : CustomTarget<Bitmap>() {
                override fun onResourceReady(
                    resource: Bitmap,
                    transition: Transition<in Bitmap>?,
                ) {
                    bitmap = resource
                    errorMessage = null
                }

                override fun onLoadFailed(errorDrawable: Drawable?) {
                    errorMessage = "无法加载这张图片"
                }

                override fun onLoadCleared(placeholder: Drawable?) {
                    bitmap = null
                }
            }

            Glide.with(context)
                .asBitmap()
                .load(file)
                .override(2048, 2048)
                .fitCenter()
                .dontAnimate()
                .signature(ObjectKey(ImagePreviewCache.key(file)))
                .into(target)

            onDispose {
                Glide.with(context).clear(target)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        when {
            errorMessage != null -> Column(
                modifier = Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = errorMessage.orEmpty(),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = { retryToken++ }) {
                    Text("重试")
                }
            }

            bitmap != null -> Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = file.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { viewSize = it }
                    .pointerInput(Unit) {
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            if (viewSize.width == 0 || viewSize.height == 0) {
                                return@detectTransformGestures
                            }

                            val oldScale = scale
                            val newScale = (oldScale * zoom).coerceIn(1f, 6f)
                            if (newScale <= 1f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                val scaleChange = newScale / oldScale
                                val center = Offset(
                                    viewSize.width / 2f,
                                    viewSize.height / 2f,
                                )
                                val focus = centroid - center
                                offset = offset * scaleChange +
                                    focus * (1f - scaleChange) +
                                    pan
                                scale = newScale
                            }
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
        }
    }
}
