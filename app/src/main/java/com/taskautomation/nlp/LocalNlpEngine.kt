package com.taskautomation.nlp

import android.util.Log
import com.taskautomation.TaskAutoApp

/**
 * Main NLP processor with dual-mode architecture:
 * - When ONNX models are available in assets/models/, uses transformer-based inference
 * - When models are absent, falls back to enhanced keyword-based heuristics
 *
 * Pipeline:
 * 1. Detect intent (task vs non-task)
 * 2. Extract task name (via NER or keyword extraction)
 * 3. Parse deadline (rule-based temporal parsing)
 * 4. Detect urgency
 * 5. Compute confidence score
 * 6. Check for duplicates
 *
 * NOTE: The MergedTaskApp uses its own DeadlineExtractor + DeadlineResolver
 * for deadline resolution in TaskManager. The deadline field in NlpResult
 * comes from the internal DateTimeParser and is available as a fallback.
 */
class LocalNlpEngine(private val app: TaskAutoApp) {

    companion object {
        private const val TAG = "LocalNlpEngine"
    }

    // ONNX components (may be null if models unavailable)
    private var modelManager: OnnxModelManager? = null
    private var tokenizer: WordPieceTokenizer? = null
    private var intentClassifier: IntentClassifier? = null
    private var nerExtractor: NerExtractor? = null

    // Fallback components (always available)
    private val fallbackEngine = FallbackNlpEngine()
    private val dateTimeParser = DateTimeParser()
    private var duplicateDetector: DuplicateDetector? = null

    // Whether currently using ONNX models or fallback
    var isUsingOnnx: Boolean = false
        private set

    // Tracks init error for debug display
    var initError: String = ""
        private set

    /**
     * Initialize the NLP engine. Call this once before processing.
     * Attempts to load ONNX models; falls back to keyword mode if unavailable.
     */
    fun initialize() {
        Log.i(TAG, "╔═══════════════════════════════════════")
        Log.i(TAG, "║ LocalNlpEngine — Initializing...")
        Log.i(TAG, "╚═══════════════════════════════════════")

        // Initialize duplicate detector using Room TaskDao
        try {
            val dao = com.taskautomation.database.TaskDatabase
                .getInstance(app.applicationContext).taskDao()
            duplicateDetector = DuplicateDetector(dao)
            Log.i(TAG, "✅ DuplicateDetector initialized with Room TaskDao")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize DuplicateDetector: ${e.message}")
            duplicateDetector = null
        }

        try {
            Log.i(TAG, "Step 1: Creating OnnxModelManager...")
            val manager = OnnxModelManager(app.applicationContext)

            Log.i(TAG, "Step 2: Checking model availability...")
            Log.i(TAG, "  Intent model available: ${manager.isIntentModelAvailable}")
            Log.i(TAG, "  NER model available: ${manager.isNerModelAvailable}")

            Log.i(TAG, "Step 3: Loading ONNX models...")
            manager.initialize()

            Log.i(TAG, "Step 4: Checking if models loaded...")
            Log.i(TAG, "  Models loaded: ${manager.isModelLoaded}")

            if (manager.isModelLoaded) {
                modelManager = manager

                Log.i(TAG, "Step 5: Loading WordPiece vocabulary...")
                val tok = WordPieceTokenizer(app.applicationContext)
                Log.i(TAG, "  Vocabulary loaded: ${tok.isLoaded}")

                if (tok.isLoaded) {
                    tokenizer = tok
                    intentClassifier = IntentClassifier(manager, tok)
                    nerExtractor = NerExtractor(manager, tok)
                    isUsingOnnx = true
                    initError = ""
                    Log.i(TAG, "✅ ONNX mode active — using transformer models")
                } else {
                    initError = "Vocabulary file not loaded"
                    Log.w(TAG, "❌ $initError — falling back to keyword mode")
                    isUsingOnnx = false
                }
            } else {
                initError = "No ONNX models could be loaded"
                Log.i(TAG, "📋 Fallback mode — $initError")
                isUsingOnnx = false
            }
        } catch (e: Exception) {
            initError = "Exception: ${e.message}"
            Log.e(TAG, "❌ Failed to initialize ONNX — $initError", e)
            isUsingOnnx = false
        }
        Log.i(TAG, "Final mode: ${getModeDescription()}")
    }


