package com.taskautomation.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.taskautomation.R
import com.taskautomation.ui.MainActivity

/**
 * Creates and shows reminder notifications for tasks.
 * Adapted from notification reminder project's NotificationHelper.
 */
class ReminderHelper(private val context: Context) {

    companion object {
        const val CHANNEL_ID = "task_reminder_channel"

        fun cancelNotification(context: Context, notificationId: Int) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.cancel(notificationId)
        }
    }

    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Task Reminders"
            val descriptionText = "Channel for Task Reminder notifications"
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    fun showNotification(taskId: Int, title: String, deadline: String) {
        // Tap notification → open the app
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent: PendingIntent = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE
        )

        // "Mark Complete" action button
        val completeIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = "com.taskautomation.ACTION_MARK_COMPLETE"
            putExtra("task_id", taskId)
        }
        val completePendingIntent: PendingIntent = PendingIntent.getBroadcast(
            context, taskId, completeIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = if (deadline.isNotBlank()) "Deadline: $deadline" else "You have a pending task"

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_icon)
            .setContentTitle(title)
            .setContentText(contentText)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .addAction(R.drawable.ic_notification_icon, "Mark Complete", completePendingIntent)

        notificationManager.notify(taskId, builder.build())
    }
}
