package com.smb.sync.data.local

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Wrapper for Android's Storage Access Framework (SAF) for local file operations.
 * 
 * Handles recursive scanning, permission persistence, and stream access for
 * document trees selected via ACTION_OPEN_DOCUMENT_TREE.
 */
@Singleton
class LocalFs @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val contentResolver: ContentResolver = context.contentResolver

    /**
     * Scan a document tree recursively, emitting FileMeta for each file/directory.
     * 
     * @param treeUri The URI returned from ACTION_OPEN_DOCUMENT_TREE
     * @return Flow of FileMeta objects for all files and directories
     */
    fun scanRecursively(treeUri: Uri): Flow<FileMeta> = flow {
        val rootDocument = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw LocalFsException("Invalid tree URI: $treeUri")

        scanRecursivelyInternal(rootDocument, "").collect { emit(it) }
    }.flowOn(Dispatchers.IO)

    /**
     * Scan a document tree recursively and return a complete list.
     * 
     * @param treeUri The URI returned from ACTION_OPEN_DOCUMENT_TREE
     * @return List of FileMeta objects for all files and directories
     */
    suspend fun scanRecursivelyToList(treeUri: Uri): List<FileMeta> = withContext(Dispatchers.IO) {
        val result = mutableListOf<FileMeta>()
        val rootDocument = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw LocalFsException("Invalid tree URI: $treeUri")

        scanRecursivelyInternalToList(rootDocument, "", result)
        result
    }

    private fun scanRecursivelyInternal(
        document: DocumentFile,
        relativePath: String
    ): Flow<FileMeta> = flow {
        val children = document.listFiles()
        
        for (child in children) {
            val name = child.name ?: continue
            val childPath = if (relativePath.isEmpty()) name else "$relativePath/$name"
            
            val meta = FileMeta(
                relativePath = childPath,
                size = if (child.isDirectory) 0L else child.length(),
                modifiedTime = child.lastModified(),
                isDirectory = child.isDirectory
            )
            emit(meta)
            
            if (child.isDirectory) {
                scanRecursivelyInternal(child, childPath).collect { emit(it) }
            }
        }
    }

    private fun scanRecursivelyInternalToList(
        document: DocumentFile,
        relativePath: String,
        result: MutableList<FileMeta>
    ) {
        val children = document.listFiles()
        
        for (child in children) {
            val name = child.name ?: continue
            val childPath = if (relativePath.isEmpty()) name else "$relativePath/$name"
            
            val meta = FileMeta(
                relativePath = childPath,
                size = if (child.isDirectory) 0L else child.length(),
                modifiedTime = child.lastModified(),
                isDirectory = child.isDirectory
            )
            result.add(meta)
            
            if (child.isDirectory) {
                scanRecursivelyInternalToList(child, childPath, result)
            }
        }
    }

    /**
     * Open a file for reading.
     * 
     * @param treeUri The tree URI
     * @param relativePath Relative path within the tree
     * @return InputStream for reading the file
     */
    suspend fun openRead(treeUri: Uri, relativePath: String): InputStream = withContext(Dispatchers.IO) {
        val documentUri = findDocumentUri(treeUri, relativePath)
            ?: throw LocalFsException("File not found: $relativePath")
        
        contentResolver.openInputStream(documentUri)
            ?: throw LocalFsException("Failed to open input stream: $relativePath")
    }

    /**
     * Open a file for writing (create or overwrite).
     * 
     * @param treeUri The tree URI
     * @param relativePath Relative path within the tree
     * @param mimeType MIME type for new files
     * @return OutputStream for writing to the file
     */
    suspend fun openWrite(
        treeUri: Uri,
        relativePath: String,
        mimeType: String = "application/octet-stream"
    ): OutputStream = withContext(Dispatchers.IO) {
        val documentUri = findOrCreateDocumentUri(treeUri, relativePath, mimeType)
        
        contentResolver.openOutputStream(documentUri, "wt")
            ?: throw LocalFsException("Failed to open output stream: $relativePath")
    }

    /**
     * Create directories recursively.
     * 
     * @param treeUri The tree URI
     * @param relativePath Relative path of directory to create
     */
    suspend fun mkdirs(treeUri: Uri, relativePath: String) = withContext(Dispatchers.IO) {
        if (relativePath.isEmpty()) return@withContext
        
        val rootDocument = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw LocalFsException("Invalid tree URI: $treeUri")
        
        val parts = relativePath.split("/").filter { it.isNotEmpty() }
        var current = rootDocument
        
        for (part in parts) {
            val existing = current.findFile(part)
            current = if (existing != null && existing.isDirectory) {
                existing
            } else {
                current.createDirectory(part)
                    ?: throw LocalFsException("Failed to create directory: $part")
            }
        }
    }

    /**
     * Get metadata for a specific file.
     * 
     * @param treeUri The tree URI
     * @param relativePath Relative path within the tree
     * @return FileMeta or null if not found
     */
    suspend fun stat(treeUri: Uri, relativePath: String): FileMeta? = withContext(Dispatchers.IO) {
        val document = findDocument(treeUri, relativePath) ?: return@withContext null
        
        FileMeta(
            relativePath = relativePath,
            size = if (document.isDirectory) 0L else document.length(),
            modifiedTime = document.lastModified(),
            isDirectory = document.isDirectory
        )
    }

    /**
     * Check if a file or directory exists.
     */
    suspend fun exists(treeUri: Uri, relativePath: String): Boolean = withContext(Dispatchers.IO) {
        findDocument(treeUri, relativePath) != null
    }

    /**
     * Get the display name for a tree URI (for showing in UI).
     */
    fun getDisplayName(treeUri: Uri): String {
        val document = DocumentFile.fromTreeUri(context, treeUri)
        return document?.name ?: treeUri.lastPathSegment ?: "Unknown"
    }

    /**
     * Find a DocumentFile by relative path.
     */
    private fun findDocument(treeUri: Uri, relativePath: String): DocumentFile? {
        if (relativePath.isEmpty()) {
            return DocumentFile.fromTreeUri(context, treeUri)
        }
        
        val rootDocument = DocumentFile.fromTreeUri(context, treeUri) ?: return null
        val parts = relativePath.split("/").filter { it.isNotEmpty() }
        
        var current: DocumentFile = rootDocument
        for (part in parts) {
            current = current.findFile(part) ?: return null
        }
        
        return current
    }

    /**
     * Find the URI for a document by relative path.
     */
    private fun findDocumentUri(treeUri: Uri, relativePath: String): Uri? {
        return findDocument(treeUri, relativePath)?.uri
    }

    /**
     * Find or create a document, including parent directories.
     */
    private fun findOrCreateDocumentUri(
        treeUri: Uri,
        relativePath: String,
        mimeType: String
    ): Uri {
        val rootDocument = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw LocalFsException("Invalid tree URI: $treeUri")
        
        val parts = relativePath.split("/").filter { it.isNotEmpty() }
        if (parts.isEmpty()) {
            throw LocalFsException("Invalid relative path: $relativePath")
        }
        
        val fileName = parts.last()
        val dirParts = parts.dropLast(1)
        
        // Navigate/create parent directories
        var currentDir = rootDocument
        for (part in dirParts) {
            val existing = currentDir.findFile(part)
            currentDir = if (existing != null && existing.isDirectory) {
                existing
            } else {
                currentDir.createDirectory(part)
                    ?: throw LocalFsException("Failed to create directory: $part")
            }
        }
        
        // Find or create the file
        val existingFile = currentDir.findFile(fileName)
        return if (existingFile != null && !existingFile.isDirectory) {
            existingFile.uri
        } else {
            val newFile = currentDir.createFile(mimeType, fileName)
                ?: throw LocalFsException("Failed to create file: $fileName")
            newFile.uri
        }
    }

    companion object {
        /**
         * Take and persist permission for a tree URI.
         * Call this after receiving a URI from ACTION_OPEN_DOCUMENT_TREE.
         * 
         * @param context Application context
         * @param uri The URI to persist
         */
        fun persistPermission(context: Context, uri: Uri) {
            val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                           Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            
            try {
                context.contentResolver.takePersistableUriPermission(uri, takeFlags)
            } catch (e: Exception) {
                // Permission might already be taken, or not available
            }
        }

        /**
         * Check if we have persisted permission for a URI.
         * 
         * @param context Application context
         * @param uri The URI to check
         * @return true if we have persisted read permission
         */
        fun hasPermission(context: Context, uri: Uri): Boolean {
            val persistedUris = context.contentResolver.persistedUriPermissions
            return persistedUris.any { 
                it.uri == uri && it.isReadPermission 
            }
        }

        /**
         * Release persisted permission for a URI.
         * 
         * @param context Application context
         * @param uri The URI to release
         */
        fun releasePermission(context: Context, uri: Uri) {
            val releaseFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                              Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            
            try {
                context.contentResolver.releasePersistableUriPermission(uri, releaseFlags)
            } catch (e: Exception) {
                // Ignore if permission wasn't held
            }
        }

        /**
         * Get all persisted URI permissions.
         */
        fun getPersistedPermissions(context: Context): List<Uri> {
            return context.contentResolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri }
        }
    }
}

/**
 * Exception thrown by LocalFs operations.
 */
class LocalFsException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)
