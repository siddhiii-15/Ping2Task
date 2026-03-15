package com.taskautomation.nlp

import java.util.Locale

/**
 * Enhanced keyword-based NLP engine used as fallback when ONNX models
 * are not available. Provides the same pipeline as the transformer
 * approach but using rule-based heuristics.
 *
 * This is automatically used by LocalNlpEngine when models are absent.
 */
class FallbackNlpEngine {

    companion object {
        // Action verbs that indicate a task
        private val ACTION_VERBS = setOf(
            "submit", "send", "call", "email", "buy", "pick", "finish",
            "complete", "review", "check", "fix", "update", "prepare",
            "schedule", "book", "pay", "clean", "write", "create",
            "make", "do", "get", "take", "bring", "return", "cancel",
            "confirm", "attend", "visit", "meet", "deliver", "organize",
            "arrange", "plan", "remind", "follow", "upload", "download",
            "install", "setup", "set", "order", "reserve", "register",
            "apply", "renew", "repair", "contact", "notify", "inform"
        )

        // Task indicator phrases
        private val TASK_INDICATORS = setOf(
            "don't forget", "dont forget", "remember to", "remind me",
            "need to", "have to", "must", "should", "please",
            "make sure", "be sure", "ensure", "can you", "could you",
            "would you", "will you", "you need", "you should",
            "deadline", "due", "before", "by", "asap", "urgent",
            "important", "priority", "todo", "to-do", "task"
        )

        // Event / meeting words
        private val EVENT_WORDS = setOf(
            "meeting", "appointment", "session", "call", "interview",
            "presentation", "conference", "seminar", "workshop",
            "class", "lecture", "exam", "test", "demo", "standup",
            "sync", "catchup", "catch-up", "huddle", "review"
        )

        // Noise indicators (messages that are NOT tasks)
        private val NOISE_INDICATORS = setOf(
            "haha", "lol", "lmao", "rofl", "😂", "🤣", "hehe",
            "good morning", "good night", "good evening", "good afternoon",
            "hello", "hi there", "hey there", "what's up", "sup",
            "thanks", "thank you", "thx", "ty",
            "ok", "okay", "sure", "sounds good", "cool", "nice", "great",
            "yes", "no", "yeah", "nah", "yep", "nope",
            "👍", "👎", "❤️", "😊", "😢",
            "shared a photo", "shared a video", "shared a link",
            "shared a document", "shared a file", "shared a story",
            "sent a photo", "sent a video", "sent an attachment",
            "missed call", "voice message", "sticker",
            "is typing", "online", "last seen"
        )

        // Past tense / completion markers — these indicate something is DONE, not a task
        private val COMPLETION_INDICATORS = setOf(
            "is completed", "is done", "is finished", "has been completed",
            "has been done", "was completed", "was done", "was finished",
            "already done", "already completed", "already finished",
            "have done", "have completed", "have finished",
            "got done", "got completed", "got finished",
            "just completed", "just finished", "just done",
            "completed the", "finished the", "done with",
            "successfully completed", "well done", "good job",
            "you have done good", "you did good", "you did great",
            "great job", "nice job", "good work", "nice work",
            "task completed", "task done", "task finished"
        )

        // Question starters — questions are NOT tasks
        private val QUESTION_STARTERS = setOf(
            "is there", "are there", "is it", "was there", "were there",
            "do we", "do you", "do i", "does", "did",
            "have we", "have you", "has", "had",
            "what is", "what's", "what are", "what was", "what were",
            "when is", "when's", "when are", "when was",
            "where is", "where's", "where are", "where was",
            "who is", "who's", "who are", "who was",
            "why is", "why are", "why was", "why did",
            "how is", "how are", "how was", "how do", "how did",
            "will there", "would there", "could there",
            "shall we", "should we", "can we", "could we",
            "is the", "are the", "was the", "were the",
            "any update", "any news", "status of", "update on"
        )

        // High urgency keywords
        private val HIGH_URGENCY_KEYWORDS = setOf(
            "urgent", "asap", "immediately", "right now", "emergency",
            "critical", "important", "deadline", "by today",
            "before eod", "end of day", "eod", "right away",
            "as soon as possible", "hurry", "rush", "priority"
        )

        // Temporal patterns to strip from task names
        private val TEMPORAL_PATTERNS = listOf(
            Regex("""(?i)\b(by|before|until|till|on|at|after)\s+(tomorrow|today|tonight|monday|tuesday|wednesday|thursday|friday|saturday|sunday)"""),
            Regex("""(?i)\b(by|before|until|till|on)\s+(next\s+)?(monday|tuesday|wednesday|thursday|friday|saturday|sunday)"""),
            Regex("""(?i)\b(tomorrow|today|tonight)\s*(morning|afternoon|evening|night)?"""),
            Regex("""(?i)\bat\s+\d{1,2}(:\d{2})?\s*(am|pm|a\.m\.|p\.m\.)?"""),
            Regex("""(?i)\b(in\s+\d+\s+(hour|hr|day|minute|min|week)s?)"""),
            Regex("""(?i)\b(before|by)\s+eod"""),
            Regex("""(?i)\b(before|by)\s+end\s+of\s+day"""),
            Regex("""(?i)\b(by|before)\s+(january|february|march|april|may|june|july|august|september|october|november|december|jan|feb|mar|apr|jun|jul|aug|sep|sept|oct|nov|dec)\s+\d{1,2}(st|nd|rd|th)?"""),
            Regex("""(?i)\b(january|february|march|april|may|june|july|august|september|october|november|december|jan|feb|mar|apr|jun|jul|aug|sep|sept|oct|nov|dec)\s+\d{1,2}(st|nd|rd|th)?"""),
            Regex("""(?i)\basap\b"""),
            Regex("""(?i)\burgent(ly)?\b""")
        )
    }

