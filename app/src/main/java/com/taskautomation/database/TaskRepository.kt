package com.taskautomation.database

import androidx.lifecycle.LiveData

/**
 * Repository providing a clean API for task data access.
 */
class TaskRepository(private val taskDao: TaskDao) {

    val pendingTasks: LiveData<List<TaskEntity>> = taskDao.getPendingTasks()
    val completedTasks: LiveData<List<TaskEntity>> = taskDao.getCompletedTasks()
    val expiredTasks: LiveData<List<TaskEntity>> = taskDao.getExpiredTasks()

    /**
     * Insert a task and return its auto-generated ID.
     */
    suspend fun insertTask(task: TaskEntity): Long {
        return taskDao.insertTask(task)
    }

    suspend fun updateTaskStatus(taskId: Int, status: String) {
        taskDao.updateTaskStatus(taskId, status)
    }

    suspend fun expireOverdueTasks(currentTime: Long) {
        taskDao.expireOverdueTasks(currentTime)
    }

    suspend fun hasPendingDuplicate(taskText: String, deadline: String?): Boolean {
        return taskDao.countPendingDuplicates(taskText, deadline) > 0
    }

    suspend fun deleteAllTasks() {
        taskDao.deleteAllTasks()
    }

    suspend fun deleteTask(taskId: Int) {
        taskDao.deleteTask(taskId)
    }

    suspend fun updateTask(taskId: Int, taskText: String, deadline: String?, deadlineTimestamp: Long?, urgency: String?) {
        taskDao.updateTask(taskId, taskText, deadline, deadlineTimestamp, urgency)
    }

    suspend fun getTaskById(taskId: Int): TaskEntity? {
        return taskDao.getTaskById(taskId)
    }
}
