package com.chiwen.filemanager.data

import java.util.UUID

/**
 * SMB 协议版本选择。
 * AUTO 表示由传输层自动协商（通常优先 SMB3）。
 */
enum class SmbVersion(val label: String) {
    AUTO("自动"),
    SMB3("SMB3"),
    SMB2("SMB2"),
}

data class SmbConnection(
    val displayName: String,
    val host: String,
    val port: Int = DEFAULT_PORT,
    val username: String = "",
    val password: String = "",
    val share: String = "",
    val version: SmbVersion = SmbVersion.AUTO,
    val id: String = UUID.randomUUID().toString(),
) {
    val endpoint: String
        get() = "$host:$port"

    val target: String
        get() = if (share.isBlank()) endpoint else "$endpoint/$share"

    companion object {
        const val DEFAULT_PORT = 445
    }
}
