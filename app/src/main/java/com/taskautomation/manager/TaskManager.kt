package com.taskautomation.manager

import android.util.Log
import com.taskautomation.database.TaskEntity
import com.taskautomation.database.TaskRepository
import com.taskautomation.nlp.DeadlineExtractor
import com.taskautomation.nlp.DeadlineResolver
import com.taskautomation.nlp.LocalNlpEngine
import com.taskautomation.reminder.ReminderScheduler
import java.util.Locale

class TaskManager(
    private val repository: TaskRepository,
    private val reminderScheduler: ReminderScheduler,
    private val nlpEngine: LocalNlpEngine
) {
    companion object {
        private const val TAG = "TaskManager"
        private const val MIN_CONFIDENCE = 0.4f
    }

    // Keep the existing DeadlineExtractor + DeadlineResolver (user's "perfect" chain)
    private val deadlineExtractor = DeadlineExtractor()

    suspend fun processNotification(title: String?, message: String?) {
        // Use message body for NLP; if blank, fall back to title
        val textForNlp = when {
            !message.isNullOrBlank() -> message
            !title.isNullOrBlank()   -> title
            else -> return
        }

        // ── New NLP engine: intent detection, task name, urgency, confidence ──
        val result = nlpEngine.processText(textForNlp)

        // Not a task or low confidence → skip
        if (!result.isTask || result.confidenceScore < MIN_CONFIDENCE) return

        // Already detected as duplicate by the new engine → skip
        if (result.isDuplicate) return

        val taskText = result.taskName.ifBlank { textForNlp }.capitalizeWords()

        // ── DEADLINE EXTRACTION (multi-source, best effort) ──
        // Try extracting deadline from the full notification text (title + message combined)
        val fullText = buildString {
            if (!title.isNullOrBlank()) append(title).append(" ")
            if (!message.isNullOrBlank()) append(message)
        }.trim()

        // Source 1: Extract from full text (title + message combined)
        var extractedDeadline = deadlineExtractor.extract(fullText)
        Log.d(TAG, "Deadline from full text: $extractedDeadline")

        // Source 2: If not found, try from message only
        if (extractedDeadline == null && !message.isNullOrBlank()) {
            extractedDeadline = deadlineExtractor.extract(message)
            Log.d(TAG, "Deadline from message: $extractedDeadline")
        }

        // Source 3: If still not found, try from title only
        if (extractedDeadline == null && !title.isNullOrBlank()) {
            extractedDeadline = deadlineExtractor.extract(title)
            Log.d(TAG, "Deadline from title: $extractedDeadline")
        }

        val normalizedDeadline = extractedDeadline?.capitalizeWords()

        // Also check duplicates via repo (the old way) as a safety net
        if (repository.hasPendingDuplicate(taskText, normalizedDeadline)) return

        // Store notification title as sender name (separate from task text)
        val sourceName = if (!title.isNullOrBlank() && !message.isNullOrBlank()) {
            title.trim()   // title is the sender when message body exists
        } else {
            null           // no separate sender if we used title as the task text
        }

        val now = System.currentTimeMillis()

        // ── DEADLINE RESOLUTION (multi-source, best effort) ──
        // Source 1: Resolve from extracted deadline string
        var deadlineTimestamp = DeadlineResolver.resolve(extractedDeadline, now)
        Log.d(TAG, "Timestamp from DeadlineResolver: $deadlineTimestamp")

        // Source 2: If resolver fails, use NLP engine's internal DateTimeParser result
        if (deadlineTimestamp == null && result.deadline != null) {
            deadlineTimestamp = result.deadline
            // Also set the deadline display string from the original text
            if (extractedDeadline == null) {
                extractedDeadline = textForNlp  // Use the original text as the deadline string
            }
            Log.d(TAG, "Timestamp from NLP engine: $deadlineTimestamp")
        }

        val finalDeadline = normalizedDeadline ?: extractedDeadline?.capitalizeWords()

        val entity = TaskEntity(
            taskText = taskText,
            sourceName = sourceName,
            deadline = finalDeadline,
            deadlineTimestamp = deadlineTimestamp,
            urgency = result.urgency.replaceFirstChar {
                if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
            },
            status = "PENDING",
            createdTime = now
        )

        Log.d(TAG, "Creating task: $taskText | deadline=$finalDeadline | timestamp=$deadlineTimestamp")

        // Insert and get the real auto-generated ID from Room
        val insertedId = repository.insertTask(entity).toInt()

        // Schedule a reminder alarm if the task has a deadline
        if (deadlineTimestamp != null && insertedId > 0) {
            // Create entity with the real ID for scheduling
            val taskWithRealId = entity.copy(id = insertedId)
            reminderScheduler.scheduleReminder(taskWithRealId)
            Log.d(TAG, "Reminder scheduled for task #$insertedId at $deadlineTimestamp")
        }
    }

    private fun String.capitalizeWords(): String {
        return split(" ").joinToString(" ") { word ->
            word.replaceFirstChar {
                if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
            }
        }
    }
}
