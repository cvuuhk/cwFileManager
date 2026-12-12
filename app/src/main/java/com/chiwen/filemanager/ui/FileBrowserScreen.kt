package com.chiwen.filemanager.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.Image
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bumptech.glide.Glide
import com.bumptech.glide.signature.ObjectKey
import com.chiwen.filemanager.util.DocumentThumbnailLoader
import com.chiwen.filemanager.util.ExternalFileOpener
import com.chiwen.filemanager.util.ImageGallerySession
import com.chiwen.filemanager.util.ImagePreviewCache
import com.chiwen.filemanager.util.RemoteGalleryImage
import com.chiwen.filemanager.util.RemoteImageGallery
import com.chiwen.filemanager.util.OpenWithApp
import com.chiwen.filemanager.util.ThumbnailSupport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

private const val BROWSER_PREFERENCES = "browser_preferences"
private const val PREF_IS_GRID = "is_grid"
private const val PREF_GRID_COLUMNS = "grid_columns"
private const val PREF_SHOW_HIDDEN = "show_hidden"
private const val MIN_GRID_COLUMNS = 5
private const val MAX_GRID_COLUMNS = 8
private const val DEFAULT_GRID_COLUMNS = 5

private data class OpenWithRequest(
    val file: File,
    val uri: Uri,
    val mimeType: String,
    val apps: List<OpenWithApp>,
)

private data class RemoteTransferState(
    val title: String,
    val fileName: String,
    val progress: Float?,
)

private enum class FileSortOption(val label: String) {
    NAME("名称"),
    SIZE("大小"),
    DATE("时间"),
    TYPE("类型"),
}

private enum class FileCategory(
    val icon: ImageVector,
    val tint: Color,
) {
    FOLDER(Icons.Rounded.Folder, Color(0xFF1E88E5)),
    IMAGE(Icons.Rounded.Image, Color(0xFF00897B)),
    VIDEO(Icons.Rounded.Movie, Color(0xFF5E35B1)),
    AUDIO(Icons.Rounded.MusicNote, Color(0xFFEF6C00)),
    DOCUMENT(Icons.Rounded.Description, Color(0xFF1E88E5)),
    ARCHIVE(Icons.Rounded.FolderZip, Color(0xFF8D6E63)),
    APK(Icons.Rounded.Android, Color(0xFF43A047)),
    OTHER(Icons.AutoMirrored.Rounded.InsertDriveFile, Color(0xFF607D8B)),
}

