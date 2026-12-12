package com.chiwen.filemanager.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.chiwen.filemanager.ui.theme.ChiwenTheme
import com.chiwen.filemanager.util.ImageGallerySession
import java.io.File

class ImageActivity : ComponentActivity() {

    private var closing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(EXTRA_PATH).orEmpty()
        if (path.isEmpty()) {
            finish()
            return
        }

        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        val (sessionImages, _) = ImageGallerySession.snapshot()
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

    private fun closeViewer() {
        if (closing) return
        closing = true

        WindowCompat.getInsetsController(window, window.decorView)
            .show(WindowInsetsCompat.Type.systemBars())

        window.decorView.postDelayed(
            { finish() },
            300L,
        )
    }

    override fun finish() {
        super.finish()
        overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_PATH = "extra_path"
    }
}
