package com.taskautomation.nlp

data class NlpResult(
    val isTask: Boolean,
    val taskName: String,
    val deadline: Long?,
    val urgency: String,
    val confidenceScore: Float,
    val isDuplicate: Boolean
)
