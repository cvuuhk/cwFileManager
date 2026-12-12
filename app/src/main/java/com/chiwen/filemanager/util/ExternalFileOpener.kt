package com.chiwen.filemanager.util

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import java.io.File
import java.util.Locale

data class OpenWithApp(
    val component: ComponentName,
    val label: String,
    val icon: Bitmap?,
)

// 外部打开：负责 MIME 判定、FileProvider URI、候选应用查询和“始终”记忆校验。
class ExternalFileOpener(private val context: Context) {

    private val packageManager = context.packageManager

    private val preferences = context.getSharedPreferences(
        OPEN_WITH_PREFERENCES,
        Context.MODE_PRIVATE,
    )

    // 系统 MIME 库对部分扩展名识别不全，先查自定义映射，再回退到系统表。
    fun mimeTypeFor(file: File): String {
        val extension = file.extension.lowercase(Locale.getDefault())
        val custom = when (extension) {
            "mkv" -> "video/x-matroska"
            "m4v" -> "video/mp4"
            "apk", "apks", "xapk" -> "application/vnd.android.package-archive"
            "epub" -> "application/epub+zip"
            "mobi" -> "application/x-mobipocket-ebook"
            "7z" -> "application/x-7z-compressed"
            "rar" -> "application/x-rar-compressed"
            "iso" -> "application/x-iso9660-image"
            "md" -> "text/markdown"
            "log", "ini", "conf" -> "text/plain"
            else -> null
        }
        return custom
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: "application/octet-stream"
    }

    // FileProvider 只共享配置过的路径，生成失败时由调用方提示。
    fun uriFor(file: File): Uri? = runCatching {
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
    }.getOrNull()

    // 显式 Component 用于“仅一次 / 默认应用”，为空时交给系统解析；ClipData 兼容部分应用的权限校验。
    fun buildIntent(uri: Uri, mimeType: String, component: ComponentName? = null): Intent =
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri("", uri)
            if (component != null) {
                this.component = component
            }
        }

    // 查询能处理该 MIME 的应用；去重后按名称排序，便于用户查找。
    fun queryApps(uri: Uri, mimeType: String): List<OpenWithApp> {
        val intent = buildIntent(uri, mimeType)
        return packageManager
            .queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .mapNotNull { resolveInfo ->
                val activityInfo = resolveInfo.activityInfo ?: return@mapNotNull null
                val component = ComponentName(
                    activityInfo.packageName,
                    activityInfo.name,
                )
                val label = resolveInfo.loadLabel(packageManager).toString()
                val icon = runCatching {
                    resolveInfo.loadIcon(packageManager)
                        .toBitmap(96, 96, Bitmap.Config.ARGB_8888)
                }.getOrNull()

                OpenWithApp(
                    component = component,
                    label = label,
                    icon = icon,
                )
            }
            .distinctBy { it.component }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }
    }

    // 读取并校验记忆的应用；目标被卸载或禁用时清除记录并返回 null。
    fun rememberedComponent(mimeType: String): ComponentName? {
        val stored = preferences.getString(defaultKey(mimeType), null) ?: return null
        val component = ComponentName.unflattenFromString(stored)
        // 存储内容损坏或格式变化，直接清除。
        if (component == null) {
            clearDefault(mimeType)
            return null
        }

        val valid = runCatching {
            val activityInfo = packageManager.getActivityInfo(component, 0)
            val applicationInfo = packageManager.getApplicationInfo(
                component.packageName,
                0,
            )
            activityInfo.enabled && activityInfo.exported && applicationInfo.enabled
        }.getOrDefault(false)

        // 目标 Activity 或所属应用不可用时视为失效，避免下次启动失败。
        if (!valid) {
            clearDefault(mimeType)
            return null
        }
        return component
    }

    // “始终”按 MIME 类型记忆一个 Component，而不是修改系统默认应用。
    fun saveDefault(mimeType: String, component: ComponentName) {
        preferences.edit()
            .putString(defaultKey(mimeType), component.flattenToString())
            .apply()
    }

    fun clearDefault(mimeType: String) {
        preferences.edit()
            .remove(defaultKey(mimeType))
            .apply()
    }

    // 启动失败（应用被卸载、禁用等）时清除记忆，让调用方回退到选择框。
    fun launch(uri: Uri, mimeType: String, component: ComponentName?): Boolean {
        return try {
            context.startActivity(buildIntent(uri, mimeType, component))
            true
        } catch (_: ActivityNotFoundException) {
            if (component != null) clearDefault(mimeType)
            false
        } catch (_: SecurityException) {
            if (component != null) clearDefault(mimeType)
            false
        } catch (_: IllegalArgumentException) {
            if (component != null) clearDefault(mimeType)
            false
        }
    }

    private fun defaultKey(mimeType: String): String = "default:$mimeType"

    private companion object {
        const val OPEN_WITH_PREFERENCES = "external_open_preferences"
    }
}
