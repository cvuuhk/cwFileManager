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
            )
        }
        composable(
            route = "browser/{root}",
            arguments = listOf(
                navArgument("root") { type = NavType.StringType },
            ),
        ) { entry ->
            val context = LocalContext.current
            val root = entry.arguments?.getString("root").orEmpty()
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
