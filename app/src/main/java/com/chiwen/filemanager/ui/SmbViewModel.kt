package com.chiwen.filemanager.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chiwen.filemanager.data.SmbConnection
import com.chiwen.filemanager.data.SmbRepository
import com.chiwen.filemanager.data.SmbTestResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface SmbTestUiState {
    data object Idle : SmbTestUiState
    data object Testing : SmbTestUiState
    data class Success(val message: String) : SmbTestUiState
    data class Failure(val message: String) : SmbTestUiState
}

class SmbViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = SmbRepository(application)

    // 订阅 DataStore 中的连接列表，5 秒内无观察者时停止收集以节省资源。
    val savedConnections = repository.connections.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    var testState: SmbTestUiState by mutableStateOf(SmbTestUiState.Idle)
        private set

    private var testJob: Job? = null

    // 同一时间只允许一个测试任务，避免重复点击造成并发连接。
    fun testConnection(connection: SmbConnection) {
        if (testJob?.isActive == true) return
        testState = SmbTestUiState.Testing
        testJob = viewModelScope.launch {
            testState = when (val result = repository.testConnection(connection)) {
                is SmbTestResult.Success -> SmbTestUiState.Success(
                    // 填了共享名时额外提示共享可访问，与仅认证成功区分。
                    if (result.shareTested) {
                        "SMB 认证成功（${result.dialect}），共享可访问"
                    } else {
                        "SMB 认证成功（${result.dialect}）"
                    },
                )

                is SmbTestResult.Failure -> SmbTestUiState.Failure(result.message)
            }
        }
    }

    // 写入成功后再回调关闭对话框，避免保存失败时界面提前消失。
    fun saveConnection(connection: SmbConnection, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            repository.upsert(connection)
            onSaved()
        }
    }

    fun deleteConnection(connectionId: String) {
        viewModelScope.launch {
            repository.delete(connectionId)
        }
    }

    fun resetTestState() {
        testJob?.cancel()
        testJob = null
        testState = SmbTestUiState.Idle
    }

    fun reportLocalNetworkPermissionDenied() {
        testJob?.cancel()
        testJob = null
        testState = SmbTestUiState.Failure(
            "缺少局域网访问权限，请在系统设置中允许“附近的设备”",
        )
    }
}
