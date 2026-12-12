package com.chiwen.filemanager.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mserref.NtStatus
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2Dialect
import com.hierynomus.mssmb2.SMB2MessageCommandCode
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.protocol.transport.TransportException
import com.hierynomus.smbj.ProgressListener
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.UnknownHostException
import java.util.EnumSet
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

private val Context.smbDataStore by preferencesDataStore(name = "smb_connection")

class SmbRepository(private val context: Context) {

    // 连接列表只从 DataStore 读取，读取时自动兼容旧版单连接数据。
    val connections: Flow<List<SmbConnection>> = context.smbDataStore.data.map { preferences ->
        readConnections(preferences)
    }

    // 远程浏览页通过 id 重新读取连接，避免把密码放进导航参数。
    suspend fun connectionById(connectionId: String): SmbConnection? =
        connections.first().firstOrNull { it.id == connectionId }

    // 新增或更新连接：id 命中时原位替换，未命中才追加，避免编辑后条目顺序变化。
    suspend fun upsert(connection: SmbConnection) {
        context.smbDataStore.edit { preferences ->
            val current = readConnections(preferences).toMutableList()
            val index = current.indexOfFirst { it.id == connection.id }
            if (index >= 0) {
                current[index] = connection
            } else {
                current.add(connection)
            }
            preferences[KEY_CONNECTIONS] = encodeConnections(current)
            clearLegacyKeys(preferences)
        }
    }

    // 删除后整体重写列表，并顺手清理旧版单连接键。
    suspend fun delete(connectionId: String) {
        context.smbDataStore.edit { preferences ->
            val current = readConnections(preferences).filterNot { it.id == connectionId }
            preferences[KEY_CONNECTIONS] = encodeConnections(current)
            clearLegacyKeys(preferences)
        }
    }

    /**
     * 使用 SMB2/SMB3 进行真实登录认证。
     * 若填写了共享名称，只建立共享连接后立即断开，不读取、写入或删除任何文件。
     */
    suspend fun testConnection(
        connection: SmbConnection,
        timeoutMillis: Int = 5_000,
    ): SmbTestResult = withContext(Dispatchers.IO) {
        // 按用户选择决定协商顺序：AUTO 先走 SMB3，强制模式只尝试指定代际。
        val attempt = when (connection.version) {
            SmbVersion.AUTO -> {
                val smb3 = attemptConnection(connection, SMB3_DIALECTS, timeoutMillis)
                if (smb3 is SmbAttempt.Success) {
                    smb3
                } else {
                    // 认证失败或共享错误重试 SMB2 没有意义，只有协议协商失败才降级。
                    val failure = smb3 as SmbAttempt.Failure
                    if (failure.fallbackToSmb2) {
                        attemptConnection(connection, SMB2_DIALECTS, timeoutMillis)
                    } else {
                        failure
                    }
                }
            }

            SmbVersion.SMB3 -> attemptConnection(connection, SMB3_DIALECTS, timeoutMillis)
            SmbVersion.SMB2 -> attemptConnection(connection, SMB2_DIALECTS, timeoutMillis)
        }

        when (attempt) {
            is SmbAttempt.Success -> SmbTestResult.Success(
                shareTested = attempt.shareTested,
                dialect = attempt.dialect.displayName(),
            )

            is SmbAttempt.Failure -> SmbTestResult.Failure(attempt.message)
        }
    }

