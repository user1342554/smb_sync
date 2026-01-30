package com.smb.sync.sync

/**
 * Defines the synchronization mode for a task.
 * 
 * Note: No deletes are performed in any mode.
 */
enum class SyncMode {
    /**
     * Copy files from phone to remote only if they don't exist on remote.
     * Never overwrites existing remote files.
     */
    ONE_WAY_STRICT,

    /**
     * Copy missing files from phone to remote, and overwrite remote files
     * when phone version wins (newer mtime, or larger size if mtime equal).
     */
    MIRROR_ADDITIVE,

    /**
     * Bidirectional sync: copy missing files in both directions,
     * and let the winner (newer/larger) overwrite the loser.
     */
    BIDIRECTIONAL
}
