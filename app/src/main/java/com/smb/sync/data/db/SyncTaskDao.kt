package com.smb.sync.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for SyncTask entities.
 */
@Dao
interface SyncTaskDao {

    /**
     * Get all tasks as a Flow for reactive UI updates.
     */
    @Query("SELECT * FROM sync_tasks ORDER BY name ASC")
    fun getAllTasksFlow(): Flow<List<SyncTask>>

    /**
     * Get all tasks (suspend function for one-time reads).
     */
    @Query("SELECT * FROM sync_tasks ORDER BY name ASC")
    suspend fun getAllTasks(): List<SyncTask>

    /**
     * Get a single task by ID.
     */
    @Query("SELECT * FROM sync_tasks WHERE id = :taskId")
    suspend fun getTaskById(taskId: Long): SyncTask?

    /**
     * Get a single task by ID as a Flow.
     */
    @Query("SELECT * FROM sync_tasks WHERE id = :taskId")
    fun getTaskByIdFlow(taskId: Long): Flow<SyncTask?>

    /**
     * Insert a new task, returning the generated ID.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(task: SyncTask): Long

    /**
     * Update an existing task.
     */
    @Update
    suspend fun update(task: SyncTask)

    /**
     * Delete a task.
     */
    @Delete
    suspend fun delete(task: SyncTask)

    /**
     * Delete a task by ID.
     */
    @Query("DELETE FROM sync_tasks WHERE id = :taskId")
    suspend fun deleteById(taskId: Long)

    /**
     * Get count of tasks using a specific credential.
     */
    @Query("SELECT COUNT(*) FROM sync_tasks WHERE credentialId = :credentialId")
    suspend fun countTasksUsingCredential(credentialId: String): Int
}
