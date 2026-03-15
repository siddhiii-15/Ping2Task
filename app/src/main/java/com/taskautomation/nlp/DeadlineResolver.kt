package com.taskautomation.nlp

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.regex.Pattern

/**
 * Resolves human-readable deadline text into a millisecond timestamp.
 *
 * Supports:
 * - Time only:      "3:44 am", "3:44 PM", "15:44", "3pm", "3 pm", "11:30pm"
 * - Relative words:  "today", "tonight", "tomorrow", "next week", day names
 * - Relative amounts: "in 2 hours", "in 3 days"
 * - Date only:       "March 15", "Mar 15", "3/15", "15/3/2026", "2026-03-15"
 * - Combined:        "tomorrow 3pm", "March 15 at 3:44 am", "tomorrow at 11:30 am"
 * - End-of phrases:  "end of day", "end of week", "end of month"
 */
object DeadlineResolver {

    // ─── Time patterns ──────────────────────────────────────────────
    // Matches: "3:44 am", "3:44PM", "3 pm", "15:44", "3:44"
    private val TIME_12H = Pattern.compile(
        "(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)", Pattern.CASE_INSENSITIVE
    )
    private val TIME_24H = Pattern.compile(
        "(\\d{1,2}):(\\d{2})(?!\\s*(?:am|pm))", Pattern.CASE_INSENSITIVE
    )

    // ─── Date patterns ──────────────────────────────────────────────
    // "March 15", "Mar 15", "15 March", "15 Mar"
    private val DATE_MONTH_NAME = Pattern.compile(
        "(?:(\\d{1,2})\\s+)?(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\\s*(\\d{1,2})?(?:\\s*,?\\s*(\\d{4}))?",
        Pattern.CASE_INSENSITIVE
    )

    // "3/15", "3-15", "03/15/2026", "15/03/2026"
    private val DATE_NUMERIC = Pattern.compile(
        "(\\d{1,2})[/\\-](\\d{1,2})(?:[/\\-](\\d{2,4}))?"
    )

    // "2026-03-15" (ISO format)
    private val DATE_ISO = Pattern.compile(
        "(\\d{4})-(\\d{2})-(\\d{2})"
    )

    private val MONTH_MAP = mapOf(
        "jan" to 0, "january" to 0, "feb" to 1, "february" to 1,
        "mar" to 2, "march" to 2, "apr" to 3, "april" to 3,
        "may" to 4, "jun" to 5, "june" to 5, "jul" to 6, "july" to 6,
        "aug" to 7, "august" to 7, "sep" to 8, "september" to 8,
        "oct" to 9, "october" to 9, "nov" to 10, "november" to 10,
        "dec" to 11, "december" to 11
    )

    fun resolve(deadlineText: String?, referenceTime: Long): Long? {
        if (deadlineText.isNullOrBlank()) return null
        val lower = deadlineText.lowercase().trim()
        val cal = Calendar.getInstance().apply { timeInMillis = referenceTime }

        // ── 1. Try word-based relative deadlines ────────────────────
        val wordResult = resolveWordBased(lower, cal, referenceTime)
        if (wordResult != null) return wordResult

        // ── 2. Try "Month Day" or "Day Month" named dates ──────────
        val monthNameResult = resolveMonthName(lower, cal)
        if (monthNameResult != null) return monthNameResult

        // ── 3. Try ISO date format "2026-03-15" ────────────────────
        val isoResult = resolveISODate(lower, cal)
        if (isoResult != null) return isoResult

        // ── 4. Try numeric date "3/15" or "3-15" ───────────────────
        val numericResult = resolveNumericDate(lower, cal)
        if (numericResult != null) return numericResult

        // ── 5. Try time-only: "3:44 am", "15:44", "3pm" ──────────
        val timeResult = resolveTimeOnly(lower, cal)
        if (timeResult != null) return timeResult

        return null
    }

