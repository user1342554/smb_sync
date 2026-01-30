package com.smb.sync.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.smb.sync.data.credentials.Credential
import com.smb.sync.data.local.FileMeta
import com.smb.sync.data.remote.ProtocolPreference
import com.smb.sync.data.remote.RemoteFs
import com.smb.sync.data.remote.RemoteFsFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class FolderItem(
    val name: String,
    val path: String,
    val isDirectory: Boolean
)

@Composable
fun RemoteFolderPickerDialog(
    host: String,
    share: String,
    credential: Credential,
    protocolPreference: ProtocolPreference,
    initialPath: String,
    onPathSelected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    // Clean the initial path - remove any share/host names that might have leaked in
    val cleanedInitialPath = initialPath
        .trim()
        .trim('/')
        .removePrefix(share)
        .removePrefix("/")
        .removePrefix(host)
        .removePrefix("/")
        .trim('/')
    
    var currentPath by remember { mutableStateOf(cleanedInitialPath) }
    var folders by remember { mutableStateOf<List<FolderItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var remoteFs by remember { mutableStateOf<RemoteFs?>(null) }
    
    val scope = rememberCoroutineScope()
    val factory = remember { RemoteFsFactory() }

    // Connect and load initial folder
    LaunchedEffect(host, share, credential) {
        isLoading = true
        error = null
        
        try {
            withContext(Dispatchers.IO) {
                android.util.Log.d("RemoteFolderPicker", "Connecting to $host/$share with user ${credential.username}")
                val fs = factory.create(
                    host = host,
                    share = share,
                    basePath = "",
                    credential = credential,
                    preference = protocolPreference
                )
                remoteFs = fs
                android.util.Log.d("RemoteFolderPicker", "Connected, listing path: '$currentPath'")
                folders = listFolders(fs, currentPath)
                android.util.Log.d("RemoteFolderPicker", "Found ${folders.size} folders")
            }
        } catch (e: Exception) {
            android.util.Log.e("RemoteFolderPicker", "Connection failed", e)
            error = when {
                e.message?.contains("authentication", ignoreCase = true) == true ||
                e.message?.contains("logon", ignoreCase = true) == true ||
                e.message?.contains("password", ignoreCase = true) == true -> 
                    "Authentication failed. Check username/password."
                e.message?.contains("network name cannot be found", ignoreCase = true) == true ->
                    "Share '$share' not found. For FRITZ!NAS, use 'FRITZ.NAS' as share name."
                e.message?.contains("connect", ignoreCase = true) == true ||
                e.message?.contains("timeout", ignoreCase = true) == true ->
                    "Cannot connect to $host. Check the address."
                else -> e.message ?: "Failed to connect"
            }
        } finally {
            isLoading = false
        }
    }

    // Load folders when path changes
    fun loadFolders(path: String) {
        scope.launch {
            isLoading = true
            error = null
            
            try {
                val fs = remoteFs
                if (fs != null) {
                    withContext(Dispatchers.IO) {
                        val normalizedPath = path.trim().trim('/')
                        android.util.Log.d("RemoteFolderPicker", "Loading folders at: '$normalizedPath'")
                        folders = listFolders(fs, normalizedPath)
                        currentPath = normalizedPath
                        android.util.Log.d("RemoteFolderPicker", "Found ${folders.size} folders at '$normalizedPath'")
                    }
                } else {
                    error = "Not connected"
                }
            } catch (e: Exception) {
                android.util.Log.e("RemoteFolderPicker", "Failed to list folders at '$path'", e)
                error = e.message ?: "Failed to list folders"
            } finally {
                isLoading = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            scope.launch {
                withContext(Dispatchers.IO) {
                    remoteFs?.disconnect()
                }
            }
            onDismiss()
        },
        title = {
            Column {
                Text("Select Folder")
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (currentPath.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                val parentPath = currentPath.substringBeforeLast("/", "")
                                loadFolders(parentPath)
                            },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Go up",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = "/${currentPath.ifEmpty { "(root)" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(300.dp)
            ) {
                when {
                    isLoading -> {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    error != null -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = error ?: "Error",
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            TextButton(onClick = { loadFolders(currentPath) }) {
                                Text("Retry")
                            }
                        }
                    }
                    folders.isEmpty() -> {
                        Text(
                            text = "No subfolders",
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(16.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    else -> {
                        LazyColumn {
                            items(folders) { folder ->
                                ListItem(
                                    headlineContent = { Text(folder.name) },
                                    leadingContent = {
                                        Icon(
                                            if (folder.isDirectory) Icons.Default.Folder else Icons.Default.FolderOpen,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    modifier = Modifier.clickable {
                                        if (folder.isDirectory) {
                                            loadFolders(folder.path)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            remoteFs?.disconnect()
                        }
                    }
                    // Normalize the path before returning
                    val normalizedPath = currentPath.trim().trim('/')
                    android.util.Log.d("RemoteFolderPicker", "Selected path: '$normalizedPath'")
                    onPathSelected(normalizedPath)
                }
            ) {
                Icon(Icons.Default.Check, contentDescription = null)
                Spacer(modifier = Modifier.width(4.dp))
                Text("Select this folder")
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            remoteFs?.disconnect()
                        }
                    }
                    onDismiss()
                }
            ) {
                Text("Cancel")
            }
        }
    )
}

private suspend fun listFolders(remoteFs: RemoteFs, path: String): List<FolderItem> {
    return try {
        // Normalize the path - remove leading/trailing slashes
        val normalizedPath = path.trim().trim('/')
        val files = remoteFs.listDirectory(normalizedPath)
        
        files
            .filter { it.isDirectory }
            .map { 
                // Extract just the folder name from the relative path
                val fullPath = it.relativePath.trim('/')
                val name = fullPath.substringAfterLast("/")
                
                FolderItem(
                    name = name,
                    path = fullPath,
                    isDirectory = true
                )
            }
            .sortedBy { it.name.lowercase() }
    } catch (e: Exception) {
        android.util.Log.e("RemoteFolderPicker", "Failed to list folders at '$path'", e)
        throw e
    }
}
