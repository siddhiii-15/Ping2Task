package com.taskautomation.database

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/**
 * Data Access Object for task operations.
 */
@Dao
interface TaskDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: TaskEntity): Long  // Returns auto-generated row ID

    @Query("SELECT * FROM tasks WHERE status = 'PENDING' ORDER BY createdTime DESC")
    fun getPendingTasks(): LiveData<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE status = 'COMPLETED' ORDER BY createdTime DESC")
    fun getCompletedTasks(): LiveData<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE status = 'EXPIRED' ORDER BY createdTime DESC")
    fun getExpiredTasks(): LiveData<List<TaskEntity>>

    @Query("UPDATE tasks SET status = :status WHERE id = :taskId")
    suspend fun updateTaskStatus(taskId: Int, status: String)

    @Query("SELECT * FROM tasks WHERE status = 'PENDING' AND deadlineTimestamp IS NOT NULL")
    suspend fun getPendingTasksWithDeadline(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE status = 'PENDING'")
    fun getAllPendingTasksSync(): List<TaskEntity>

    @Query("UPDATE tasks SET status = 'EXPIRED' WHERE status = 'PENDING' AND deadlineTimestamp IS NOT NULL AND deadlineTimestamp < :currentTime")
    suspend fun expireOverdueTasks(currentTime: Long)

    @Query("SELECT COUNT(*) FROM tasks WHERE status = 'PENDING' AND LOWER(taskText) = LOWER(:taskText) AND COALESCE(deadline, '') = COALESCE(:deadline, '')")
    suspend fun countPendingDuplicates(taskText: String, deadline: String?): Int

    @Query("DELETE FROM tasks")
    suspend fun deleteAllTasks()

    @Query("DELETE FROM tasks WHERE id = :taskId")
    suspend fun deleteTask(taskId: Int)

    @Query("UPDATE tasks SET taskText = :taskText, deadline = :deadline, deadlineTimestamp = :deadlineTimestamp, urgency = :urgency WHERE id = :taskId")
    suspend fun updateTask(taskId: Int, taskText: String, deadline: String?, deadlineTimestamp: Long?, urgency: String?)

    @Query("SELECT * FROM tasks WHERE id = :taskId")
    suspend fun getTaskById(taskId: Int): TaskEntity?
}
