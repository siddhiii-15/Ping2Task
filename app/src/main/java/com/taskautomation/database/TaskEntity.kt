package com.taskautomation.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room entity representing a task extracted from a notification.
 */
@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val taskText: String,
    val sourceName: String? = null,  // Sender / notification title (shown on separate line)
    val deadline: String?,
    val deadlineTimestamp: Long? = null,
    val urgency: String?,
    val status: String = "PENDING",
    val createdTime: Long = System.currentTimeMillis()
)
