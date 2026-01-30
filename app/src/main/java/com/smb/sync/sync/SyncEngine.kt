package com.smb.sync.sync

import android.net.Uri
import com.smb.sync.data.credentials.Credential
import com.smb.sync.data.credentials.CredentialStore
import com.smb.sync.data.db.SyncTask
import com.smb.sync.data.local.FileMeta
import com.smb.sync.data.local.LocalFs
import com.smb.sync.data.remote.RemoteFs
import com.smb.sync.data.remote.RemoteFsException
import com.smb.sync.data.remote.RemoteFsFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Core sync engine that coordinates scanning, planning, and executing sync operations.
 */
@Singleton
class SyncEngine @Inject constructor(
    private val localFs: LocalFs,
    private val remoteFsFactory: RemoteFsFactory,
    private val credentialStore: CredentialStore
) {
    private val _progress = MutableStateFlow(SyncProgress(SyncPhase.IDLE))
    val progress: StateFlow<SyncProgress> = _progress.asStateFlow()

    private val _events = MutableSharedFlow<SyncEvent>(replay = 100, extraBufferCapacity = 100)
    val events: SharedFlow<SyncEvent> = _events.asSharedFlow()

    private var currentRemoteFs: RemoteFs? = null

    /**
     * Execute a sync task.
     * 
     * @param task The task to execute
     * @return true if sync completed successfully
     */
    suspend fun executeSync(task: SyncTask): Boolean = withContext(Dispatchers.IO) {
        val sessionId = UUID.randomUUID().toString().take(8)
        var remoteFs: RemoteFs? = null

        try {
            // Reset progress
            updateProgress(SyncProgress(SyncPhase.IDLE, sessionId = sessionId))
            emitEvent(SyncEvent.Info(sessionId = sessionId, message = "Starting sync: ${task.name}"))

            // Get credentials
            android.util.Log.d("SyncEngine", "Looking for credential with id: ${task.credentialId}")
            val credential = credentialStore.getCredential(task.credentialId)
            if (credential == null) {
                android.util.Log.e("SyncEngine", "Credential not found! Available credentials: ${credentialStore.getAllCredentials().map { it.id }}")
                throw SyncException("Credential not found: ${task.credentialId}")
            }
            android.util.Log.d("SyncEngine", "Found credential: ${credential.label} (${credential.username})")

            // Connect to remote
            updateProgress(progress.value.copy(phase = SyncPhase.CONNECTING))
            emitEvent(SyncEvent.Info(sessionId = sessionId, message = "Connecting to ${task.smbHost}/${task.smbShare}"))

            remoteFs = remoteFsFactory.create(
                host = task.smbHost,
                share = task.smbShare,
                basePath = task.smbPath,
                credential = credential,
                preference = task.protocolPreference
            )
            currentRemoteFs = remoteFs
            
            emitEvent(SyncEvent.Info(sessionId = sessionId, message = "Connected using ${remoteFs.protocolName}"))

            // Scan local files
            updateProgress(progress.value.copy(phase = SyncPhase.SCANNING_LOCAL))
            emitEvent(SyncEvent.Info(sessionId = sessionId, message = "Scanning local files..."))
            
            currentCoroutineContext().ensureActive()
            val treeUri = Uri.parse(task.sourceTreeUri)
            val localFiles = localFs.scanRecursivelyToList(treeUri)
            val phoneMap = localFiles.associateBy { it.relativePath }
            
            emitEvent(SyncEvent.Info(sessionId = sessionId, message = "Found ${localFiles.size} local items"))

            // Scan remote files
            updateProgress(progress.value.copy(phase = SyncPhase.SCANNING_REMOTE))
            emitEvent(SyncEvent.Info(sessionId = sessionId, message = "Scanning remote files..."))
            
            currentCoroutineContext().ensureActive()
            val remoteFiles = remoteFs.listRecursively("")
            val remoteMap = remoteFiles.associateBy { it.relativePath }
            
            emitEvent(SyncEvent.Info(sessionId = sessionId, message = "Found ${remoteFiles.size} remote items"))

            // Plan sync
            updateProgress(progress.value.copy(phase = SyncPhase.PLANNING))
            emitEvent(SyncEvent.Info(sessionId = sessionId, message = "Planning sync operations..."))
            
            currentCoroutineContext().ensureActive()
            val decisions = SyncPlanner.planSync(phoneMap, remoteMap, task.syncMode)
            val stats = SyncPlanner.calculateStats(decisions)
            
            emitEvent(SyncEvent.Info(
                sessionId = sessionId,
                message = "Plan: ${stats.totalFiles} files to transfer, ${stats.dirsToCreate} dirs to create, ${stats.skipped} skipped"
            ))

            // Execute
            updateProgress(progress.value.copy(
                phase = SyncPhase.EXECUTING,
                totalFiles = stats.totalFiles,
                totalBytes = stats.totalBytes
            ))
            
            executeDecisions(task, decisions, remoteFs, sessionId)

            // Complete
            updateProgress(progress.value.copy(phase = SyncPhase.COMPLETED))
            emitEvent(SyncEvent.Info(sessionId = sessionId, message = "Sync completed successfully"))
            
            true
        } catch (e: CancellationException) {
            updateProgress(progress.value.copy(phase = SyncPhase.CANCELLED))
            emitEvent(SyncEvent.Info(sessionId = sessionId, message = "Sync cancelled"))
            false
        } catch (e: Exception) {
            val errorMessage = e.message ?: "Unknown error"
            updateProgress(progress.value.copy(phase = SyncPhase.FAILED, error = errorMessage))
            emitEvent(SyncEvent.Error(sessionId = sessionId, message = errorMessage, exception = e))
            false
        } finally {
            try {
                remoteFs?.disconnect()
            } catch (e: Exception) {
                // Ignore disconnect errors
            }
            currentRemoteFs = null
        }
    }

    private suspend fun executeDecisions(
        task: SyncTask,
        decisions: List<Decision>,
        remoteFs: RemoteFs,
        sessionId: String
    ) {
        val treeUri = Uri.parse(task.sourceTreeUri)
        var filesProcessed = 0
        var bytesTransferred = 0L

        for (decision in decisions) {
            currentCoroutineContext().ensureActive()

            when (decision) {
                is Decision.MkdirRemote -> {
                    emitEvent(SyncEvent.Info(sessionId = sessionId, message = "Creating remote dir: ${decision.path}"))
                    try {
                        remoteFs.mkdirs(decision.path)
                    } catch (e: Exception) {
                        emitEvent(SyncEvent.Warning(sessionId = sessionId, message = "Failed to create dir ${decision.path}: ${e.message}"))
                    }
                }

                is Decision.MkdirLocal -> {
                    emitEvent(SyncEvent.Info(sessionId = sessionId, message = "Creating local dir: ${decision.path}"))
                    try {
                        localFs.mkdirs(treeUri, decision.path)
                    } catch (e: Exception) {
                        emitEvent(SyncEvent.Warning(sessionId = sessionId, message = "Failed to create local dir ${decision.path}: ${e.message}"))
                    }
                }

                is Decision.CopyToRemote, is Decision.OverwriteRemote -> {
                    val file = if (decision is Decision.CopyToRemote) decision.file else (decision as Decision.OverwriteRemote).file
                    val overwrite = decision is Decision.OverwriteRemote

                    updateProgress(progress.value.copy(currentFile = file.relativePath))
                    emitEvent(SyncEvent.FileStarted(sessionId = sessionId, path = file.relativePath, operation = if (overwrite) "overwrite" else "copy"))

                    try {
                        val bytes = copyToRemote(treeUri, file, remoteFs, overwrite)
                        bytesTransferred += bytes
                        filesProcessed++

                        updateProgress(progress.value.copy(
                            filesProcessed = filesProcessed,
                            bytesTransferred = bytesTransferred
                        ))
                        emitEvent(SyncEvent.FileCompleted(sessionId = sessionId, path = file.relativePath, bytesTransferred = bytes))
                    } catch (e: Exception) {
                        emitEvent(SyncEvent.FileFailed(sessionId = sessionId, path = file.relativePath, error = e.message ?: "Unknown error"))
                        // Continue with other files
                    }
                }

                is Decision.CopyToLocal, is Decision.OverwriteLocal -> {
                    val file = if (decision is Decision.CopyToLocal) decision.file else (decision as Decision.OverwriteLocal).file
                    
                    updateProgress(progress.value.copy(currentFile = file.relativePath))
                    emitEvent(SyncEvent.FileStarted(sessionId = sessionId, path = file.relativePath, operation = "download"))

                    try {
                        val bytes = copyToLocal(treeUri, file, remoteFs)
                        bytesTransferred += bytes
                        filesProcessed++

                        updateProgress(progress.value.copy(
                            filesProcessed = filesProcessed,
                            bytesTransferred = bytesTransferred
                        ))
                        emitEvent(SyncEvent.FileCompleted(sessionId = sessionId, path = file.relativePath, bytesTransferred = bytes))
                    } catch (e: Exception) {
                        emitEvent(SyncEvent.FileFailed(sessionId = sessionId, path = file.relativePath, error = e.message ?: "Unknown error"))
                    }
                }

                is Decision.Skip -> {
                    // Just log, don't count
                }
            }
        }
    }

    private suspend fun copyToRemote(
        treeUri: Uri,
        file: FileMeta,
        remoteFs: RemoteFs,
        overwrite: Boolean
    ): Long {
        val tempPath = "${file.relativePath}.tmp"
        var bytesWritten = 0L

        try {
            // Open streams
            localFs.openRead(treeUri, file.relativePath).use { input ->
                // Write to temp file first (atomic write pattern)
                if (remoteFs.supportsAtomicRename) {
                    remoteFs.openWrite(tempPath, true).use { output ->
                        bytesWritten = copyStream(input, output)
                    }
                    
                    // Rename temp to final
                    if (!remoteFs.rename(tempPath, file.relativePath)) {
                        // Rename failed, delete temp and write directly
                        try { remoteFs.delete(tempPath) } catch (e: Exception) { }
                        localFs.openRead(treeUri, file.relativePath).use { input2 ->
                            remoteFs.openWrite(file.relativePath, overwrite).use { output2 ->
                                bytesWritten = copyStream(input2, output2)
                            }
                        }
                    }
                } else {
                    // No atomic rename support, write directly
                    remoteFs.openWrite(file.relativePath, overwrite).use { output ->
                        bytesWritten = copyStream(input, output)
                    }
                }
            }
        } catch (e: Exception) {
            // Clean up temp file if it exists
            try { remoteFs.delete(tempPath) } catch (e2: Exception) { }
            throw e
        }

        return bytesWritten
    }

    private suspend fun copyToLocal(
        treeUri: Uri,
        file: FileMeta,
        remoteFs: RemoteFs
    ): Long {
        remoteFs.openRead(file.relativePath).use { input ->
            localFs.openWrite(treeUri, file.relativePath).use { output ->
                return copyStream(input, output)
            }
        }
    }

    private fun copyStream(
        input: java.io.InputStream,
        output: java.io.OutputStream
    ): Long {
        val buffer = ByteArray(BUFFER_SIZE)
        var totalBytes = 0L
        var bytesRead: Int

        while (input.read(buffer).also { bytesRead = it } != -1) {
            output.write(buffer, 0, bytesRead)
            totalBytes += bytesRead
        }
        output.flush()

        return totalBytes
    }

    private fun updateProgress(newProgress: SyncProgress) {
        _progress.value = newProgress
    }

    private suspend fun emitEvent(event: SyncEvent) {
        _events.emit(event)
    }

    /**
     * Cancel the current sync operation.
     */
    fun cancel() {
        // The actual cancellation is handled by the coroutine scope in the service
        // This method is here for explicit cancel requests
    }

    companion object {
        private const val BUFFER_SIZE = 8 * 1024 // 8KB buffer
    }
}

/**
 * Exception thrown during sync operations.
 */
class SyncException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)
