package com.smb.sync.runtime

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import com.smb.sync.SmbSyncApplication
import com.smb.sync.data.db.SyncTask
import com.smb.sync.data.db.SyncTaskDao
import com.smb.sync.sync.SyncEngine
import com.smb.sync.sync.SyncEvent
import com.smb.sync.sync.SyncPhase
import com.smb.sync.sync.SyncProgress
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Foreground service that executes sync operations.
 * 
 * This service allows sync to continue even when the app is in the background,
 * and provides a notification with progress updates.
 */
@AndroidEntryPoint
class SyncForegroundService : Service() {

    @Inject
    lateinit var syncEngine: SyncEngine

    @Inject
    lateinit var notificationManager: SyncNotificationManager

    @Inject
    lateinit var syncTaskDao: SyncTaskDao

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var syncJob: Job? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _currentTaskName = MutableStateFlow<String?>(null)
    val currentTaskName: StateFlow<String?> = _currentTaskName.asStateFlow()

    private val binder = LocalBinder()

    inner class LocalBinder : Binder() {
        fun getService(): SyncForegroundService = this@SyncForegroundService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_SYNC -> {
                val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
                if (taskId != -1L) {
                    startSync(taskId)
                }
            }
            ACTION_START_SYNC_ALL -> {
                startSyncAll()
            }
            ACTION_CANCEL -> {
                cancelSync()
            }
        }

        return START_NOT_STICKY
    }

    private fun startSync(taskId: Long) {
        if (_isRunning.value) {
            // Already running, ignore
            return
        }

        syncJob = serviceScope.launch {
            try {
                val task = syncTaskDao.getTaskById(taskId) ?: run {
                    stopSelf()
                    return@launch
                }

                runSyncTask(task)
            } finally {
                _isRunning.value = false
                _currentTaskName.value = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun startSyncAll() {
        if (_isRunning.value) {
            return
        }

        syncJob = serviceScope.launch {
            try {
                val tasks = syncTaskDao.getAllTasks()
                if (tasks.isEmpty()) {
                    stopSelf()
                    return@launch
                }

                for (task in tasks) {
                    if (!_isRunning.value) break // Check if cancelled
                    runSyncTask(task)
                }
            } finally {
                _isRunning.value = false
                _currentTaskName.value = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private suspend fun runSyncTask(task: SyncTask) {
        _isRunning.value = true
        _currentTaskName.value = task.name

        // Start foreground with initial notification
        val initialNotification = notificationManager.createInitialNotification(task.name)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                SmbSyncApplication.SYNC_NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(SmbSyncApplication.SYNC_NOTIFICATION_ID, initialNotification)
        }

        // Collect progress updates
        val progressJob = serviceScope.launch {
            syncEngine.progress.collect { progress ->
                updateNotification(task.name, progress)
            }
        }

        try {
            // Execute sync
            val success = syncEngine.executeSync(task)

            // Show completion notification
            val finalProgress = syncEngine.progress.value
            val completionNotification = notificationManager.createCompletionNotification(
                taskName = task.name,
                success = success,
                filesProcessed = finalProgress.filesProcessed,
                error = finalProgress.error
            )
            NotificationManagerCompat.from(this).notify(
                SmbSyncApplication.SYNC_NOTIFICATION_ID + 1,
                completionNotification
            )
        } finally {
            progressJob.cancel()
        }
    }

    private fun updateNotification(taskName: String, progress: SyncProgress) {
        val notification = notificationManager.createProgressNotification(taskName, progress)
        NotificationManagerCompat.from(this).notify(
            SmbSyncApplication.SYNC_NOTIFICATION_ID,
            notification
        )
    }

    private fun cancelSync() {
        syncJob?.cancel()
        _isRunning.value = false
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        const val ACTION_START_SYNC = "com.smb.sync.ACTION_START_SYNC"
        const val ACTION_START_SYNC_ALL = "com.smb.sync.ACTION_START_SYNC_ALL"
        const val ACTION_CANCEL = "com.smb.sync.ACTION_CANCEL"
        const val EXTRA_TASK_ID = "task_id"

        /**
         * Start sync for a specific task.
         */
        fun startSync(context: Context, taskId: Long) {
            val intent = Intent(context, SyncForegroundService::class.java).apply {
                action = ACTION_START_SYNC
                putExtra(EXTRA_TASK_ID, taskId)
            }
            context.startForegroundService(intent)
        }

        /**
         * Start sync for all tasks.
         */
        fun startSyncAll(context: Context) {
            val intent = Intent(context, SyncForegroundService::class.java).apply {
                action = ACTION_START_SYNC_ALL
            }
            context.startForegroundService(intent)
        }

        /**
         * Cancel the current sync operation.
         */
        fun cancel(context: Context) {
            val intent = Intent(context, SyncForegroundService::class.java).apply {
                action = ACTION_CANCEL
            }
            context.startService(intent)
        }
    }
}
