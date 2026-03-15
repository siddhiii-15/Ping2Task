package com.taskautomation.nlp

import com.taskautomation.database.TaskDao
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Detects if a new task is a duplicate of an existing task.
 *
 * Uses word-overlap comparison (threshold >= 0.7) to check similarity
 * between task names. Also checks deadline proximity within a 24-hour window.
 *
 * Adapted to use the existing Room TaskDao from MergedTaskApp.
 */
class DuplicateDetector(private val taskDao: TaskDao) {

    companion object {
        private const val WORD_OVERLAP_THRESHOLD = 0.7f   // 70% word overlap
        private const val DEADLINE_WINDOW_MS = 24 * 60 * 60 * 1000L // 24 hours
    }

    /**
     * Check if a task with the given name and deadline already exists.
     *
     * @param newTaskName Name of the new task
     * @param newDeadline Deadline of the new task (null if none)
     * @return true if a similar task already exists
     */
    fun isDuplicate(newTaskName: String, newDeadline: Long?): Boolean {
        // Get all pending tasks from Room database (synchronous call, run on IO thread)
        val existingTasks = taskDao.getAllPendingTasksSync()

        // For each existing task, compute similarity
        for (existing in existingTasks) {
            val similarity = computeWordOverlap(newTaskName, existing.taskText)

            if (similarity >= WORD_OVERLAP_THRESHOLD) {
                // If both have deadlines, check if they're within 24 hours
                if (newDeadline != null && existing.deadlineTimestamp != null) {
                    if (abs(newDeadline - existing.deadlineTimestamp) <= DEADLINE_WINDOW_MS) {
                        return true // Duplicate: similar name AND similar deadline
                    }
                } else {
                    // If either has no deadline, name similarity alone is enough
                    return true
                }
            }
        }

        return false
    }

    /**
     * Compute word overlap ratio between two strings.
     *
     * @return Float between 0.0 and 1.0
     */
    internal fun computeWordOverlap(text1: String, text2: String): Float {
        val words1 = normalize(text1)
        val words2 = normalize(text2)

        if (words1.isEmpty() || words2.isEmpty()) return 0.0f

        val commonWords = words1.intersect(words2).size
        val maxWords = maxOf(words1.size, words2.size)

        return commonWords.toFloat() / maxWords.toFloat()
    }

    /**
     * Normalize text for comparison: lowercase, remove punctuation, split into word set.
     */
    private fun normalize(text: String): Set<String> {
        return text.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), "")
            .split("\\s+".toRegex())
            .filter { it.isNotBlank() && it.length > 1 }  // Skip single-char words
            .toSet()
    }
}
