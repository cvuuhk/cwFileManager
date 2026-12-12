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

class ExternalFileOpener(private val context: Context) {

    private val packageManager = context.packageManager

    private val preferences = context.getSharedPreferences(
        OPEN_WITH_PREFERENCES,
        Context.MODE_PRIVATE,
    )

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

    fun uriFor(file: File): Uri? = runCatching {
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
    }.getOrNull()

    fun buildIntent(uri: Uri, mimeType: String, component: ComponentName? = null): Intent =
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri("", uri)
            if (component != null) {
                this.component = component
            }
        }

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

    fun rememberedComponent(mimeType: String): ComponentName? {
        val stored = preferences.getString(defaultKey(mimeType), null) ?: return null
        val component = ComponentName.unflattenFromString(stored)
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

        if (!valid) {
            clearDefault(mimeType)
            return null
        }
        return component
    }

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
