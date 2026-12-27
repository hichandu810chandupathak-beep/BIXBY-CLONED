package com.sam.assistant

import kotlin.math.sqrt

/** The rules for waking up, kept in plain Kotlin so they can be tested. */
object WakeRule {
    const val MIN_PEAK = 500
    private const val MIN_CONFIDENCE = 0.9
    val DECOYS = listOf("hey", "sam", "say", "same", "some", "hey some", "hey sun", "hey sir", "hey ram",
        "hey man", "hey mom", "hey siri", "say sam", "a sam", "hey sum", "exam", "salman", "shyam")

    /** Exactly "hey sam" (more words may follow), both words sure, and loud enough to be real speech. */
    fun accepts(text: String, confidences: List<Double>, peak: Int): Boolean {
        val words = text.split(' ').filter { it.isNotBlank() }
        if (words.take(2) != listOf("hey", "sam") || words.drop(2).any { it != "[unk]" }) return false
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