    // ─────────────────────────────────────────────────────────────────
    // WORD-BASED: today, tomorrow, tonight, day names, next X, in X, end of X
    // ─────────────────────────────────────────────────────────────────
    private fun resolveWordBased(lower: String, cal: Calendar, refTime: Long): Long? {
        // Strip "at <time>" suffix and capture the time part
        val atTimeMatch = Regex("(.+?)\\s+(?:at\\s+)?(\\d{1,2}(?::\\d{2})?\\s*(?:am|pm))\\s*$", RegexOption.IGNORE_CASE).find(lower)
        val basePart = atTimeMatch?.groupValues?.get(1)?.trim() ?: lower
        val timePart = atTimeMatch?.groupValues?.get(2)?.trim()

        val result = Calendar.getInstance().apply { timeInMillis = refTime }

        val matched = when {
            basePart == "today" || basePart == "tonight" -> {
                // already today
                true
            }
            basePart == "tomorrow" -> {
                result.add(Calendar.DAY_OF_YEAR, 1)
                true
            }
            basePart.startsWith("next ") -> {
                val part = basePart.removePrefix("next ").trim()
                val days = dayNameToOffset(part, result)
                if (days != null) {
                    result.add(Calendar.DAY_OF_YEAR, days)
                    true
                } else when (part) {
                    "week" -> { result.add(Calendar.WEEK_OF_YEAR, 1); true }
                    "month" -> { result.add(Calendar.MONTH, 1); true }
                    else -> false
                }
            }
            isDayName(basePart) -> {
                val days = dayNameToOffset(basePart, result) ?: return null
                result.add(Calendar.DAY_OF_YEAR, days)
                true
            }
            basePart.startsWith("in ") -> {
                val match = Regex("in\\s+(\\d+)\\s+(hour|minute|min|day|week|month)s?").find(basePart) ?: return null
                val amount = match.groupValues[1].toInt()
                when (match.groupValues[2]) {
                    "hour" -> result.add(Calendar.HOUR_OF_DAY, amount)
                    "minute", "min" -> result.add(Calendar.MINUTE, amount)
                    "day" -> result.add(Calendar.DAY_OF_YEAR, amount)
                    "week" -> result.add(Calendar.WEEK_OF_YEAR, amount)
                    "month" -> result.add(Calendar.MONTH, amount)
                }
                return result.timeInMillis
            }
            basePart.startsWith("end of ") -> {
                when (basePart.removePrefix("end of ").trim()) {
                    "day" -> { result.set(Calendar.HOUR_OF_DAY, 23); result.set(Calendar.MINUTE, 59) }
                    "week" -> { result.set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY); result.add(Calendar.WEEK_OF_YEAR, 1); result.set(Calendar.HOUR_OF_DAY, 23); result.set(Calendar.MINUTE, 59) }
                    "month" -> { result.set(Calendar.DAY_OF_MONTH, result.getActualMaximum(Calendar.DAY_OF_MONTH)); result.set(Calendar.HOUR_OF_DAY, 23); result.set(Calendar.MINUTE, 59) }
                    else -> return null
                }
                return result.timeInMillis
            }
            basePart.contains("this evening") || basePart.contains("this afternoon") -> {
                result.set(Calendar.HOUR_OF_DAY, 18); result.set(Calendar.MINUTE, 0)
                return result.timeInMillis
            }
            basePart.contains("this morning") -> {
                result.set(Calendar.HOUR_OF_DAY, 9); result.set(Calendar.MINUTE, 0)
                return result.timeInMillis
            }
            else -> false
        }

        if (!matched) return null

