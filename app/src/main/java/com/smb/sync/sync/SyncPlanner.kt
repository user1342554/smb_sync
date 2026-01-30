package com.smb.sync.sync

import com.smb.sync.data.local.FileMeta

/**
 * Pure function that plans sync operations based on local and remote file states.
 * 
 * This class contains no side effects and is fully unit-testable.
 */
object SyncPlanner {

    /**
     * Plan sync operations for the given file maps and sync mode.
     * 
     * @param phoneMap Map of relative path to FileMeta for phone files
     * @param remoteMap Map of relative path to FileMeta for remote files
     * @param mode The sync mode to use
     * @return List of decisions to execute
     */
    fun planSync(
        phoneMap: Map<String, FileMeta>,
        remoteMap: Map<String, FileMeta>,
        mode: SyncMode
    ): List<Decision> {
        val decisions = mutableListOf<Decision>()
        val allPaths = (phoneMap.keys + remoteMap.keys).toSet()

        // First, collect directories that need to be created
        val dirsToCreateRemote = mutableSetOf<String>()
        val dirsToCreateLocal = mutableSetOf<String>()

        for (path in allPaths.sorted()) {
            val phoneMeta = phoneMap[path]
            val remoteMeta = remoteMap[path]

            val decision = planForPath(phoneMeta, remoteMeta, mode, dirsToCreateRemote, dirsToCreateLocal)
            decisions.add(decision)
        }

        // Prepend directory creation decisions (sorted by depth for proper creation order)
        val dirDecisions = mutableListOf<Decision>()
        dirsToCreateRemote.sortedBy { it.count { c -> c == '/' } }.forEach {
            dirDecisions.add(Decision.MkdirRemote(it))
        }
        dirsToCreateLocal.sortedBy { it.count { c -> c == '/' } }.forEach {
            dirDecisions.add(Decision.MkdirLocal(it))
        }

        return dirDecisions + decisions
    }

    private fun planForPath(
        phoneMeta: FileMeta?,
        remoteMeta: FileMeta?,
        mode: SyncMode,
        dirsToCreateRemote: MutableSet<String>,
        dirsToCreateLocal: MutableSet<String>
    ): Decision {
        return when {
            // Both exist
            phoneMeta != null && remoteMeta != null -> {
                planBothExist(phoneMeta, remoteMeta, mode)
            }

            // Only on phone
            phoneMeta != null && remoteMeta == null -> {
                planOnlyOnPhone(phoneMeta, mode, dirsToCreateRemote)
            }

            // Only on remote
            phoneMeta == null && remoteMeta != null -> {
                planOnlyOnRemote(remoteMeta, mode, dirsToCreateLocal)
            }

            // Neither exists (shouldn't happen)
            else -> Decision.Skip("unknown", "path not found in either location")
        }
    }

    private fun planBothExist(
        phoneMeta: FileMeta,
        remoteMeta: FileMeta,
        mode: SyncMode
    ): Decision {
        // If both are directories, nothing to do
        if (phoneMeta.isDirectory && remoteMeta.isDirectory) {
            return Decision.Skip(phoneMeta.relativePath, "directory exists on both sides")
        }

        // Mismatch: one is file, other is directory - skip with warning
        if (phoneMeta.isDirectory != remoteMeta.isDirectory) {
            return Decision.Skip(
                phoneMeta.relativePath,
                "type mismatch: phone=${if (phoneMeta.isDirectory) "dir" else "file"}, " +
                "remote=${if (remoteMeta.isDirectory) "dir" else "file"}"
            )
        }

        // Both are files - compare and decide based on mode
        return when (mode) {
            SyncMode.ONE_WAY_STRICT -> {
                // Never overwrite in strict mode
                Decision.Skip(phoneMeta.relativePath, "file exists on remote (strict mode)")
            }

            SyncMode.MIRROR_ADDITIVE -> {
                // Phone can overwrite remote if phone wins
                val winner = determineWinner(phoneMeta, remoteMeta)
                when (winner) {
                    Winner.PHONE -> Decision.OverwriteRemote(phoneMeta, "phone is newer/larger")
                    Winner.REMOTE -> Decision.Skip(phoneMeta.relativePath, "remote is newer/larger")
                    Winner.EQUAL -> Decision.Skip(phoneMeta.relativePath, "files are identical")
                }
            }

            SyncMode.BIDIRECTIONAL -> {
                // Either side can win
                val winner = determineWinner(phoneMeta, remoteMeta)
                when (winner) {
                    Winner.PHONE -> Decision.OverwriteRemote(phoneMeta, "phone is newer/larger")
                    Winner.REMOTE -> Decision.OverwriteLocal(remoteMeta, "remote is newer/larger")
                    Winner.EQUAL -> Decision.Skip(phoneMeta.relativePath, "files are identical")
                }
            }
        }
    }

