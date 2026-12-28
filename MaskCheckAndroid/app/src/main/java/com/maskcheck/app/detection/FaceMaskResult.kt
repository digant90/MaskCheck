package com.maskcheck.app.detection

import android.graphics.RectF
import androidx.compose.ui.graphics.Color
import kotlin.math.roundToInt

enum class MaskDecision(val title: String, val color: Color) {
    MASK("Mask", Color(0xFF34C759)),
    NO_MASK("No mask", Color(0xFFFF3B30)),
    UNSURE("Unsure", Color(0xFFBFBFBF)),
}

data class FaceMaskResult(
    /** Stable within a single frame so Compose can match boxes. */
    val id: Int,
    /**
     * Face box normalized to 0..1 in the upright analysis image, origin top-left.
     * (The iOS version uses Vision's bottom-left origin; this one is already flipped.)
     */
    val box: RectF,
    val decision: MaskDecision,
    val confidence: Float,
) {
    val label: String
        get() = "${decision.title} ${(confidence * 100).roundToInt()}%"
}
