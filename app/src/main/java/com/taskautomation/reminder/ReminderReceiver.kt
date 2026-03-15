package com.taskautomation.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.taskautomation.database.TaskDatabase
import com.taskautomation.model.TaskStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives reminder alarms and "Mark Complete" actions from notification buttons.
 *
 * Two responsibilities:
 *  1. When an alarm fires (no action) → show a reminder notification
 *  2. When user taps "Mark Complete" on the notification → update Room DB
 */
class ReminderReceiver : BroadcastReceiver() {

    private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action

        if (action == "com.taskautomation.ACTION_MARK_COMPLETE") {
            // User tapped "Mark Complete" on the reminder notification
            val taskId = intent.getIntExtra("task_id", -1)
            if (taskId == -1) return

            // Cancel the displayed notification
            ReminderHelper.cancelNotification(context, taskId)

            // Mark task as completed directly in the Room database
            receiverScope.launch {
                val dao = TaskDatabase.getInstance(context).taskDao()
                dao.updateTaskStatus(taskId, TaskStatus.COMPLETED.name)
            }
            return
        }

        // Default: alarm fired → show a reminder notification
        val taskId = intent.getIntExtra("task_id", -1)
        if (taskId == -1) return
        val taskTitle = intent.getStringExtra("task_title") ?: "Reminder"
        val deadline = intent.getStringExtra("deadline") ?: ""

        val helper = ReminderHelper(context)
        helper.showNotification(taskId, taskTitle, deadline)
    }
}
