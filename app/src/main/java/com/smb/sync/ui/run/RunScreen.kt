package com.smb.sync.ui.run

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.smb.sync.sync.SyncEvent
import com.smb.sync.sync.SyncPhase
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RunScreen(
    @Suppress("UNUSED_PARAMETER") taskId: Long,
    @Suppress("UNUSED_PARAMETER") runAll: Boolean,
    onNavigateBack: () -> Unit,
    viewModel: RunViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val listState = rememberLazyListState()

    // Auto-start sync when screen opens
    LaunchedEffect(Unit) {
        viewModel.startSync()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.taskName) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            // Progress section
            ProgressCard(
                phase = state.progress.phase,
                filesProcessed = state.progress.filesProcessed,
                totalFiles = state.progress.totalFiles,
                bytesTransferred = state.progress.bytesTransferred,
                totalBytes = state.progress.totalBytes,
                currentFile = state.progress.currentFile,
                error = state.progress.error
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.isRunning) {
                    OutlinedButton(
                        onClick = viewModel::cancelSync,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Cancel")
                    }
                } else if (state.progress.isComplete) {
                    Button(
                        onClick = onNavigateBack,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Done")
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Log section
            Text(
                text = "Log",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(8.dp))

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                if (state.events.isEmpty()) {
                    Text(
                        text = "Waiting for sync to start...",
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.padding(8.dp)
                    ) {
                        items(state.events) { event ->
                            LogItem(event = event)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressCard(
    phase: SyncPhase,
    filesProcessed: Int,
    totalFiles: Int,
    bytesTransferred: Long,
    totalBytes: Long,
    currentFile: String?,
    error: String?
) {
    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            // Status
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                PhaseIcon(phase)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = phaseToString(phase),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Progress bar
            val progress = if (totalFiles > 0) {
                filesProcessed.toFloat() / totalFiles
            } else {
                0f
            }

            if (phase == SyncPhase.EXECUTING) {
                LinearProgressIndicator(
                    progress = progress,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (phase in listOf(
                    SyncPhase.CONNECTING,
                    SyncPhase.SCANNING_LOCAL,
                    SyncPhase.SCANNING_REMOTE,
                    SyncPhase.PLANNING
                )
            ) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Stats
            if (totalFiles > 0 || phase == SyncPhase.EXECUTING) {
                Text(
                    text = "Files: $filesProcessed / $totalFiles",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Transferred: ${formatBytes(bytesTransferred)} / ${formatBytes(totalBytes)}",
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            // Current file
            currentFile?.let { file ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = file,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Error
            error?.let { err ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun PhaseIcon(phase: SyncPhase) {
    val (icon, tint) = when (phase) {
        SyncPhase.COMPLETED -> Icons.Default.CheckCircle to MaterialTheme.colorScheme.primary
        SyncPhase.FAILED -> Icons.Default.Error to MaterialTheme.colorScheme.error
        SyncPhase.CANCELLED -> Icons.Default.Warning to MaterialTheme.colorScheme.tertiary
        else -> Icons.Default.PlayArrow to MaterialTheme.colorScheme.primary
    }
    Icon(icon, contentDescription = null, tint = tint)
}

@Composable
private fun LogItem(event: SyncEvent) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.Top
    ) {
        val (icon, color) = when (event) {
            is SyncEvent.Info -> Icons.Default.Info to MaterialTheme.colorScheme.onSurfaceVariant
            is SyncEvent.FileStarted -> Icons.Default.PlayArrow to MaterialTheme.colorScheme.primary
            is SyncEvent.FileCompleted -> Icons.Default.CheckCircle to MaterialTheme.colorScheme.primary
            is SyncEvent.FileFailed -> Icons.Default.Error to MaterialTheme.colorScheme.error
            is SyncEvent.Warning -> Icons.Default.Warning to MaterialTheme.colorScheme.tertiary
            is SyncEvent.Error -> Icons.Default.Error to MaterialTheme.colorScheme.error
        }

        Icon(
            icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.padding(end = 4.dp)
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = eventMessage(event),
                style = MaterialTheme.typography.bodySmall,
                color = color
            )
            Text(
                text = formatTime(event.timestamp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun phaseToString(phase: SyncPhase): String = when (phase) {
    SyncPhase.IDLE -> "Ready"
    SyncPhase.CONNECTING -> "Connecting..."
    SyncPhase.SCANNING_LOCAL -> "Scanning local files..."
    SyncPhase.SCANNING_REMOTE -> "Scanning remote files..."
    SyncPhase.PLANNING -> "Planning..."
    SyncPhase.EXECUTING -> "Syncing..."
    SyncPhase.COMPLETED -> "Completed"
    SyncPhase.FAILED -> "Failed"
    SyncPhase.CANCELLED -> "Cancelled"
}

private fun eventMessage(event: SyncEvent): String = when (event) {
    is SyncEvent.Info -> event.message
    is SyncEvent.FileStarted -> "${event.operation}: ${event.path}"
    is SyncEvent.FileCompleted -> "Done: ${event.path}"
    is SyncEvent.FileFailed -> "Failed: ${event.path} - ${event.error}"
    is SyncEvent.Warning -> event.message
    is SyncEvent.Error -> event.message
}

private fun formatTime(timestamp: Long): String {
    val format = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    return format.format(Date(timestamp))
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        bytes < 1024 * 1024 * 1024 -> "${bytes / (1024 * 1024)} MB"
        else -> String.format("%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}
