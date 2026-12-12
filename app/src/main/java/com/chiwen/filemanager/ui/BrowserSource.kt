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
import java.io.File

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
    private val connection: SmbConnection,
    private val repository: SmbRepository,
) : BrowserSource {

    override val initialPath = ""
    override val rootTitle = connection.displayName
    override val autoRequestPermission = true
    override val permissionTitle = "需要局域网访问权限"
    override val permissionMessage =
        "Android 17 起访问 SMB 服务器需要允许“附近的设备”，请在系统设置中授权。"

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
}

private fun parentSmbPath(path: String): String {
    val normalized = path.trim('\\')
    val separator = normalized.lastIndexOf('\\')
    return if (separator <= 0) "" else normalized.substring(0, separator)
}
