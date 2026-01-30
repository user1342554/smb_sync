package com.smb.sync.data.local

/**
 * Metadata about a file or directory for comparison during sync.
 */
data class FileMeta(
    /**
     * Relative path from the sync root (e.g., "photos/2024/image.jpg").
     * Uses forward slashes as separator regardless of platform.
     */
    val relativePath: String,

    /**
     * File size in bytes. 0 for directories.
     */
    val size: Long,

    /**
     * Last modified time in epoch milliseconds.
     * May be 0 if unavailable (some SAF providers don't report this).
     */
    val modifiedTime: Long,

    /**
     * True if this is a directory, false if it's a file.
     */
    val isDirectory: Boolean
) {
    /**
     * Returns the file/directory name without path.
     */
    val name: String
        get() = relativePath.substringAfterLast('/')

    /**
     * Returns the parent path, or empty string for root-level items.
     */
    val parentPath: String
        get() = if (relativePath.contains('/')) {
            relativePath.substringBeforeLast('/')
        } else {
            ""
        }

    companion object {
        /**
         * Normalize a path to use forward slashes and no leading/trailing slashes.
         */
        fun normalizePath(path: String): String {
            return path
                .replace('\\', '/')
                .trim('/')
        }
    }
}
