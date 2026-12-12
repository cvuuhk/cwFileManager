package com.chiwen.filemanager.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.chiwen.filemanager.data.SmbConnection
import com.chiwen.filemanager.data.SmbListResult
import com.chiwen.filemanager.data.SmbRepository
import com.chiwen.filemanager.data.SmbTransferResult
import java.io.File
import java.util.UUID
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * 文件浏览页的统一条目模型。
 * 本地文件保留 File 引用，远程文件只保留元数据。
 */
data class BrowserEntry(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val file: File? = null,
)

/**
 * 本地 / SMB 共用的数据源接口。
 * 文件浏览 UI 只依赖这里的方法，不直接区分 File 还是远程路径。
 */
interface BrowserSource {
    val initialPath: String
    val rootTitle: String
    val autoRequestPermission: Boolean
    val permissionTitle: String
    val permissionMessage: String

    suspend fun list(path: String): List<BrowserEntry>
    fun parentPath(path: String): String?
    fun displayTitle(path: String): String
    fun displayPath(path: String): String
    fun joinPath(parent: String, entry: BrowserEntry): String
    fun hasAccess(context: Context): Boolean
    fun requestAccess(context: Context, launchRuntimePermission: (String) -> Unit)

    val supportsRemoteActions: Boolean get() = false

    // 已落盘的本地副本；用于避免打开同一文件时再次显示进度。
    fun cachedLocalFile(entry: BrowserEntry, parentPath: String): File? = entry.file

    // 远程缩略图使用的本地副本；本地文件直接返回原文件。
    suspend fun previewFile(
        entry: BrowserEntry,
        parentPath: String,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): File? = entry.file

    // 打开前的本地副本；本地文件直接返回原文件。
    suspend fun openFile(
        entry: BrowserEntry,
        parentPath: String,
        onProgress: (Long, Long) -> Unit,
    ): File? = entry.file

    // 下载到用户可访问目录；本地源不需要实现。
    suspend fun downloadFile(
        entry: BrowserEntry,
        parentPath: String,
        onProgress: (Long, Long) -> Unit,
    ): File? = null
}

