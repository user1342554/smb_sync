package com.smb.sync.sync

import com.smb.sync.data.local.FileMeta

/**
 * Represents a sync decision made by the SyncPlanner.
 * 
 * Each decision describes an action to be taken during sync execution.
 */
sealed class Decision {
    /**
     * Copy a file from phone to remote (file missing on remote).
     */
    data class CopyToRemote(
        val file: FileMeta
    ) : Decision() {
        override fun toString() = "Copy to remote: ${file.relativePath}"
    }

    /**
     * Copy a file from remote to phone (file missing on phone).
     */
    data class CopyToLocal(
        val file: FileMeta
    ) : Decision() {
        override fun toString() = "Copy to local: ${file.relativePath}"
    }

    /**
     * Overwrite a file on remote with phone version (phone wins conflict).
     */
    data class OverwriteRemote(
        val file: FileMeta,
        val reason: String
    ) : Decision() {
        override fun toString() = "Overwrite remote: ${file.relativePath} ($reason)"
    }

    /**
     * Overwrite a file on phone with remote version (remote wins conflict).
     */
    data class OverwriteLocal(
        val file: FileMeta,
        val reason: String
    ) : Decision() {
        override fun toString() = "Overwrite local: ${file.relativePath} ($reason)"
    }

    /**
     * Skip this file (no action needed).
     */
    data class Skip(
        val path: String,
        val reason: String
    ) : Decision() {
        override fun toString() = "Skip: $path ($reason)"
    }

    /**
     * Create a directory on remote.
     */
    data class MkdirRemote(
        val path: String
    ) : Decision() {
        override fun toString() = "Create remote dir: $path"
    }

    /**
     * Create a directory on local (phone).
     */
    data class MkdirLocal(
        val path: String
    ) : Decision() {
        override fun toString() = "Create local dir: $path"
    }

    /**
     * Returns the relative path this decision operates on.
     */
    fun targetPath(): String = when (this) {
        is CopyToRemote -> file.relativePath
        is CopyToLocal -> file.relativePath
        is OverwriteRemote -> file.relativePath
        is OverwriteLocal -> file.relativePath
        is Skip -> path
        is MkdirRemote -> path
        is MkdirLocal -> path
    }

    /**
     * Returns the estimated bytes to transfer for this decision.
     * Returns 0 for directories and skips.
     */
    val estimatedBytes: Long
        get() = when (this) {
            is CopyToRemote -> file.size
            is CopyToLocal -> file.size
            is OverwriteRemote -> file.size
            is OverwriteLocal -> file.size
            is Skip -> 0L
            is MkdirRemote -> 0L
            is MkdirLocal -> 0L
        }

    /**
     * Returns true if this decision involves file transfer.
     */
    val isTransfer: Boolean
        get() = when (this) {
            is CopyToRemote, is CopyToLocal, is OverwriteRemote, is OverwriteLocal -> true
            is Skip, is MkdirRemote, is MkdirLocal -> false
        }
}
