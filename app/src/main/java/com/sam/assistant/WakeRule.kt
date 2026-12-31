package com.sam.assistant

import kotlin.math.sqrt

/** The rules for waking up, kept in plain Kotlin so they can be tested. */
object WakeRule {
    const val MIN_PEAK = 100
    private const val MIN_CONFIDENCE = 0.5
    /** Look-alikes measured to stop false wakes without blocking a real "hey bixby". */
    val DECOYS = listOf("hey big", "hey baby", "hey siri", "hello", "hey buddy", "hey boy", "hey man", "say something")

    /** For the second listener that allows just "Bixby": words that sound like it, so they are not taken for it. */
    val SOLO_GRAMMAR = listOf("bixby", "hey bixby") + DECOYS +
        listOf("big", "baby", "busy", "pixie", "big boy", "biscuit", "taxi", "bix")
    private const val SOLO_CONFIDENCE = 0.75

    /** Just "Bixby", said on its own: no other words or speech around it. */
    fun acceptsSolo(text: String, confidences: List<Double>, peak: Int): Boolean =
        text.trim() == "bixby" && peak >= MIN_PEAK && confidences.size == 1 && confidences[0] >= SOLO_CONFIDENCE

    /** A quieter-moment level above this means the surroundings are loud. */
    const val NOISY_PEAK = 1500

    /**
     * Loud surroundings: even the quieter moments of the last few seconds are loud. A voice in a
     * quiet room has pauses between words, so it does not count.
     */
    fun noisy(peaks: Collection<Int>): Boolean =
        peaks.size >= 10 && peaks.sorted()[peaks.size / 5] >= NOISY_PEAK

    /** In loud surroundings "bixby" among other sounds is enough, with no confidence check. */
    fun noisyHit(text: String): Boolean = "bixby" in text.split(' ')

    /** What Sam last heard, shown in Settings to explain why it did or did not wake. */
    @Volatile var last = "Nothing heard yet."

    /** Exactly "hey bixby" (background sounds around it are ignored), reasonably sure and audible. */
    fun accepts(text: String, confidences: List<Double>, peak: Int): Boolean {
        val words = text.split(' ').filter { it.isNotBlank() && it != "[unk]" }
        if (words != listOf("hey", "bixby")) return false
        return peak >= MIN_PEAK && confidences.size >= 2 && confidences.all { it >= MIN_CONFIDENCE }
    }

    private const val INTERRUPT_CONFIDENCE = 0.8

    /** "hey bixby", "sam stop" or "stop sam", both words sure. A lone "stop" is too easy to mishear. */
    fun interrupting(words: List<Pair<String, Double>>): String? = words.zipWithNext()
        .filter { (a, b) -> a.second >= INTERRUPT_CONFIDENCE && b.second >= INTERRUPT_CONFIDENCE }
        .map { (a, b) -> a.first + " " + b.first }
        .firstOrNull { it == "hey bixby" || it == "bixby stop" || it == "stop bixby" }

    /** Health of the wake listener, for the diagnostics and for restarting a dead mic. */
    @Volatile var level = 0
    @Volatile var readAt = 0L
    @Volatile var soundAt = 0L
    @Volatile var restarts = 0

    fun micState(): String {
        val ago = (System.nanoTime() / 1_000_000 - soundAt) / 1000
        return "Mic level $level, last sound ${if (soundAt == 0L) "never" else "$ago s ago"}, restarts $restarts."
    }

    /**
     * Whether the listener should be started afresh: no audio arriving, only silence (Android can
     * mute a mic without an error), or running for minutes while the room is quiet.
     */
    fun stale(now: Long, started: Long, read: Long, sound: Long, level: Int): Boolean =
        now - maxOf(read, started) > 5_000L || now - maxOf(sound, started) > 15_000L ||
            (now - started > 180_000L && level < 500)

    /** 0 means the same voice; larger means more different. */
    fun distance(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return 2f
        var dot = 0f; var left = 0f; var right = 0f
        for (i in a.indices) { dot += a[i] * b[i]; left += a[i] * a[i]; right += b[i] * b[i] }
        return if (left == 0f || right == 0f) 2f else 1f - dot / (sqrt(left) * sqrt(right))
    }
}