    private fun planOnlyOnPhone(
        phoneMeta: FileMeta,
        mode: SyncMode,
        dirsToCreateRemote: MutableSet<String>
    ): Decision {
        // All modes copy missing files from phone to remote
        return if (phoneMeta.isDirectory) {
            dirsToCreateRemote.add(phoneMeta.relativePath)
            // Also ensure parent directories
            addParentDirs(phoneMeta.relativePath, dirsToCreateRemote)
            Decision.MkdirRemote(phoneMeta.relativePath)
        } else {
            // Ensure parent directories will be created
            addParentDirs(phoneMeta.relativePath, dirsToCreateRemote)
            Decision.CopyToRemote(phoneMeta)
        }
    }

    private fun planOnlyOnRemote(
        remoteMeta: FileMeta,
        mode: SyncMode,
        dirsToCreateLocal: MutableSet<String>
    ): Decision {
        return when (mode) {
            SyncMode.ONE_WAY_STRICT, SyncMode.MIRROR_ADDITIVE -> {
                // These modes don't copy from remote to phone
                Decision.Skip(remoteMeta.relativePath, "only exists on remote (one-way mode)")
            }

            SyncMode.BIDIRECTIONAL -> {
                // Copy from remote to phone
                if (remoteMeta.isDirectory) {
                    dirsToCreateLocal.add(remoteMeta.relativePath)
                    addParentDirs(remoteMeta.relativePath, dirsToCreateLocal)
                    Decision.MkdirLocal(remoteMeta.relativePath)
                } else {
                    addParentDirs(remoteMeta.relativePath, dirsToCreateLocal)
                    Decision.CopyToLocal(remoteMeta)
                }
            }
        }
    }

    private fun addParentDirs(path: String, dirs: MutableSet<String>) {
        val parts = path.split("/").filter { it.isNotEmpty() }
        var current = ""
        for (i in 0 until parts.size - 1) {
            current = if (current.isEmpty()) parts[i] else "$current/${parts[i]}"
            dirs.add(current)
        }
    }

    /**
     * Determine which file wins in a conflict.
     */
    private fun determineWinner(phoneMeta: FileMeta, remoteMeta: FileMeta): Winner {
        // Rule 1: Compare modification times
        val phoneTime = phoneMeta.modifiedTime
        val remoteTime = remoteMeta.modifiedTime

        // If times are significantly different (> 1 second), newer wins
        if (kotlin.math.abs(phoneTime - remoteTime) > 1000) {
            return if (phoneTime > remoteTime) Winner.PHONE else Winner.REMOTE
        }

        // Rule 2: If times are equal/similar, larger size wins
        if (phoneMeta.size != remoteMeta.size) {
            return if (phoneMeta.size > remoteMeta.size) Winner.PHONE else Winner.REMOTE
        }

        // Rule 3: Files are identical (same time and size)
        return Winner.EQUAL
    }

    private enum class Winner {
        PHONE,
        REMOTE,
        EQUAL
    }

    /**
     * Calculate statistics for a list of decisions.
     */
    fun calculateStats(decisions: List<Decision>): SyncStats {
        var filesToCopyToRemote = 0
        var filesToCopyToLocal = 0
        var filesToOverwriteRemote = 0
        var filesToOverwriteLocal = 0
        var dirsToCreate = 0
        var skipped = 0
        var totalBytes = 0L

        for (decision in decisions) {
            when (decision) {
                is Decision.CopyToRemote -> {
                    filesToCopyToRemote++
                    totalBytes += decision.file.size
                }
                is Decision.CopyToLocal -> {
                    filesToCopyToLocal++
                    totalBytes += decision.file.size
                }
                is Decision.OverwriteRemote -> {
                    filesToOverwriteRemote++
                    totalBytes += decision.file.size
                }
                is Decision.OverwriteLocal -> {
                    filesToOverwriteLocal++
                    totalBytes += decision.file.size
                }
                is Decision.MkdirRemote, is Decision.MkdirLocal -> dirsToCreate++
                is Decision.Skip -> skipped++
            }
        }

        return SyncStats(
            filesToCopyToRemote = filesToCopyToRemote,
            filesToCopyToLocal = filesToCopyToLocal,
            filesToOverwriteRemote = filesToOverwriteRemote,
            filesToOverwriteLocal = filesToOverwriteLocal,
            dirsToCreate = dirsToCreate,
            skipped = skipped,
            totalBytes = totalBytes
        )
    }
}

/**
 * Statistics about planned sync operations.
 */
data class SyncStats(
    val filesToCopyToRemote: Int,
    val filesToCopyToLocal: Int,
    val filesToOverwriteRemote: Int,
    val filesToOverwriteLocal: Int,
    val dirsToCreate: Int,
    val skipped: Int,
    val totalBytes: Long
) {
    val totalFiles: Int
        get() = filesToCopyToRemote + filesToCopyToLocal + 
                filesToOverwriteRemote + filesToOverwriteLocal

    val totalOperations: Int
        get() = totalFiles + dirsToCreate
}
