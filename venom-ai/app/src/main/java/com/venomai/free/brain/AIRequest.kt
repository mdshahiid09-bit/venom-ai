package com.venomai.free.brain

import com.venomai.free.data.model.VenomSettings

data class AIRequest(
    val rawInput: String,
    val isVoiceTurn: Boolean,
    val recentContext: List<String>,
    val settings: VenomSettings,
    val timestampMs: Long = System.currentTimeMillis()
)
