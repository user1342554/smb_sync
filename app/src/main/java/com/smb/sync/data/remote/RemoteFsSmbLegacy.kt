package com.smb.sync.data.remote

import com.smb.sync.data.credentials.Credential
import com.smb.sync.data.local.FileMeta
import jcifs.CIFSContext
import jcifs.config.PropertyConfiguration
import jcifs.context.BaseContext
import jcifs.smb.NtlmPasswordAuthenticator
import jcifs.smb.SmbFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.util.Properties

/**
 * RemoteFs implementation using jcifs-ng library for SMB1/2 protocol.
 * 
 * This implementation is used for legacy devices like some FRITZ!NAS setups
 * that may require SMB1 protocol.
 */
class RemoteFsSmbLegacy(
    private val host: String,
    private val share: String,
    private val basePath: String,
    private val credential: Credential,
    private val forceSMB1: Boolean = false
) : RemoteFs {

    override val supportsAtomicRename: Boolean = true
    override val protocolName: String = if (forceSMB1) "SMB1 (jcifs-ng)" else "SMB1/2 (jcifs-ng)"

    private var context: CIFSContext? = null
    private var rootFile: SmbFile? = null
    private var connected = false

    override suspend fun connect() = withContext(Dispatchers.IO) {
        try {
            val properties = Properties().apply {
                // Basic settings
                setProperty("jcifs.smb.client.minVersion", if (forceSMB1) "SMB1" else "SMB1")
                setProperty("jcifs.smb.client.maxVersion", if (forceSMB1) "SMB1" else "SMB210")
                
                // Timeout settings
                setProperty("jcifs.smb.client.connTimeout", "30000")
                setProperty("jcifs.smb.client.soTimeout", "60000")
                setProperty("jcifs.smb.client.responseTimeout", "30000")
                
                // Disable DFS (can cause issues with simple NAS devices)
                setProperty("jcifs.smb.client.dfs.disabled", "true")
                
                // Signing settings for compatibility
                setProperty("jcifs.smb.client.signingPreferred", "false")
                setProperty("jcifs.smb.client.signingEnforced", "false")
            }

            val config = PropertyConfiguration(properties)
            val baseContext = BaseContext(config)
            
            val auth = NtlmPasswordAuthenticator(
                credential.domain.ifEmpty { null },
                credential.username,
                credential.password
            )
            
            context = baseContext.withCredentials(auth)
            
            // Build the SMB URL
            val smbUrl = buildSmbUrl("")
            rootFile = SmbFile(smbUrl, context)
            
            // Test connection by listing root
            rootFile!!.exists()
            connected = true
        } catch (e: Exception) {
            disconnect()
            throw RemoteFsException(
                "Failed to connect to $host/$share: ${e.message}",
                e,
                isConnectionError = true,
                isAuthError = e.message?.contains("authentication", ignoreCase = true) == true ||
                             e.message?.contains("logon", ignoreCase = true) == true ||
                             e.message?.contains("password", ignoreCase = true) == true
            )
        }
    }

    override suspend fun disconnect(): Unit = withContext(Dispatchers.IO) {
        try {
            rootFile?.close()
        } catch (e: Exception) {
            // Ignore
        } finally {
            rootFile = null
            context = null
            connected = false
        }
        Unit
    }

    override fun isConnected(): Boolean = connected

    override suspend fun listRecursively(basePath: String): List<FileMeta> = withContext(Dispatchers.IO) {
        requireConnected()
        val result = mutableListOf<FileMeta>()
        val fullPath = combinePath(this@RemoteFsSmbLegacy.basePath, basePath)
        
        listRecursivelyInternal(fullPath, "", result)
        result
    }

    private fun listRecursivelyInternal(
        absolutePath: String,
        relativePath: String,
        result: MutableList<FileMeta>
    ) {
        val ctx = context ?: throw RemoteFsException("Not connected", isConnectionError = true)
        val smbUrl = buildSmbUrl(absolutePath)
        
        try {
            val dir = SmbFile(smbUrl, ctx)
            
            if (!dir.exists()) return
            if (!dir.isDirectory) return
            
            val entries = dir.listFiles() ?: return
            
            for (entry in entries) {
                val name = entry.name.trimEnd('/')
                if (name == "." || name == "..") continue
                
                val entryRelativePath = if (relativePath.isEmpty()) name else "$relativePath/$name"
                val isDirectory = entry.isDirectory
                
                val meta = FileMeta(
                    relativePath = entryRelativePath,
                    size = if (isDirectory) 0L else entry.length(),
                    modifiedTime = entry.lastModified,
                    isDirectory = isDirectory
                )
                result.add(meta)
                
                if (isDirectory) {
                    val subPath = if (absolutePath.isEmpty()) name else "$absolutePath/$name"
                    listRecursivelyInternal(subPath, entryRelativePath, result)
                }
                
                entry.close()
            }
            
            dir.close()
        } catch (e: Exception) {
            throw RemoteFsException("Failed to list directory: $absolutePath", e)
        }
    }

    override suspend fun listDirectory(path: String): List<FileMeta> = withContext(Dispatchers.IO) {
        requireConnected()
        val ctx = context ?: throw RemoteFsException("Not connected", isConnectionError = true)
        val result = mutableListOf<FileMeta>()
        val fullPath = combinePath(this@RemoteFsSmbLegacy.basePath, path)
        val smbUrl = buildSmbUrl(fullPath)
        
        try {
            val dir = SmbFile(if (smbUrl.endsWith("/")) smbUrl else "$smbUrl/", ctx)
            
            if (!dir.exists()) {
                dir.close()
                return@withContext result
            }
            
            val entries = dir.listFiles() ?: run {
                dir.close()
                return@withContext result
            }
            
            for (entry in entries) {
                val name = entry.name.trimEnd('/')
                if (name == "." || name == "..") continue
                
                val entryRelativePath = if (path.isEmpty()) name else "$path/$name"
                val isDirectory = entry.isDirectory
                
                val meta = FileMeta(
                    relativePath = entryRelativePath,
                    size = if (isDirectory) 0L else entry.length(),
                    modifiedTime = entry.lastModified,
                    isDirectory = isDirectory
                )
                result.add(meta)
                entry.close()
            }
            
            dir.close()
        } catch (e: Exception) {
            throw RemoteFsException("Failed to list directory: $fullPath", e)
        }
        
        result
    }

    override suspend fun stat(path: String): FileMeta? = withContext(Dispatchers.IO) {
        requireConnected()
        val ctx = context ?: throw RemoteFsException("Not connected", isConnectionError = true)
        val fullPath = combinePath(basePath, path)
        val smbUrl = buildSmbUrl(fullPath)
        
        try {
            val file = SmbFile(smbUrl, ctx)
            
            if (!file.exists()) {
                file.close()
                return@withContext null
            }
            
            val meta = FileMeta(
                relativePath = path,
                size = if (file.isDirectory) 0L else file.length(),
                modifiedTime = file.lastModified,
                isDirectory = file.isDirectory
            )
            
            file.close()
            meta
        } catch (e: Exception) {
            if (e.message?.contains("not found", ignoreCase = true) == true ||
                e.message?.contains("does not exist", ignoreCase = true) == true) {
                null
            } else {
                throw RemoteFsException("Failed to stat: $fullPath", e)
            }
        }
    }

    override suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) {
        requireConnected()
        val ctx = context ?: return@withContext false
        val fullPath = combinePath(basePath, path)
        val smbUrl = buildSmbUrl(fullPath)
        
        try {
            val file = SmbFile(smbUrl, ctx)
            val exists = file.exists()
            file.close()
            exists
        } catch (e: Exception) {
            false
        }
    }

    override suspend fun mkdirs(path: String) = withContext(Dispatchers.IO) {
        requireConnected()
        val ctx = context ?: throw RemoteFsException("Not connected", isConnectionError = true)
        val fullPath = combinePath(basePath, path)
        
        if (fullPath.isEmpty()) return@withContext
        
        // Ensure path ends with / for directory
        val dirUrl = buildSmbUrl(fullPath).let { 
            if (it.endsWith("/")) it else "$it/" 
        }
        
        try {
            val dir = SmbFile(dirUrl, ctx)
            if (!dir.exists()) {
                dir.mkdirs()
            }
            dir.close()
        } catch (e: Exception) {
            throw RemoteFsException("Failed to create directory: $fullPath", e)
        }
    }

    override suspend fun openRead(path: String): InputStream = withContext(Dispatchers.IO) {
        requireConnected()
        val ctx = context ?: throw RemoteFsException("Not connected", isConnectionError = true)
        val fullPath = combinePath(basePath, path)
        val smbUrl = buildSmbUrl(fullPath)
        
        try {
            val file = SmbFile(smbUrl, ctx)
            if (!file.exists()) {
                file.close()
                throw RemoteFsException("File not found: $fullPath", isNotFound = true)
            }
            SmbFileInputStreamWrapper(file)
        } catch (e: RemoteFsException) {
            throw e
        } catch (e: Exception) {
            throw RemoteFsException("Failed to open file for reading: $fullPath", e)
        }
    }

    override suspend fun openWrite(path: String, overwrite: Boolean): OutputStream = withContext(Dispatchers.IO) {
        requireConnected()
        val ctx = context ?: throw RemoteFsException("Not connected", isConnectionError = true)
        val fullPath = combinePath(basePath, path)
        
        // Ensure parent directory exists
        val parentPath = path.substringBeforeLast("/", "")
        if (parentPath.isNotEmpty()) {
            mkdirs(parentPath)
        }
        
        val smbUrl = buildSmbUrl(fullPath)
        
        try {
            val file = SmbFile(smbUrl, ctx)
            
            if (file.exists() && !overwrite) {
                file.close()
                throw RemoteFsException("File already exists: $fullPath")
            }
            
            SmbFileOutputStreamWrapper(file)
        } catch (e: RemoteFsException) {
            throw e
        } catch (e: Exception) {
            throw RemoteFsException("Failed to open file for writing: $fullPath", e)
        }
    }

    override suspend fun rename(from: String, to: String): Boolean = withContext(Dispatchers.IO) {
        requireConnected()
        val ctx = context ?: return@withContext false
        val fullFrom = combinePath(basePath, from)
        val fullTo = combinePath(basePath, to)
        
        try {
            val fromFile = SmbFile(buildSmbUrl(fullFrom), ctx)
            val toFile = SmbFile(buildSmbUrl(fullTo), ctx)
            
            fromFile.renameTo(toFile)
            
            fromFile.close()
            toFile.close()
            true
        } catch (e: Exception) {
            false
        }
    }

    override suspend fun delete(path: String) = withContext(Dispatchers.IO) {
        requireConnected()
        val ctx = context ?: throw RemoteFsException("Not connected", isConnectionError = true)
        val fullPath = combinePath(basePath, path)
        val smbUrl = buildSmbUrl(fullPath)
        
        try {
            val file = SmbFile(smbUrl, ctx)
            if (file.exists()) {
                file.delete()
            }
            file.close()
        } catch (e: Exception) {
            // Ignore if doesn't exist
            if (e.message?.contains("not found", ignoreCase = true) != true) {
                throw RemoteFsException("Failed to delete: $fullPath", e)
            }
        }
    }

    override suspend fun setLastModified(path: String, time: Long): Boolean = withContext(Dispatchers.IO) {
        requireConnected()
        val ctx = context ?: return@withContext false
        val fullPath = combinePath(basePath, path)
        val smbUrl = buildSmbUrl(fullPath)
        
        try {
            val file = SmbFile(smbUrl, ctx)
            file.setLastModified(time)
            file.close()
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun requireConnected() {
        if (!connected) {
            throw RemoteFsException("Not connected", isConnectionError = true)
        }
    }

    private fun buildSmbUrl(path: String): String {
        val normalizedPath = path.replace('\\', '/').trim('/')
        return if (normalizedPath.isEmpty()) {
            "smb://$host/$share/"
        } else {
            "smb://$host/$share/$normalizedPath"
        }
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
     * InputStream wrapper for jcifs-ng SmbFile.
     */
    private class SmbFileInputStreamWrapper(private val file: SmbFile) : InputStream() {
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
     * OutputStream wrapper for jcifs-ng SmbFile.
     */
    private class SmbFileOutputStreamWrapper(private val file: SmbFile) : OutputStream() {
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
