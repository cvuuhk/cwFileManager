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
import androidx.compose.material3.CircularProgressIndicator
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
import com.chiwen.filemanager.util.RemoteImageGallery
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private data class GalleryImageSource(
    val key: String,
    val name: String,
    val localFile: File? = null,
    val load: (suspend () -> File?)? = null,
)

// 本地图片查看：把本地文件列表转换成通用图库条目。
@Composable
fun ImageGalleryScreen(
    images: List<File>,
    initialIndex: Int,
    onBack: () -> Unit,
) {
    val items = remember(images) {
        images.map { file ->
            GalleryImageSource(
                key = file.absolutePath,
                name = file.name,
                localFile = file,
            )
        }
    }
    GalleryPager(items = items, initialIndex = initialIndex, onBack = onBack)
}

// SMB 图片查看：图片按需下载到预览缓存，再复用同一套横向图库。
@Composable
fun RemoteImageGalleryScreen(
    gallery: RemoteImageGallery,
    source: SmbBrowserSource,
    onBack: () -> Unit,
) {
    val items = remember(gallery, source) {
        gallery.images.map { image ->
            GalleryImageSource(
                key = "${gallery.parentPath}|${image.name}|${image.sizeBytes}|${image.lastModifiedMillis}",
                name = image.name,
                load = {
                    source.openFile(
                        entry = BrowserEntry(
                            name = image.name,
                            isDirectory = false,
                            sizeBytes = image.sizeBytes,
                            lastModifiedMillis = image.lastModifiedMillis,
                        ),
                        parentPath = gallery.parentPath,
                        onProgress = { _, _ -> },
                    )
                },
            )
        }
    }
    GalleryPager(items = items, initialIndex = gallery.initialIndex, onBack = onBack)
}

@Composable
private fun GalleryPager(
    items: List<GalleryImageSource>,
    initialIndex: Int,
    onBack: () -> Unit,
) {
    // 没有图片时只保留返回能力，避免 Pager 在空列表上崩溃。
    if (items.isEmpty()) {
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
        initialPage = initialIndex.coerceIn(0, items.lastIndex),
        pageCount = { items.size },
    )
    val context = LocalContext.current

    // 本地图片提前预加载相邻页；远程图片由相邻页自己的加载协程按需下载。
    LaunchedEffect(pagerState.currentPage) {
        listOf(pagerState.currentPage - 1, pagerState.currentPage + 1)
            .filter { it in items.indices }
            .forEach { index ->
                val file = items[index].localFile ?: return@forEach
                Glide.with(context)
                    .asBitmap()
                    .load(file)
                    .override(2048, 2048)
                    .fitCenter()
                    .signature(ObjectKey(ImagePreviewCache.key(file)))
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
            item = items[page],
            modifier = Modifier.fillMaxSize(),
        )
    }
}

// 单页图片负责加载、缩放与双击手势；状态按条目 key 隔离，翻页后互不影响。
@Composable
private fun GalleryImagePage(
    item: GalleryImageSource,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var file by remember(item.key) { mutableStateOf(item.localFile) }
    var bitmap by remember(item.key) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(item.key) {
        mutableStateOf(item.localFile == null && item.load != null)
    }
    var errorMessage by remember(item.key) { mutableStateOf<String?>(null) }
    var retryToken by remember(item.key) { mutableIntStateOf(0) }

    var scale by remember(item.key) { mutableFloatStateOf(1f) }
    var offset by remember(item.key) { mutableStateOf(Offset.Zero) }
    var viewSize by remember(item.key) { mutableStateOf(IntSize.Zero) }

    val scope = rememberCoroutineScope()
    var zoomJob by remember(item.key) { mutableStateOf<Job?>(null) }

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

    // 远程条目第一次显示时下载到预览缓存；已有缓存会直接命中。
    LaunchedEffect(item.key, retryToken) {
        if (file == null && item.load != null) {
            loading = true
            errorMessage = null
            try {
                val loaded = item.load()
                file = loaded
                if (loaded == null) {
                    errorMessage = "无法加载这张图片"
                }
            } catch (error: Exception) {
                errorMessage = error.message ?: "无法加载这张图片"
            }
            loading = false
        }
    }

    // 文件就绪后再交给 Glide；预解码缓存命中时避免重复解码。
    DisposableEffect(file?.absolutePath, retryToken) {
        val currentFile = file
        if (currentFile == null) {
            bitmap = null
            onDispose { }
        } else {
            val cached = ImagePreviewCache.take(currentFile)
            if (cached != null) {
                bitmap = cached
                loading = false
                errorMessage = null
                onDispose { }
            } else {
                bitmap = null
                errorMessage = null
                loading = true

                val target = object : CustomTarget<Bitmap>() {
                    override fun onResourceReady(
                        resource: Bitmap,
                        transition: Transition<in Bitmap>?,
                    ) {
                        bitmap = resource
                        loading = false
                        errorMessage = null
                    }

                    override fun onLoadFailed(errorDrawable: Drawable?) {
                        loading = false
                        errorMessage = "无法加载这张图片"
                    }

                    override fun onLoadCleared(placeholder: Drawable?) {
                        bitmap = null
                    }
                }

                Glide.with(context)
                    .asBitmap()
                    .load(currentFile)
                    .override(2048, 2048)
                    .fitCenter()
                    .dontAnimate()
                    .signature(ObjectKey(ImagePreviewCache.key(currentFile)))
                    .into(target)

                onDispose {
                    Glide.with(context).clear(target)
                }
            }
        }
    }

    Box(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        when {
            loading -> CircularProgressIndicator(color = Color.White)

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
                contentDescription = item.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { viewSize = it }
                    .pointerInput(item.key) {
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
