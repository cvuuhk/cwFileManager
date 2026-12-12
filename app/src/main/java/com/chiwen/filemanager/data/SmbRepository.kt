package com.chiwen.filemanager.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.mssmb2.SMB2Dialect
import com.hierynomus.protocol.transport.TransportException
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.TimeUnit

private val Context.smbDataStore by preferencesDataStore(name = "smb_connection")

class SmbRepository(private val context: Context) {

    val connections: Flow<List<SmbConnection>> = context.smbDataStore.data.map { preferences ->
        readConnections(preferences)
    }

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
        val configBuilder = SmbConfig.builder()
            .withTimeout(timeoutMillis.toLong(), TimeUnit.MILLISECONDS)
            .withSoTimeout(timeoutMillis.toLong(), TimeUnit.MILLISECONDS)

        when (connection.version) {
            SmbVersion.AUTO -> Unit
            SmbVersion.SMB3 -> configBuilder.withDialects(
                SMB2Dialect.SMB_3_1_1,
                SMB2Dialect.SMB_3_0_2,
                SMB2Dialect.SMB_3_0,
            )

            SmbVersion.SMB2 -> configBuilder.withDialects(
                SMB2Dialect.SMB_2_1,
                SMB2Dialect.SMB_2_0_2,
            )
        }

        val client = SMBClient(configBuilder.build())
        try {
            val server = client.connect(connection.host, connection.port)
            val authentication = AuthenticationContext(
                connection.username,
                connection.password.toCharArray(),
                null,
            )
            val session = server.authenticate(authentication)

            val shareName = connection.share.trim()
            if (shareName.isNotEmpty()) {
                session.connectShare(shareName).close()
            }

            SmbTestResult.Success(shareTested = shareName.isNotEmpty())
        } catch (error: SMBApiException) {
            SmbTestResult.Failure(describeSmbError(error))
        } catch (_: UnknownHostException) {
            SmbTestResult.Failure("无法解析主机地址")
        } catch (error: TransportException) {
            SmbTestResult.Failure("无法建立 SMB 连接：${error.message ?: "网络错误"}")
        } catch (error: IOException) {
            SmbTestResult.Failure(error.message ?: "网络错误")
        } catch (error: RuntimeException) {
            SmbTestResult.Failure("SMB 测试失败：${error.message ?: error.javaClass.simpleName}")
        } finally {
            try {
                client.close()
            } catch (_: Exception) {
                // 关闭失败不影响测试结果
            }
        }
    }

    private fun describeSmbError(error: SMBApiException): String = when (error.status) {
        NtStatus.STATUS_LOGON_FAILURE -> "用户名或密码错误"
        NtStatus.STATUS_ACCESS_DENIED -> "认证成功，但访问被拒绝"
        NtStatus.STATUS_BAD_NETWORK_NAME -> "共享不存在或名称错误"
        NtStatus.STATUS_OBJECT_NAME_NOT_FOUND -> "共享路径不存在"
        else -> "SMB 错误：${error.status ?: error.message}"
    }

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
    data class Success(val shareTested: Boolean) : SmbTestResult
    data class Failure(val message: String) : SmbTestResult
}
