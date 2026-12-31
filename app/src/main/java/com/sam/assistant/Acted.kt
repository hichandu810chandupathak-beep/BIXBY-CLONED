package com.sam.assistant

/** What the last command did on the phone, so that the action is seen before the reply is heard. */
object Acted {
    /** Another screen was opened; the orb must get out of its way. */
    @Volatile var screen = false
    /** A play or pause key is on its way to the music app. */
    @Volatile var media = false

    fun clear() { screen = false; media = false }
}
