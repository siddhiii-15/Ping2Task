package com.taskautomation.notification

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.taskautomation.TaskAutoApp
import com.taskautomation.database.TaskDatabase
import com.taskautomation.database.TaskRepository
import com.taskautomation.manager.TaskManager
import com.taskautomation.reminder.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NotificationListener : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var taskManager: TaskManager

    override fun onCreate() {
        super.onCreate()
        val dao = TaskDatabase.getInstance(applicationContext).taskDao()
        val repository = TaskRepository(dao)
        val reminderScheduler = ReminderScheduler(applicationContext)
        val nlpEngine = (application as TaskAutoApp).nlpEngine
        taskManager = TaskManager(repository, reminderScheduler, nlpEngine)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        if (sbn.packageName == applicationContext.packageName) return
        if (!AppFilterPreferences.isPackageAllowed(applicationContext, sbn.packageName)) return

        val extras = sbn.notification.extras
        val title = extras.getString(android.app.Notification.EXTRA_TITLE)
        val text = extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString()
        if (title.isNullOrBlank() && text.isNullOrBlank()) return

        // Contact privacy filter
        if (ContactFilterPreferences.isContactBlocked(applicationContext, title, text)) return

        serviceScope.launch { taskManager.processNotification(title, text) }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) { /* no-op */ }
}