    /**
     * 读取共享内的目录列表。
     * path 为空表示共享根目录，子目录使用反斜杠分隔。
     */
    suspend fun listDirectory(
        connection: SmbConnection,
        path: String,
        timeoutMillis: Int = 10_000,
    ): SmbListResult = withContext(Dispatchers.IO) {
        if (connection.share.isBlank()) {
            return@withContext SmbListResult.Failure("该连接未设置共享名称，请先编辑连接")
        }

        val primaryDialects = when (connection.version) {
            SmbVersion.SMB2 -> SMB2_DIALECTS
            else -> SMB3_DIALECTS
        }

        try {
            SmbListResult.Success(
                listDirectoryWithDialects(connection, path, primaryDialects, timeoutMillis),
            )
        } catch (error: Exception) {
            // AUTO 模式仅在协议协商失败时回退 SMB2。
            if (connection.version == SmbVersion.AUTO && error.isNegotiationFailureForAuto()) {
                try {
                    SmbListResult.Success(
                        listDirectoryWithDialects(
                            connection,
                            path,
                            SMB2_DIALECTS,
                            timeoutMillis,
                        ),
                    )
                } catch (fallbackError: Exception) {
                    SmbListResult.Failure(describeListError(fallbackError))
                }
            } else {
                SmbListResult.Failure(describeListError(error))
            }
        }
    }

    private fun listDirectoryWithDialects(
        connection: SmbConnection,
        path: String,
        dialects: Array<SMB2Dialect>,
        timeoutMillis: Int,
    ): List<SmbRemoteEntry> {
        val config = SmbConfig.builder()
            .withTimeout(timeoutMillis.toLong(), TimeUnit.MILLISECONDS)
            .withSoTimeout(timeoutMillis.toLong(), TimeUnit.MILLISECONDS)
            .withDialects(*dialects)
            .build()
        val client = SMBClient(config)
        var share: DiskShare? = null

        try {
            val server = client.connect(connection.host, connection.port)
            val session = server.authenticate(
                AuthenticationContext(
                    connection.username,
                    connection.password.toCharArray(),
                    null,
                ),
            )
            val openedShare = session.connectShare(
                connection.share.trim().trim('\\', '/'),
            )
            if (openedShare !is DiskShare) {
                runCatching { openedShare.close() }
                throw IllegalStateException("该共享不是磁盘目录")
            }
            share = openedShare

            val normalizedPath = path.trim('\\', '/')
            return openedShare.list(normalizedPath)
                .asSequence()
                .mapNotNull { info ->
                    val name = info.fileName
                    if (name.isNullOrBlank() || name == "." || name == "..") {
                        return@mapNotNull null
                    }
                    SmbRemoteEntry(
                        name = name,
                        isDirectory = (
                            info.fileAttributes and
                                FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value
                            ) != 0L,
                        sizeBytes = info.endOfFile,
                        lastModifiedMillis = info.lastWriteTime.toEpochMillis(),
                    )
                }
                .sortedWith(
                    compareBy<SmbRemoteEntry> { !it.isDirectory }
                        .thenBy { it.name.lowercase(Locale.getDefault()) },
                )
                .toList()
        } finally {
            runCatching { share?.close() }
            runCatching { client.close() }
        }
    }

    private fun Throwable.isNegotiationFailureForAuto(): Boolean = when (this) {
        is SMBApiException -> failedCommand == SMB2MessageCommandCode.SMB2_NEGOTIATE
        is TransportException ->
            message?.lowercase()?.let { it.contains("negotiat") || it.contains("dialect") } == true

        else -> false
    }

    private fun describeListError(error: Throwable): String = when (error) {
        is SMBApiException -> describeSmbError(error)
        is UnknownHostException -> "无法解析主机地址"
        is TransportException -> "无法连接 SMB 服务器：${error.message ?: "网络错误"}"
        is IOException -> error.message ?: "网络错误"
        else -> error.message ?: "无法读取远程目录"
    }