    /**
     * Process text and return NLP analysis result.
     * Pre-filters obvious non-tasks through 6 categories of detection,
     * then routes to ONNX or fallback pipeline based on model availability.
     */
    fun processText(text: String, sourceApp: String = ""): NlpResult {
        val lowerText = text.lowercase().trim()

        // ── PRE-FILTER: 6-layer rejection for obvious non-tasks ──

        val rejectReason = getPreFilterRejection(lowerText)
        if (rejectReason != null) {
            Log.d(TAG, "Pre-filter: Rejected as $rejectReason → \"$text\"")
            return NlpResult(
                isTask = false, taskName = "", deadline = null,
                urgency = "MEDIUM", confidenceScore = 0.1f, isDuplicate = false
            )
        }

        return if (isUsingOnnx) {
            processWithOnnx(text)
        } else {
            processWithFallback(text)
        }
    }

    /**
     * Release ONNX resources. Call when engine is no longer needed.
     */
    fun release() {
        modelManager?.release()
        modelManager = null
        tokenizer = null
        intentClassifier = null
        nerExtractor = null
        isUsingOnnx = false
    }

    /**
     * Get a human-readable description of the current mode.
     */
    fun getModeDescription(): String {
        return if (isUsingOnnx) {
            "🧠 ONNX Transformer Mode (intent_classifier + ner_model)"
        } else {
            "📋 Keyword Fallback Mode (rule-based heuristics)"
        }
    }

    // ─────────────────────────────────────────────────
    //  ONNX Pipeline
    // ─────────────────────────────────────────────────

    private fun processWithOnnx(text: String): NlpResult {
        // Step 1: Intent classification via transformer
        val intentResult = intentClassifier?.classify(text)

        if (intentResult == null) {
            Log.w(TAG, "ONNX intent classification failed — falling back")
            return processWithFallback(text)
        }

        if (!intentResult.isTask) {
            return NlpResult(
                isTask = false,
                taskName = "",
                deadline = null,
                urgency = "MEDIUM",
                confidenceScore = 1.0f - intentResult.confidence, // inverse for non-task
                isDuplicate = false
            )
        }

        // Step 2: NER extraction
        val nerResult = nerExtractor?.extract(text)
        val taskName: String
        val urgency: String

        if (nerResult != null) {
            // Construct task name from NER entities
            taskName = nerResult.constructTaskName().ifEmpty {
                // Fallback to keyword extraction if NER gives empty name
                fallbackEngine.extractTaskName(text)
            }
            urgency = if (nerResult.times.any { it.lowercase().contains("asap") } ||
                nerResult.times.any { it.lowercase().contains("urgent") }) {
                "HIGH"
            } else {
                fallbackEngine.detectUrgency(text)
            }
        } else {
            // NER failed, use keyword extraction
            taskName = fallbackEngine.extractTaskName(text)
            urgency = fallbackEngine.detectUrgency(text)
        }

        // Step 3: Deadline parsing (rule-based, used as fallback)
        val deadline = dateTimeParser.parse(text.lowercase())

        // Step 4: Confidence from intent classifier
        val confidenceScore = intentResult.confidence

        // Step 5: Duplicate check
        val isDuplicate = if (taskName.isNotEmpty()) {
            duplicateDetector?.isDuplicate(taskName, deadline) ?: false
        } else {
            false
        }

        // If confidence is too low, re-evaluate
        if (confidenceScore < 0.4f) {
            return NlpResult(
                isTask = false,
                taskName = "",
                deadline = null,
                urgency = "MEDIUM",
                confidenceScore = confidenceScore,
                isDuplicate = false
            )
        }

        return NlpResult(
            isTask = true,
            taskName = taskName,
            deadline = deadline,
            urgency = urgency,
            confidenceScore = confidenceScore,
            isDuplicate = isDuplicate
        )
    }

