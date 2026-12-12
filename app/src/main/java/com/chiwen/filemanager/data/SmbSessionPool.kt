package com.chiwen.filemanager.data

import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.mssmb2.SMB2Dialect
import com.hierynomus.mssmb2.SMB2MessageCommandCode
import com.hierynomus.protocol.transport.TransportException
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/**
 * SMB 连接池。
 *
 * 同一连接配置复用 SMBClient / Session / DiskShare，避免每个目录列表、
 * 缩略图下载和文件下载都重新执行 Negotiate + NTLM + Tree Connect。
 * 每个池化 Share 同一时间只租给一个操作，避免并发读写同一 Share 的内部状态。
 */
object SmbSessionPool {

    private const val MAX_POOL_SIZE = 10
    private const val IDLE_TIMEOUT_MS = 5 * 60 * 1000L
    private const val CONNECT_TIMEOUT_MS = 15_000L
    private const val SOCKET_TIMEOUT_MS = 120_000L

    private val pools = ConcurrentHashMap<PoolKey, ArrayDeque<PooledShare>>()
    private val semaphores = ConcurrentHashMap<PoolKey, Semaphore>()

    // 目录枚举使用独立且稳定的 Share：不和图片下载抢连接，并保留目录租约缓存。
    private val metadataShares = ConcurrentHashMap<PoolKey, PooledShare>()
    private val metadataMutexes = ConcurrentHashMap<PoolKey, Mutex>()

    suspend fun <T> withShare(
        connection: SmbConnection,
        block: (DiskShare) -> T,
    ): T {
        if (connection.share.isBlank()) {
            throw IllegalStateException("该连接未设置共享名称，请先编辑连接")
        }
        val key = PoolKey.from(connection)
        val semaphore = semaphores.computeIfAbsent(key) {
            Semaphore(MAX_POOL_SIZE)
        }
        return semaphore.withPermit {
            val pooled = lease(key) ?: open(connection)
            try {
                block(pooled.share)
            } finally {
                release(key, pooled)
            }
        }
    }

    /**
     * 目录枚举专用 Share。
     * 同一连接固定复用一个 Share，从而更容易命中 SMB2 目录租约缓存。
     */
    suspend fun <T> withMetadataShare(
        connection: SmbConnection,
        block: (DiskShare) -> T,
    ): T {
        if (connection.share.isBlank()) {
            throw IllegalStateException("该连接未设置共享名称，请先编辑连接")
        }
        val key = PoolKey.from(connection)
        val mutex = metadataMutexes.computeIfAbsent(key) { Mutex() }
        return mutex.withLock {
            var pooled = metadataShares[key]
            if (pooled != null && !pooled.share.isConnected) {
                pooled.close()
                metadataShares.remove(key, pooled)
                pooled = null
            }
            if (pooled == null) {
                pooled = open(connection)
                metadataShares[key] = pooled
            }

            try {
                block(pooled.share)
            } finally {
                // 连接被编辑/删除时，invalidate 会移出 map；正在执行的 Share 在此关闭。
                if (metadataShares[key] !== pooled) {
                    pooled.close()
                }
            }
        }
    }

    /** 编辑或删除连接时关闭该连接的闲置会话；正在使用的会在归还时关闭。 */
    fun invalidate(connectionId: String) {
        val keys = (pools.keys + metadataShares.keys)
            .filter { it.connectionId == connectionId }
            .distinct()
        for (key in keys) {
            metadataShares.remove(key)?.close()
            val deque = pools.remove(key) ?: continue
            synchronized(deque) {
                while (deque.isNotEmpty()) {
                    deque.removeLast().close()
                }
            }
        }
    }

    private fun lease(key: PoolKey): PooledShare? {
        val deque = pools.computeIfAbsent(key) { ArrayDeque() }
        synchronized(deque) {
            val now = System.currentTimeMillis()
            while (deque.isNotEmpty()) {
                val pooled = deque.removeLast()
                if (now - pooled.lastUsed > IDLE_TIMEOUT_MS || !pooled.share.isConnected) {
                    pooled.close()
                    continue
                }
                return pooled
            }
        }
        return null
    }

    private fun release(key: PoolKey, pooled: PooledShare) {
        val deque = pools[key]
        if (deque == null || !pooled.share.isConnected) {
            pooled.close()
            return
        }
        pooled.lastUsed = System.currentTimeMillis()
        synchronized(deque) {
            deque.addLast(pooled)
        }
    }

    private fun open(connection: SmbConnection): PooledShare {
        val primaryDialects = when (connection.version) {
            SmbVersion.SMB2 -> SMB2_DIALECTS
            else -> SMB3_DIALECTS
        }
        return try {
            openWithDialects(connection, primaryDialects)
        } catch (error: Exception) {
            if (connection.version == SmbVersion.AUTO && error.isNegotiationFailure()) {
                openWithDialects(connection, SMB2_DIALECTS)
            } else {
                throw error
            }
        }
    }

    private fun openWithDialects(
        connection: SmbConnection,
        dialects: Array<SMB2Dialect>,
    ): PooledShare {
        val config = SmbConfig.builder()
            .withTimeout(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .withSoTimeout(SOCKET_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .withDialects(*dialects)
            .withDirectoryLeasingEnabled(true)
            .build()
        val client = SMBClient(config)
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
                runCatching { session.close() }
                runCatching { client.close() }
                throw IllegalStateException("该共享不是磁盘目录")
            }
            return PooledShare(
                client = client,
                session = session,
                share = openedShare,
            )
        } catch (error: Exception) {
            runCatching { client.close() }
            throw error
        }
    }

    private fun Throwable.isNegotiationFailure(): Boolean = when (this) {
        is SMBApiException -> failedCommand == SMB2MessageCommandCode.SMB2_NEGOTIATE
        is TransportException ->
            message?.lowercase()?.let { it.contains("negotiat") || it.contains("dialect") } == true

        else -> false
    }

    private data class PoolKey(
        val connectionId: String,
        val host: String,
        val port: Int,
        val username: String,
        val passwordHash: Int,
        val share: String,
        val version: SmbVersion,
    ) {
        companion object {
            fun from(connection: SmbConnection) = PoolKey(
                connectionId = connection.id,
                host = connection.host,
                port = connection.port,
                username = connection.username,
                passwordHash = connection.password.hashCode(),
                share = connection.share.trim(),
                version = connection.version,
            )
        }
    }

    private class PooledShare(
        val client: SMBClient,
        val session: com.hierynomus.smbj.session.Session,
        val share: DiskShare,
        var lastUsed: Long = System.currentTimeMillis(),
    ) {
        fun close() {
            runCatching { share.close() }
            runCatching { session.close() }
            runCatching { client.close() }
        }
    }

    private val SMB3_DIALECTS = arrayOf(
        SMB2Dialect.SMB_3_1_1,
        SMB2Dialect.SMB_3_0_2,
        SMB2Dialect.SMB_3_0,
    )
    private val SMB2_DIALECTS = arrayOf(
        SMB2Dialect.SMB_2_1,
        SMB2Dialect.SMB_2_0_2,
    )
}
