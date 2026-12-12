package com.chiwen.filemanager.ui

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.chiwen.filemanager.data.SmbRepository
import com.chiwen.filemanager.ui.theme.ChiwenTheme
import com.chiwen.filemanager.util.ImageGallerySession
import java.io.File

// 独立的全屏看图 Activity：接收当前图片路径，并复用浏览器的图库会话。
class ImageActivity : ComponentActivity() {

    private var closing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(EXTRA_PATH).orEmpty()
        // 缺少路径时直接结束，避免展示空白页。
        if (path.isEmpty()) {
            finish()
            return
        }

        // 系统栏始终显示，但背景透明，让图片内容延伸到状态栏下面。
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        // SMB 图片会话：图库条目由远程路径组成，当前页按需下载，已下载的走预览缓存。
        val remoteGallery = ImageGallerySession.remoteSnapshot()
        if (remoteGallery != null) {
            val source = SmbBrowserSource(
                context = this,
                connection = remoteGallery.connection,
                repository = SmbRepository(this),
            )
            setContent {
                ChiwenTheme {
                    RemoteImageGalleryScreen(
                        gallery = remoteGallery,
                        source = source,
                        onBack = { closeViewer() },
                    )
                }
            }
            return
        }

        val (sessionImages, _) = ImageGallerySession.snapshot()
        // 有匹配的图库会话时沿用其顺序；否则至少显示当前这一张。
        val images = if (sessionImages.any { it.absolutePath == path }) {
            sessionImages
        } else {
            listOf(File(path))
        }
        val initialIndex = images
            .indexOfFirst { it.absolutePath == path }
            .coerceAtLeast(0)

        setContent {
            ChiwenTheme {
                ImageGalleryScreen(
                    images = images,
                    initialIndex = initialIndex,
                    onBack = { closeViewer() },
                )
            }
        }
    }

    // 系统栏不需要恢复，直接结束，保证返回立即跟手。
    private fun closeViewer() {
        // 防止返回键和系统手势同时触发重复结束。
        if (closing) return
        closing = true
        // 返回文件管理页时复用已有列表，避免重新遍历目录。
        ImageGallerySession.skipNextBrowserReload()
        finish()
    }

    override fun finish() {
        super.finish()
        overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_PATH = "extra_path"
    }
}
