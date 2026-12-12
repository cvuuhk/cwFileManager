package com.chiwen.filemanager.ui

import android.app.ActivityOptions
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chiwen.filemanager.data.SmbConnection
import com.chiwen.filemanager.data.SmbRepository

// SMB 页面只负责加载连接，目录浏览 UI 完全复用 BrowserScreen。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmbBrowserScreen(
    connectionId: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val repository = remember { SmbRepository(context) }
    var connection by remember { mutableStateOf<SmbConnection?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(connectionId) {
        connection = runCatching { repository.connectionById(connectionId) }.getOrNull()
        loading = false
    }

    BackHandler { onBack() }

    when {
        loading -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }

        connection == null -> Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("SMB") },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "返回",
                            )
                        }
                    },
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "无法打开连接",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "SMB 连接不存在或已被删除",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        else -> {
            val current = connection ?: return
            val source = remember(current, context) {
                SmbBrowserSource(context, current, repository)
            }
            BrowserScreen(
                source = source,
                onBack = onBack,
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
