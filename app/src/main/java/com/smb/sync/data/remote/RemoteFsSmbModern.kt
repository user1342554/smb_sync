package com.smb.sync.data.remote

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2CreateOptions
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File
import com.smb.sync.data.credentials.Credential
import com.smb.sync.data.local.FileMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.util.EnumSet

/**
 * RemoteFs implementation using smbj library for SMB2/3 protocol.
 * 
 * This is the preferred implementation for modern Samba servers.
 */
class RemoteFsSmbModern(
    private val host: String,
    private val share: String,
    private val basePath: String,
    private val credential: Credential
) : RemoteFs {

    override val supportsAtomicRename: Boolean = true
    override val protocolName: String = "SMB2/3 (smbj)"

    private var client: SMBClient? = null
    private var connection: Connection? = null
    private var session: Session? = null
    private var diskShare: DiskShare? = null

    override suspend fun connect() = withContext(Dispatchers.IO) {
        try {
            client = SMBClient()
            connection = client!!.connect(host)
            
            val authContext = AuthenticationContext(
                credential.username,
                credential.password.toCharArray(),
                credential.domain.ifEmpty { null }
            )
            
            session = connection!!.authenticate(authContext)
            diskShare = session!!.connectShare(share) as DiskShare
        } catch (e: Exception) {
            disconnect()
            throw RemoteFsException(
                "Failed to connect to $host/$share: ${e.message}",
                e,
                isConnectionError = true,
                isAuthError = e.message?.contains("authentication", ignoreCase = true) == true ||
                             e.message?.contains("logon", ignoreCase = true) == true
            )
        }
    }

    override suspend fun disconnect(): Unit = withContext(Dispatchers.IO) {
        try {
            diskShare?.close()
            session?.close()
            connection?.close()
            client?.close()
        } catch (e: Exception) {
            // Ignore disconnect errors
        } finally {
            diskShare = null
            session = null
            connection = null
            client = null
        }
        Unit
    }

    override fun isConnected(): Boolean {
        return diskShare != null && connection?.isConnected == true
    }

    override suspend fun listRecursively(basePath: String): List<FileMeta> = withContext(Dispatchers.IO) {
        val share = requireShare()
        val result = mutableListOf<FileMeta>()
        val fullBasePath = combinePath(this@RemoteFsSmbModern.basePath, basePath)
        
        listRecursivelyInternal(share, fullBasePath, "", result)
        result
    }

    private fun listRecursivelyInternal(
        share: DiskShare,
        absolutePath: String,
        relativePath: String,
        result: MutableList<FileMeta>
    ) {
        val pathToList = absolutePath.ifEmpty { "" }
        
        try {
            val entries = share.list(pathToList)
            
            for (entry in entries) {
                val name = entry.fileName
                if (name == "." || name == "..") continue
                
                val entryRelativePath = if (relativePath.isEmpty()) name else "$relativePath/$name"
                val isDirectory = entry.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value != 0L
                
                val meta = FileMeta(
                    relativePath = entryRelativePath,
                    size = entry.endOfFile,
                    modifiedTime = entry.lastWriteTime.toEpochMillis(),
                    isDirectory = isDirectory
                )
                result.add(meta)
                
                if (isDirectory) {
                    val subPath = if (absolutePath.isEmpty()) name else "$absolutePath/$name"
                    listRecursivelyInternal(share, subPath, entryRelativePath, result)
                }
            }
        } catch (e: Exception) {
            throw RemoteFsException("Failed to list directory: $absolutePath", e)
        }
    }

    override suspend fun listDirectory(path: String): List<FileMeta> = withContext(Dispatchers.IO) {
        val share = requireShare()
        val result = mutableListOf<FileMeta>()
        val fullPath = combinePath(this@RemoteFsSmbModern.basePath, path)
        val pathToList = fullPath.ifEmpty { "" }
        
        try {
            val entries = share.list(pathToList)
            
            for (entry in entries) {
                val name = entry.fileName
                if (name == "." || name == "..") continue
                
                val entryRelativePath = if (path.isEmpty()) name else "$path/$name"
                val isDirectory = entry.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value != 0L
                
                val meta = FileMeta(
                    relativePath = entryRelativePath,
                    size = entry.endOfFile,
                    modifiedTime = entry.lastWriteTime.toEpochMillis(),
                    isDirectory = isDirectory
                )
                result.add(meta)
            }
        } catch (e: Exception) {
            throw RemoteFsException("Failed to list directory: $fullPath", e)
        }
        
        result
    }

    override suspend fun stat(path: String): FileMeta? = withContext(Dispatchers.IO) {
        val share = requireShare()
        val fullPath = combinePath(basePath, path)
        
        try {
            val info = share.getFileInformation(fullPath)
            val basicInfo = info.basicInformation
            val standardInfo = info.standardInformation
            
            FileMeta(
                relativePath = path,
                size = standardInfo.endOfFile,
                modifiedTime = basicInfo.lastWriteTime.toEpochMillis(),
                isDirectory = standardInfo.isDirectory
            )
        } catch (e: Exception) {
            if (e.message?.contains("STATUS_OBJECT_NAME_NOT_FOUND") == true ||
                e.message?.contains("STATUS_OBJECT_PATH_NOT_FOUND") == true) {
                null
            } else {
                throw RemoteFsException("Failed to stat: $fullPath", e)
            }
        }
    }

    override suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) {
        val share = requireShare()
        val fullPath = combinePath(basePath, path)
        
        try {
            share.fileExists(fullPath) || share.folderExists(fullPath)
        } catch (e: Exception) {
            false
        }
    }

    override suspend fun mkdirs(path: String) = withContext(Dispatchers.IO) {
        val share = requireShare()
        val fullPath = combinePath(basePath, path)
        
        if (fullPath.isEmpty()) return@withContext
        
        val parts = fullPath.split("/").filter { it.isNotEmpty() }
        var currentPath = ""
        
        for (part in parts) {
            currentPath = if (currentPath.isEmpty()) part else "$currentPath/$part"
            
            try {
                if (!share.folderExists(currentPath)) {
                    share.mkdir(currentPath)
                }
            } catch (e: Exception) {
                // Ignore if already exists
                if (!share.folderExists(currentPath)) {
                    throw RemoteFsException("Failed to create directory: $currentPath", e)
                }
            }
        }
    }

    override suspend fun openRead(path: String): InputStream = withContext(Dispatchers.IO) {
        val share = requireShare()
        val fullPath = combinePath(basePath, path)
        
        try {
            val file = share.openFile(
                fullPath,
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ),
                SMB2CreateDisposition.FILE_OPEN,
                null
            )
            SmbFileInputStream(file)
        } catch (e: Exception) {
            throw RemoteFsException(
                "Failed to open file for reading: $fullPath",
                e,
                isNotFound = e.message?.contains("NOT_FOUND") == true
            )
        }
    }

    override suspend fun openWrite(path: String, overwrite: Boolean): OutputStream = withContext(Dispatchers.IO) {
        val share = requireShare()
        val fullPath = combinePath(basePath, path)
        
        // Ensure parent directory exists
        val parentPath = path.substringBeforeLast("/", "")
        if (parentPath.isNotEmpty()) {
            mkdirs(parentPath)
        }
        
        try {
            val disposition = if (overwrite) {
                SMB2CreateDisposition.FILE_OVERWRITE_IF
            } else {
                SMB2CreateDisposition.FILE_CREATE
            }
            
            val file = share.openFile(
                fullPath,
                EnumSet.of(AccessMask.GENERIC_WRITE),
                null,
                EnumSet.of(SMB2ShareAccess.FILE_SHARE_WRITE),
                disposition,
                EnumSet.of(SMB2CreateOptions.FILE_NON_DIRECTORY_FILE)
            )
            SmbFileOutputStream(file)
        } catch (e: Exception) {
            throw RemoteFsException("Failed to open file for writing: $fullPath", e)
        }
    }

    override suspend fun rename(from: String, to: String): Boolean = withContext(Dispatchers.IO) {
        val share = requireShare()
        val fullFrom = combinePath(basePath, from)
        val fullTo = combinePath(basePath, to)
        
        try {
            val file = share.openFile(
                fullFrom,
                EnumSet.of(AccessMask.DELETE, AccessMask.GENERIC_WRITE),
                null,
                EnumSet.of(SMB2ShareAccess.FILE_SHARE_DELETE),
                SMB2CreateDisposition.FILE_OPEN,
                null
            )
            file.use {
                it.rename(fullTo, true)
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    override suspend fun delete(path: String) = withContext(Dispatchers.IO) {
        val share = requireShare()
        val fullPath = combinePath(basePath, path)
        
        try {
            share.rm(fullPath)
        } catch (e: Exception) {
            // Ignore if doesn't exist
            if (e.message?.contains("NOT_FOUND") != true) {
                throw RemoteFsException("Failed to delete: $fullPath", e)
            }
        }
    }

    override suspend fun setLastModified(path: String, time: Long): Boolean = withContext(Dispatchers.IO) {
        // smbj supports setting timestamps, but it's complex
        // For now, return false to indicate not supported
        false
    }

    private fun requireShare(): DiskShare {
        return diskShare ?: throw RemoteFsException("Not connected", isConnectionError = true)
    }

    private fun combinePath(base: String, relative: String): String {
        val normalizedBase = base.trim('/').replace('\\', '/')
        val normalizedRelative = relative.trim('/').replace('\\', '/')
        
        return when {
            normalizedBase.isEmpty() -> normalizedRelative
            normalizedRelative.isEmpty() -> normalizedBase
            else -> "$normalizedBase/$normalizedRelative"
        }
    }

    /**
     * InputStream wrapper for smbj File.
     */
    private class SmbFileInputStream(private val file: File) : InputStream() {
        private val inputStream = file.inputStream
        
        override fun read(): Int = inputStream.read()
        override fun read(b: ByteArray): Int = inputStream.read(b)
        override fun read(b: ByteArray, off: Int, len: Int): Int = inputStream.read(b, off, len)
        override fun available(): Int = inputStream.available()
        
        override fun close() {
            try {
                inputStream.close()
            } finally {
                file.close()
            }
        }
    }

    /**
     * OutputStream wrapper for smbj File.
     */
    private class SmbFileOutputStream(private val file: File) : OutputStream() {
        private val outputStream = file.outputStream
        
        override fun write(b: Int) = outputStream.write(b)
        override fun write(b: ByteArray) = outputStream.write(b)
        override fun write(b: ByteArray, off: Int, len: Int) = outputStream.write(b, off, len)
        override fun flush() = outputStream.flush()
        
        override fun close() {
            try {
                outputStream.close()
            } finally {
                file.close()
            }
        }
    }
}
