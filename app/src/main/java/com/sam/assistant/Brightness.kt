package com.sam.assistant

/** Works out the new screen brightness (1 to 255) from a spoken command. */
object Brightness {
    private const val MAX = 255
    private const val STEP = 60

    fun next(command: String, now: Int): Int {
        val words = command.split(' ').toSet()
        fun has(vararg options: String) = options.any { it in words }
        val level = Levels.target(command, now, MAX) ?: when {
            has("full", "max", "maximum", "poori", "puri", "फुल", "पूरी") -> MAX
            has("minimum", "min") -> 1
            Levels.direction(command) < 0 -> now - STEP
            has("half", "aadhi", "आधी") -> MAX / 2
            else -> now + STEP
        }
        return level.coerceIn(1, MAX)
    }
}
