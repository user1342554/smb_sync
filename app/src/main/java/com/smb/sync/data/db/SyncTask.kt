package com.smb.sync.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.smb.sync.data.remote.ProtocolPreference
import com.smb.sync.sync.SyncMode

/**
 * Represents a sync task configuration stored in the database.
 */
@Entity(tableName = "sync_tasks")
data class SyncTask(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    /**
     * User-friendly name for the task.
     */
    val name: String,

    /**
     * SAF document tree URI for the source folder on the phone.
     * This is a persistable URI that survives app restarts.
     */
    val sourceTreeUri: String,

    /**
     * Hostname or IP address of the SMB server.
     */
    val smbHost: String,

    /**
     * Name of the SMB share (e.g., "backup", "media").
     */
    val smbShare: String,

    /**
     * Path within the share (e.g., "/photos/2024").
     * Can be empty for root of share.
     */
    val smbPath: String,

    /**
     * The synchronization mode for this task.
     */
    val syncMode: SyncMode,

    /**
     * Reference to the credential set used for authentication.
     */
    val credentialId: String,

    /**
     * SMB protocol preference for this task.
     */
    val protocolPreference: ProtocolPreference = ProtocolPreference.AUTO
)