    /**
     * 下载远程文件到本地目标路径。
     * onProgress 会在 IO 线程回调，UI 层需要自行切回主线程。
     */
    suspend fun downloadFile(
        connection: SmbConnection,
        remotePath: String,
        destination: File,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
        timeoutMillis: Int = 120_000,
    ): SmbTransferResult = withContext(Dispatchers.IO) {
        if (connection.share.isBlank()) {
            return@withContext SmbTransferResult.Failure("该连接未设置共享名称，请先编辑连接")
        }
        if (remotePath.isBlank()) {
            return@withContext SmbTransferResult.Failure("远程文件路径为空")
        }

        val primaryDialects = when (connection.version) {
            SmbVersion.SMB2 -> SMB2_DIALECTS
            else -> SMB3_DIALECTS
        }

        try {
            downloadWithDialects(
                connection = connection,
                remotePath = remotePath,
                destination = destination,
                dialects = primaryDialects,
                timeoutMillis = timeoutMillis,
                onProgress = onProgress,
            )
            SmbTransferResult.Success
        } catch (error: Exception) {
            if (connection.version == SmbVersion.AUTO && error.isNegotiationFailureForAuto()) {
                try {
                    downloadWithDialects(
                        connection = connection,
                        remotePath = remotePath,
                        destination = destination,
                        dialects = SMB2_DIALECTS,
                        timeoutMillis = timeoutMillis,
                        onProgress = onProgress,
                    )
                    SmbTransferResult.Success
                } catch (fallbackError: Exception) {
                    SmbTransferResult.Failure(describeListError(fallbackError))
                }
            } else {
                SmbTransferResult.Failure(describeListError(error))
            }
        }
    }

    private fun downloadWithDialects(
        connection: SmbConnection,
        remotePath: String,
        destination: File,
        dialects: Array<SMB2Dialect>,
        timeoutMillis: Int,
        onProgress: (Long, Long) -> Unit,
    ) {
        val config = SmbConfig.builder()
            .withTimeout(timeoutMillis.toLong(), TimeUnit.MILLISECONDS)
            .withSoTimeout(timeoutMillis.toLong(), TimeUnit.MILLISECONDS)
            .withDialects(*dialects)
            .build()
        val client = SMBClient(config)
        var share: DiskShare? = null

        try {
            val server = client.connect(connection.host, connection.port)
            val session = server.authenticate(
                AuthenticationContext(
                    connection.username,
                    connection.password.toCharArray(),
                    null,
                ),
            )
            val openedShare = session.connectShare(
                connection.share.trim().trim('\\', '/'),
            )
            if (openedShare !is DiskShare) {
                runCatching { openedShare.close() }
                throw IllegalStateException("该共享不是磁盘目录")
            }
            share = openedShare

            destination.parentFile?.mkdirs()
            openedShare.openFile(
                remotePath.trim('\\', '/'),
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                null,
                SMB2CreateDisposition.FILE_OPEN,
                null,
            ).use { remoteFile ->
                destination.outputStream().buffered().use { output ->
                    remoteFile.read(
                        output,
                        ProgressListener { bytesDone, totalBytes ->
                            onProgress(bytesDone, totalBytes)
                        },
                    )
                }
            }
        } finally {
            runCatching { share?.close() }
            runCatching { client.close() }
        }
    }

    // 每次测试使用独立的 SMBClient，保证超时和协议选择互不影响。
    private fun attemptConnection(
        connection: SmbConnection,
        dialects: Array<SMB2Dialect>,
        timeoutMillis: Int,
    ): SmbAttempt {
        val config = SmbConfig.builder()
            .withTimeout(timeoutMillis.toLong(), TimeUnit.MILLISECONDS)
            .withSoTimeout(timeoutMillis.toLong(), TimeUnit.MILLISECONDS)
            .withDialects(*dialects)
            .build()
        val client = SMBClient(config)

        return try {
            val server = client.connect(connection.host, connection.port)
            val authentication = AuthenticationContext(
                connection.username,
                connection.password.toCharArray(),
                null,
            )
            val session = server.authenticate(authentication)

            // 指定共享时只建立连接后立即关闭，用于验证访问权限，不触碰任何文件。
            val shareName = connection.share.trim()
            if (shareName.isNotEmpty()) {
                session.connectShare(shareName).close()
            }

            SmbAttempt.Success(
                shareTested = shareName.isNotEmpty(),
                dialect = server.negotiatedProtocol.dialect,
            )
        } catch (error: SMBApiException) {
            // 只有 NEGOTIATE 阶段失败才允许 AUTO 降级到 SMB2。
            SmbAttempt.Failure(
                message = describeSmbError(error),
                fallbackToSmb2 = error.failedCommand == SMB2MessageCommandCode.SMB2_NEGOTIATE,
            )
        } catch (_: UnknownHostException) {
            SmbAttempt.Failure("无法解析主机地址")
        } catch (error: TransportException) {
            SmbAttempt.Failure(
                message = "无法建立 SMB 连接：${error.message ?: "网络错误"}",
                fallbackToSmb2 = error.isNegotiationFailure(),
            )
        } catch (error: IOException) {
            SmbAttempt.Failure(error.message ?: "网络错误")
        } catch (error: RuntimeException) {
            SmbAttempt.Failure("SMB 测试失败：${error.message ?: error.javaClass.simpleName}")
        } finally {
            try {
                client.close()
            } catch (_: Exception) {
                // 关闭失败不影响测试结果
            }
        }
    }

