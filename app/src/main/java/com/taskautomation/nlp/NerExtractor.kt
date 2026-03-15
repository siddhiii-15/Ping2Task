package com.taskautomation.nlp

import android.util.Log

/**
 * Transformer-based Named Entity Recognition using ONNX Runtime.
 * Extracts structured entities from notification text.
 *
 * Entity labels:
 * - O      (0) = Outside / no entity
 * - ACTION (1) = Action verb (submit, call, buy)
 * - OBJECT (2) = Object of action (report, groceries)
 * - PERSON (3) = Person name (Raj, John)
 * - TIME   (4) = Time expression (tomorrow, 10 AM)
 * - DATE   (5) = Date expression (Friday, March 20)
 * - EVENT  (6) = Event type (meeting, appointment)
 */
class NerExtractor(
    private val modelManager: OnnxModelManager,
    private val tokenizer: WordPieceTokenizer
) {

    companion object {
        private const val TAG = "NerExtractor"

        val ENTITY_LABELS = listOf("O", "ACTION", "OBJECT", "PERSON", "TIME", "DATE", "EVENT")
    }

    /**
     * A single extracted entity.
     */
    data class Entity(
        val label: String,      // e.g., "ACTION", "OBJECT", "PERSON"
        val text: String,       // e.g., "submit", "report", "Raj"
        val startToken: Int,
        val endToken: Int
    )

    /**
     * Result of NER extraction.
     */
    data class NerResult(
        val entities: List<Entity>,
        val actions: List<String>,
        val objects: List<String>,
        val persons: List<String>,
        val times: List<String>,
        val dates: List<String>,
        val events: List<String>
    ) {
        /**
         * Construct task name from extracted entities.
         * Uses: ACTION + OBJECT or EVENT + PERSON
         */
        fun constructTaskName(): String {
            // Try ACTION + OBJECT first
            if (actions.isNotEmpty() && objects.isNotEmpty()) {
                val action = actions.first().replaceFirstChar { it.uppercaseChar() }
                val obj = objects.joinToString(" ")
                return "$action the $obj".replace("the the", "the")
            }

            // Try EVENT + PERSON
            if (events.isNotEmpty()) {
                val event = events.first().replaceFirstChar { it.uppercaseChar() }
                if (persons.isNotEmpty()) {
                    return "$event with ${persons.joinToString(", ")}"
                }
                return event
            }

            // Try ACTION alone
            if (actions.isNotEmpty()) {
                val action = actions.first().replaceFirstChar { it.uppercaseChar() }
                // Gather remaining non-temporal, non-person entities
                val otherText = objects.joinToString(" ")
                return if (otherText.isNotEmpty()) "$action $otherText" else action
            }

            return ""
        }
    }

    /**
     * Whether the ONNX NER model is available for inference.
     */
    val isAvailable: Boolean
        get() = modelManager.isNerModelAvailable

    /**
     * Extract entities from the given text.
     *
     * @param text Input notification text
     * @return NerResult with extracted entities, or null if model not available
     */
    fun extract(text: String): NerResult? {
        if (!modelManager.isNerModelAvailable) {
            Log.w(TAG, "NER model not available")
            return null
        }

        val tokenized = tokenizer.tokenize(text)
        val labels = modelManager.runNerExtraction(
            tokenized.inputIds,
            tokenized.attentionMask
        ) ?: return null

        // Group consecutive tokens with the same entity label
        val entities = mutableListOf<Entity>()

        var currentLabel = "O"
        var currentTokens = mutableListOf<String>()
        var startToken = 0

        for (i in labels.indices) {
            if (i >= tokenized.tokens.size) break

            val token = tokenized.tokens[i]
            // Skip special tokens
            if (token in listOf("[CLS]", "[SEP]", "[PAD]")) continue

            val labelIdx = labels[i].coerceIn(0, ENTITY_LABELS.size - 1)
            val label = ENTITY_LABELS[labelIdx]

            if (label != currentLabel) {
                // Save previous entity if not O
                if (currentLabel != "O" && currentTokens.isNotEmpty()) {
                    val entityText = reconstructText(currentTokens)
                    entities.add(Entity(currentLabel, entityText, startToken, i - 1))
                }
                currentLabel = label
                currentTokens = mutableListOf()
                startToken = i
            }

            // Remove WordPiece prefix
            val cleanToken = if (token.startsWith("##")) token.substring(2) else token
            currentTokens.add(cleanToken)
        }

        // Don't forget last entity
        if (currentLabel != "O" && currentTokens.isNotEmpty()) {
            val entityText = reconstructText(currentTokens)
            entities.add(Entity(currentLabel, entityText, startToken, labels.size - 1))
        }

        return NerResult(
            entities = entities,
            actions = entities.filter { it.label == "ACTION" }.map { it.text },
            objects = entities.filter { it.label == "OBJECT" }.map { it.text },
            persons = entities.filter { it.label == "PERSON" }.map { it.text },
            times = entities.filter { it.label == "TIME" }.map { it.text },
            dates = entities.filter { it.label == "DATE" }.map { it.text },
            events = entities.filter { it.label == "EVENT" }.map { it.text }
        )
    }

    /**
     * Reconstruct text from WordPiece tokens.
     */
    private fun reconstructText(tokens: List<String>): String {
        if (tokens.isEmpty()) return ""

        val sb = StringBuilder(tokens[0])
        for (i in 1 until tokens.size) {
            val token = tokens[i]
            // If the original token started with "##", don't add a space
            if (!token.startsWith("##")) {
                sb.append(" ")
            }
            sb.append(token.removePrefix("##"))
        }
        return sb.toString()
    }
}
