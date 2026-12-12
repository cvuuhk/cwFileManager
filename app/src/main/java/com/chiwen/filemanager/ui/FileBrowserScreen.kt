package com.chiwen.filemanager.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bumptech.glide.Glide
import com.bumptech.glide.signature.ObjectKey
import com.chiwen.filemanager.util.DocumentThumbnailLoader
import com.chiwen.filemanager.util.ImageGallerySession
import com.chiwen.filemanager.util.ImagePreviewCache
import com.chiwen.filemanager.util.ThumbnailSupport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val browserDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileBrowserScreen(
    initialPath: String,
    rootTitle: String,
    onBack: () -> Unit,
    onOpenImage: (File) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preparingImage by remember { mutableStateOf(false) }
    var currentPath by rememberSaveable(initialPath) { mutableStateOf(initialPath) }
    val currentDirectory = remember(currentPath) { File(currentPath) }

    var hasAccess by remember { mutableStateOf(hasStorageAccess(context)) }
    var entries by remember { mutableStateOf<List<File>>(emptyList()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var hasLoaded by remember { mutableStateOf(false) }
    var reloadToken by remember { mutableIntStateOf(0) }
    var wasPaused by remember { mutableStateOf(false) }

    var sortOption by rememberSaveable { mutableStateOf(FileSortOption.NAME) }
    var ascending by rememberSaveable { mutableStateOf(true) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasAccess = granted
        reloadToken++
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> wasPaused = true
                Lifecycle.Event.ON_RESUME -> {
                    if (wasPaused) {
                        wasPaused = false
                        hasAccess = hasStorageAccess(context)
                        hasLoaded = false
                        loading = true
                        reloadToken++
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

    LaunchedEffect(hasAccess, currentPath, reloadToken) {
        if (!hasAccess) {
            entries = emptyList()
            errorMessage = null
            hasLoaded = false
            loading = false
            return@LaunchedEffect
        }
        loading = true
        hasLoaded = false
        errorMessage = null
        runCatching { withContext(Dispatchers.IO) { loadDirectory(currentDirectory) } }
            .onSuccess { loaded ->
                entries = loaded
                errorMessage = null
            }
            .onFailure { error ->
                entries = emptyList()
                errorMessage = error.message ?: "无法读取此目录"
            }
        hasLoaded = true
        loading = false
    }

    val sortedEntries = remember(entries, sortOption, ascending) {
        sortEntries(entries, sortOption, ascending)
    }
    val sortLabel = "${sortOption.label}${if (ascending) " ↑" else " ↓"}"

    val canGoUp = currentPath != initialPath && currentDirectory.parentFile != null

    fun openDirectory(path: String) {
        entries = emptyList()
        errorMessage = null
        hasLoaded = false
        loading = true
        currentPath = path
    }

    val navigateUp: () -> Unit = {
        if (canGoUp) {
            openDirectory(currentDirectory.parentFile?.absolutePath ?: initialPath)
        } else {
            onBack()
        }
    }

    BackHandler {
        if (canGoUp) {
            openDirectory(currentDirectory.parentFile?.absolutePath ?: initialPath)
        } else {
            onBack()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (currentPath == initialPath) rootTitle else currentDirectory.name,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = currentDirectory.absolutePath,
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
        when {
            !hasAccess -> PermissionContent(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                onRequest = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        openAllFilesAccessSettings(context)
                    } else {
                        legacyPermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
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

            sortedEntries.isEmpty() -> EmptyDirectoryContent(
                directory = currentDirectory,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            )

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                item {
                    Text(
                        text = "共 ${sortedEntries.size} 项 · $sortLabel",
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(items = sortedEntries, key = { it.absolutePath }) { file ->
                    FileRow(
                        file = file,
                        onOpenDirectory = {
                            if (file.isDirectory) {
                                openDirectory(file.absolutePath)
                            }
                        },
                        onOpenImage = {
                            if (!preparingImage) {
                                preparingImage = true
                                val images = sortedEntries
                                    .filter { ThumbnailSupport.isViewableImage(it) }
                                    .ifEmpty { listOf(file) }
                                val initialIndex = images
                                    .indexOfFirst { it.absolutePath == file.absolutePath }
                                    .coerceAtLeast(0)
                                ImageGallerySession.set(images, initialIndex)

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
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FileRow(
    file: File,
    onOpenDirectory: () -> Unit,
    onOpenImage: () -> Unit,
) {
    val context = LocalContext.current
    val category = fileCategory(file)
    val isViewableImage = ThumbnailSupport.isViewableImage(file)
    val rowClickable = file.isDirectory || isViewableImage
    val glideThumbnail = rememberGlideThumbnail(file)
    var documentThumbnail by remember(file.absolutePath, file.length(), file.lastModified()) {
        mutableStateOf<Bitmap?>(null)
    }
    LaunchedEffect(file.absolutePath, file.length(), file.lastModified()) {
        documentThumbnail = if (DocumentThumbnailLoader.supports(file)) {
            DocumentThumbnailLoader.load(context, file)
        } else {
            null
        }
    }
    val thumbnail = documentThumbnail ?: glideThumbnail

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = rowClickable) {
                when {
                    file.isDirectory -> onOpenDirectory()
                    isViewableImage -> onOpenImage()
                }
            }
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(category.tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            val bitmap = thumbnail
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = category.icon,
                    contentDescription = null,
                    tint = category.tint,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (file.isDirectory) {
                    "文件夹"
                } else {
                    "${formatFileSize(file.length())} · " +
                        browserDateFormat.format(Date(file.lastModified()))
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (file.isDirectory) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "进入 ${file.name}",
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
            text = "需要访问本地文件",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Android 11 及以上需要“所有文件访问”权限，才能浏览本地目录和文件。",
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
    directory: File,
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
            text = directory.absolutePath,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private fun hasStorageAccess(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED
    }

private fun openAllFilesAccessSettings(context: Context) {
    val appSettings = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
        data = Uri.parse("package:${context.packageName}")
    }
    runCatching {
        context.startActivity(appSettings)
    }.onFailure {
        try {
            context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        } catch (_: Exception) {
            // 无法打开系统设置时保持当前页面
        }
    }
}

private fun loadDirectory(directory: File): List<File> {
    if (!directory.exists()) throw IllegalStateException("目录不存在")
    if (!directory.isDirectory) throw IllegalStateException("路径不是目录")
    if (!directory.canRead()) throw SecurityException("没有读取此目录的权限")
    return directory.listFiles()?.toList()
        ?: throw IllegalStateException("无法列出目录内容")
}

private fun sortEntries(
    entries: List<File>,
    option: FileSortOption,
    ascending: Boolean,
): List<File> {
    val comparator: Comparator<File> = when (option) {
        FileSortOption.NAME -> compareBy {
            it.name.lowercase(Locale.getDefault())
        }

        FileSortOption.SIZE -> compareBy {
            it.length()
        }

        FileSortOption.DATE -> compareBy {
            it.lastModified()
        }

        FileSortOption.TYPE -> compareBy<File> {
            if (it.isDirectory) "" else it.extension.lowercase(Locale.getDefault())
        }.thenBy {
            it.name.lowercase(Locale.getDefault())
        }
    }
    val directed = if (ascending) comparator else comparator.reversed()
    return entries.sortedWith(
        compareBy<File> { !it.isDirectory }.then(directed),
    )
}

private fun fileCategory(file: File): FileCategory {
    if (file.isDirectory) return FileCategory.FOLDER
    return when (file.extension.lowercase(Locale.getDefault())) {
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

private fun formatFileSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble() / 1024.0
    var unitIndex = 0
    while (value >= 1024 && unitIndex < units.lastIndex) {
        value /= 1024.0
        unitIndex++
    }
    return String.format(Locale.getDefault(), "%.1f %s", value, units[unitIndex])
}