class LocalBrowserSource(
    override val initialPath: String,
    override val rootTitle: String,
) : BrowserSource {

    override val autoRequestPermission = false
    override val permissionTitle = "需要访问本地文件"
    override val permissionMessage =
        "Android 11 及以上需要“所有文件访问”权限，才能浏览本地目录和文件。"

    override suspend fun list(path: String): List<BrowserEntry> {
        val directory = File(path)
        if (!directory.exists()) throw IllegalStateException("目录不存在")
        if (!directory.isDirectory) throw IllegalStateException("路径不是目录")
        if (!directory.canRead()) throw SecurityException("没有读取此目录的权限")
        return directory.listFiles()
            ?.map { file ->
                BrowserEntry(
                    name = file.name,
                    isDirectory = file.isDirectory,
                    sizeBytes = file.length(),
                    lastModifiedMillis = file.lastModified(),
                    file = file,
                )
            }
            ?: throw IllegalStateException("无法列出目录内容")
    }

    override fun parentPath(path: String): String? =
        if (path == initialPath) null else File(path).parentFile?.absolutePath

    override fun displayTitle(path: String): String =
        if (path == initialPath) rootTitle else File(path).name

    override fun displayPath(path: String): String = path

    override fun joinPath(parent: String, entry: BrowserEntry): String =
        File(parent, entry.name).absolutePath

    override fun hasAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }

    override fun requestAccess(
        context: Context,
        launchRuntimePermission: (String) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val appSettings = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            ).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            runCatching {
                context.startActivity(appSettings)
            }.onFailure {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
                    )
                }
            }
        } else {
            launchRuntimePermission(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
}

class SmbBrowserSource(
    private val context: Context,
    val connection: SmbConnection,
    private val repository: SmbRepository,
) : BrowserSource {

    override val initialPath = ""
    override val rootTitle = connection.displayName
    override val autoRequestPermission = true
    override val permissionTitle = "需要局域网访问权限"
    override val permissionMessage =
        "Android 17 起访问 SMB 服务器需要允许“附近的设备”，请在系统设置中授权。"

    override val supportsRemoteActions = true

    private val previewCacheDir = File(context.cacheDir, "smb_previews").apply { mkdirs() }
    private val openCacheDir = File(context.cacheDir, "smb_open").apply { mkdirs() }
    private val previewSemaphore = Semaphore(10)

    init {
        // 清理异常中断后遗留的临时文件，避免缓存目录持续膨胀。
        val cutoff = System.currentTimeMillis() - 10 * 60 * 1000L
        previewCacheDir.listFiles()
            ?.filter { it.name.endsWith(".part") && it.lastModified() < cutoff }
            ?.forEach { it.delete() }
        openCacheDir.listFiles()
            ?.filter { it.name.endsWith(".part") && it.lastModified() < cutoff }
            ?.forEach { it.delete() }
    }

    override suspend fun list(path: String): List<BrowserEntry> {
        return when (val result = repository.listDirectory(connection, path)) {
            is SmbListResult.Success -> result.entries.map { entry ->
                BrowserEntry(
                    name = entry.name,
                    isDirectory = entry.isDirectory,
                    sizeBytes = entry.sizeBytes,
                    lastModifiedMillis = entry.lastModifiedMillis,
                )
            }

            is SmbListResult.Failure -> throw IllegalStateException(result.message)
        }
    }

    override fun parentPath(path: String): String? =
        if (path.isBlank()) null else parentSmbPath(path)

    override fun displayTitle(path: String): String =
        if (path.isBlank()) rootTitle else path.substringAfterLast('\\')

    override fun displayPath(path: String): String = buildString {
        append("\\\\")
        append(connection.host)
        append('\\')
        append(connection.share)
        if (path.isNotBlank()) {
            append('\\')
            append(path)
        }
    }

    override fun joinPath(parent: String, entry: BrowserEntry): String =
        if (parent.isBlank()) entry.name else "$parent\\${entry.name}"

    override fun hasAccess(context: Context): Boolean =
        Build.VERSION.SDK_INT < 37 ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_LOCAL_NETWORK,
            ) == PackageManager.PERMISSION_GRANTED

    override fun requestAccess(
        context: Context,
        launchRuntimePermission: (String) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT >= 37) {
            launchRuntimePermission(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    }

    override fun cachedLocalFile(entry: BrowserEntry, parentPath: String): File? {
        if (entry.isDirectory) return null
        val remotePath = joinPath(parentPath, entry)
        val target = if (isPreviewable(entry.name)) {
            previewCacheFile(entry, remotePath)
        } else {
            openCacheFile(entry, remotePath)
        }
        return target.takeIf { isUsableCache(it, entry) }
    }

    override suspend fun previewFile(
        entry: BrowserEntry,
        parentPath: String,
        onProgress: (Long, Long) -> Unit,
    ): File? {
        if (!isPreviewable(entry.name)) return null
        val remotePath = joinPath(parentPath, entry)
        val target = previewCacheFile(entry, remotePath)
        // 缓存命中不占用下载许可，避免被其他图片的下载任务排队阻塞。
        if (isUsableCache(target, entry)) return target

        return previewSemaphore.withPermit {
            // 等待期间其他任务可能已经完成同一张图片的下载。
            if (isUsableCache(target, entry)) {
                return@withPermit target
            }

            val temp = File(target.parentFile, "${target.name}.part")
            val result = repository.downloadFile(
                connection = connection,
                remotePath = remotePath,
                destination = temp,
                onProgress = onProgress,
            )
            if (result is SmbTransferResult.Success) {
                if (target.exists()) target.delete()
                if (temp.renameTo(target)) {
                    prunePreviewCache(keep = target)
                    target
                } else {
                    temp.delete()
                    null
                }
            } else {
                temp.delete()
                null
            }
        }
    }

    override suspend fun openFile(
        entry: BrowserEntry,
        parentPath: String,
        onProgress: (Long, Long) -> Unit,
    ): File? {
        if (entry.isDirectory) return null
        if (isPreviewable(entry.name)) {
            return previewFile(entry, parentPath, onProgress)
        }
        val remotePath = joinPath(parentPath, entry)
        val target = openCacheFile(entry, remotePath)
        if (isUsableCache(target, entry)) {
            return target
        }

        val temp = File(target.parentFile, "${target.name}.part")
        val result = repository.downloadFile(
            connection = connection,
            remotePath = remotePath,
            destination = temp,
            onProgress = onProgress,
        )
        if (result is SmbTransferResult.Failure) {
            temp.delete()
            throw IllegalStateException(result.message)
        }
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            temp.delete()
            throw IllegalStateException("无法保存远程文件")
        }
        pruneOpenCache(keep = target)
        return target
    }

    override suspend fun downloadFile(
        entry: BrowserEntry,
        parentPath: String,
        onProgress: (Long, Long) -> Unit,
    ): File? {
        if (entry.isDirectory) return null
        val remotePath = joinPath(parentPath, entry)
        val directory = downloadDirectory()
        val target = uniqueFile(directory, entry.name)
        val temp = File(directory, "${target.name}.part")
        val cached = if (isPreviewable(entry.name)) {
            previewCacheFile(entry, remotePath).takeIf {
                isUsableCache(it, entry)
            }
        } else {
            null
        }
        val result = if (cached != null) {
            try {
                cached.inputStream().use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                }
                onProgress(cached.length(), cached.length())
                SmbTransferResult.Success
            } catch (error: Exception) {
                temp.delete()
                throw error
            }
        } else {
            repository.downloadFile(
                connection = connection,
                remotePath = remotePath,
                destination = temp,
                onProgress = onProgress,
            )
        }
        if (result is SmbTransferResult.Failure) {
            temp.delete()
            throw IllegalStateException(result.message)
        }
        if (!temp.renameTo(target)) {
            temp.delete()
            throw IllegalStateException("无法保存到下载目录")
        }
        return target
    }

    private fun isUsableCache(file: File, entry: BrowserEntry): Boolean =
        file.isFile && file.length() == entry.sizeBytes

    private fun previewCacheFile(entry: BrowserEntry, remotePath: String): File {
        val key = "$remotePath|${entry.sizeBytes}|${entry.lastModifiedMillis}"
        val extension = entry.name.substringAfterLast('.', "").lowercase()
        val fileName = UUID.nameUUIDFromBytes(key.toByteArray()).toString() +
            if (extension.isNotEmpty()) ".$extension" else ""
        return File(previewCacheDir, fileName)
    }

    private fun openCacheFile(entry: BrowserEntry, remotePath: String): File {
        val key = "$remotePath|${entry.sizeBytes}|${entry.lastModifiedMillis}"
        val extension = entry.name.substringAfterLast('.', "").lowercase()
        val fileName = UUID.nameUUIDFromBytes(key.toByteArray()).toString() +
            if (extension.isNotEmpty()) ".$extension" else ""
        return File(openCacheDir, fileName)
    }

    private fun prunePreviewCache(keep: File? = null) {
        val maxBytes = 2L * 1024 * 1024 * 1024
        val files = previewCacheDir.listFiles()
            ?.filterNot { it.name.endsWith(".part") }
            ?.sortedBy { it.lastModified() }
            ?: return
        var totalBytes = files.sumOf { it.length() }
        for (file in files) {
            if (totalBytes <= maxBytes) break
            if (file == keep) continue
            totalBytes -= file.length()
            file.delete()
        }
    }

    private fun pruneOpenCache(keep: File? = null) {
        val maxBytes = 1L * 1024 * 1024 * 1024
        val files = openCacheDir.listFiles()
            ?.filterNot { it.name.endsWith(".part") }
            ?.sortedBy { it.lastModified() }
            ?: return
        var totalBytes = files.sumOf { it.length() }
        for (file in files) {
            if (totalBytes <= maxBytes) break
            if (file == keep) continue
            totalBytes -= file.length()
            file.delete()
        }
    }

    private fun downloadDirectory(): File {
        val publicDownloads = Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS,
        )
        val canUsePublic = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }
        if (canUsePublic && (publicDownloads.exists() || publicDownloads.mkdirs())) {
            return publicDownloads
        }
        return (context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "downloads")).apply { mkdirs() }
    }

    private fun uniqueFile(directory: File, name: String): File {
        var candidate = File(directory, name)
        if (!candidate.exists()) return candidate

        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""
        var index = 1
        while (true) {
            candidate = File(directory, "$base ($index)$extension")
            if (!candidate.exists()) return candidate
            index++
        }
    }

    private fun isPreviewable(name: String): Boolean {
        return when (name.substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif",
            "pdf", "apk",
            -> true

            else -> false
        }
    }
}

private fun parentSmbPath(path: String): String {
    val normalized = path.trim('\\')
    val separator = normalized.lastIndexOf('\\')
    return if (separator <= 0) "" else normalized.substring(0, separator)
}