        // Apply the time part if present (e.g., "tomorrow 3pm" or "tomorrow at 3:44 am")
        if (timePart != null) {
            applyTimeToCal(timePart, result)
        } else {
            // Default: end of day
            result.set(Calendar.HOUR_OF_DAY, 23)
            result.set(Calendar.MINUTE, 59)
        }
        result.set(Calendar.SECOND, 0)
        result.set(Calendar.MILLISECOND, 0)
        return result.timeInMillis
    }

    // ─────────────────────────────────────────────────────────────────
    // MONTH NAME: "March 15", "Mar 15", "15 March", with optional time
    // ─────────────────────────────────────────────────────────────────
    private fun resolveMonthName(lower: String, cal: Calendar): Long? {
        // First check for time suffix
        val withTime = Regex("(.+?)\\s+(?:at\\s+)?(\\d{1,2}(?::\\d{2})?\\s*(?:am|pm))\\s*$", RegexOption.IGNORE_CASE).find(lower)
        val datePart = withTime?.groupValues?.get(1)?.trim() ?: lower
        val timePart = withTime?.groupValues?.get(2)?.trim()

        val m = DATE_MONTH_NAME.matcher(datePart)
        if (!m.find()) return null

        val dayBefore = m.group(1)  // day before month name (e.g., "15 March")
        val monthStr = m.group(2)?.lowercase() ?: return null
        val dayAfter = m.group(3)   // day after month name (e.g., "March 15")
        val yearStr = m.group(4)

        val month = MONTH_MAP[monthStr] ?: return null
        val day = (dayAfter ?: dayBefore)?.toIntOrNull() ?: return null

        val result = Calendar.getInstance().apply { timeInMillis = cal.timeInMillis }
        if (yearStr != null) {
            result.set(Calendar.YEAR, yearStr.toInt())
        }
        result.set(Calendar.MONTH, month)
        result.set(Calendar.DAY_OF_MONTH, day)

        if (timePart != null) {
            applyTimeToCal(timePart, result)
        } else {
            result.set(Calendar.HOUR_OF_DAY, 23)
            result.set(Calendar.MINUTE, 59)
        }
        result.set(Calendar.SECOND, 0)
        result.set(Calendar.MILLISECOND, 0)

        return result.timeInMillis
    }

    // ─────────────────────────────────────────────────────────────────
    // ISO DATE: "2026-03-15"
    // ─────────────────────────────────────────────────────────────────
    private fun resolveISODate(lower: String, cal: Calendar): Long? {
        val m = DATE_ISO.matcher(lower)
        if (!m.find()) return null

        val year = m.group(1)?.toIntOrNull() ?: return null
        val month = (m.group(2)?.toIntOrNull() ?: return null) - 1  // Calendar months are 0-indexed
        val day = m.group(3)?.toIntOrNull() ?: return null

        val result = Calendar.getInstance().apply { timeInMillis = cal.timeInMillis }
        result.set(Calendar.YEAR, year)
        result.set(Calendar.MONTH, month)
        result.set(Calendar.DAY_OF_MONTH, day)
        result.set(Calendar.HOUR_OF_DAY, 23)
        result.set(Calendar.MINUTE, 59)
        result.set(Calendar.SECOND, 0)
        result.set(Calendar.MILLISECOND, 0)
        return result.timeInMillis
    }

    // ─────────────────────────────────────────────────────────────────
    // NUMERIC DATE: "3/15", "03/15/2026", "3-15"
    // ─────────────────────────────────────────────────────────────────
    private fun resolveNumericDate(lower: String, cal: Calendar): Long? {
        val m = DATE_NUMERIC.matcher(lower)
        if (!m.find()) return null

        val part1 = m.group(1)?.toIntOrNull() ?: return null
        val part2 = m.group(2)?.toIntOrNull() ?: return null
        val part3 = m.group(3)?.toIntOrNull()

        // Assume MM/DD format (US standard)
        val month = part1 - 1  // Calendar months are 0-indexed
        val day = part2

        val result = Calendar.getInstance().apply { timeInMillis = cal.timeInMillis }
        if (part3 != null) {
            val year = if (part3 < 100) part3 + 2000 else part3
            result.set(Calendar.YEAR, year)
        }
        result.set(Calendar.MONTH, month)
        result.set(Calendar.DAY_OF_MONTH, day)
        result.set(Calendar.HOUR_OF_DAY, 23)
        result.set(Calendar.MINUTE, 59)
        result.set(Calendar.SECOND, 0)
        result.set(Calendar.MILLISECOND, 0)
        return result.timeInMillis
    }

    // ─────────────────────────────────────────────────────────────────
    // TIME ONLY: "3:44 am", "3:44 PM", "15:44", "3pm", "3 pm", "11:30pm"
    // Sets to that time TODAY; if already past, sets to TOMORROW.
    // ─────────────────────────────────────────────────────────────────
    private fun resolveTimeOnly(lower: String, cal: Calendar): Long? {
        val result = Calendar.getInstance().apply { timeInMillis = cal.timeInMillis }

        val m12 = TIME_12H.matcher(lower)
        if (m12.find()) {
            var hour = m12.group(1)?.toIntOrNull() ?: return null
            val minute = m12.group(2)?.toIntOrNull() ?: 0
            val amPm = m12.group(3)?.lowercase() ?: return null

            // Convert 12-hour to 24-hour
            if (amPm == "am" && hour == 12) hour = 0
            else if (amPm == "pm" && hour != 12) hour += 12

            result.set(Calendar.HOUR_OF_DAY, hour)
            result.set(Calendar.MINUTE, minute)
            result.set(Calendar.SECOND, 0)
            result.set(Calendar.MILLISECOND, 0)

            // If this time has already passed today, set to tomorrow
            if (result.timeInMillis <= cal.timeInMillis) {
                result.add(Calendar.DAY_OF_YEAR, 1)
            }
            return result.timeInMillis
        }

        val m24 = TIME_24H.matcher(lower)
        if (m24.find()) {
            val hour = m24.group(1)?.toIntOrNull() ?: return null
            val minute = m24.group(2)?.toIntOrNull() ?: 0

            if (hour > 23 || minute > 59) return null

            result.set(Calendar.HOUR_OF_DAY, hour)
            result.set(Calendar.MINUTE, minute)
            result.set(Calendar.SECOND, 0)
            result.set(Calendar.MILLISECOND, 0)

            // If this time has already passed today, set to tomorrow
            if (result.timeInMillis <= cal.timeInMillis) {
                result.add(Calendar.DAY_OF_YEAR, 1)
            }
            return result.timeInMillis
        }

        return null
    }

    // ─────────────────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────────────────

    /**
     * Applies a time string like "3:44 am" or "3pm" to a Calendar.
     */
    private fun applyTimeToCal(timeStr: String, cal: Calendar) {
        val m = TIME_12H.matcher(timeStr.lowercase())
        if (m.find()) {
            var hour = m.group(1)?.toIntOrNull() ?: return
            val minute = m.group(2)?.toIntOrNull() ?: 0
            val amPm = m.group(3)?.lowercase() ?: return

            if (amPm == "am" && hour == 12) hour = 0
            else if (amPm == "pm" && hour != 12) hour += 12

            cal.set(Calendar.HOUR_OF_DAY, hour)
            cal.set(Calendar.MINUTE, minute)
        }
    }

    private fun isDayName(s: String): Boolean =
        s in listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")

    private fun dayNameToOffset(name: String, cal: Calendar): Int? {
        val target = when (name) {
            "monday" -> Calendar.MONDAY; "tuesday" -> Calendar.TUESDAY
            "wednesday" -> Calendar.WEDNESDAY; "thursday" -> Calendar.THURSDAY
            "friday" -> Calendar.FRIDAY; "saturday" -> Calendar.SATURDAY
            "sunday" -> Calendar.SUNDAY; else -> return null
        }
        val today = cal.get(Calendar.DAY_OF_WEEK)
        val diff = (target - today + 7) % 7
        return if (diff == 0) 7 else diff
    }
}
