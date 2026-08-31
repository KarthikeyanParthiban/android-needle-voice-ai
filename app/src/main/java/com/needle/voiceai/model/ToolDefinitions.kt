package com.needle.voiceai.model

data class NeedleFunctionCall(
    val name: String,
    val arguments: Map<String, Any>
)

data class NeedleResult(
    val query: String,
    val functionCalls: List<NeedleFunctionCall>,
    val speechResponse: String,
    val confidence: Float,
    val latencyMs: Long
)
