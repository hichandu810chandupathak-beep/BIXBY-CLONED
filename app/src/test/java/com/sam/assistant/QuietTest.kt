package com.sam.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuietTest {
    @Test fun samStop() {
        listOf("Sam stop", "hey sam stop", "stop sam", "सैम स्टॉप", "हे सैम रुको", "sam chup ho jao")
            .forEach { assertTrue(it, Phrases.wantsQuiet(it)) }
    }

    @Test fun otherSentencesDoNot() {
        listOf("stop", "gaana stop karo", "sam stop the music", "bus stop")
            .forEach { assertFalse(it, Phrases.wantsQuiet(it)) }
    }
}
