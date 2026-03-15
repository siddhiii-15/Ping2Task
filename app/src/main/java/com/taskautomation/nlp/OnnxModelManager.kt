package com.taskautomation.nlp

import android.content.Context
import android.util.Log
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.io.FileOutputStream
import java.nio.LongBuffer

/**
 * Manages ONNX Runtime model loading, session lifecycle, and inference.
 *
 * Copies models from assets to internal storage, then loads from file path.
 * This avoids OutOfMemoryError from loading large models as byte arrays.
 *
 * Models expected:
 * - intent_classifier.onnx  — Binary [TASK=1, NON_TASK=0], output: logits [1,2]
 * - ner_model.onnx           — 7-class NER [O,ACTION,OBJECT,PERSON,TIME,DATE,EVENT], output: logits [1,128,7]
 */
class OnnxModelManager(private val context: Context) {

    companion object {
        private const val TAG = "OnnxModelManager"
        const val INTENT_MODEL_ASSET = "models/intent_classifier.onnx"
        const val NER_MODEL_ASSET = "models/ner_model.onnx"
    }

    private var ortEnvironment: OrtEnvironment? = null
    private var intentSession: OrtSession? = null
    private var nerSession: OrtSession? = null

    val isIntentModelAvailable: Boolean
        get() = assetExists(INTENT_MODEL_ASSET)

    val isNerModelAvailable: Boolean
        get() = assetExists(NER_MODEL_ASSET)

    val isModelLoaded: Boolean
        get() = intentSession != null || nerSession != null

    /**
     * Initialize ONNX Runtime and load available models.
     * Copies models from assets to internal storage first to avoid OOM.
     */
    fun initialize() {
        if (ortEnvironment != null) return

        try {
            ortEnvironment = OrtEnvironment.getEnvironment()
            Log.d(TAG, "ONNX Runtime environment created")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create ONNX Runtime environment", e)
            return
        }

        // Load intent classifier
        if (isIntentModelAvailable) {
            try {
                val modelFile = copyAssetToInternal(INTENT_MODEL_ASSET, "intent_classifier.onnx")
                Log.d(TAG, "Intent model copied to: ${modelFile.absolutePath} (${modelFile.length() / 1024}KB)")
                intentSession = ortEnvironment!!.createSession(modelFile.absolutePath)
                Log.i(TAG, "✅ Intent classifier loaded")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load intent model", e)
                intentSession = null
            }
        } else {
            Log.w(TAG, "Intent model not found in assets: $INTENT_MODEL_ASSET")
        }

        // Load NER model
        if (isNerModelAvailable) {
            try {
                val modelFile = copyAssetToInternal(NER_MODEL_ASSET, "ner_model.onnx")
                Log.d(TAG, "NER model copied to: ${modelFile.absolutePath} (${modelFile.length() / 1024}KB)")
                nerSession = ortEnvironment!!.createSession(modelFile.absolutePath)
                Log.i(TAG, "✅ NER model loaded")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load NER model", e)
                nerSession = null
            }
        } else {
            Log.w(TAG, "NER model not found in assets: $NER_MODEL_ASSET")
        }
    }

    /**
     * Copy an asset file to internal storage if not already copied.
     */
    private fun copyAssetToInternal(assetPath: String, fileName: String): File {
        val outFile = File(context.filesDir, fileName)
        if (outFile.exists() && outFile.length() > 0) {
            Log.d(TAG, "Model already cached: $fileName")
            return outFile
        }
        Log.d(TAG, "Copying $assetPath → ${outFile.absolutePath}...")
        context.assets.open(assetPath).use { input ->
            FileOutputStream(outFile).use { output ->
                val buffer = ByteArray(8192)
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    output.write(buffer, 0, bytesRead)
                }
            }
        }
        return outFile
    }

    /**
     * Run intent classification inference.
     * @return Pair of (predictedClass, confidence) or null
     */
    fun runIntentClassification(inputIds: LongArray, attentionMask: LongArray): Pair<Int, Float>? {
        val session = intentSession ?: return null
        val env = ortEnvironment ?: return null

        return try {
            val shape = longArrayOf(1, inputIds.size.toLong())
            val idsTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(inputIds), shape)
            val maskTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(attentionMask), shape)

            val inputs = mapOf("input_ids" to idsTensor, "attention_mask" to maskTensor)
            val results = session.run(inputs)

            val output = results[0]
            val logits: FloatArray = when (val value = output.value) {
                is Array<*> -> {
                    @Suppress("UNCHECKED_CAST")
                    (value as Array<FloatArray>)[0]
                }
                is FloatArray -> value
                else -> {
                    Log.e(TAG, "Unexpected intent output type: ${value?.javaClass}")
                    return null
                }
            }

            val probs = softmax(logits)
            val predicted = if (probs[1] > probs[0]) 1 else 0
            val confidence = probs[predicted]

            Log.d(TAG, "Intent: class=$predicted, conf=${"%.3f".format(confidence)}, logits=[${logits.joinToString(", ") { "%.3f".format(it) }}]")

            idsTensor.close(); maskTensor.close(); results.close()
            Pair(predicted, confidence)
        } catch (e: Exception) {
            Log.e(TAG, "Intent classification failed", e)
            null
        }
    }

    /**
     * Run NER inference.
     * @return IntArray of entity label indices per token, or null
     */
    fun runNerExtraction(inputIds: LongArray, attentionMask: LongArray): IntArray? {
        val session = nerSession ?: return null
        val env = ortEnvironment ?: return null

        return try {
            val shape = longArrayOf(1, inputIds.size.toLong())
            val idsTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(inputIds), shape)
            val maskTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(attentionMask), shape)

            val inputs = mapOf("input_ids" to idsTensor, "attention_mask" to maskTensor)
            val results = session.run(inputs)

            val output = results[0]
            val tokenLogits: Array<FloatArray> = when (val value = output.value) {
                is Array<*> -> {
                    val outer = value
                    if (outer.isNotEmpty() && outer[0] is Array<*>) {
                        @Suppress("UNCHECKED_CAST")
                        (outer as Array<Array<FloatArray>>)[0]
                    } else if (outer.isNotEmpty() && outer[0] is FloatArray) {
                        @Suppress("UNCHECKED_CAST")
                        outer as Array<FloatArray>
                    } else {
                        Log.e(TAG, "Unexpected NER inner type: ${outer[0]?.javaClass}")
                        return null
                    }
                }
                else -> {
                    Log.e(TAG, "Unexpected NER output type: ${value?.javaClass}")
                    return null
                }
            }

            // Argmax per token
            val labels = IntArray(tokenLogits.size) { i ->
                val tl = tokenLogits[i]
                var maxIdx = 0
                for (j in 1 until tl.size) {
                    if (tl[j] > tl[maxIdx]) maxIdx = j
                }
                maxIdx
            }

            idsTensor.close(); maskTensor.close(); results.close()
            labels
        } catch (e: Exception) {
            Log.e(TAG, "NER extraction failed", e)
            null
        }
    }

    fun release() {
        try {
            intentSession?.close()
            nerSession?.close()
            ortEnvironment?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing ONNX resources", e)
        }
        intentSession = null
        nerSession = null
        ortEnvironment = null
    }

    private fun assetExists(path: String): Boolean {
        return try {
            context.assets.open(path).close()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun softmax(logits: FloatArray): FloatArray {
        val maxVal = logits.max()
        val exps = FloatArray(logits.size) { Math.exp((logits[it] - maxVal).toDouble()).toFloat() }
        val sum = exps.sum()
        return FloatArray(exps.size) { exps[it] / sum }
    }
}
