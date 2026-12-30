package com.sam.assistant

/** Works out the new screen brightness (1 to 255) from a spoken command. */
object Brightness {
    private const val MAX = 255
    private const val STEP = 60

    fun next(command: String, now: Int): Int {
        val words = command.split(' ').toSet()
        fun has(vararg options: String) = options.any { it in words }
        val percent = Regex("\\d+").find(command)?.value?.toIntOrNull()
        val level = when {
            percent != null -> percent.coerceIn(0, 100) * MAX / 100
            has("full", "max", "maximum", "poori", "puri", "फुल", "पूरी") -> MAX
            has("minimum", "min") -> 1
            has("down", "decrease", "low", "kam", "ghatao", "dheemi", "कम", "घटाओ", "धीमी") -> now - STEP
            has("half", "aadhi", "आधी") -> MAX / 2
            else -> now + STEP
        }
        return level.coerceIn(1, MAX)
    }
}
