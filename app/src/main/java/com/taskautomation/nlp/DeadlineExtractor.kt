package com.taskautomation.nlp

/**
 * Extracts deadline text from natural language messages.
 *
 * Key design: Captures the FULL deadline phrase including any attached time
 * (e.g., "tomorrow at 3pm" instead of just "tomorrow"), so DeadlineResolver
 * can resolve both date and time in one pass.
 *
 * Pattern priority (checked in order):
 * 1. Combined date+time: "tomorrow at 5pm", "Friday at 3:30 pm"
 * 2. Preposition phrases: "by Friday at 3pm", "before tomorrow 5pm"
 * 3. Relative durations: "in 2 hours", "in 30 minutes"
 * 4. Named dates with time: "March 15 at 3pm"
 * 5. Day/date words alone: "tomorrow", "Monday", "today"
 * 6. Time expressions: "at 5pm", "5:30 am", "3pm"
 * 7. Contextual phrases: "this evening", "end of day"
 */
class DeadlineExtractor {

    // Time suffix that may appear after a date/day word
    // Matches: "at 5pm", "at 5:30 pm", "5pm", "5:30pm", "at 15:30"
    private val TIME_SUFFIX = """(?:\s+(?:at\s+)?(\d{1,2}(?::\d{2})?\s*(?:am|pm)))"""
    private val TIME_SUFFIX_24H = """(?:\s+(?:at\s+)?(\d{1,2}:\d{2}))"""

    private val deadlinePatterns = listOf(
        // ── 1. "before/by/until/due/till/deadline <full phrase including time>" ──
        Regex(
            """(?i)\b(before|by|until|due|till|deadline)\s+(.+?)(?:\.|,|!|$)"""
        ),

        // ── 2. Day/date words WITH attached time ──
        // "tomorrow at 5pm", "today at 3:30 pm", "tonight at 8pm"
        Regex(
            """(?i)\b((?:today|tonight|tomorrow)\s+(?:at\s+)?\d{1,2}(?::\d{2})?\s*(?:am|pm))"""
        ),
        // "Monday at 5pm", "Friday at 3:30 pm"
        Regex(
            """(?i)\b((?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)\s+(?:at\s+)?\d{1,2}(?::\d{2})?\s*(?:am|pm))"""
        ),
        // "next Monday at 5pm"
        Regex(
            """(?i)\b(next\s+(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)\s+(?:at\s+)?\d{1,2}(?::\d{2})?\s*(?:am|pm))"""
        ),

        // ── 3. Day/date words WITHOUT time (standalone) ──
        Regex("""(?i)\b(today|tonight|tomorrow)\b"""),
        Regex("""(?i)\b(next\s+(?:week|month|monday|tuesday|wednesday|thursday|friday|saturday|sunday))\b"""),
        Regex("""(?i)\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b"""),

        // ── 4. Relative durations ──
        Regex("""(?i)\b(in\s+\d+\s+(?:hour|minute|min|day|week|month)s?)\b"""),

        // ── 5. Named date with optional time ──
        // "March 15 at 3pm", "Mar 15 5:30pm", "March 15"
        Regex(
            """(?i)\b((?:\d{1,2}\s+)?(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember))\s*\d{0,2}(?:\s*,?\s*\d{4})?(?:\s+(?:at\s+)?\d{1,2}(?::\d{2})?\s*(?:am|pm))?)\b"""
        ),

        // ── 6. Numeric dates ──
        Regex("""(?i)\b(\d{1,2}[/\-]\d{1,2}(?:[/\-]\d{2,4})?)\b"""),
        Regex("""(?i)\b(\d{4}-\d{2}-\d{2})\b"""),

        // ── 7. Contextual phrases ──
        Regex("""(?i)\b(this\s+(?:evening|afternoon|morning|week|weekend))\b"""),
        Regex("""(?i)\b(end\s+of\s+(?:day|week|month))\b"""),

        // ── 8. "at <time>" standalone ──
        // "at 5pm", "at 5:30 am", "at 3:44 pm"
        Regex("""(?i)\b(?:at\s+)(\d{1,2}(?::\d{2})?\s*(?:am|pm))\b"""),

        // ── 9. Time standalone (no "at") ──
        // "5pm", "5:30 am", "11:30pm", "3 pm"
        Regex("""(?i)\b(\d{1,2}(?::\d{2})?\s*(?:am|pm))\b"""),

        // ── 10. 24-hour time ──
        Regex("""(?i)\b(\d{1,2}:\d{2})\b""")
    )

    fun extract(text: String): String? {
        for (pattern in deadlinePatterns) {
            val match = pattern.find(text)
            if (match != null) {
                val deadline = if (match.groupValues.size > 2 && match.groupValues[2].isNotBlank()) {
                    match.groupValues[2].trim()
                } else {
                    match.groupValues[1].trim()
                }
                return deadline.replaceFirstChar { it.uppercase() }
            }
        }
        return null
    }
}
