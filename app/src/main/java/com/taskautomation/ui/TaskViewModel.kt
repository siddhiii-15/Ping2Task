package com.taskautomation.ui

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.viewModelScope
import com.taskautomation.database.TaskDatabase
import com.taskautomation.database.TaskEntity
import com.taskautomation.database.TaskRepository
import com.taskautomation.model.TaskStatus
import com.taskautomation.nlp.DeadlineResolver
import com.taskautomation.reminder.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class TaskViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: TaskRepository
    private val reminderScheduler: ReminderScheduler
    val pendingTasks: LiveData<List<TaskEntity>>
    val completedTasks: LiveData<List<TaskEntity>>
    val expiredTasks: LiveData<List<TaskEntity>>

    // Periodic handler to check for expired tasks every 30 seconds
    private val expiryHandler = Handler(Looper.getMainLooper())
    private val expiryRunnable = object : Runnable {
        override fun run() {
            checkExpiredTasks()
            expiryHandler.postDelayed(this, 30_000L) // check every 30 seconds
        }
    }

    init {
        val dao = TaskDatabase.getInstance(application).taskDao()
        repository = TaskRepository(dao)
        reminderScheduler = ReminderScheduler(application)
        pendingTasks = repository.pendingTasks
        completedTasks = repository.completedTasks
        expiredTasks = repository.expiredTasks

        // Start periodic expiry checks
        expiryHandler.postDelayed(expiryRunnable, 30_000L)
    }

    override fun onCleared() {
        super.onCleared()
        expiryHandler.removeCallbacks(expiryRunnable)
    }

    fun completeTask(taskId: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateTaskStatus(taskId, TaskStatus.COMPLETED.name)
            reminderScheduler.cancelReminder(taskId)
        }
    }

    /**
     * Moves a completed task back:
     * - If its deadline has passed → EXPIRED
     * - Otherwise → PENDING (and re-schedule reminder)
     */
    fun uncompleteTask(taskId: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val task = repository.getTaskById(taskId) ?: return@launch
            val now = System.currentTimeMillis()
            val newStatus = if (task.deadlineTimestamp != null && task.deadlineTimestamp < now) {
                TaskStatus.EXPIRED.name
            } else {
                TaskStatus.PENDING.name
            }
            repository.updateTaskStatus(taskId, newStatus)

            if (newStatus == TaskStatus.PENDING.name && task.deadlineTimestamp != null && task.deadlineTimestamp > now) {
                reminderScheduler.scheduleReminder(task)
            }
        }
    }

    fun checkExpiredTasks() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.expireOverdueTasks(System.currentTimeMillis())
        }
    }

    fun deleteAllTasks() {
        viewModelScope.launch(Dispatchers.IO) { repository.deleteAllTasks() }
    }

    fun deleteTask(taskId: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteTask(taskId)
            reminderScheduler.cancelReminder(taskId)
        }
    }

    fun updateTask(taskId: Int, taskText: String, deadline: String?, urgency: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val deadlineTimestamp = DeadlineResolver.resolve(deadline, now)
            repository.updateTask(taskId, taskText, deadline, deadlineTimestamp, urgency)

            reminderScheduler.cancelReminder(taskId)
            if (deadlineTimestamp != null) {
                val updatedTask = repository.getTaskById(taskId)
                if (updatedTask != null) {
                    reminderScheduler.scheduleReminder(updatedTask)
                }
            }
        }
    }

    fun insertManualTask(taskText: String, deadline: String?, urgency: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val deadlineTimestamp = DeadlineResolver.resolve(deadline, now)
            val task = TaskEntity(
                taskText = taskText,
                deadline = deadline,
                deadlineTimestamp = deadlineTimestamp,
                urgency = urgency,
                status = "PENDING",
                createdTime = now
            )

            val insertedId = repository.insertTask(task).toInt()

            if (deadlineTimestamp != null && insertedId > 0) {
                val taskWithRealId = task.copy(id = insertedId)
                reminderScheduler.scheduleReminder(taskWithRealId)
            }
        }
    }
}