    // 部分传输异常不带 NtStatus，只能从错误文本判断是否属于协议协商问题。
    private fun TransportException.isNegotiationFailure(): Boolean {
        val text = message?.lowercase().orEmpty()
        return text.contains("negotiat") || text.contains("dialect")
    }

    // 把 SMB 状态码转换成用户能理解的中文提示。
    private fun describeSmbError(error: SMBApiException): String = when (error.status) {
        NtStatus.STATUS_LOGON_FAILURE -> "用户名或密码错误"
        NtStatus.STATUS_ACCESS_DENIED -> "认证成功，但访问被拒绝"
        NtStatus.STATUS_BAD_NETWORK_NAME -> "共享不存在或名称错误"
        NtStatus.STATUS_OBJECT_NAME_NOT_FOUND -> "共享路径不存在"
        NtStatus.STATUS_NOT_SUPPORTED -> "服务器不支持所选的 SMB 版本"
        NtStatus.STATUS_INVALID_PARAMETER -> "服务器拒绝了 SMB 协议协商"
        else -> "SMB 错误：${error.status ?: error.message}"
    }

    private fun SMB2Dialect.displayName(): String = when (this) {
        SMB2Dialect.SMB_3_1_1 -> "SMB 3.1.1"
        SMB2Dialect.SMB_3_0_2 -> "SMB 3.0.2"
        SMB2Dialect.SMB_3_0 -> "SMB 3.0"
        SMB2Dialect.SMB_2_1 -> "SMB 2.1"
        SMB2Dialect.SMB_2_0_2 -> "SMB 2.0.2"
        else -> name.replace('_', ' ')
    }

    private sealed interface SmbAttempt {
        data class Success(
            val shareTested: Boolean,
            val dialect: SMB2Dialect,
        ) : SmbAttempt

        data class Failure(
            val message: String,
            val fallbackToSmb2: Boolean = false,
        ) : SmbAttempt
    }

    // 优先读新格式 JSON；没有时回退旧版单连接，供升级用户平滑迁移。
    private fun readConnections(preferences: Preferences): List<SmbConnection> {
        preferences[KEY_CONNECTIONS]?.let { stored ->
            return decodeConnections(stored)
        }
        return legacyConnection(preferences)?.let(::listOf).orEmpty()
    }

    private fun legacyConnection(preferences: Preferences): SmbConnection? {
        val host = preferences[KEY_LEGACY_HOST] ?: return null
        return SmbConnection(
            displayName = preferences[KEY_LEGACY_DISPLAY_NAME] ?: host,
            host = host,
            port = preferences[KEY_LEGACY_PORT] ?: SmbConnection.DEFAULT_PORT,
            username = preferences[KEY_LEGACY_USERNAME].orEmpty(),
            password = preferences[KEY_LEGACY_PASSWORD].orEmpty(),
            version = preferences[KEY_LEGACY_VERSION]
                ?.let { stored -> SmbVersion.entries.firstOrNull { it.name == stored } }
                ?: SmbVersion.AUTO,
            id = LEGACY_ID,
        )
    }