    // ─────────────────────────────────────────────────
    //  Fallback Pipeline (keyword-based)
    // ─────────────────────────────────────────────────

    private fun processWithFallback(text: String): NlpResult {
        val lowerText = text.lowercase().trim()

        // Step 1: Intent detection
        val (isTask, intentScore) = fallbackEngine.detectIntent(text)

        if (!isTask) {
            return NlpResult(
                isTask = false,
                taskName = "",
                deadline = null,
                urgency = "MEDIUM",
                confidenceScore = intentScore,
                isDuplicate = false
            )
        }

        // Step 2: Extract task name
        val taskName = fallbackEngine.extractTaskName(text)

        // Step 3: Parse deadline
        val deadline = dateTimeParser.parse(lowerText)

        // Step 4: Detect urgency
        val urgency = fallbackEngine.detectUrgency(text)

        // Step 5: Compute confidence
        val confidenceScore = fallbackEngine.computeConfidence(text, taskName, deadline, urgency)

        // If confidence too low, mark as not a task
        if (confidenceScore < 0.4f) {
            return NlpResult(
                isTask = false,
                taskName = "",
                deadline = null,
                urgency = "MEDIUM",
                confidenceScore = confidenceScore,
                isDuplicate = false
            )
        }

        // Step 6: Duplicate check
        val isDuplicate = if (taskName.isNotEmpty()) {
            duplicateDetector?.isDuplicate(taskName, deadline) ?: false
        } else {
            false
        }

        return NlpResult(
            isTask = true,
            taskName = taskName,
            deadline = deadline,
            urgency = urgency,
            confidenceScore = confidenceScore,
            isDuplicate = isDuplicate
        )
    }

    // ─────────────────────────────────────────────────
    //  Pre-filter helpers (shared by both pipelines)
    // ─────────────────────────────────────────────────

    /**
     * 6-layer pre-filter — returns null if text might be a task,
     * or a rejection reason string if it's definitely NOT a task.
     */
    private fun getPreFilterRejection(text: String): String? {
        // Layer 1: Questions
        if (isQuestion(text)) return "question"

        // Layer 2: Past-tense / completion statements
        if (completionIndicators.any { text.contains(it) }) return "completion/past-tense"

        // Layer 3: Greetings & farewells
        if (greetingPatterns.any { text.startsWith(it) || text == it }) return "greeting"

        // Layer 4: Reactions / appreciation / emoji-only
        if (isReactionOrAppreciation(text)) return "reaction/appreciation"

        // Layer 5: Status updates (informational, not actionable)
        if (statusIndicators.any { text.contains(it) }) return "status update"

        // Layer 6: Promotional / spam
        if (promotionalIndicators.any { text.contains(it) }) return "promotional/spam"

        // Layer 7: Very short messages (1-2 words, likely noise)
        val wordCount = text.split(Regex("\\s+")).filter { it.isNotBlank() }.size
        if (wordCount <= 2 && !text.contains("call ") && !text.contains("buy ")
            && !text.contains("fix ") && !text.contains("pay ")) {
            return "too short"
        }

        return null  // Might be a task — pass to model
    }

    // ── Question detection ──

    private val questionStarters = setOf(
        "is there", "are there", "is it", "was there", "were there",
        "do we", "do you", "do i", "does ", "did ",
        "have we", "have you", "has ", "had ",
        "what is", "what's", "what are", "what was", "what were", "what did",
        "when is", "when's", "when are", "when was", "when do",
        "where is", "where's", "where are", "where was", "where do",
        "who is", "who's", "who are", "who was", "who did",
        "why is", "why are", "why was", "why did", "why do",
        "how is", "how are", "how was", "how do", "how did", "how long", "how many",
        "will there", "would there", "could there",
        "shall we", "should we", "can i", "could i",
        "is the", "are the", "was the", "were the",
        "any update", "any news", "status of", "update on",
        "which ", "whose "
    )

