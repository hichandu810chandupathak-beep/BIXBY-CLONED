package com.sam.assistant

import kotlin.math.sqrt

/** The rules for waking up, kept in plain Kotlin so they can be tested. */
object WakeRule {
    const val MIN_PEAK = 300
    private const val MIN_CONFIDENCE = 0.6
    /** Look-alikes measured to stop false wakes without blocking a real "hey sam". */
    val DECOYS = listOf("hey some", "hey ram", "hey siri", "hello", "hey sally", "hey sham", "hey man", "say something")

    /** What Sam last heard, shown in Settings to explain why it did or did not wake. */
    @Volatile var last = "Nothing heard yet."

    /** Exactly "hey sam" (background sounds around it are ignored), reasonably sure and audible. */
    fun accepts(text: String, confidences: List<Double>, peak: Int): Boolean {
        val words = text.split(' ').filter { it.isNotBlank() && it != "[unk]" }
        if (words != listOf("hey", "sam")) return false
        return peak >= MIN_PEAK && confidences.size >= 2 && confidences.all { it >= MIN_CONFIDENCE }
    }

    /** 0 means the same voice; larger means more different. */
    fun distance(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return 2f
        var dot = 0f; var left = 0f; var right = 0f
        for (i in a.indices) { dot += a[i] * b[i]; left += a[i] * a[i]; right += b[i] * b[i] }
        return if (left == 0f || right == 0f) 2f else 1f - dot / (sqrt(left) * sqrt(right))
    }
}
