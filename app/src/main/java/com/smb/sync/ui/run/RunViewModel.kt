package com.smb.sync.ui.run

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smb.sync.data.db.SyncTaskDao
import com.smb.sync.runtime.SyncForegroundService
import com.smb.sync.sync.SyncEngine
import com.smb.sync.sync.SyncEvent
import com.smb.sync.sync.SyncPhase
import com.smb.sync.sync.SyncProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RunState(
    val taskName: String = "",
    val isRunning: Boolean = false,
    val progress: SyncProgress = SyncProgress(SyncPhase.IDLE),
    val events: List<SyncEvent> = emptyList(),
    val started: Boolean = false
)

@HiltViewModel
class RunViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val syncTaskDao: SyncTaskDao,
    private val syncEngine: SyncEngine,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val taskId: Long = savedStateHandle.get<Long>("taskId") ?: -1L
    val runAll: Boolean = taskId == -999L

    private val _state = MutableStateFlow(RunState())
    val state: StateFlow<RunState> = _state.asStateFlow()

    private var serviceBound = false
    private var service: SyncForegroundService? = null

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val localBinder = binder as SyncForegroundService.LocalBinder
            service = localBinder.getService()
            serviceBound = true
            observeServiceProgress()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            serviceBound = false
        }
    }

    init {
        loadTaskInfo()
        observeProgress()
        bindToService()
    }

    private fun loadTaskInfo() {
        viewModelScope.launch {
            val name = if (runAll) {
                "All Tasks"
            } else {
                syncTaskDao.getTaskById(taskId)?.name ?: "Unknown Task"
            }
            _state.value = _state.value.copy(taskName = name)
        }
    }

    private fun observeProgress() {
        viewModelScope.launch {
            syncEngine.progress.collect { progress ->
                _state.value = _state.value.copy(
                    progress = progress,
                    isRunning = progress.isRunning
                )
            }
        }

        viewModelScope.launch {
            syncEngine.events.collect { event ->
                val currentEvents = _state.value.events.toMutableList()
                currentEvents.add(0, event) // Add to beginning (newest first)
                // Keep only last 500 events
                if (currentEvents.size > 500) {
                    currentEvents.removeAt(currentEvents.lastIndex)
                }
                _state.value = _state.value.copy(events = currentEvents)
            }
        }
    }

    private fun observeServiceProgress() {
        service?.let { svc ->
            viewModelScope.launch {
                svc.isRunning.collect { running ->
                    _state.value = _state.value.copy(isRunning = running)
                }
            }
        }
    }

    private fun bindToService() {
        val intent = Intent(context, SyncForegroundService::class.java)
        context.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    fun startSync() {
        if (_state.value.started) return
        
        _state.value = _state.value.copy(started = true, events = emptyList())
        
        if (runAll) {
            SyncForegroundService.startSyncAll(context)
        } else {
            SyncForegroundService.startSync(context, taskId)
        }
    }

    fun cancelSync() {
        SyncForegroundService.cancel(context)
    }

    override fun onCleared() {
        super.onCleared()
        if (serviceBound) {
            context.unbindService(serviceConnection)
            serviceBound = false
        }
    }
}
