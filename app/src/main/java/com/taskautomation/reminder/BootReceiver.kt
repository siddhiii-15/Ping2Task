package com.taskautomation.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.taskautomation.database.TaskDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Reschedules all pending task reminders after device reboot.
 * Registered with BOOT_COMPLETED intent-filter in AndroidManifest.xml.
 */
class BootReceiver : BroadcastReceiver() {

    private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        receiverScope.launch {
            val dao = TaskDatabase.getInstance(context).taskDao()
            val pendingTasks = dao.getPendingTasksWithDeadline()
            val scheduler = ReminderScheduler(context)
            pendingTasks.forEach { task ->
                scheduler.scheduleReminder(task)
            }
        }
    }
}
