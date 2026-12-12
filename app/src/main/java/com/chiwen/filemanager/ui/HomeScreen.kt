package com.chiwen.filemanager.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chiwen.filemanager.data.SmbConnection
import com.chiwen.filemanager.data.SmbVersion
import com.chiwen.filemanager.ui.theme.ChiwenTheme
import java.util.Locale
import kotlin.math.roundToInt

// 首页负责本地入口导航，以及 SMB 连接的增删改和连接测试。
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    onOpenStorage: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenSmb: (SmbConnection) -> Unit = {},
) {
    val viewModel: SmbViewModel = viewModel()
    val context = LocalContext.current
    val savedConnections by viewModel.savedConnections.collectAsStateWithLifecycle()
    var showSmbDialog by remember { mutableStateOf(false) }
    var editingConnection by remember { mutableStateOf<SmbConnection?>(null) }
    var pendingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingTestConnection by remember { mutableStateOf<SmbConnection?>(null) }

    // 局域网权限结果回来后，继续刚才被挂起的 SMB 连接测试。
    val localNetworkPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val connection = pendingTestConnection
        pendingTestConnection = null
        // 对话框可能已被关闭，忽略迟到的权限回调，避免误发起测试。
        if (showSmbDialog) {
            if (granted && connection != null) {
                viewModel.testConnection(connection)
            } else if (!granted) {
                viewModel.reportLocalNetworkPermissionDenied()
            }
        }
    }

    HomeContent(
        connections = savedConnections,
        pendingDeleteId = pendingDeleteId,
        onAddSmbClick = {
            pendingDeleteId = null
            editingConnection = null
            viewModel.resetTestState()
            showSmbDialog = true
        },
        onEditSmbClick = { connection ->
            pendingDeleteId = null
            editingConnection = connection
            viewModel.resetTestState()
            showSmbDialog = true
        },
        onDeleteSmbClick = { connection ->
            // 第一次点击只标记待删除，第二次点击同一项才真正删除。
            if (pendingDeleteId == connection.id) {
                viewModel.deleteConnection(connection.id)
                pendingDeleteId = null
            } else {
                pendingDeleteId = connection.id
            }
        },
        onResetPendingDelete = { pendingDeleteId = null },
        onOpenSmbClick = { connection ->
            // 待删除状态下点击只取消删除，不进入远程目录。
            if (connection.id == pendingDeleteId) {
                pendingDeleteId = null
            } else if (pendingDeleteId == null) {
                onOpenSmb(connection)
            }
        },
        onOpenStorage = onOpenStorage,
        onOpenDownloads = onOpenDownloads,
        modifier = modifier,
    )

    if (showSmbDialog) {
        SmbConnectionDialog(
            initialConnection = editingConnection,
            testState = viewModel.testState,
            onDismiss = {
                showSmbDialog = false
                editingConnection = null
                pendingTestConnection = null
                viewModel.resetTestState()
            },
            onResetTest = viewModel::resetTestState,
            onTest = { connection ->
                // target 37 起访问局域网必须动态申请权限；低版本系统没有该限制。
                val needsLocalNetworkPermission =
                    Build.VERSION.SDK_INT >= 37 &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.ACCESS_LOCAL_NETWORK,
                        ) != PackageManager.PERMISSION_GRANTED

                // 先挂起待测试连接，等权限结果回来后再继续。
                if (needsLocalNetworkPermission) {
                    pendingTestConnection = connection
                    localNetworkPermissionLauncher.launch(
                        Manifest.permission.ACCESS_LOCAL_NETWORK,
                    )
                } else {
                    viewModel.testConnection(connection)
                }
            },
            onSave = { connection ->
                viewModel.saveConnection(connection) {
                    showSmbDialog = false
                    editingConnection = null
                    pendingTestConnection = null
                    viewModel.resetTestState()
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeContent(
    connections: List<SmbConnection>,
    pendingDeleteId: String?,
    onAddSmbClick: () -> Unit,
    onEditSmbClick: (SmbConnection) -> Unit,
    onDeleteSmbClick: (SmbConnection) -> Unit,
    onResetPendingDelete: () -> Unit,
    onOpenSmbClick: (SmbConnection) -> Unit,
    onOpenStorage: () -> Unit,
    onOpenDownloads: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(pendingDeleteId) {
                // 待删除状态下点击空白处取消，避免误删连接。
                if (pendingDeleteId != null) {
                    detectTapGestures(onTap = { onResetPendingDelete() })
                }
            },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "螭吻文件管理器",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                actions = {
                    IconButton(onClick = onResetPendingDelete) {
                        Icon(Icons.Rounded.Settings, contentDescription = "设置")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddSmbClick,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("添加 SMB 连接") },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                top = innerPadding.calculateTopPadding(),
                end = 20.dp,
                bottom = innerPadding.calculateBottomPadding() + 88.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item { StorageCard() }
            item { SectionHeader(title = "本地") }
            item {
                LocalShortcuts(
                    onMainStorageClick = {
                        onResetPendingDelete()
                        onOpenStorage()
                    },
                    onDownloadsClick = {
                        onResetPendingDelete()
                        onOpenDownloads()
                    },
                    onTrashClick = onResetPendingDelete,
                )
            }
            item { SectionHeader(title = "SMB / NAS") }
            if (connections.isEmpty()) {
                item { EmptySmbCard() }
            } else {
                items(items = connections, key = { it.id }) { connection ->
                    SmbConnectionCard(
                        connection = connection,
                        isPendingDelete = connection.id == pendingDeleteId,
                        onOpen = { onOpenSmbClick(connection) },
                        onEdit = { onEditSmbClick(connection) },
                        onDelete = { onDeleteSmbClick(connection) },
                    )
                }
            }
        }
    }
}

// 内部存储容量与占用比例，数据来自 /data 分区的 StatFs。
@Composable
private fun StorageCard() {
    val stats = rememberInternalStorageStats()
    val hasStorageData = stats.totalBytes > 0L
    val storageSummary = if (hasStorageData) {
        "${formatStorageSize(stats.usedBytes)} 已用 / ${formatStorageSize(stats.totalBytes)}"
    } else {
        "无法读取存储信息"
    }
    val percentText = if (hasStorageData) {
        "${(stats.usedFraction * 100).roundToInt()}%"
    } else {
        "--"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Storage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "内部存储",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = storageSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = percentText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(16.dp))
            LinearProgressIndicator(
                progress = { stats.usedFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
            )
        }
    }
}

private data class InternalStorageStats(
    val usedBytes: Long,
    val totalBytes: Long,
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) {
            (usedBytes.toDouble() / totalBytes).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
}

// 与 cx 的做法一致：读取 /data 分区，已用 = 总容量 - 可用容量。
private fun readInternalStorageStats(): InternalStorageStats = runCatching {
    val statFs = StatFs(Environment.getDataDirectory().absolutePath)
    val totalBytes = statFs.totalBytes
    val availableBytes = statFs.availableBytes
    InternalStorageStats(
        usedBytes = (totalBytes - availableBytes).coerceAtLeast(0L),
        totalBytes = totalBytes,
    )
}.getOrElse {
    InternalStorageStats(usedBytes = 0L, totalBytes = 0L)
}

@Composable
private fun rememberInternalStorageStats(): InternalStorageStats {
    var stats by remember { mutableStateOf(readInternalStorageStats()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                stats = readInternalStorageStats()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    return stats
}

// 存储容量按十进制 GB 展示，与系统设置中的容量口径更接近。
private fun formatStorageSize(bytes: Long): String =
    String.format(Locale.getDefault(), "%.1f GB", bytes / 1_000_000_000.0)

@Composable
private fun EmptySmbCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Router,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "尚未连接 SMB 服务器",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun SmbConnectionCard(
    connection: SmbConnection,
    isPendingDelete: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val containerColor = if (isPendingDelete) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val contentColor = if (isPendingDelete) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val iconContainerColor = if (isPendingDelete) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val iconTint = if (isPendingDelete) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        border = if (isPendingDelete) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.error)
        } else {
            null
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(iconContainerColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Router,
                    contentDescription = null,
                    tint = iconTint,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = connection.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (isPendingDelete) {
                    Text(
                        text = "再次点击删除按钮确认删除",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Spacer(Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        InfoTag(connection.endpoint)
                        if (connection.share.isNotBlank()) {
                            InfoTag(connection.share)
                        }
                        InfoTag(connection.version.label)
                    }
                }
            }
            IconButton(onClick = onEdit) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "编辑 ${connection.displayName}",
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = if (isPendingDelete) {
                        Icons.Rounded.Delete
                    } else {
                        Icons.Rounded.DeleteOutline
                    },
                    contentDescription = if (isPendingDelete) {
                        "确认删除 ${connection.displayName}"
                    } else {
                        "删除 ${connection.displayName}"
                    },
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun InfoTag(text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LocalShortcuts(
    onMainStorageClick: () -> Unit,
    onDownloadsClick: () -> Unit,
    onTrashClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LocalShortcutItem(
                label = "主存",
                icon = Icons.Rounded.Storage,
                tint = Color(0xFF1E88E5),
                onClick = onMainStorageClick,
            )
            LocalShortcutItem(
                label = "下载",
                icon = Icons.Rounded.Download,
                tint = Color(0xFF43A047),
                onClick = onDownloadsClick,
            )
            LocalShortcutItem(
                label = "回收站",
                icon = Icons.Rounded.DeleteOutline,
                tint = Color(0xFFE53935),
                onClick = onTrashClick,
            )
        }
    }
}

@Composable
private fun LocalShortcutItem(
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
    )
}

@Preview(showBackground = true, widthDp = 800, heightDp = 1200)
@Composable
private fun HomeScreenPreview() {
    ChiwenTheme(dynamicColor = false) {
        HomeContent(
            connections = emptyList(),
            pendingDeleteId = null,
            onAddSmbClick = {},
            onEditSmbClick = {},
            onDeleteSmbClick = {},
            onResetPendingDelete = {},
            onOpenSmbClick = {},
            onOpenStorage = {},
            onOpenDownloads = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 800, heightDp = 1200)
@Composable
private fun HomeScreenSavedPreview() {
    ChiwenTheme(dynamicColor = false) {
        HomeContent(
            connections = listOf(
                SmbConnection(
                    displayName = "家里 NAS",
                    host = "192.168.1.101",
                    port = 445,
                    username = "admin",
                    version = SmbVersion.AUTO,
                ),
                SmbConnection(
                    displayName = "公司 NAS",
                    host = "nas.company.lan",
                    port = 445,
                    version = SmbVersion.SMB3,
                ),
            ),
            pendingDeleteId = null,
            onAddSmbClick = {},
            onEditSmbClick = {},
            onDeleteSmbClick = {},
            onResetPendingDelete = {},
            onOpenSmbClick = {},
            onOpenStorage = {},
            onOpenDownloads = {},
        )
    }
}