    private fun isQuestion(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.endsWith("?")) return true
        return questionStarters.any { trimmed.startsWith(it) }
    }

    // ── Completion / past-tense detection ──

    private val completionIndicators = setOf(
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
        "task completed", "task done", "task finished",
        "has been resolved", "has been fixed", "has been deployed",
        "was submitted", "was delivered", "was uploaded",
        "i already", "we already", "already submitted",
        "already sent", "already paid", "already called"
    )

    // ── Greeting / farewell detection ──

    private val greetingPatterns = setOf(
        "good morning", "good night", "good evening", "good afternoon",
        "hello", "hi there", "hey there", "hey!", "hi!", "hello!",
        "what's up", "sup", "howdy", "yo!",
        "bye", "goodbye", "see you", "see ya", "take care",
        "have a nice day", "have a good day", "have a great day",
        "sleep well", "sweet dreams", "enjoy your weekend",
        "happy birthday", "happy anniversary", "happy new year",
        "merry christmas", "happy diwali", "happy holi",
        "congratulations", "congrats"
    )

    // ── Reaction / appreciation detection ──

    private fun isReactionOrAppreciation(text: String): Boolean {
        // emoji-only messages
        val stripped = text.replace(Regex("[\\s\\p{P}]"), "")
        if (stripped.isNotEmpty() && stripped.all { Character.getType(it).let { type ->
                type == Character.SURROGATE.toInt() || type == Character.OTHER_SYMBOL.toInt()
                    || type == Character.MODIFIER_SYMBOL.toInt()
            }}) return true

        // short reactions
        val reactionPhrases = setOf(
            "haha", "lol", "lmao", "rofl", "hehe", "hihi",
            "wow", "omg", "oh my god", "oh wow",
            "nice", "cool", "awesome", "amazing", "fantastic",
            "love this", "love it", "loved it",
            "thanks", "thank you", "thx", "ty", "thank u",
            "you're welcome", "no problem", "np",
            "ok", "okay", "sure", "sounds good", "alright",
            "yes", "no", "yeah", "nah", "yep", "nope",
            "i agree", "agreed", "same here", "same",
            "that's great", "that's nice", "that's cool", "that's amazing",
            "excellent work", "keep up the good work", "keep it up",
            "proud of you", "proud of the team",
            "you nailed it", "perfect", "brilliant",
            "i know right", "ikr", "so true", "exactly",
            "oh i see", "i see", "got it", "understood",
            "no worries", "no problem", "all good",
            "shared a photo", "shared a video", "shared a link",
            "shared a document", "shared a file", "shared a story",
            "sent a photo", "sent a video", "sent an attachment",
            "missed call", "voice message", "sticker",
            "is typing", "online", "last seen"
        )
        return reactionPhrases.any { text.contains(it) }
    }

    // ── Status update detection ──

    private val statusIndicators = setOf(
        "i'm on my way", "on my way", "im on my way",
        "stuck in traffic", "running late", "i'll be late",
        "just reached", "just arrived", "reached home", "reached office",
        "currently in a meeting", "in a meeting right now",
        "feeling sick", "not feeling well", "i'm sick",
        "class got cancelled", "class is cancelled",
        "wifi is down", "internet is down", "server is down",
        "battery is low", "phone is dying",
        "the weather is", "it's raining", "it's hot",
        "flight got delayed", "flight is delayed", "train is late",
        "the store is closed", "shop is closed",
        "india won", "we won the match",
        "food was good", "movie was amazing", "movie was great",
        "that was fun", "it was nice", "it was great"
    )

    // ── Promotional / spam detection ──

    private val promotionalIndicators = setOf(
        "% off", "discount", "limited offer", "limited time",
        "subscribe now", "buy now", "shop now", "order now",
        "free trial", "special offer", "exclusive deal",
        "click here", "tap here", "visit us",
        "unsubscribe", "opt out", "stop receiving",
        "your otp is", "verification code", "login code",
        "your order has been", "delivery update",
        "transaction of rs", "transaction of inr",
        "debited from", "credited to"
    )
}
