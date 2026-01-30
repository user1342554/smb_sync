package com.smb.sync.data.remote

import com.smb.sync.data.local.FileMeta
import java.io.InputStream
import java.io.OutputStream

/**
 * Abstract interface for remote filesystem operations.
 * 
 * This abstraction allows for different SMB protocol implementations
 * (SMB1 via jcifs-ng, SMB2/3 via smbj) to be used interchangeably.
 */
interface RemoteFs {

    /**
     * Whether this implementation supports atomic rename operations.
     * If true, the sync engine can use write-to-temp-then-rename pattern.
     */
    val supportsAtomicRename: Boolean

    /**
     * The protocol being used (for logging/debugging).
     */
    val protocolName: String

    /**
     * Connect to the remote share.
     * Must be called before any other operations.
     * 
     * @throws RemoteFsException if connection fails
     */
    suspend fun connect()

    /**
     * Disconnect from the remote share.
     * Should be called when done with operations.
     */
    suspend fun disconnect()

    /**
     * Check if currently connected.
     */
    fun isConnected(): Boolean

    /**
     * List all files and directories recursively from the given base path.
     * 
     * @param basePath Path relative to share root (empty string for root)
     * @return List of FileMeta objects for all files and directories
     * @throws RemoteFsException if operation fails
     */
    suspend fun listRecursively(basePath: String): List<FileMeta>

    /**
     * List immediate children of a directory (not recursive).
     * 
     * @param path Path relative to share root (empty string for root)
     * @return List of FileMeta objects for immediate children only
     * @throws RemoteFsException if operation fails
     */
    suspend fun listDirectory(path: String): List<FileMeta>

    /**
     * Get metadata for a specific file or directory.
     * 
     * @param path Path relative to share root
     * @return FileMeta or null if path doesn't exist
     * @throws RemoteFsException if operation fails (other than not found)
     */
    suspend fun stat(path: String): FileMeta?

    /**
     * Check if a file or directory exists.
     * 
     * @param path Path relative to share root
     * @return true if exists
     */
    suspend fun exists(path: String): Boolean

    /**
     * Create directories recursively (like mkdir -p).
     * 
     * @param path Path relative to share root
     * @throws RemoteFsException if operation fails
     */
    suspend fun mkdirs(path: String)

    /**
     * Open a file for reading.
     * 
     * @param path Path relative to share root
     * @return InputStream for reading the file
     * @throws RemoteFsException if file doesn't exist or operation fails
     */
    suspend fun openRead(path: String): InputStream

    /**
     * Open a file for writing.
     * 
     * @param path Path relative to share root
     * @param overwrite If true, overwrite existing file; if false, fail if exists
     * @return OutputStream for writing to the file
     * @throws RemoteFsException if operation fails
     */
    suspend fun openWrite(path: String, overwrite: Boolean): OutputStream

    /**
     * Rename/move a file.
     * 
     * @param from Source path relative to share root
     * @param to Destination path relative to share root
     * @return true if successful, false if rename not supported or failed
     */
    suspend fun rename(from: String, to: String): Boolean

    /**
     * Delete a file (used for cleaning up temp files on failure).
     * 
     * @param path Path relative to share root
     * @throws RemoteFsException if operation fails
     */
    suspend fun delete(path: String)

    /**
     * Set the last modified time of a file.
     * 
     * @param path Path relative to share root
     * @param time Time in epoch milliseconds
     * @return true if successful (not all implementations support this)
     */
    suspend fun setLastModified(path: String, time: Long): Boolean
}

/**
 * Exception thrown by RemoteFs operations.
 */
class RemoteFsException(
    message: String,
    cause: Throwable? = null,
    val isConnectionError: Boolean = false,
    val isAuthError: Boolean = false,
    val isNotFound: Boolean = false
) : Exception(message, cause)