    private fun decodeConnections(raw: String): List<SmbConnection> = runCatching {
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val host = item.optString("host").trim()
            // 跳过 host 为空或损坏的条目，避免一条坏数据导致整个列表不可用。
            if (host.isEmpty()) return@mapNotNull null
            SmbConnection(
                displayName = item.optString("display_name").ifEmpty { host },
                host = host,
                port = item.optInt("port", SmbConnection.DEFAULT_PORT)
                    .takeIf { it in 1..65535 }
                    ?: SmbConnection.DEFAULT_PORT,
                username = item.optString("username"),
                password = item.optString("password"),
                share = item.optString("share"),
                version = SmbVersion.entries
                    .firstOrNull { it.name == item.optString("version") }
                    ?: SmbVersion.AUTO,
                id = item.optString("id").ifEmpty { UUID.randomUUID().toString() },
            )
        }
    }.getOrElse { emptyList() }

    // 连接数量很少，直接整表序列化到单个 DataStore 键，读写逻辑更简单。
    private fun encodeConnections(connections: List<SmbConnection>): String {
        val array = JSONArray()
        connections.forEach { connection ->
            array.put(
                JSONObject().apply {
                    put("id", connection.id)
                    put("display_name", connection.displayName)
                    put("host", connection.host)
                    put("port", connection.port)
                    put("username", connection.username)
                    // TODO: 正式版本改用 Keystore / EncryptedSharedPreferences 保存密码
                    put("password", connection.password)
                    put("share", connection.share)
                    put("version", connection.version.name)
                },
            )
        }
        return array.toString()
    }

    // 新格式写入成功后清理旧键，避免下次启动再次回退到旧数据。
    private fun clearLegacyKeys(preferences: MutablePreferences) {
        preferences.remove(KEY_LEGACY_DISPLAY_NAME)
        preferences.remove(KEY_LEGACY_HOST)
        preferences.remove(KEY_LEGACY_PORT)
        preferences.remove(KEY_LEGACY_USERNAME)
        preferences.remove(KEY_LEGACY_PASSWORD)
        preferences.remove(KEY_LEGACY_VERSION)
    }

    private companion object {
        const val LEGACY_ID = "legacy-smb"

        val SMB3_DIALECTS = arrayOf(
            SMB2Dialect.SMB_3_1_1,
            SMB2Dialect.SMB_3_0_2,
            SMB2Dialect.SMB_3_0,
        )
        val SMB2_DIALECTS = arrayOf(
            SMB2Dialect.SMB_2_1,
            SMB2Dialect.SMB_2_0_2,
        )

        val KEY_CONNECTIONS = stringPreferencesKey("connections")

        val KEY_LEGACY_DISPLAY_NAME = stringPreferencesKey("display_name")
        val KEY_LEGACY_HOST = stringPreferencesKey("host")
        val KEY_LEGACY_PORT = intPreferencesKey("port")
        val KEY_LEGACY_USERNAME = stringPreferencesKey("username")
        val KEY_LEGACY_PASSWORD = stringPreferencesKey("password")
        val KEY_LEGACY_VERSION = stringPreferencesKey("version")
    }
}

sealed interface SmbTestResult {
    data class Success(
        val shareTested: Boolean,
        val dialect: String,
    ) : SmbTestResult

    data class Failure(val message: String) : SmbTestResult
}

data class SmbRemoteEntry(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
)

sealed interface SmbListResult {
    data class Success(val entries: List<SmbRemoteEntry>) : SmbListResult

    data class Failure(val message: String) : SmbListResult
}

sealed interface SmbTransferResult {
    data object Success : SmbTransferResult

    data class Failure(val message: String) : SmbTransferResult
}