    private val dateTimeParser = DateTimeParser()

    /**
     * Detect intent: is this text a task?
     * Returns (isTask, confidence)
     */
    fun detectIntent(text: String): Pair<Boolean, Float> {
        val lowerText = text.lowercase(Locale.US)
        val words = lowerText.split(Regex("\\s+")).filter { it.isNotBlank() }
        val score = computeIntentScore(lowerText, words)
        return Pair(score >= 0.4f, score)
    }

    /**
     * Extract task name using keyword-based heuristics.
     */
    fun extractTaskName(text: String): String {
        var cleaned = text.trim()

        // Remove leading filler phrases
        val fillerPhrases = listOf(
            "remind me to", "don't forget to", "dont forget to",
            "remember to", "need to", "have to", "you need to",
            "you should", "please", "can you", "could you",
            "would you", "will you", "make sure to", "be sure to",
            "ensure that", "ensure you", "kindly"
        )
        for (phrase in fillerPhrases) {
            val regex = Regex("(?i)^\\s*$phrase\\s+", RegexOption.IGNORE_CASE)
            cleaned = cleaned.replace(regex, "")
        }

        // Remove temporal expressions
        for (pattern in TEMPORAL_PATTERNS) {
            cleaned = pattern.replace(cleaned, "")
        }

        // Remove trailing punctuation and whitespace
        cleaned = cleaned.trim()
            .replace(Regex("[?!.]+$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

        // Capitalize first letter
        if (cleaned.isNotEmpty()) {
            cleaned = cleaned[0].uppercaseChar() + cleaned.substring(1)
        }

        return cleaned
    }

    /**
     * Detect urgency level.
     */
    fun detectUrgency(text: String): String {
        val lowerText = text.lowercase(Locale.US)
        for (keyword in HIGH_URGENCY_KEYWORDS) {
            if (lowerText.contains(keyword)) return "HIGH"
        }
        if (lowerText.contains("by ") || lowerText.contains("before ")) return "HIGH"
        return "MEDIUM"
    }

    /**
     * Compute confidence score based on multiple signals.
     */
    fun computeConfidence(text: String, taskName: String, deadline: Long?, urgency: String): Float {
        val lowerText = text.lowercase(Locale.US)
        val words = lowerText.split(Regex("\\s+")).filter { it.isNotBlank() }
        var score = 0.0f

        // Signal 1: Has action verb
        if (words.any { it.replace(Regex("[^a-z]"), "") in ACTION_VERBS }) score += 0.25f

        // Signal 2: Has task indicator phrase
        if (TASK_INDICATORS.any { lowerText.contains(it) }) score += 0.25f

        // Signal 3: Has parseable deadline
        if (deadline != null) score += 0.2f

        // Signal 4: Has urgency keywords
        if (urgency == "HIGH") score += 0.15f

        // Signal 5: Sentence length and structure
        if (words.size in 4..20) score += 0.1f

        // Signal 6: Task name is substantive
        if (taskName.split(" ").size >= 2) score += 0.1f

        // Signal 7: Imperative structure
        if (words.isNotEmpty()) {
            val first = words[0].replace(Regex("[^a-z]"), "")
            if (first in ACTION_VERBS) score += 0.1f
        }

        // Signal 8: Has event words
        if (words.any { it.replace(Regex("[^a-z]"), "") in EVENT_WORDS }) score += 0.15f

        // Noise penalty
        if (NOISE_INDICATORS.any { lowerText.contains(it) }) score -= 0.5f

        // Question penalty (strong)
        if (isQuestion(lowerText)) score -= 0.6f

        // Past-tense / completion penalty (strong)
        if (COMPLETION_INDICATORS.any { lowerText.contains(it) }) score -= 0.6f

        // Very short text penalty
        if (words.size <= 2) score -= 0.3f

        return score.coerceIn(0.0f, 1.0f)
    }

    // --- Private ---

    private fun computeIntentScore(lowerText: String, words: List<String>): Float {
        var score = 0.0f

        // ── STRONG NEGATIVES (applied first) ──

        // Question detection (strong negative — questions are not tasks)
        if (isQuestion(lowerText)) score -= 0.6f

        // Past-tense / completion detection (already done = not a task)
        if (COMPLETION_INDICATORS.any { lowerText.contains(it) }) score -= 0.6f

        // Noise indicators
        for (noise in NOISE_INDICATORS) {
            if (lowerText.contains(noise)) { score -= 0.4f; break }
        }

        // Short messages penalty
        if (words.size <= 3) score -= 0.2f

        // ── POSITIVES ──

        // Task indicators
        for (indicator in TASK_INDICATORS) {
            if (lowerText.contains(indicator)) { score += 0.35f; break }
        }

        // Action verbs (only count if NOT in past-tense context)
        if (!COMPLETION_INDICATORS.any { lowerText.contains(it) }) {
            for (word in words) {
                if (word.replace(Regex("[^a-z]"), "") in ACTION_VERBS) { score += 0.3f; break }
            }
        }

        // Event words
        for (word in words) {
            if (word.replace(Regex("[^a-z]"), "") in EVENT_WORDS) { score += 0.25f; break }
        }

        // Temporal expressions
        if (dateTimeParser.parse(lowerText) != null) score += 0.15f

        // Urgency keywords
        for (kw in HIGH_URGENCY_KEYWORDS) {
            if (lowerText.contains(kw)) { score += 0.1f; break }
        }

        // Imperative structure (first word is action verb = likely a command)
        if (words.isNotEmpty()) {
            val first = words[0].replace(Regex("[^a-z]"), "")
            if (first in ACTION_VERBS || first in EVENT_WORDS) score += 0.15f
        }

        // "can you" / "could you" → could be a request (task) or a question
        // Only count if it doesn't end with "?" (i.e., it's a request, not a question)
        if ((lowerText.startsWith("can you") || lowerText.startsWith("could you"))
            && !lowerText.trimEnd().endsWith("?")) {
            score += 0.1f
        }

        return score.coerceIn(0.0f, 1.0f)
    }

    /**
     * Detect if the text is a question.
     */
    private fun isQuestion(text: String): Boolean {
        val trimmed = text.trim()
        // Ends with ?
        if (trimmed.endsWith("?")) return true
        // Starts with a question word/phrase
        val lowerTrimmed = trimmed.lowercase(Locale.US)
        return QUESTION_STARTERS.any { lowerTrimmed.startsWith(it) }
    }
}
