package com.chiwen.filemanager.ui

import android.app.ActivityOptions
import android.content.Intent
import android.os.Environment
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import java.io.File

@Composable
fun CwFileManagerApp() {
    val navController = rememberNavController()

    // 全局关闭导航转场，返回文件列表或看图页时不会出现页面滑动。
    NavHost(
        navController = navController,
        startDestination = "home",
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None },
    ) {
        composable("home") {
            HomeScreen(
                onOpenStorage = { navController.navigate("browser/storage") },
                onOpenDownloads = { navController.navigate("browser/downloads") },
                onOpenSmb = { connection ->
                    navController.navigate("smb/${connection.id}")
                },
            )
        }
        // SMB 远程浏览页只传连接 id，凭据由页面从 DataStore 重新读取。
        composable(
            route = "smb/{connectionId}",
            arguments = listOf(
                navArgument("connectionId") { type = NavType.StringType },
            ),
        ) { entry ->
            SmbBrowserScreen(
                connectionId = entry.arguments?.getString("connectionId").orEmpty(),
                onBack = { navController.popBackStack() },
            )
        }
        // “内部存储”和“下载”复用同一个浏览器，仅初始目录与标题不同。
        composable(
            route = "browser/{root}",
            arguments = listOf(
                navArgument("root") { type = NavType.StringType },
            ),
        ) { entry ->
            val context = LocalContext.current
            val root = entry.arguments?.getString("root").orEmpty()
            // 下载入口直接落到公共下载目录，其余入口使用内部存储根目录。
            val initialDirectory = if (root == "downloads") {
                downloadsDirectory()
            } else {
                storageDirectory()
            }
            FileBrowserScreen(
                initialPath = initialDirectory.absolutePath,
                rootTitle = if (root == "downloads") "下载" else "内部存储",
                onBack = { navController.popBackStack() },
                onOpenImage = { file ->
                    // 看图使用独立 Activity，并以 0 时长自定义动画避免默认转场。
                    val intent = Intent(context, ImageActivity::class.java)
                        .putExtra(ImageActivity.EXTRA_PATH, file.absolutePath)
                    context.startActivity(
                        intent,
                        ActivityOptions.makeCustomAnimation(context, 0, 0).toBundle(),
                    )
                },
            )
        }
    }
}

@Suppress("DEPRECATION")
private fun downloadsDirectory(): File =
    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)

@Suppress("DEPRECATION")
private fun storageDirectory(): File =
    Environment.getExternalStorageDirectory()
