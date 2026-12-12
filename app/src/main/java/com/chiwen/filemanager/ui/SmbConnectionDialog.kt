package com.chiwen.filemanager.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.chiwen.filemanager.data.SmbConnection
import com.chiwen.filemanager.data.SmbVersion
import java.util.UUID

@Composable
fun SmbConnectionDialog(
    initialConnection: SmbConnection?,
    testState: SmbTestUiState,
    onDismiss: () -> Unit,
    onResetTest: () -> Unit,
    onTest: (SmbConnection) -> Unit,
    onSave: (SmbConnection) -> Unit,
) {
    var host by remember(initialConnection) {
        mutableStateOf(initialConnection?.host.orEmpty())
    }
    var port by remember(initialConnection) {
        mutableStateOf((initialConnection?.port ?: SmbConnection.DEFAULT_PORT).toString())
    }
    var username by remember(initialConnection) {
        mutableStateOf(initialConnection?.username.orEmpty())
    }
    var password by remember(initialConnection) {
        mutableStateOf(initialConnection?.password.orEmpty())
    }
    var share by remember(initialConnection) {
        mutableStateOf(initialConnection?.share.orEmpty())
    }
    var version by remember(initialConnection) {
        mutableStateOf(initialConnection?.version ?: SmbVersion.AUTO)
    }
    var displayName by remember(initialConnection) {
        mutableStateOf(initialConnection?.displayName.orEmpty())
    }
    var passwordVisible by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var hostMissing by remember { mutableStateOf(false) }

    // 校验主机与端口后构造连接对象，测试和保存都复用这份逻辑。
    fun buildConnection(): SmbConnection? {
        val trimmedHost = host.trim()
        val portNumber = port.trim().toIntOrNull()
        hostMissing = trimmedHost.isEmpty()
        validationError = when {
            // 主机为空时只提示必填，不叠加端口错误。
            hostMissing -> null
            portNumber == null || portNumber !in 1..65535 -> "端口必须是 1–65535 之间的数字"
            else -> null
        }
        // 校验不通过时不返回对象，避免保存半成品配置。
        if (hostMissing || validationError != null) return null
        return SmbConnection(
            displayName = displayName.trim().ifEmpty { trimmedHost },
            host = trimmedHost,
            port = portNumber!!,
            username = username.trim(),
            password = password,
            share = share.trim(),
            version = version,
            id = initialConnection?.id ?: UUID.randomUUID().toString(),
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 600.dp)
                .heightIn(max = 840.dp),
            shape = RoundedCornerShape(28.dp),
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
            ) {
                Text(
                    text = if (initialConnection == null) "添加 SMB 连接" else "编辑 SMB 连接",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "填写服务器信息，保存后可快速访问 NAS 共享。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = {
                            host = it
                            hostMissing = false
                            validationError = null
                            onResetTest()
                        },
                        modifier = Modifier.weight(1f),
                        label = { Text("主机") },
                        placeholder = { Text("例如 192.168.1.101") },
                        isError = hostMissing,
                        supportingText = if (hostMissing) {
                            { Text("主机为必填项") }
                        } else {
                            null
                        },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { value ->
                            port = value.filter(Char::isDigit).take(5)
                            validationError = null
                            onResetTest()
                        },
                        modifier = Modifier.width(116.dp),
                        label = { Text("端口") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = {
                        username = it
                        onResetTest()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("用户名") },
                    singleLine = true,
                )

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        onResetTest()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("密码") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = if (passwordVisible) "隐藏密码" else "显示密码",
                            )
                        }
                    },
                )

                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = share,
                    onValueChange = {
                        share = it
                        onResetTest()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("共享名称（可选）") },
                    placeholder = { Text("例如：gentoo") },
                    supportingText = { Text("留空则只测试服务器认证") },
                    singleLine = true,
                )

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "版本",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                // AUTO 自动协商，SMB3 / SMB2 强制指定；切换版本会清空上一次测试结果。
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmbVersion.entries.forEach { option ->
                        FilterChip(
                            selected = version == option,
                            onClick = {
                                version = option
                                onResetTest()
                            },
                            label = { Text(option.label) },
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("显示名称") },
                    placeholder = { Text("例如：家里 NAS") },
                    supportingText = { Text("留空则使用主机地址") },
                    singleLine = true,
                )

                Spacer(Modifier.height(16.dp))
                TestStatus(testState)
                validationError?.let { message ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Spacer(Modifier.height(20.dp))
                // 测试与保存共用表单校验，避免测试通过却保存了非法端口。
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { buildConnection()?.let(onTest) },
                        enabled = testState != SmbTestUiState.Testing,
                    ) {
                        if (testState == SmbTestUiState.Testing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("连接测试")
                    }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { buildConnection()?.let(onSave) }) {
                        Text("保存")
                    }
                    TextButton(onClick = onDismiss) {
                        Text("取消")
                    }
                }
            }
        }
    }
}

@Composable
private fun TestStatus(state: SmbTestUiState) {
    when (state) {
        SmbTestUiState.Idle -> Unit
        SmbTestUiState.Testing -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text("正在测试 SMB 连接…", style = MaterialTheme.typography.bodySmall)
        }

        is SmbTestUiState.Success -> Text(
            text = state.message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )

        is SmbTestUiState.Failure -> Text(
            text = "连接失败：${state.message}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}
