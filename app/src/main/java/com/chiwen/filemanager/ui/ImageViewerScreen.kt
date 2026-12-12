package com.chiwen.filemanager.ui

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// 图片查看页：横向分页浏览当前目录的图片，并提前预加载相邻页。
@Composable
fun ImageGalleryScreen(
    images: List<File>,
    initialIndex: Int,
    onBack: () -> Unit,
) {
    // 没有图片时只保留返回能力，避免 Pager 在空列表上崩溃。
    if (images.isEmpty()) {
        BackHandler { onBack() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        )
        return
    }

    BackHandler { onBack() }

    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, images.lastIndex),
        pageCount = { images.size },
    )
    val context = LocalContext.current

    // 预加载左右相邻图片，翻页时尽量直接命中 Glide 缓存。
    LaunchedEffect(pagerState.currentPage) {
        listOf(pagerState.currentPage - 1, pagerState.currentPage + 1)
            .filter { it in images.indices }
            .forEach { index ->
                Glide.with(context)
                    .asBitmap()
                    .load(images[index])
                    .override(2048, 2048)
                    .fitCenter()
                    .signature(ObjectKey(ImagePreviewCache.key(images[index])))
                    .preload(2048, 2048)
            }
    }

    HorizontalPager(
        state = pagerState,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        beyondViewportPageCount = 1,
    ) { page ->
        GalleryImagePage(
            file = images[page],
            modifier = Modifier.fillMaxSize(),
        )
    }
}

// 单页图片负责加载、缩放与双击手势；状态按文件路径隔离，翻页后互不影响。
@Composable
private fun GalleryImagePage(
    file: File,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // 浏览器可能已预解码当前图片，直接复用可避免进入时黑屏。
    val initialBitmap = remember(file.absolutePath) { ImagePreviewCache.take(file) }
    var bitmap by remember(file.absolutePath) { mutableStateOf(initialBitmap) }
    var errorMessage by remember(file.absolutePath) { mutableStateOf<String?>(null) }
    var retryToken by remember { mutableIntStateOf(0) }

    var scale by remember(file.absolutePath) { mutableFloatStateOf(1f) }
    var offset by remember(file.absolutePath) { mutableStateOf(Offset.Zero) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }

    val scope = rememberCoroutineScope()
    var zoomJob by remember { mutableStateOf<Job?>(null) }

    // 双击在 1x 与 2.5x 之间切换，并以点击位置为中心计算偏移。
    fun toggleZoom(tap: Offset) {
        val startScale = scale
        val startOffset = offset
        // 已放大时双击复位，未放大时放大到 2.5x。
        val targetScale = if (startScale > 1.01f) 1f else 2.5f
        // 复位或视图尺寸未知时不需要平移。
        val targetOffset = if (targetScale <= 1f ||
            viewSize.width == 0 ||
            viewSize.height == 0
        ) {
            Offset.Zero
        } else {
            val center = Offset(viewSize.width / 2f, viewSize.height / 2f)
            (tap - center) * (1f - targetScale)
        }

        zoomJob?.cancel()
        zoomJob = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(durationMillis = 220),
            ) { progress, _ ->
                scale = startScale + (targetScale - startScale) * progress
                offset = startOffset + (targetOffset - startOffset) * progress
            }
        }
    }

    // 已有预解码图时不再重复请求 Glide；否则按需加载并在退出时清理。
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
        modifier = modifier.background(Color.Black),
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
                    .pointerInput(file.absolutePath) {
                        var lastTapTime = 0L
                        var lastTapPosition = Offset.Zero
                        val doubleTapSlop = viewConfiguration.touchSlop * 2f

                        // 同时处理双指缩放/平移和双击；明显拖动或双指操作后不再判定双击。
                        awaitEachGesture {
                            var transformActive = false
                            var moved = false
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downPosition = down.position
                            zoomJob?.cancel()

                            do {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }

                                val change = event.changes.firstOrNull { it.id == down.id }
                                // 位移超过 touchSlop 视为拖动，取消本次双击判定。
                                if (change != null &&
                                    (change.position - downPosition).getDistance() >
                                    viewConfiguration.touchSlop
                                ) {
                                    moved = true
                                }

                                // 第二根手指出现即进入双指变换模式。
                                if (pressedCount >= 2) {
                                    transformActive = true
                                }

                                // 未放大且只是单指滑动时交给 Pager 翻页，避免抢占横向手势。
                                val shouldHandle = transformActive || scale > 1f
                                if (shouldHandle && pressedCount > 0) {
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = true)

                                    // 以双指中心为锚点缩放，并叠加平移。
                                    if (centroid != Offset.Unspecified) {
                                        val oldScale = scale
                                        val newScale = (oldScale * zoom).coerceIn(1f, 6f)
                                        // 缩回 1x 时归零偏移，防止图片停在画布外。
                                        if (newScale <= 1f) {
                                            scale = 1f
                                            offset = Offset.Zero
                                        } else if (viewSize.width > 0 && viewSize.height > 0) {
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
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            } while (event.changes.any { it.pressed })

                            // 双指或拖动后清空点击记录，避免和下一次单击误组成双击。
                            if (transformActive || moved) {
                                lastTapTime = 0L
                            } else {
                                val now = System.currentTimeMillis()
                                val isDoubleTap =
                                    now - lastTapTime <= viewConfiguration.doubleTapTimeoutMillis &&
                                        (downPosition - lastTapPosition).getDistance() <=
                                        doubleTapSlop
                                // 两次点击的时间和位置都足够接近才触发双击。
                                if (isDoubleTap) {
                                    lastTapTime = 0L
                                    toggleZoom(downPosition)
                                } else {
                                    lastTapTime = now
                                    lastTapPosition = downPosition
                                }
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
