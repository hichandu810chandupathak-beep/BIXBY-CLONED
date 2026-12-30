package com.sam.assistant

/** Reads spoken percentages for volume and brightness. */
object Levels {
    private val up = setOf("up", "increase", "badhao", "badha", "badhaao", "tez", "बढ़ाओ", "बढ़ा", "बढ़ाओ", "बढ़ा", "तेज", "तेज़")
    private val down = setOf("down", "decrease", "low", "kam", "ghatao", "ghata", "dheemi", "dheere", "कम", "घटाओ", "घटा", "धीमी", "धीरे")

    fun percent(command: String): Int? = Regex("\\d+").find(command)?.value?.toIntOrNull()?.coerceIn(0, 100)

    fun direction(command: String): Int {
        val words = command.split(' ')
        return if (words.any { it in down }) -1 else if (words.any { it in up }) 1 else 0
    }

    /**
     * The new value on a scale of 0 to [max]. "10 badhao" adds 10 percent, "10 karo" sets 10 percent.
     * A change always moves at least one step. Null when no number was said.
     */
    fun target(command: String, now: Int, max: Int): Int? {
        val percent = percent(command) ?: return null
        val amount = Math.round(max * percent / 100f)
        val step = direction(command)
        val value = if (step == 0) amount else now + step * if (percent == 0) 0 else maxOf(1, amount)
        return value.coerceIn(0, max)
    }
}
