package com.smb.sync.ui.editor

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smb.sync.data.credentials.Credential
import com.smb.sync.data.credentials.CredentialStore
import com.smb.sync.data.db.SyncTask
import com.smb.sync.data.db.SyncTaskDao
import com.smb.sync.data.remote.ProtocolPreference
import com.smb.sync.sync.SyncMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TaskEditorState(
    val isLoading: Boolean = true,
    val isNewTask: Boolean = true,
    val name: String = "",
    val sourceTreeUri: String = "",
    val sourceDisplayName: String = "",
    val smbHost: String = "",
    val smbShare: String = "",
    val smbPath: String = "",
    val syncMode: SyncMode = SyncMode.MIRROR_ADDITIVE,
    val protocolPreference: ProtocolPreference = ProtocolPreference.AUTO,
    val credentialId: String = "",
    val isSaving: Boolean = false,
    val saveError: String? = null,
    val savedSuccessfully: Boolean = false
)

@HiltViewModel
class TaskEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val syncTaskDao: SyncTaskDao,
    private val credentialStore: CredentialStore
) : ViewModel() {

    private val taskId: Long = savedStateHandle.get<Long>("taskId") ?: -1L

    private val _state = MutableStateFlow(TaskEditorState())
    val state: StateFlow<TaskEditorState> = _state.asStateFlow()

    val credentials: StateFlow<List<Credential>> = credentialStore.credentialsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    init {
        loadTask()
    }

    private fun loadTask() {
        viewModelScope.launch {
            if (taskId > 0) {
                val task = syncTaskDao.getTaskById(taskId)
                if (task != null) {
                    _state.value = _state.value.copy(
                        isLoading = false,
                        isNewTask = false,
                        name = task.name,
                        sourceTreeUri = task.sourceTreeUri,
                        smbHost = task.smbHost,
                        smbShare = task.smbShare,
                        smbPath = task.smbPath,
                        syncMode = task.syncMode,
                        protocolPreference = task.protocolPreference,
                        credentialId = task.credentialId
                    )
                } else {
                    _state.value = _state.value.copy(isLoading = false)
                }
            } else {
                _state.value = _state.value.copy(isLoading = false)
            }
        }
    }

    fun updateName(name: String) {
        _state.value = _state.value.copy(name = name)
    }

    fun updateSourceUri(uri: Uri, displayName: String) {
        _state.value = _state.value.copy(
            sourceTreeUri = uri.toString(),
            sourceDisplayName = displayName
        )
    }

    fun updateSmbHost(host: String) {
        _state.value = _state.value.copy(smbHost = host)
    }

    fun updateSmbShare(share: String) {
        _state.value = _state.value.copy(smbShare = share)
    }

    fun updateSmbPath(path: String) {
        // Clean the path - remove any accidental SMB URL parts, share/host prefixes
        var cleanPath = path.trim()
        
        // Remove smb:// URL prefix if present
        if (cleanPath.startsWith("smb://", ignoreCase = true)) {
            // Extract just the path part after the share
            // smb://host/share/actual/path -> actual/path
            val parts = cleanPath.removePrefix("smb://").split("/")
            cleanPath = if (parts.size > 2) {
                parts.drop(2).joinToString("/") // Skip host and share
            } else {
                ""
            }
        }
        
        cleanPath = cleanPath.trim('/')
        
        // Remove share name if it accidentally got included at the start
        val share = _state.value.smbShare.trim()
        if (share.isNotEmpty() && cleanPath.startsWith(share, ignoreCase = true)) {
            cleanPath = cleanPath.removePrefix(share).removePrefix("/").trim('/')
        }
        
        // Remove host if it accidentally got included
        val host = _state.value.smbHost.trim()
        if (host.isNotEmpty() && cleanPath.startsWith(host, ignoreCase = true)) {
            cleanPath = cleanPath.removePrefix(host).removePrefix("/").trim('/')
        }
        
        android.util.Log.d("TaskEditorViewModel", "updateSmbPath: '$path' -> '$cleanPath'")
        _state.value = _state.value.copy(smbPath = cleanPath)
    }

    fun updateSyncMode(mode: SyncMode) {
        _state.value = _state.value.copy(syncMode = mode)
    }

    fun updateProtocolPreference(pref: ProtocolPreference) {
        _state.value = _state.value.copy(protocolPreference = pref)
    }

    fun updateCredentialId(id: String) {
        _state.value = _state.value.copy(credentialId = id)
    }

    fun saveCredential(credential: Credential): String {
        val id = credentialStore.saveCredential(credential)
        updateCredentialId(id)
        return id
    }

    fun save() {
        val currentState = _state.value
        
        // Validate
        if (currentState.name.isBlank()) {
            _state.value = currentState.copy(saveError = "Name is required")
            return
        }
        if (currentState.sourceTreeUri.isBlank()) {
            _state.value = currentState.copy(saveError = "Source folder is required")
            return
        }
        if (currentState.smbHost.isBlank()) {
            _state.value = currentState.copy(saveError = "SMB host is required")
            return
        }
        if (currentState.smbShare.isBlank()) {
            _state.value = currentState.copy(saveError = "SMB share is required")
            return
        }
        if (currentState.credentialId.isBlank()) {
            _state.value = currentState.copy(saveError = "Credentials are required")
            return
        }

        _state.value = currentState.copy(isSaving = true, saveError = null)

        viewModelScope.launch {
            try {
                val task = SyncTask(
                    id = if (currentState.isNewTask) 0 else taskId,
                    name = currentState.name.trim(),
                    sourceTreeUri = currentState.sourceTreeUri,
                    smbHost = currentState.smbHost.trim(),
                    smbShare = currentState.smbShare.trim(),
                    smbPath = currentState.smbPath.trim().trim('/'),
                    syncMode = currentState.syncMode,
                    protocolPreference = currentState.protocolPreference,
                    credentialId = currentState.credentialId
                )

                if (currentState.isNewTask) {
                    syncTaskDao.insert(task)
                } else {
                    syncTaskDao.update(task)
                }

                _state.value = _state.value.copy(
                    isSaving = false,
                    savedSuccessfully = true
                )
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    isSaving = false,
                    saveError = e.message ?: "Failed to save task"
                )
            }
        }
    }

    fun clearError() {
        _state.value = _state.value.copy(saveError = null)
    }
}
