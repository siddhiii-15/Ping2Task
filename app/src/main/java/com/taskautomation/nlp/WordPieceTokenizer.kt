package com.taskautomation.nlp

import android.content.Context
import android.util.Log

/**
 * WordPiece tokenizer compatible with DistilBERT / MiniLM models.
 * Loads vocabulary from assets/models/vocab.txt.
 *
 * Encodes text into token IDs + attention masks for ONNX model input.
 */
class WordPieceTokenizer(context: Context) {

    companion object {
        private const val TAG = "WordPieceTokenizer"
        private const val VOCAB_FILE = "models/vocab.txt"
        private const val UNK_TOKEN = "[UNK]"
        private const val CLS_TOKEN = "[CLS]"
        private const val SEP_TOKEN = "[SEP]"
        private const val PAD_TOKEN = "[PAD]"
        private const val MAX_SEQ_LENGTH = 128
        private const val MAX_WORD_PIECE_LENGTH = 200
    }

    private val vocab: Map<String, Int>
    private val clsId: Int
    private val sepId: Int
    private val padId: Int
    private val unkId: Int

    val isLoaded: Boolean
        get() = vocab.isNotEmpty()

    init {
        vocab = loadVocabulary(context)
        clsId = vocab[CLS_TOKEN] ?: 101
        sepId = vocab[SEP_TOKEN] ?: 102
        padId = vocab[PAD_TOKEN] ?: 0
        unkId = vocab[UNK_TOKEN] ?: 100
        Log.d(TAG, "Vocabulary loaded: ${vocab.size} tokens")
    }

    /**
     * Result of tokenization: token IDs and attention mask.
     */
    data class TokenizerResult(
        val inputIds: LongArray,
        val attentionMask: LongArray,
        val tokens: List<String>,       // Human-readable tokens for debugging
        val tokenToWordMap: IntArray     // Maps each token index to its original word index
    )

    /**
     * Tokenize input text into model-ready format.
     *
     * @param text Input text to tokenize
     * @return TokenizerResult with input_ids, attention_mask, and debug info
     */
    fun tokenize(text: String): TokenizerResult {
        // Basic text preprocessing
        val cleanedText = text.lowercase().trim()
        val words = cleanedText.split(Regex("\\s+")).filter { it.isNotBlank() }

        val allTokens = mutableListOf<String>()
        val tokenToWord = mutableListOf<Int>()

        // Add [CLS] token
        allTokens.add(CLS_TOKEN)
        tokenToWord.add(-1)

        // WordPiece tokenize each word
        for ((wordIndex, word) in words.withIndex()) {
            val subTokens = wordPieceTokenize(word)
            for (subToken in subTokens) {
                if (allTokens.size >= MAX_SEQ_LENGTH - 1) break // Leave room for [SEP]
                allTokens.add(subToken)
                tokenToWord.add(wordIndex)
            }
            if (allTokens.size >= MAX_SEQ_LENGTH - 1) break
        }

        // Add [SEP] token
        allTokens.add(SEP_TOKEN)
        tokenToWord.add(-1)

        // Convert tokens to IDs
        val inputIds = LongArray(MAX_SEQ_LENGTH) { padId.toLong() }
        val attentionMask = LongArray(MAX_SEQ_LENGTH) { 0L }
        val tokenToWordArray = IntArray(MAX_SEQ_LENGTH) { -1 }

        for (i in allTokens.indices) {
            inputIds[i] = (vocab[allTokens[i]] ?: unkId).toLong()
            attentionMask[i] = 1L
            if (i < tokenToWord.size) {
                tokenToWordArray[i] = tokenToWord[i]
            }
        }

        return TokenizerResult(inputIds, attentionMask, allTokens, tokenToWordArray)
    }

    /**
     * Decode token IDs back to tokens (for debugging).
     */
    fun decode(tokenIds: LongArray): List<String> {
        val reverseVocab = vocab.entries.associate { (k, v) -> v to k }
        return tokenIds.map { reverseVocab[it.toInt()] ?: UNK_TOKEN }
    }

    // --- Private helpers ---

    /**
     * WordPiece tokenization of a single word.
     * Splits unknown words into known sub-word pieces.
     */
    private fun wordPieceTokenize(word: String): List<String> {
        if (word.length > MAX_WORD_PIECE_LENGTH) {
            return listOf(UNK_TOKEN)
        }

        val tokens = mutableListOf<String>()
        var start = 0

        while (start < word.length) {
            var end = word.length
            var found = false

            while (start < end) {
                val substr = if (start > 0) "##${word.substring(start, end)}" else word.substring(start, end)

                if (vocab.containsKey(substr)) {
                    tokens.add(substr)
                    found = true
                    start = end
                    break
                }
                end--
            }

            if (!found) {
                tokens.add(UNK_TOKEN)
                start++
            }
        }

        return tokens
    }

    /**
     * Load WordPiece vocabulary from assets file.
     * Each line is a token, line number is the token ID.
     */
    private fun loadVocabulary(context: Context): Map<String, Int> {
        return try {
            val vocabMap = mutableMapOf<String, Int>()
            context.assets.open(VOCAB_FILE).bufferedReader().useLines { lines ->
                lines.forEachIndexed { index, line ->
                    val token = line.trim()
                    if (token.isNotEmpty()) {
                        vocabMap[token] = index
                    }
                }
            }
            vocabMap
        } catch (e: Exception) {
            Log.w(TAG, "Could not load vocabulary file: ${e.message}")
            emptyMap()
        }
    }
}
