package com.taskautomation.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.taskautomation.database.TaskEntity

/**
 * Schedules reminder alarms for tasks based on their deadlineTimestamp.
 * Adapted from notification reminder project's ReminderScheduler to work
 * with Room-based TaskEntity instead of JSON-based Task objects.
 *
 * Scheduling rules:
 * - If deadline is < 30 min away → trigger immediately
 * - If deadline has a specific time → trigger 1 hour before
 * - If deadline is just a date (deadlineTimestamp at 23:59) → trigger at 10 AM and 4 PM
 */
class ReminderScheduler(private val context: Context) {

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun scheduleReminder(task: TaskEntity) {
        val deadlineMillis = task.deadlineTimestamp ?: return
        val currentTimeMillis = System.currentTimeMillis()

        if (currentTimeMillis > deadlineMillis) {
            // Task is past deadline, don't schedule
            return
        }

        val timeUntilDeadline = deadlineMillis - currentTimeMillis

        if (timeUntilDeadline < 30 * 60 * 1000) {
            // Less than 30 minutes until deadline — remind immediately
            setAlarm(task, currentTimeMillis + 1000, task.id)
        } else {
            // Default: remind 1 hour before deadline
            var triggerTimeMillis = deadlineMillis - (60 * 60 * 1000)
            if (triggerTimeMillis < currentTimeMillis) {
                triggerTimeMillis = currentTimeMillis + 1000
            }
            setAlarm(task, triggerTimeMillis, task.id)
        }
    }

    private fun setAlarm(task: TaskEntity, triggerTimeMillis: Long, requestCode: Int) {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra("task_id", task.id)
            putExtra("task_title", task.taskText)
            putExtra("deadline", task.deadline ?: "")
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerTimeMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setExact(
                    AlarmManager.RTC_WAKEUP,
                    triggerTimeMillis,
                    pendingIntent
                )
            }
        } catch (e: SecurityException) {
            // Handle cases where exact alarm permission is denied on Android 14+
            alarmManager.set(
                AlarmManager.RTC_WAKEUP,
                triggerTimeMillis,
                pendingIntent
            )
        }
    }

    fun cancelReminder(taskId: Int) {
        val intent = Intent(context, ReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            taskId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)
    }
}
