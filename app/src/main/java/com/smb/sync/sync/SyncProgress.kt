package com.smb.sync.sync

/**
 * Represents the current progress state of a sync operation.
 */
data class SyncProgress(
    /**
     * Current phase of the sync operation.
     */
    val phase: SyncPhase,

    /**
     * Number of files processed so far.
     */
    val filesProcessed: Int = 0,

    /**
     * Total number of files to process.
     */
    val totalFiles: Int = 0,

    /**
     * Bytes transferred so far.
     */
    val bytesTransferred: Long = 0,

    /**
     * Total bytes to transfer.
     */
    val totalBytes: Long = 0,

    /**
     * Name of the file currently being processed.
     */
    val currentFile: String? = null,

    /**
     * Error message if sync failed.
     */
    val error: String? = null,

    /**
     * Unique session ID for this sync run.
     */
    val sessionId: String = ""
) {
    val filesProgress: Float
        get() = if (totalFiles > 0) filesProcessed.toFloat() / totalFiles else 0f

    val bytesProgress: Float
        get() = if (totalBytes > 0) bytesTransferred.toFloat() / totalBytes else 0f

    val isComplete: Boolean
        get() = phase == SyncPhase.COMPLETED || phase == SyncPhase.FAILED || phase == SyncPhase.CANCELLED

    val isRunning: Boolean
        get() = !isComplete
}

/**
 * Phases of a sync operation.
 */
enum class SyncPhase {
    /**
     * Initial state, not started.
     */
    IDLE,

    /**
     * Connecting to remote server.
     */
    CONNECTING,

    /**
     * Scanning local files.
     */
    SCANNING_LOCAL,

    /**
     * Scanning remote files.
     */
    SCANNING_REMOTE,

    /**
     * Planning sync operations.
     */
    PLANNING,

    /**
     * Executing sync operations.
     */
    EXECUTING,

    /**
     * Sync completed successfully.
     */
    COMPLETED,

    /**
     * Sync failed with error.
     */
    FAILED,

    /**
     * Sync was cancelled by user.
     */
    CANCELLED
}

/**
 * Event emitted during sync for logging purposes.
 */
sealed class SyncEvent {
    abstract val timestamp: Long
    abstract val sessionId: String

    data class Info(
        override val timestamp: Long = System.currentTimeMillis(),
        override val sessionId: String,
        val message: String
    ) : SyncEvent()

    data class FileStarted(
        override val timestamp: Long = System.currentTimeMillis(),
        override val sessionId: String,
        val path: String,
        val operation: String
    ) : SyncEvent()

    data class FileCompleted(
        override val timestamp: Long = System.currentTimeMillis(),
        override val sessionId: String,
        val path: String,
        val bytesTransferred: Long
    ) : SyncEvent()

    data class FileFailed(
        override val timestamp: Long = System.currentTimeMillis(),
        override val sessionId: String,
        val path: String,
        val error: String
    ) : SyncEvent()

    data class Warning(
        override val timestamp: Long = System.currentTimeMillis(),
        override val sessionId: String,
        val message: String
    ) : SyncEvent()

    data class Error(
        override val timestamp: Long = System.currentTimeMillis(),
        override val sessionId: String,
        val message: String,
        val exception: Throwable? = null
    ) : SyncEvent()
}
