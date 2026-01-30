package com.smb.sync.runtime

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.smb.sync.MainActivity
import com.smb.sync.R
import com.smb.sync.SmbSyncApplication
import com.smb.sync.sync.SyncPhase
import com.smb.sync.sync.SyncProgress
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages notifications for the sync foreground service.
 */
@Singleton
class SyncNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /**
     * Create the initial notification for starting the foreground service.
     */
    fun createInitialNotification(taskName: String): Notification {
        return createNotification(
            title = "Syncing: $taskName",
            text = "Preparing...",
            progress = 0,
            indeterminate = true,
            ongoing = true
        )
    }

    /**
     * Update notification with current progress.
     */
    fun createProgressNotification(
        taskName: String,
        progress: SyncProgress
    ): Notification {
        val (title, text) = when (progress.phase) {
            SyncPhase.IDLE -> "Preparing" to "Starting sync..."
            SyncPhase.CONNECTING -> "Connecting" to "Connecting to server..."
            SyncPhase.SCANNING_LOCAL -> "Scanning" to "Scanning local files..."
            SyncPhase.SCANNING_REMOTE -> "Scanning" to "Scanning remote files..."
            SyncPhase.PLANNING -> "Planning" to "Planning sync operations..."
            SyncPhase.EXECUTING -> {
                val currentFile = progress.currentFile?.let { 
                    if (it.length > 30) "...${it.takeLast(27)}" else it 
                } ?: "Processing..."
                "Syncing: $taskName" to currentFile
            }
            SyncPhase.COMPLETED -> "Completed" to "Sync finished successfully"
            SyncPhase.FAILED -> "Failed" to (progress.error ?: "Sync failed")
            SyncPhase.CANCELLED -> "Cancelled" to "Sync was cancelled"
        }

        val progressPercent = when {
            progress.phase == SyncPhase.EXECUTING && progress.totalFiles > 0 -> 
                ((progress.filesProcessed.toFloat() / progress.totalFiles) * 100).toInt()
            else -> 0
        }

        val indeterminate = progress.phase in listOf(
            SyncPhase.IDLE,
            SyncPhase.CONNECTING,
            SyncPhase.SCANNING_LOCAL,
            SyncPhase.SCANNING_REMOTE,
            SyncPhase.PLANNING
        )

        val ongoing = progress.isRunning

        return createNotification(
            title = title,
            text = text,
            progress = progressPercent,
            indeterminate = indeterminate,
            ongoing = ongoing,
            showCancel = progress.isRunning
        )
    }

    /**
     * Create a completion notification.
     */
    fun createCompletionNotification(
        taskName: String,
        success: Boolean,
        filesProcessed: Int,
        error: String? = null
    ): Notification {
        val title = if (success) "Sync Complete" else "Sync Failed"
        val text = if (success) {
            "Synced $filesProcessed files for $taskName"
        } else {
            error ?: "Sync failed for $taskName"
        }

        return createNotification(
            title = title,
            text = text,
            progress = if (success) 100 else 0,
            indeterminate = false,
            ongoing = false,
            autoCancel = true
        )
    }

    private fun createNotification(
        title: String,
        text: String,
        progress: Int,
        indeterminate: Boolean,
        ongoing: Boolean,
        showCancel: Boolean = false,
        autoCancel: Boolean = false
    ): Notification {
        // Intent to open the app
        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, SmbSyncApplication.SYNC_NOTIFICATION_CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_upload)
            .setContentIntent(contentIntent)
            .setOngoing(ongoing)
            .setAutoCancel(autoCancel)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)

        // Add progress bar
        if (indeterminate || progress > 0) {
            builder.setProgress(100, progress, indeterminate)
        }

        // Add cancel action
        if (showCancel) {
            val cancelIntent = PendingIntent.getService(
                context,
                1,
                Intent(context, SyncForegroundService::class.java).apply {
                    action = SyncForegroundService.ACTION_CANCEL
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Cancel",
                cancelIntent
            )
        }

        return builder.build()
    }
}
