package com.taskautomation.nlp

import java.util.Calendar
import java.util.Locale

/**
 * Lightweight natural language date/time parser. Pure Kotlin — no external libraries.
 * Parses temporal expressions from text into Unix timestamps (milliseconds).
 */
class DateTimeParser {

    companion object {
        private val WEEKDAY_NAMES = mapOf(
            "sunday" to Calendar.SUNDAY, "monday" to Calendar.MONDAY,
            "tuesday" to Calendar.TUESDAY, "wednesday" to Calendar.WEDNESDAY,
            "thursday" to Calendar.THURSDAY, "friday" to Calendar.FRIDAY,
            "saturday" to Calendar.SATURDAY
        )
        private val MONTH_NAMES = mapOf(
            "january" to Calendar.JANUARY, "jan" to Calendar.JANUARY,
            "february" to Calendar.FEBRUARY, "feb" to Calendar.FEBRUARY,
            "march" to Calendar.MARCH, "mar" to Calendar.MARCH,
            "april" to Calendar.APRIL, "apr" to Calendar.APRIL,
            "may" to Calendar.MAY,
            "june" to Calendar.JUNE, "jun" to Calendar.JUNE,
            "july" to Calendar.JULY, "jul" to Calendar.JULY,
            "august" to Calendar.AUGUST, "aug" to Calendar.AUGUST,
            "september" to Calendar.SEPTEMBER, "sep" to Calendar.SEPTEMBER, "sept" to Calendar.SEPTEMBER,
            "october" to Calendar.OCTOBER, "oct" to Calendar.OCTOBER,
            "november" to Calendar.NOVEMBER, "nov" to Calendar.NOVEMBER,
            "december" to Calendar.DECEMBER, "dec" to Calendar.DECEMBER
        )
    }

    fun parse(text: String): Long? {
        val lowerText = text.lowercase(Locale.US)
        return parseRelativeDay(lowerText)
            ?: parseWeekday(lowerText)
            ?: parseRelativeDuration(lowerText)
            ?: parseTimeOfDay(lowerText)
            ?: parseAbsoluteDate(lowerText)
    }

    private fun parseRelativeDay(text: String): Long? {
        val cal = Calendar.getInstance()
        return when {
            text.contains("tomorrow") -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                applyTimeOfDayQualifier(cal, text)
                cal.timeInMillis
            }
            text.contains("tonight") -> {
                cal.set(Calendar.HOUR_OF_DAY, 21); cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
                cal.timeInMillis
            }
            text.contains("today") -> {
                applyTimeOfDayQualifier(cal, text)
                cal.timeInMillis
            }
            else -> null
        }
    }

    private fun parseWeekday(text: String): Long? {
        val cal = Calendar.getInstance()
        val currentDayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        for ((name, dayConst) in WEEKDAY_NAMES) {
            if (text.contains(name)) {
                var daysAhead = dayConst - currentDayOfWeek
                if (daysAhead <= 0) daysAhead += 7
                cal.add(Calendar.DAY_OF_YEAR, daysAhead)
                applyTimeOfDayQualifier(cal, text)
                return cal.timeInMillis
            }
        }
        return null
    }

    private fun parseRelativeDuration(text: String): Long? {
        val cal = Calendar.getInstance()
        val pattern = Regex("""in\s+(\d+)\s+(hour|hr|day|minute|min|week)s?""")
        val match = pattern.find(text) ?: return null
        val amount = match.groupValues[1].toIntOrNull() ?: return null
        when (match.groupValues[2]) {
            "hour", "hr" -> cal.add(Calendar.HOUR_OF_DAY, amount)
            "day" -> cal.add(Calendar.DAY_OF_YEAR, amount)
            "minute", "min" -> cal.add(Calendar.MINUTE, amount)
            "week" -> cal.add(Calendar.WEEK_OF_YEAR, amount)
        }
        return cal.timeInMillis
    }

    private fun parseTimeOfDay(text: String): Long? {
        val cal = Calendar.getInstance()
        val pattern = Regex("""at\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?""", RegexOption.IGNORE_CASE)
        val match = pattern.find(text) ?: return null
        var hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: 0
        val amPm = match.groupValues[3].lowercase(Locale.US).replace(".", "")
        when {
            amPm == "pm" && hour < 12 -> hour += 12
            amPm == "am" && hour == 12 -> hour = 0
            amPm.isEmpty() && hour in 1..7 -> hour += 12
        }
        cal.set(Calendar.HOUR_OF_DAY, hour); cal.set(Calendar.MINUTE, minute)
        cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        if (cal.timeInMillis <= System.currentTimeMillis()) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    private fun parseAbsoluteDate(text: String): Long? {
        val cal = Calendar.getInstance()
        for ((name, monthConst) in MONTH_NAMES) {
            val pattern = Regex("""$name\s+(\d{1,2})(?:st|nd|rd|th)?""")
            val match = pattern.find(text) ?: continue
            val day = match.groupValues[1].toIntOrNull() ?: continue
            cal.set(Calendar.MONTH, monthConst); cal.set(Calendar.DAY_OF_MONTH, day)
            cal.set(Calendar.HOUR_OF_DAY, 23); cal.set(Calendar.MINUTE, 59)
            cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
            if (cal.timeInMillis < System.currentTimeMillis()) cal.add(Calendar.YEAR, 1)
            return cal.timeInMillis
        }
        return null
    }

    private fun applyTimeOfDayQualifier(cal: Calendar, text: String) {
        val timePattern = Regex("""at\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?""", RegexOption.IGNORE_CASE)
        val timeMatch = timePattern.find(text)
        if (timeMatch != null) {
            var hour = timeMatch.groupValues[1].toIntOrNull() ?: 23
            val minute = timeMatch.groupValues[2].toIntOrNull() ?: 0
            val amPm = timeMatch.groupValues[3].lowercase(Locale.US).replace(".", "")
            when {
                amPm == "pm" && hour < 12 -> hour += 12
                amPm == "am" && hour == 12 -> hour = 0
                amPm.isEmpty() && hour in 1..7 -> hour += 12
            }
            cal.set(Calendar.HOUR_OF_DAY, hour); cal.set(Calendar.MINUTE, minute)
        } else {
            when {
                text.contains("morning") -> { cal.set(Calendar.HOUR_OF_DAY, 9); cal.set(Calendar.MINUTE, 0) }
                text.contains("afternoon") -> { cal.set(Calendar.HOUR_OF_DAY, 14); cal.set(Calendar.MINUTE, 0) }
                text.contains("evening") -> { cal.set(Calendar.HOUR_OF_DAY, 18); cal.set(Calendar.MINUTE, 0) }
                text.contains("tonight") -> { cal.set(Calendar.HOUR_OF_DAY, 21); cal.set(Calendar.MINUTE, 0) }
                text.contains("eod") || text.contains("end of day") -> { cal.set(Calendar.HOUR_OF_DAY, 23); cal.set(Calendar.MINUTE, 59) }
                else -> { cal.set(Calendar.HOUR_OF_DAY, 23); cal.set(Calendar.MINUTE, 59) }
            }
        }
        cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
    }
}
