package com.sam.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuietTest {
    @Test fun samStop() {
        listOf("Bixby stop", "hey bixby stop", "stop bixby", "बिक्सबी स्टॉप", "हे बिक्सबी रुको", "bixby chup ho jao")
            .forEach { assertTrue(it, Phrases.wantsQuiet(it)) }
    }

    @Test fun otherSentencesDoNot() {
        listOf("stop", "gaana stop karo", "bixby stop the music", "bus stop")
            .forEach { assertFalse(it, Phrases.wantsQuiet(it)) }
    }
}
