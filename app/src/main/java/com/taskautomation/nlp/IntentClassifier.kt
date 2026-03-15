package com.taskautomation.nlp

import android.util.Log

/**
 * Transformer-based binary intent classifier using ONNX Runtime.
 * Classifies text as TASK_NOTIFICATION or NON_TASK_NOTIFICATION.
 *
 * Uses fine-tuned MiniLM-L6-v2 or DistilBERT model loaded via OnnxModelManager.
 */
class IntentClassifier(
    private val modelManager: OnnxModelManager,
    private val tokenizer: WordPieceTokenizer
) {

    companion object {
        private const val TAG = "IntentClassifier"
        const val CLASS_NON_TASK = 0
        const val CLASS_TASK = 1
    }

    /**
     * Result of intent classification.
     */
    data class IntentResult(
        val isTask: Boolean,
        val confidence: Float,
        val rawClass: Int
    )

    /**
     * Whether the ONNX intent model is available for inference.
     */
    val isAvailable: Boolean
        get() = modelManager.isIntentModelAvailable

    /**
     * Classify the intent of the given text.
     *
     * @param text Input notification text
     * @return IntentResult with classification, or null if model not available
     */
    fun classify(text: String): IntentResult? {
        if (!modelManager.isIntentModelAvailable) {
            Log.w(TAG, "Intent model not available")
            return null
        }

        val tokenized = tokenizer.tokenize(text)
        val result = modelManager.runIntentClassification(
            tokenized.inputIds,
            tokenized.attentionMask
        ) ?: return null

        val (predictedClass, confidence) = result

        return IntentResult(
            isTask = predictedClass == CLASS_TASK,
            confidence = confidence,
            rawClass = predictedClass
        )
    }
}
