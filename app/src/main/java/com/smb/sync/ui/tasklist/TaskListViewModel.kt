package com.smb.sync.ui.tasklist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smb.sync.data.db.SyncTask
import com.smb.sync.data.db.SyncTaskDao
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TaskListViewModel @Inject constructor(
    private val syncTaskDao: SyncTaskDao
) : ViewModel() {

    val tasks: StateFlow<List<SyncTask>> = syncTaskDao.getAllTasksFlow()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun deleteTask(task: SyncTask) {
        viewModelScope.launch {
            syncTaskDao.delete(task)
        }
    }
}
