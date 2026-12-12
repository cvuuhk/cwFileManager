package com.chiwen.filemanager.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chiwen.filemanager.data.SmbConnection
import com.chiwen.filemanager.data.SmbVersion
import com.chiwen.filemanager.ui.theme.ChiwenTheme

@Composable
fun HomeScreen(modifier: Modifier = Modifier) {
    val viewModel: SmbViewModel = viewModel()
    val context = LocalContext.current
    val savedConnections by viewModel.savedConnections.collectAsStateWithLifecycle()
    var showSmbDialog by remember { mutableStateOf(false) }
    var editingConnection by remember { mutableStateOf<SmbConnection?>(null) }
    var pendingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingTestConnection by remember { mutableStateOf<SmbConnection?>(null) }

    val localNetworkPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val connection = pendingTestConnection
        pendingTestConnection = null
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
            if (pendingDeleteId == connection.id) {
                viewModel.deleteConnection(connection.id)
                pendingDeleteId = null
            } else {
                pendingDeleteId = connection.id
            }
        },
        onResetPendingDelete = { pendingDeleteId = null },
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
                val needsLocalNetworkPermission =
                    Build.VERSION.SDK_INT >= 37 &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.ACCESS_LOCAL_NETWORK,
                        ) != PackageManager.PERMISSION_GRANTED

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
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(pendingDeleteId) {
                if (pendingDeleteId != null) {
                    detectTapGestures(onTap = { onResetPendingDelete() })
                }
            },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            LargeTopAppBar(
                title = {
                    Column {
                        Text(
                            text = "螭吻",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "SMB 高速文件管理",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onResetPendingDelete) {
                        Icon(Icons.Rounded.Search, contentDescription = "搜索")
                    }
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
                onClick = onResetPendingDelete,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("新建") },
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
            item { SectionHeader(title = "SMB / NAS", hint = "传输性能优先") }
            if (connections.isEmpty()) {
                item { EmptySmbCard(onAddClick = onAddSmbClick) }
            } else {
                items(items = connections, key = { it.id }) { connection ->
                    SmbConnectionCard(
                        connection = connection,
                        isPendingDelete = connection.id == pendingDeleteId,
                        onEdit = { onEditSmbClick(connection) },
                        onDelete = { onDeleteSmbClick(connection) },
                    )
                }
                item { AddSmbButton(onClick = onAddSmbClick) }
            }
            item { SectionHeader(title = "快捷访问") }
            item { CategoryGrid(onItemClick = onResetPendingDelete) }
        }
    }
}

@Composable
private fun StorageCard() {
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
                        text = "77 GB 已用 / 512 GB",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "17%",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(16.dp))
            LinearProgressIndicator(
                progress = { 0.17f },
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

@Composable
private fun EmptySmbCard(onAddClick: () -> Unit) {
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
                    Text(
                        text = "添加 NAS 共享，开始高速传输",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tag("SMB2 / SMB3")
                Tag("多通道")
                Tag("断点续传")
            }
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(
                onClick = onAddClick,
                modifier = Modifier.align(Alignment.End),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("添加 SMB 连接")
            }
        }
    }
}

@Composable
private fun SmbConnectionCard(
    connection: SmbConnection,
    isPendingDelete: Boolean,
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
        modifier = Modifier.fillMaxWidth(),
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
                Text(
                    text = if (isPendingDelete) {
                        "再次点击删除按钮确认删除"
                    } else {
                        "${connection.target} · ${connection.version.label}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isPendingDelete) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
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
private fun AddSmbButton(onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        FilledTonalButton(onClick = onClick) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text("添加 SMB 连接")
        }
    }
}

@Composable
private fun Tag(text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private data class Category(
    val label: String,
    val icon: ImageVector,
    val tint: Color,
)

private val categories = listOf(
    Category("图片", Icons.Rounded.Image, Color(0xFF00897B)),
    Category("视频", Icons.Rounded.Movie, Color(0xFF5E35B1)),
    Category("音频", Icons.Rounded.MusicNote, Color(0xFFEF6C00)),
    Category("文档", Icons.Rounded.Description, Color(0xFF1E88E5)),
    Category("下载", Icons.Rounded.Download, Color(0xFF43A047)),
    Category("应用", Icons.Rounded.Apps, Color(0xFFD81B60)),
)

@Composable
private fun CategoryGrid(onItemClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        categories.chunked(3).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowItems.forEach { category ->
                    CategoryItem(
                        category = category,
                        onClick = onItemClick,
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(3 - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun CategoryItem(
    category: Category,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(category.tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = category.icon,
                    contentDescription = null,
                    tint = category.tint,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = category.label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String, hint: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.weight(1f))
        if (hint != null) {
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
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
        )
    }
}
