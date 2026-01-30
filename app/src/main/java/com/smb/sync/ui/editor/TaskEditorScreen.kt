package com.smb.sync.ui.editor

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.smb.sync.data.local.LocalFs
import com.smb.sync.data.remote.ProtocolPreference
import com.smb.sync.sync.SyncMode
import com.smb.sync.ui.credentials.CredentialDialog
import com.smb.sync.ui.credentials.HelpCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskEditorScreen(
    taskId: Long?,
    onNavigateBack: () -> Unit,
    viewModel: TaskEditorViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val credentials by viewModel.credentials.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showCredentialDialog by remember { mutableStateOf(false) }
    var showFolderPicker by remember { mutableStateOf(false) }

    // Document tree picker
    val documentTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                // Persist permission
                LocalFs.persistPermission(context, uri)
                
                // Get display name
                val displayName = try {
                    val docFile = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, uri)
                    docFile?.name ?: uri.lastPathSegment ?: "Selected folder"
                } catch (e: Exception) {
                    uri.lastPathSegment ?: "Selected folder"
                }
                
                viewModel.updateSourceUri(uri, displayName)
            }
        }
    }

    // Navigate back on successful save
    LaunchedEffect(state.savedSuccessfully) {
        if (state.savedSuccessfully) {
            onNavigateBack()
        }
    }

    // Show error
    LaunchedEffect(state.saveError) {
        state.saveError?.let { error ->
            snackbarHostState.showSnackbar(error)
            viewModel.clearError()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.isNewTask) "New Sync Task" else "Edit Task") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        if (state.isLoading) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
            ) {
                CircularProgressIndicator()
                Spacer(modifier = Modifier.height(16.dp))
                Text("Loading...")
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
            ) {
                // Task Name Section
                SectionHeader(
                    icon = Icons.Default.Settings,
                    title = "Task Settings"
                )
                
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    OutlinedTextField(
                        value = state.name,
                        onValueChange = viewModel::updateName,
                        label = { Text("Task Name") },
                        placeholder = { Text("e.g., Phone Photos Backup") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        supportingText = { Text("A name to identify this sync task") }
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Source Section
                SectionHeader(
                    icon = Icons.Default.Phone,
                    title = "Source (Phone)"
                )
                
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    HelpCard(
                        title = "What is the source?",
                        description = "This is the folder on your phone that you want to sync. " +
                                "The app needs permission to access this folder."
                    )
                    
                    Spacer(modifier = Modifier.height(12.dp))
                    
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                                addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                            }
                            documentTreeLauncher.launch(intent)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Folder, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (state.sourceTreeUri.isNotEmpty()) {
                                state.sourceDisplayName.ifEmpty { "Folder selected ✓" }
                            } else {
                                "Select source folder..."
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Destination Section
                SectionHeader(
                    icon = Icons.Default.Cloud,
                    title = "Destination (Network Share)"
                )
                
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    HelpCard(
                        title = "How to fill this in?",
                        description = "• Host: Your NAS IP address (e.g., 192.168.178.1)\n" +
                                "• Share: The share name (for FRITZ!Box use 'FRITZ.NAS')\n" +
                                "• Path: Subfolder inside the share (optional)"
                    )
                    
                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = state.smbHost,
                        onValueChange = viewModel::updateSmbHost,
                        label = { Text("Host / IP Address") },
                        placeholder = { Text("192.168.178.1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        supportingText = { Text("IP address of your NAS or server") }
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = state.smbShare,
                        onValueChange = viewModel::updateSmbShare,
                        label = { Text("Share Name") },
                        placeholder = { Text("FRITZ.NAS") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        supportingText = { Text("FRITZ!Box: 'FRITZ.NAS' • Synology: 'home' or share name") }
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // SMB Path with browse button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        OutlinedTextField(
                            value = state.smbPath,
                            onValueChange = viewModel::updateSmbPath,
                            label = { Text("Path (optional)") },
                            placeholder = { Text("backup/phone") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            supportingText = { Text("Subfolder inside the share") }
                        )
                        
                        Spacer(modifier = Modifier.width(8.dp))
                        
                        // Browse button
                        val canBrowse = state.smbHost.isNotBlank() && 
                                       state.smbShare.isNotBlank() && 
                                       state.credentialId.isNotBlank()
                        
                        IconButton(
                            onClick = { showFolderPicker = true },
                            enabled = canBrowse,
                            modifier = Modifier.padding(top = 8.dp)
                        ) {
                            Icon(
                                Icons.Default.FolderOpen, 
                                contentDescription = "Browse folders",
                                tint = if (canBrowse) 
                                    MaterialTheme.colorScheme.primary 
                                else 
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            )
                        }
                    }
                    
                    if (!canBrowse(state)) {
                        Text(
                            text = "💡 Fill in host, share, and credentials to enable browsing",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Sync Settings Section
                SectionHeader(
                    icon = Icons.Default.Sync,
                    title = "Sync Settings"
                )
                
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    SyncModeDropdown(
                        selectedMode = state.syncMode,
                        onModeSelected = viewModel::updateSyncMode
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    ProtocolDropdown(
                        selectedProtocol = state.protocolPreference,
                        onProtocolSelected = viewModel::updateProtocolPreference
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Credentials Section
                SectionHeader(
                    icon = Icons.Default.Key,
                    title = "Login Credentials"
                )
                
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    HelpCard(
                        title = "What credentials do I need?",
                        description = "Use your NAS login credentials. For FRITZ!Box, this is a FRITZ!Box user " +
                                "with NAS access rights (not your WiFi password!)."
                    )
                    
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CredentialDropdown(
                            selectedId = state.credentialId,
                            credentials = credentials,
                            onCredentialSelected = viewModel::updateCredentialId,
                            modifier = Modifier.weight(1f)
                        )
                        
                        Spacer(modifier = Modifier.width(8.dp))
                        
                        IconButton(onClick = { showCredentialDialog = true }) {
                            Icon(Icons.Default.Add, contentDescription = "Add credential")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(32.dp))
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                Spacer(modifier = Modifier.height(16.dp))

                // Save button
                Button(
                    onClick = viewModel::save,
                    enabled = !state.isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(56.dp)
                ) {
                    if (state.isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            if (state.isNewTask) Icons.Default.Add else Icons.Default.Sync,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (state.isNewTask) "Create Task" else "Save Changes",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
                
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }

    // Credential dialog
    if (showCredentialDialog) {
        CredentialDialog(
            onDismiss = { showCredentialDialog = false },
            onSave = { credential ->
                viewModel.saveCredential(credential)
                showCredentialDialog = false
            }
        )
    }
    
    // Remote folder picker dialog
    if (showFolderPicker) {
        val credential = credentials.find { it.id == state.credentialId }
        if (credential != null) {
            RemoteFolderPickerDialog(
                host = state.smbHost.trim(),
                share = state.smbShare.trim(),
                credential = credential,
                protocolPreference = state.protocolPreference,
                initialPath = state.smbPath.trim().trim('/'),
                onPathSelected = { path ->
                    viewModel.updateSmbPath(path)
                    showFolderPicker = false
                },
                onDismiss = { showFolderPicker = false }
            )
        } else {
            showFolderPicker = false
            LaunchedEffect(Unit) {
                snackbarHostState.showSnackbar("Please select a credential first")
            }
        }
    }
}

private fun canBrowse(state: TaskEditorState): Boolean {
    return state.smbHost.isNotBlank() && 
           state.smbShare.isNotBlank() && 
           state.credentialId.isNotBlank()
}

@Composable
private fun SectionHeader(
    icon: ImageVector,
    title: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SyncModeDropdown(
    selectedMode: SyncMode,
    onModeSelected: (SyncMode) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Column {
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it }
        ) {
            OutlinedTextField(
                value = syncModeToString(selectedMode),
                onValueChange = {},
                readOnly = true,
                label = { Text("Sync Mode") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor()
            )

            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                SyncMode.entries.forEach { mode ->
                    DropdownMenuItem(
                        text = { 
                            Column {
                                Text(
                                    syncModeToString(mode),
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = syncModeDescription(mode),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        onClick = {
                            onModeSelected(mode)
                            expanded = false
                        }
                    )
                }
            }
        }
        
        Spacer(modifier = Modifier.height(4.dp))
        
        // Show description of selected mode
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.3f)
            )
        ) {
            Text(
                text = syncModeDetailedDescription(selectedMode),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(12.dp),
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProtocolDropdown(
    selectedProtocol: ProtocolPreference,
    onProtocolSelected: (ProtocolPreference) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it }
    ) {
        OutlinedTextField(
            value = protocolToString(selectedProtocol),
            onValueChange = {},
            readOnly = true,
            label = { Text("Protocol") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            supportingText = { Text(protocolHint(selectedProtocol)) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor()
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            ProtocolPreference.entries.forEach { pref ->
                DropdownMenuItem(
                    text = { 
                        Column {
                            Text(protocolToString(pref), fontWeight = FontWeight.Medium)
                            Text(
                                text = protocolDescription(pref),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    onClick = {
                        onProtocolSelected(pref)
                        expanded = false
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CredentialDropdown(
    selectedId: String,
    credentials: List<com.smb.sync.data.credentials.Credential>,
    onCredentialSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = credentials.find { it.id == selectedId }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selected?.label ?: if (selectedId.isEmpty()) "Select credential..." else "Unknown",
            onValueChange = {},
            readOnly = true,
            label = { Text("Credential") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor()
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            if (credentials.isEmpty()) {
                DropdownMenuItem(
                    text = { 
                        Text(
                            "No credentials saved\nTap + to add one",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = { expanded = false },
                    enabled = false
                )
            } else {
                credentials.forEach { credential ->
                    DropdownMenuItem(
                        text = { 
                            Column {
                                Text(credential.label, fontWeight = FontWeight.Medium)
                                Text(
                                    credential.username,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        onClick = {
                            onCredentialSelected(credential.id)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

private fun syncModeToString(mode: SyncMode): String = when (mode) {
    SyncMode.ONE_WAY_STRICT -> "One-way (Safe)"
    SyncMode.MIRROR_ADDITIVE -> "Mirror (Recommended)"
    SyncMode.BIDIRECTIONAL -> "Bidirectional"
}

private fun syncModeDescription(mode: SyncMode): String = when (mode) {
    SyncMode.ONE_WAY_STRICT -> "Copy new files only"
    SyncMode.MIRROR_ADDITIVE -> "Copy new + update changed"
    SyncMode.BIDIRECTIONAL -> "Sync both directions"
}

private fun syncModeDetailedDescription(mode: SyncMode): String = when (mode) {
    SyncMode.ONE_WAY_STRICT -> 
        "📱→💾 Copies files from phone to NAS only if they don't exist on NAS. " +
        "Never overwrites existing files. Safest option for backups."
    SyncMode.MIRROR_ADDITIVE -> 
        "📱→💾 Copies new files AND updates files that are newer on your phone. " +
        "Best for keeping your NAS backup up-to-date."
    SyncMode.BIDIRECTIONAL -> 
        "📱↔💾 Syncs in both directions. New files are copied to both sides. " +
        "Newer files overwrite older ones on either side."
}

private fun protocolToString(pref: ProtocolPreference): String = when (pref) {
    ProtocolPreference.AUTO -> "Auto-detect"
    ProtocolPreference.SMB1 -> "SMB1 (Legacy)"
    ProtocolPreference.SMB2_3 -> "SMB2/3 (Modern)"
}

private fun protocolDescription(pref: ProtocolPreference): String = when (pref) {
    ProtocolPreference.AUTO -> "Try modern first, fall back to legacy"
    ProtocolPreference.SMB1 -> "For older NAS devices (FRITZ!Box)"
    ProtocolPreference.SMB2_3 -> "For modern NAS (Synology, Ubuntu)"
}

private fun protocolHint(pref: ProtocolPreference): String = when (pref) {
    ProtocolPreference.AUTO -> "Recommended for most users"
    ProtocolPreference.SMB1 -> "Use for FRITZ!Box or older devices"
    ProtocolPreference.SMB2_3 -> "Use for Synology, QNAP, Ubuntu/Linux"
}