// 本地文件浏览器：“内部存储”和“下载”共用，负责目录导航、排序、缩略图与打开分流。
@Composable
fun FileBrowserScreen(
    initialPath: String,
    rootTitle: String,
    onBack: () -> Unit,
    onOpenImage: (File) -> Unit = {},
) {
    val source = remember(initialPath, rootTitle) {
        LocalBrowserSource(initialPath, rootTitle)
    }
    BrowserScreen(
        source = source,
        onBack = onBack,
        onOpenImage = onOpenImage,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    source: BrowserSource,
    onBack: () -> Unit,
    onOpenImage: (File) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preparingImage by remember { mutableStateOf(false) }
    var currentPath by rememberSaveable(source.initialPath) {
        mutableStateOf(source.initialPath)
    }

    var hasAccess by remember(source) {
        mutableStateOf(source.hasAccess(context))
    }
    var entries by remember { mutableStateOf<List<BrowserEntry>>(emptyList()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }
    // 只有下拉触发的刷新才显示顶部下拉指示器，工具栏按钮刷新不显示。
    var showPullRefreshIndicator by remember { mutableStateOf(false) }
    var hasLoaded by remember { mutableStateOf(false) }
    var reloadToken by remember { mutableIntStateOf(0) }
    var wasPaused by remember { mutableStateOf(false) }

    var sortOption by rememberSaveable { mutableStateOf(FileSortOption.NAME) }
    var ascending by rememberSaveable { mutableStateOf(true) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val preferences = remember {
        context.getSharedPreferences(BROWSER_PREFERENCES, Context.MODE_PRIVATE)
    }
    val externalFileOpener = remember { ExternalFileOpener(context) }
    var openWithRequest by remember { mutableStateOf<OpenWithRequest?>(null) }
    var remoteActionEntry by remember { mutableStateOf<BrowserEntry?>(null) }
    var remoteTransfer by remember { mutableStateOf<RemoteTransferState?>(null) }
    // 布局偏好只读取一次，之后由 rememberSaveable 在配置变更时保留当前选择。
    var isGrid by rememberSaveable {
        mutableStateOf(preferences.getBoolean(PREF_IS_GRID, true))
    }
    var gridColumns by rememberSaveable {
        mutableIntStateOf(
            preferences.getInt(PREF_GRID_COLUMNS, DEFAULT_GRID_COLUMNS)
                .coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS),
        )
    }
    var showHiddenFiles by rememberSaveable {
        mutableStateOf(preferences.getBoolean(PREF_SHOW_HIDDEN, true))
    }
    var actionHintText by remember { mutableStateOf<String?>(null) }

    var liveGridScale by remember { mutableFloatStateOf(1f) }
    var gridScaleJob by remember { mutableStateOf<Job?>(null) }
    var gridZoomHintColumns by remember { mutableStateOf<Int?>(null) }

    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val shakeDistancePx = with(density) { 8.dp.toPx() }
    val hintShake = remember { Animatable(0f) }
    var hintShakeJob by remember { mutableStateOf<Job?>(null) }

    // 触达列数边界时抖动提示胶囊，给出“不能再缩放”的反馈。
    fun shakeHint() {
        hintShakeJob?.cancel()
        hintShakeJob = scope.launch {
            hintShake.snapTo(0f)
            listOf(
                -shakeDistancePx,
                shakeDistancePx,
                -shakeDistancePx * 0.7f,
                shakeDistancePx * 0.7f,
                -shakeDistancePx * 0.35f,
                shakeDistancePx * 0.35f,
                0f,
            ).forEach { offset ->
                hintShake.animateTo(offset, animationSpec = tween(durationMillis = 35))
            }
        }
    }

    // 捏合期间轻微淡化内容，让列数提示更醒目，松手后自动淡出。
    val gridOverlayAlpha by animateFloatAsState(
        targetValue = if (gridZoomHintColumns != null) 0.35f else 0f,
        animationSpec = tween(durationMillis = 120),
        label = "gridZoomOverlay",
    )

    // 顶部按钮和下拉手势共用同一个刷新入口，避免重复并发读取目录。
    fun refreshDirectory(fromPull: Boolean = false) {
        if (!hasAccess || isRefreshing || loading) return
        isRefreshing = true
        showPullRefreshIndicator = fromPull
        reloadToken++
    }

    // 布局和隐藏文件切换共用一个短时胶囊提示，不抖动也不触发触感。
    LaunchedEffect(actionHintText) {
        val text = actionHintText ?: return@LaunchedEffect
        delay(1_000)
        if (actionHintText == text) actionHintText = null
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasAccess = granted
        isRefreshing = false
        showPullRefreshIndicator = false
        reloadToken++
    }

    // SMB 页面进入时直接申请局域网权限；本地页面保留按钮引导。
    LaunchedEffect(source, hasAccess) {
        if (source.autoRequestPermission && !hasAccess) {
            source.requestAccess(context) { permission ->
                permissionLauncher.launch(permission)
            }
        }
    }

    // 从系统设置授权返回时重新检查权限并刷新目录，避免停留在无权限页面。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> wasPaused = true
                Lifecycle.Event.ON_RESUME -> {
                    // 只有确实离开过页面再回来才处理，避免普通重组重复读取目录。
                    if (wasPaused) {
                        wasPaused = false
                        val access = source.hasAccess(context)
                        val skipReload = ImageGallerySession.consumeBrowserReloadSkip()
                        hasAccess = access
                        // 从看图页返回时保留已有列表；权限变化时仍需重新加载。
                        if (!skipReload || !access) {
                            hasLoaded = false
                            loading = true
                            isRefreshing = false
                            showPullRefreshIndicator = false
                            reloadToken++
                        }
                    }
                }

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // 路径、权限或刷新令牌变化时重新读取目录。
    LaunchedEffect(source, hasAccess, currentPath, reloadToken) {
        // 无权限时不访问文件系统，直接展示授权引导页。
        if (!hasAccess) {
            entries = emptyList()
            errorMessage = null
            hasLoaded = false
            loading = false
            isRefreshing = false
            showPullRefreshIndicator = false
            return@LaunchedEffect
        }

        // 首次加载或切换目录时清空内容；刷新时保留旧列表，只显示刷新指示器。
        val initialLoad = !hasLoaded
        if (initialLoad) {
            loading = true
            hasLoaded = false
            errorMessage = null
        }

        try {
            // 本地或 SMB 目录读取统一放到 IO 线程。
            val loaded = withContext(Dispatchers.IO) { source.list(currentPath) }
            entries = loaded
            errorMessage = null
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (initialLoad) {
                entries = emptyList()
                errorMessage = error.message ?: "无法读取此目录"
            } else {
                // 刷新失败时保留当前列表，只提示错误，避免页面突然清空。
                Toast.makeText(
                    context,
                    "刷新失败：${error.message ?: "无法读取此目录"}",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }

        hasLoaded = true
        loading = false
        isRefreshing = false
        showPullRefreshIndicator = false
    }

    // 只有目录内容、隐藏文件开关或排序条件变化时才重新过滤和排序。
    val sortedEntries = remember(entries, showHiddenFiles, sortOption, ascending) {
        val visibleEntries = if (showHiddenFiles) {
            entries
        } else {
            entries.filterNot { it.name.startsWith(".") }
        }
        sortEntries(visibleEntries, sortOption, ascending)
    }
    val sortLabel = "${sortOption.label}${if (ascending) " ↑" else " ↓"}"

    val canGoUp = source.parentPath(currentPath) != null

    // 切换目录前先清空旧列表，防止短暂显示上一个目录的内容。
    fun openDirectory(path: String) {
        entries = emptyList()
        errorMessage = null
        hasLoaded = false
        loading = true
        isRefreshing = false
        showPullRefreshIndicator = false
        currentPath = path
    }

    // 到达入口根目录后返回上一页，否则先在目录树中向上。
    val navigateUp: () -> Unit = {
        val parent = source.parentPath(currentPath)
        if (parent != null) {
            openDirectory(parent)
        } else {
            onBack()
        }
    }

    // 系统返回键与顶部返回按钮保持相同的“先上翻、再退出”行为。
    BackHandler {
        val parent = source.parentPath(currentPath)
        if (parent != null) {
            openDirectory(parent)
        } else {
            onBack()
        }
    }

    // 先把整个图库和当前索引交给查看页，再预解码当前图片，减少进入后的黑屏时间。
    fun requestOpenImage(
        file: File,
        remoteGallery: RemoteImageGallery? = null,
    ) {
        // 防止连续点击重复启动看图页。
        if (preparingImage) return
        preparingImage = true

        val images = sortedEntries
            .mapNotNull { it.file }
            .filter { ThumbnailSupport.isViewableImage(it) }
            // 没有可查看图片时至少保证当前文件能打开。
            .ifEmpty { listOf(file) }
        val initialIndex = images
            .indexOfFirst { it.absolutePath == file.absolutePath }
            .coerceAtLeast(0)
        if (remoteGallery != null) {
            ImageGallerySession.setRemote(remoteGallery)
        } else {
            ImageGallerySession.set(images, initialIndex)
        }

        // 预解码当前图并放入单张缓存，查看页取走即清空。
        scope.launch {
            val future = Glide.with(context)
                .asBitmap()
                .load(file)
                .override(2048, 2048)
                .fitCenter()
                .signature(ObjectKey(ImagePreviewCache.key(file)))
                .submit()
            try {
                val decoded = withContext(Dispatchers.IO) {
                    future.get()
                }
                val owned = withContext(Dispatchers.Default) {
                    decoded.copy(Bitmap.Config.ARGB_8888, false)
                }
                if (owned != null) {
                    ImagePreviewCache.put(file, owned)
                }
            } catch (_: Exception) {
                // 查看页会按需重新加载
            } finally {
                Glide.with(context).clear(future)
                preparingImage = false
            }
            onOpenImage(file)
        }
    }

    // 其他格式交给外部应用：优先使用用户记住的默认应用，失效时回退到选择框。
    fun requestOpenExternal(file: File) {
        val mimeType = externalFileOpener.mimeTypeFor(file)
        val uri = externalFileOpener.uriFor(file)
        // FileProvider 生成失败时无法把文件交给外部应用。
        if (uri == null) {
            Toast.makeText(context, "无法生成文件访问地址", Toast.LENGTH_SHORT).show()
            return
        }

        val rememberedComponent = externalFileOpener.rememberedComponent(mimeType)
        // 记忆的应用仍有效且启动成功时直接打开，不再询问。
        if (rememberedComponent != null &&
            externalFileOpener.launch(uri, mimeType, rememberedComponent)
        ) {
            return
        }

        // 查询可处理应用需要跨进程通信，放到 IO 线程避免卡顿。
        scope.launch {
            val apps = withContext(Dispatchers.IO) {
                externalFileOpener.queryApps(uri, mimeType)
            }
            if (apps.isEmpty()) {
                Toast.makeText(context, "没有可打开此文件的应用", Toast.LENGTH_SHORT).show()
            } else {
                openWithRequest = OpenWithRequest(
                    file = file,
                    uri = uri,
                    mimeType = mimeType,
                    apps = apps,
                )
            }
        }
    }

    fun updateRemoteProgress(bytesDone: Long, totalBytes: Long) {
        if (totalBytes <= 0L) return
        val progress = (bytesDone.toFloat() / totalBytes).coerceIn(0f, 1f)
        scope.launch {
            remoteTransfer = remoteTransfer?.copy(progress = progress)
        }
    }

    fun buildRemoteGallery(entry: BrowserEntry): RemoteImageGallery? {
        val smbSource = source as? SmbBrowserSource ?: return null
        val remoteImages = sortedEntries.filter {
            it.file == null && ThumbnailSupport.isViewableImageName(it.name)
        }
        val index = remoteImages.indexOfFirst {
            it.name == entry.name && it.sizeBytes == entry.sizeBytes
        }
        if (index < 0) return null
        return RemoteImageGallery(
            connection = smbSource.connection,
            parentPath = currentPath,
            images = remoteImages.map { image ->
                RemoteGalleryImage(
                    name = image.name,
                    sizeBytes = image.sizeBytes,
                    lastModifiedMillis = image.lastModifiedMillis,
                )
            },
            initialIndex = index,
        )
    }

    fun handleOpenedRemoteFile(entry: BrowserEntry, file: File) {
        if (ThumbnailSupport.isViewableImage(file)) {
            requestOpenImage(
                file = file,
                remoteGallery = buildRemoteGallery(entry),
            )
        } else {
            requestOpenExternal(file)
        }
    }

    fun openRemoteEntry(entry: BrowserEntry) {
        // 命中本地缓存时直接打开，不显示下载进度。
        val cached = source.cachedLocalFile(entry, currentPath)
        if (cached != null) {
            handleOpenedRemoteFile(entry, cached)
            return
        }

        scope.launch {
            remoteTransfer = RemoteTransferState(
                title = "正在打开…",
                fileName = entry.name,
                progress = null,
            )
            try {
                val file = withContext(Dispatchers.IO) {
                    source.openFile(entry, currentPath, ::updateRemoteProgress)
                }
                remoteTransfer = null
                if (file == null) {
                    Toast.makeText(context, "无法打开远程文件", Toast.LENGTH_SHORT).show()
                } else {
                    handleOpenedRemoteFile(entry, file)
                }
            } catch (error: Exception) {
                remoteTransfer = null
                Toast.makeText(
                    context,
                    error.message ?: "打开远程文件失败",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    fun downloadRemoteEntry(entry: BrowserEntry) {
        scope.launch {
            remoteTransfer = RemoteTransferState(
                title = "正在下载…",
                fileName = entry.name,
                progress = null,
            )
            try {
                val file = withContext(Dispatchers.IO) {
                    source.downloadFile(entry, currentPath, ::updateRemoteProgress)
                }
                remoteTransfer = null
                if (file == null) {
                    Toast.makeText(context, "无法下载远程文件", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(
                        context,
                        "已下载到 ${file.absolutePath}",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            } catch (error: Exception) {
                remoteTransfer = null
                Toast.makeText(
                    context,
                    error.message ?: "下载失败",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    fun openEntry(entry: BrowserEntry) {
        val localFile = entry.file
        when {
            entry.isDirectory -> openDirectory(source.joinPath(currentPath, entry))
            localFile == null -> {
                // 远程文件默认点击直接打开，长按才显示下载操作。
                if (source.supportsRemoteActions) {
                    openRemoteEntry(entry)
                }
            }

            ThumbnailSupport.isViewableImage(localFile) -> requestOpenImage(localFile)
            else -> requestOpenExternal(localFile)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        // 入口根目录显示来源名称，子目录显示实际目录名。
                        Text(
                            text = source.displayTitle(currentPath),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = source.displayPath(currentPath),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = navigateUp) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                        )
                    }
                },
                actions = {
                    // 刷新按钮紧邻布局切换按钮，放在其左侧。
                    IconButton(
                        onClick = { refreshDirectory() },
                        enabled = hasAccess && !isRefreshing && !loading,
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "刷新当前目录",
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            // 切换布局并显示胶囊提示，不抖动也不触发触感。
                            val nextIsGrid = !isGrid
                            isGrid = nextIsGrid
                            preferences.edit()
                                .putBoolean(PREF_IS_GRID, nextIsGrid)
                                .apply()
                            actionHintText = if (nextIsGrid) "网格布局" else "列表布局"
                        },
                    ) {
                        Icon(
                            imageVector = if (isGrid) {
                                Icons.Rounded.ViewList
                            } else {
                                Icons.Rounded.GridView
                            },
                            contentDescription = if (isGrid) "切换为列表" else "切换为平铺",
                        )
                    }
                    IconButton(
                        onClick = {
                            // 控制以 . 开头的隐藏文件是否参与展示，并持久化选择。
                            val nextShowHidden = !showHiddenFiles
                            showHiddenFiles = nextShowHidden
                            preferences.edit()
                                .putBoolean(PREF_SHOW_HIDDEN, nextShowHidden)
                                .apply()
                            actionHintText = if (nextShowHidden) {
                                "隐藏文件已显示"
                            } else {
                                "隐藏文件不显示"
                            }
                        },
                    ) {
                        Icon(
                            imageVector = if (showHiddenFiles) {
                                Icons.Rounded.Visibility
                            } else {
                                Icons.Rounded.VisibilityOff
                            },
                            contentDescription = if (showHiddenFiles) {
                                "隐藏隐藏文件"
                            } else {
                                "显示隐藏文件"
                            },
                        )
                    }
                    Box {
                        IconButton(onClick = { sortMenuExpanded = true }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = "排序",
                            )
                        }
                        DropdownMenu(
                            expanded = sortMenuExpanded,
                            onDismissRequest = { sortMenuExpanded = false },
                        ) {
                            FileSortOption.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    trailingIcon = {
                                        if (sortOption == option) {
                                            Icon(Icons.Rounded.Check, contentDescription = null)
                                        }
                                    },
                                    onClick = {
                                        sortOption = option
                                        sortMenuExpanded = false
                                    },
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(if (ascending) "升序" else "降序") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (ascending) {
                                            Icons.Rounded.ArrowUpward
                                        } else {
                                            Icons.Rounded.ArrowDownward
                                        },
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    ascending = !ascending
                                    sortMenuExpanded = false
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        // 按权限、加载、错误、空目录的优先级决定页面内容。
        when {
            !hasAccess -> PermissionContent(
                title = source.permissionTitle,
                message = source.permissionMessage,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                onRequest = {
                    source.requestAccess(context) { permission ->
                        permissionLauncher.launch(permission)
                    }
                },
            )

            loading || !hasLoaded -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            )

            errorMessage != null -> ErrorContent(
                message = errorMessage.orEmpty(),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            )

            sortedEntries.isEmpty() -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                PullToRefreshBox(
                    isRefreshing = showPullRefreshIndicator,
                    onRefresh = { refreshDirectory(fromPull = true) },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        item {
                            EmptyDirectoryContent(
                                directoryPath = source.displayPath(currentPath),
                                modifier = Modifier.fillParentMaxSize(),
                            )
                        }
                    }
                }
                actionHintText?.let { text ->
                    HintCapsule(
                        text = text,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 16.dp),
                    )
                }
            }

            // 网格和列表共享同一份排序结果，仅呈现方式不同。
            else -> if (isGrid) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    PullToRefreshBox(
                        isRefreshing = showPullRefreshIndicator,
                        onRefresh = { refreshDirectory(fromPull = true) },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        // 双指捏合实时调整列数：内容跟手缩放，列数始终限制在 5–8。
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(gridColumns),
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    var lastBoundaryFeedbackAt = 0L

                                    awaitEachGesture {
                                        var pinchActive = false
                                        var pinchStartColumns = gridColumns
                                        var totalZoom = 1f

                                        // 每次新手势都从当前列数开始计算，并取消上一次未结束的回弹动画。
                                        gridScaleJob?.cancel()
                                        liveGridScale = 1f
                                        awaitFirstDown(requireUnconsumed = false)

                                        try {
                                            do {
                                                val event = awaitPointerEvent()
                                                val pressedCount = event.changes.count { it.pressed }

                                                // 第二根手指落下才进入捏合状态，单指仍然用于滚动。
                                                if (pressedCount >= 2) {
                                                    if (!pinchActive) {
                                                        pinchActive = true
                                                        gridZoomHintColumns = gridColumns
                                                    }
                                                }

                                                if (pinchActive) {
                                                    // 累计缩放限制在合理范围，防止异常事件造成列数突跳。
                                                    totalZoom = (totalZoom * event.calculateZoom())
                                                        .coerceIn(0.2f, 5f)

                                                    // 起始列数除以累计缩放得到目标列数，四舍五入后夹在 5–8。
                                                    val rawColumns = pinchStartColumns / totalZoom
                                                    val newColumns = rawColumns
                                                        .roundToInt()
                                                        .coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)

                                                    // 列数变化立即生效，不等松手。
                                                    if (newColumns != gridColumns) {
                                                        gridColumns = newColumns
                                                        gridZoomHintColumns = newColumns
                                                    }

                                                    // 用连续缩放抵消整数列跳变；到达边界后不再继续放大/缩小。
                                                    liveGridScale = if (
                                                        rawColumns <= MIN_GRID_COLUMNS ||
                                                        rawColumns >= MAX_GRID_COLUMNS
                                                    ) {
                                                        1f
                                                    } else {
                                                        newColumns * totalZoom / pinchStartColumns
                                                    }

                                                    // 只有超出边界才给反馈，正常换列保持安静。
                                                    if (rawColumns < MIN_GRID_COLUMNS - 0.05f ||
                                                        rawColumns > MAX_GRID_COLUMNS + 0.05f
                                                    ) {
                                                        val now = System.currentTimeMillis()
                                                        // 500ms 冷却，避免持续捏合时连续震动。
                                                        if (now - lastBoundaryFeedbackAt > 500L) {
                                                            lastBoundaryFeedbackAt = now
                                                            haptics.performHapticFeedback(
                                                                HapticFeedbackType.TextHandleMove,
                                                            )
                                                            shakeHint()
                                                        }
                                                    }

                                                    event.changes.forEach { it.consume() }
                                                }
                                            } while (event.changes.any { it.pressed })
                                        } finally {
                                            // 松手后才持久化最终列数，并把临时缩放回弹到 1x。
                                            if (pinchActive) {
                                                // 只有列数真正变化时才写偏好。
                                                if (gridColumns != pinchStartColumns) {
                                                    preferences.edit()
                                                        .putInt(PREF_GRID_COLUMNS, gridColumns)
                                                        .apply()
                                                }

                                                gridZoomHintColumns = null
                                                hintShakeJob?.cancel()

                                                val startScale = liveGridScale
                                                gridScaleJob = scope.launch {
                                                    animate(
                                                        initialValue = startScale,
                                                        targetValue = 1f,
                                                        animationSpec = tween(durationMillis = 180),
                                                    ) { value, _ ->
                                                        liveGridScale = value
                                                    }
                                                    liveGridScale = 1f
                                                }
                                            } else {
                                                gridZoomHintColumns = null
                                            }
                                        }
                                    }
                                }
                                .graphicsLayer {
                                    scaleX = liveGridScale
                                    scaleY = liveGridScale
                                },
                            contentPadding = PaddingValues(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                BrowserHeader(
                                    count = sortedEntries.size,
                                    sortLabel = sortLabel,
                                )
                            }
                            gridItems(
                                items = sortedEntries,
                                key = { it.name },
                            ) { entry ->
                                GridFileItem(
                                    entry = entry,
                                    source = source,
                                    parentPath = currentPath,
                                    onOpen = { openEntry(entry) },
                                    onLongClick = if (
                                        entry.file == null && source.supportsRemoteActions
                                    ) {
                                        { remoteActionEntry = entry }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }

                // 缩放期间叠加白色遮罩，只做视觉弱化，不拦截触摸。
                if (gridOverlayAlpha > 0.001f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.White.copy(alpha = gridOverlayAlpha)),
                    )
                }

                // 提示胶囊实时显示目标列数，边界抖动通过 translationX 实现。
                gridZoomHintColumns?.let { count ->
                    HintCapsule(
                        text = "每列 $count 个",
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 16.dp)
                            .graphicsLayer {
                                translationX = hintShake.value
                            },
                    )
                }

                // 布局或隐藏文件切换后的状态提示，不抖动。
                actionHintText?.let { text ->
                    HintCapsule(
                        text = text,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 16.dp),
                    )
                }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    PullToRefreshBox(
                        isRefreshing = showPullRefreshIndicator,
                        onRefresh = { refreshDirectory(fromPull = true) },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            item {
                                BrowserHeader(
                                    count = sortedEntries.size,
                                    sortLabel = sortLabel,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                                )
                            }
                            items(items = sortedEntries, key = { it.name }) { entry ->
                                FileRow(
                                    entry = entry,
                                    source = source,
                                    parentPath = currentPath,
                                    onOpen = { openEntry(entry) },
                                    onLongClick = if (
                                        entry.file == null && source.supportsRemoteActions
                                    ) {
                                        { remoteActionEntry = entry }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                    actionHintText?.let { text ->
                        HintCapsule(
                            text = text,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 16.dp),
                        )
                    }
                }
            }
        }
    }

    remoteActionEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { remoteActionEntry = null },
            title = {
                Text(
                    text = entry.name,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = { Text("选择打开或下载该远程文件") },
            confirmButton = {
                TextButton(
                    onClick = {
                        remoteActionEntry = null
                        openRemoteEntry(entry)
                    },
                ) {
                    Text("打开")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            remoteActionEntry = null
                            downloadRemoteEntry(entry)
                        },
                    ) {
                        Text("下载")
                    }
                    TextButton(onClick = { remoteActionEntry = null }) {
                        Text("取消")
                    }
                }
            },
        )
    }

    remoteTransfer?.let { transfer ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(transfer.title) },
            text = {
                Column {
                    Text(
                        text = transfer.fileName,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(12.dp))
                    val progress = transfer.progress
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "${(progress * 100).toInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {},
        )
    }

    openWithRequest?.let { request ->
        OpenWithDialog(
            file = request.file,
            apps = request.apps,
            onDismiss = { openWithRequest = null },
            onOpenOnce = { app ->
                openWithRequest = null
                if (!externalFileOpener.launch(request.uri, request.mimeType, app.component)) {
                    Toast.makeText(context, "打开失败", Toast.LENGTH_SHORT).show()
                }
            },
            onAlways = { app ->
                externalFileOpener.saveDefault(request.mimeType, app.component)
                openWithRequest = null
                if (!externalFileOpener.launch(request.uri, request.mimeType, app.component)) {
                    externalFileOpener.clearDefault(request.mimeType)
                    Toast.makeText(context, "打开失败，已清除默认应用", Toast.LENGTH_SHORT).show()
                }
            },
        )
    }
}

@Composable
private fun HintCapsule(
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.inverseSurface,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.inverseOnSurface,
        )
    }
}

@Composable
private fun BrowserHeader(
    count: Int,
    sortLabel: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = "共 $count 项 · $sortLabel",
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

// 文件名过长时省略中间部分，但保留扩展名；测量实际宽度以适配单行或双行。
@Composable
private fun FileNameText(
    name: String,
    style: TextStyle,
    maxLines: Int,
    preserveExtension: Boolean,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    BoxWithConstraints(modifier = modifier) {
        val maxWidthPx = constraints.maxWidth
        val displayName = remember(
            name,
            maxWidthPx,
            style,
            maxLines,
            preserveExtension,
            textMeasurer,
        ) {
            middleEllipsis(
                name = name,
                style = style,
                maxLines = maxLines,
                maxWidthPx = maxWidthPx,
                preserveExtension = preserveExtension,
                textMeasurer = textMeasurer,
            )
        }
        Text(
            text = displayName,
            style = style,
            maxLines = maxLines,
            overflow = TextOverflow.Clip,
        )
    }
}

private fun middleEllipsis(
    name: String,
    style: TextStyle,
    maxLines: Int,
    maxWidthPx: Int,
    preserveExtension: Boolean,
    textMeasurer: TextMeasurer,
): String {
    if (maxWidthPx <= 0 || maxWidthPx == Constraints.Infinity) return name

    fun fits(candidate: String): Boolean = !textMeasurer.measure(
        text = AnnotatedString(candidate),
        style = style,
        maxLines = maxLines,
        constraints = Constraints(maxWidth = maxWidthPx),
    ).hasVisualOverflow

    if (fits(name)) return name

    val extensionStart = name.lastIndexOf('.')
    val hasExtension = preserveExtension && extensionStart in 1 until name.lastIndex
    val base = if (hasExtension) name.substring(0, extensionStart) else name
    val suffix = if (hasExtension) name.substring(extensionStart) else ""

    var low = 0
    var high = base.codePointCount(0, base.length)
    var best = "…$suffix"
    while (low <= high) {
        val mid = (low + high) ushr 1
        val prefixEnd = base.offsetByCodePoints(0, mid)
        val candidate = base.substring(0, prefixEnd) + "…" + suffix
        if (fits(candidate)) {
            best = candidate
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return best
}

// 缩略图优先使用 PDF/APK 自定义解码，其余图片和视频交给 Glide。
@Composable
private fun FileThumbnail(
    entry: BrowserEntry,
    source: BrowserSource,
    parentPath: String,
    sizePx: Int,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val category = fileCategory(entry.name, entry.isDirectory)
    // 隐藏文件只淡化占位图标；有缩略图时仍正常显示，不做淡化。
    val isHidden = entry.name.startsWith(".")
    var remotePreviewFile by remember(
        entry.name,
        entry.sizeBytes,
        entry.lastModifiedMillis,
        parentPath,
    ) {
        mutableStateOf<File?>(null)
    }
    // SMB 图片 / PDF / APK 先下载到预览缓存，再复用本地缩略图管线。
    LaunchedEffect(
        entry.name,
        entry.sizeBytes,
        entry.lastModifiedMillis,
        parentPath,
        source,
    ) {
        remotePreviewFile = if (entry.file == null && source.supportsRemoteActions) {
            withContext(Dispatchers.IO) {
                source.previewFile(entry, parentPath)
            }
        } else {
            null
        }
    }
    val file = entry.file ?: remotePreviewFile
    val glideThumbnail = if (file != null) rememberGlideThumbnail(file, sizePx) else null
    var documentThumbnail by remember(
        file?.absolutePath,
        file?.length(),
        file?.lastModified(),
        sizePx,
    ) {
        mutableStateOf<Bitmap?>(null)
    }
    // PDF/APK 解码成本较高，放到协程中异步加载，避免阻塞列表滚动。
    LaunchedEffect(file?.absolutePath, file?.length(), file?.lastModified(), sizePx) {
        documentThumbnail = if (file != null && DocumentThumbnailLoader.supports(file)) {
            DocumentThumbnailLoader.load(context, file, sizePx)
        } else {
            null
        }
    }
    val thumbnail = documentThumbnail ?: glideThumbnail

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        if (thumbnail != null) {
            Image(
                bitmap = thumbnail.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = category.icon,
                contentDescription = null,
                tint = if (isHidden) category.tint.copy(alpha = 0.45f) else category.tint,
                // 无预览图时图标铺满缩略图区域，保持与缩略图一致的大小。
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

// 网格项点击按类型分流：目录进入、图片内置查看、其他交给外部应用。
@Composable
private fun GridFileItem(
    entry: BrowserEntry,
    source: BrowserSource,
    parentPath: String,
    onOpen: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                hapticFeedbackEnabled = false,
                onLongClickLabel = if (onLongClick != null) "下载" else null,
                onLongClick = onLongClick,
                onClick = onOpen,
            ),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column {
            FileThumbnail(
                entry = entry,
                source = source,
                parentPath = parentPath,
                sizePx = 400,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
            )
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                FileNameText(
                    name = entry.name,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 2,
                    preserveExtension = !entry.isDirectory,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

// 列表项与网格项保持相同的点击分流规则。
@Composable
private fun FileRow(
    entry: BrowserEntry,
    source: BrowserSource,
    parentPath: String,
    onOpen: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                hapticFeedbackEnabled = false,
                onLongClickLabel = if (onLongClick != null) "下载" else null,
                onLongClick = onLongClick,
                onClick = onOpen,
            )
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileThumbnail(
            entry = entry,
            source = source,
            parentPath = parentPath,
            sizePx = 160,
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            FileNameText(
                name = entry.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                preserveExtension = !entry.isDirectory,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (entry.isDirectory) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "进入 ${entry.name}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
    )
}

@Composable
private fun PermissionContent(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    onRequest: () -> Unit,
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onRequest) {
            Text("去授予权限")
        }
    }
}

@Composable
private fun ErrorContent(
    message: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("无法读取此目录", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun EmptyDirectoryContent(
    directoryPath: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Folder,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Text("此目录为空", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text = directoryPath,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

// 文件夹始终排在文件前，组内再按选择的字段和方向排序。
private fun sortEntries(
    entries: List<BrowserEntry>,
    option: FileSortOption,
    ascending: Boolean,
): List<BrowserEntry> {
    val comparator: Comparator<BrowserEntry> = when (option) {
        FileSortOption.NAME -> compareBy {
            it.name.lowercase(Locale.getDefault())
        }

        FileSortOption.SIZE -> compareBy {
            it.sizeBytes
        }

        FileSortOption.DATE -> compareBy {
            it.lastModifiedMillis
        }

        FileSortOption.TYPE -> compareBy<BrowserEntry> {
            if (it.isDirectory) {
                ""
            } else {
                it.name.substringAfterLast('.', "").lowercase(Locale.getDefault())
            }
        }.thenBy {
            it.name.lowercase(Locale.getDefault())
        }
    }
    val directed = if (ascending) comparator else comparator.reversed()
    return entries.sortedWith(
        compareBy<BrowserEntry> { !it.isDirectory }.then(directed),
    )
}

// 分类只影响图标与底色，不参与实际打开逻辑。
private fun fileCategory(name: String, isDirectory: Boolean): FileCategory {
    if (isDirectory) return FileCategory.FOLDER
    return when (name.substringAfterLast('.', "").lowercase(Locale.getDefault())) {
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg" ->
            FileCategory.IMAGE

        "mp4", "mkv", "avi", "mov", "webm", "flv", "m4v", "ts" ->
            FileCategory.VIDEO

        "mp3", "flac", "wav", "aac", "ogg", "m4a", "opus" ->
            FileCategory.AUDIO

        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md",
        "epub", "mobi", "csv" -> FileCategory.DOCUMENT

        "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso" ->
            FileCategory.ARCHIVE

        "apk" -> FileCategory.APK

        else -> FileCategory.OTHER
    }
}


